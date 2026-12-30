#!/usr/bin/env python3
"""灵津渡 · 人脸库同步临时 HTTP 服务（电脑端真源 → 手机）。

由 agent 收到手机发来的「开始人脸库同步」后按需起（见 SKILL.md「人脸库同步」）：
  python scripts/sync_server.py --detach [--root <目录>]

启动后打印一行 JSON（手机从 agent 回复里解析它，再连 host:port）：
  {"sync":{"ready":true,"host":"192.168.1.250","port":51234}}

协议（只一个端点，Bearer = 本机 .env 里的 API_SERVER_KEY）：
  POST /sync  {"since": <上次同步的 library_revision>, "dirty": [{"person_id","name","note","templates":[[float×512]]}]}
  → {"ok":true,"library_revision":N,"model_version":"ghostface_fp32@<sha12>",
     "persons":[{"person_id","name","note","revision","updated_at","deleted","templates"}],
     "merged":{"<手机 local id>":"<最终 person_id>"}}

合并规则：电脑为真源；dirty 里 person_id 已存在 → 追加模板；否则同名且 cos≥MATCH_T → 并入；
否则新建。模板与已有 cos≥DUP_T 视为重复不收；每人最多 10 个模板（超了删最旧）。
只处理一次成功请求就退出；无请求 --idle 秒退出；最长 --max 秒（均为规避常驻）。
纯标准库（不需要 venv python）。
"""
import argparse
import json
import os
import socket
import sqlite3
import struct
import subprocess
import sys
import threading
import time
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import facevault  # noqa: E402

MATCH_T = 0.275
DUP_T = 0.80
MAX_TEMPLATES = 10
DIMS = 512


def now_iso():
    return datetime.now(timezone.utc).astimezone().isoformat(timespec="seconds")


def resolve_root(arg):
    if arg:
        return os.path.abspath(arg), "arg"
    if os.environ.get("CJ_LINGJINDU_DIR"):
        return os.path.abspath(os.environ["CJ_LINGJINDU_DIR"]), "env"
    return os.path.abspath(os.path.join(os.getcwd(), "cj-lingjindu")), "default"


def resolve_vault(arg):
    """定位 common wiki 工作副本；找不到返回 None（None = 只服务手机，不写 vault）。"""
    return facevault.resolve_vault(arg)


def lan_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            s.connect(("10.255.255.255", 1))
            return s.getsockname()[0]
        finally:
            s.close()
    except OSError:
        return socket.gethostbyname(socket.gethostname())


def load_keys():
    """本机 profile 的 API_SERVER_KEY 集合（默认 profile + 所有命名 profile + 环境变量）。"""
    keys = set()
    if os.environ.get("API_SERVER_KEY"):
        keys.add(os.environ["API_SERVER_KEY"].strip())
    homes = []
    if os.environ.get("HERMES_HOME"):
        homes.append(os.environ["HERMES_HOME"])
    if os.environ.get("LOCALAPPDATA"):
        homes.append(os.path.join(os.environ["LOCALAPPDATA"], "hermes"))
    homes.append(os.path.expanduser("~/.local/share/hermes"))
    homes.append(os.path.expanduser("~/.hermes"))
    envs = []
    for h in homes:
        envs.append(os.path.join(h, ".env"))
        pdir = os.path.join(h, "profiles")
        if os.path.isdir(pdir):
            for p in os.listdir(pdir):
                envs.append(os.path.join(pdir, p, ".env"))
    for fn in envs:
        try:
            with open(fn, encoding="utf-8", errors="ignore") as f:
                for line in f:
                    line = line.strip()
                    if line.startswith("API_SERVER_KEY="):
                        v = line.split("=", 1)[1].strip().strip('"').strip("'")
                        if v:
                            keys.add(v)
        except OSError:
            pass
    return keys


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def handle_sync(root, payload, vault=None):
    db_path = os.path.join(root, "face.db")
    if not os.path.isfile(db_path):
        raise RuntimeError("not_initialized")
    con = sqlite3.connect(db_path)
    con.row_factory = sqlite3.Row
    try:
        mv = con.execute("SELECT value FROM meta WHERE key='model_version'").fetchone()[0]
        try:
            since = int(payload.get("since") or 0)
        except (TypeError, ValueError):
            since = 0
        merged = {}
        dirty = payload.get("dirty") or []
        for d in dirty:
            if not isinstance(d, dict):
                continue
            name = str(d.get("name") or "").strip()
            lid = str(d.get("person_id") or "").strip()
            tpls = [t for t in (d.get("templates") or [])
                    if isinstance(t, list) and len(t) == DIMS]
            if not name or not tpls:
                continue
            note = str(d.get("note") or "")
            row = None
            if lid:
                row = con.execute(
                    "SELECT * FROM person WHERE person_id=? AND deleted=0", (lid,)).fetchone()
            if row is None and vault:
                # 主键 = wiki 词条名（决策①）：手机按人名推上来的，落到词条名那条记录上
                entry = facevault.resolve_entry(vault, name)
                if entry:
                    row = con.execute(
                        "SELECT * FROM person WHERE person_id=? AND deleted=0", (entry,)).fetchone()
            if row is None:
                # 同名且确实是同一张脸（cos≥MATCH_T）才并入，避免同名不同人被吞
                for cand in con.execute(
                        "SELECT * FROM person WHERE name=? AND deleted=0 ORDER BY revision DESC", (name,)):
                    ex = [struct.unpack(f"<{DIMS}f", r[0]) for r in con.execute(
                        "SELECT embedding FROM template WHERE person_id=? AND model_version=?",
                        (cand["person_id"], mv))]
                    if ex and max(dot(t, e) for t in tpls for e in ex) >= MATCH_T:
                        row = cand
                        break
            now = now_iso()
            if row is None:
                # 主键 = wiki 词条名（决策①）；wiki 没词条时回落到手机给的 id / 随机 id
                pid = ""
                if vault:
                    pid = facevault.resolve_entry(vault, name) or ""
                if not pid:
                    # 词条不存在 → 用名字本身当主键（与 export 目录名、手机端一致）
                    pid = name.strip() or lid or os.urandom(8).hex()
                if con.execute("SELECT 1 FROM person WHERE person_id=?", (pid,)).fetchone():
                    pid = os.urandom(8).hex()
                con.execute(
                    "INSERT INTO person(person_id,name,note,revision,created_at,updated_at,deleted) "
                    "VALUES(?,?,?,?,?,?,0)", (pid, name, note, 0, now, now))
                target = pid
                existing = []
            else:
                target = row["person_id"]
                if note and not row["note"]:
                    con.execute("UPDATE person SET note=? WHERE person_id=?", (note, target))
                existing = [struct.unpack(f"<{DIMS}f", r[0]) for r in con.execute(
                    "SELECT embedding FROM template WHERE person_id=? AND model_version=?",
                    (target, mv))]
            added = 0
            for t in tpls:
                if any(dot(t, e) >= DUP_T for e in existing):
                    continue
                con.execute(
                    "INSERT INTO template(person_id,model_version,embedding,source,created_at) "
                    "VALUES(?,?,?,?,?)",
                    (target, mv, struct.pack(f"<{DIMS}f", *map(float, t)), "phone-sync", now))
                existing.append(tuple(map(float, t)))
                added += 1
            ids = [r[0] for r in con.execute(
                "SELECT id FROM template WHERE person_id=? ORDER BY id DESC", (target,))]
            if len(ids) > MAX_TEMPLATES:
                for old in ids[MAX_TEMPLATES:]:
                    con.execute("DELETE FROM template WHERE id=?", (old,))
            if added or row is None:
                rev = int(con.execute(
                    "SELECT value FROM meta WHERE key='library_revision'").fetchone()[0]) + 1
                con.execute("UPDATE meta SET value=? WHERE key='library_revision'", (str(rev),))
                con.execute(
                    "UPDATE person SET revision=?, updated_at=? WHERE person_id=?", (rev, now, target))
            if lid and lid != target:
                merged[lid] = target
        con.commit()
        rows = con.execute(
            "SELECT * FROM person WHERE revision > ? ORDER BY revision", (since,)).fetchall()
        out_persons = []
        for p in rows:
            tpls = con.execute(
                "SELECT embedding FROM template WHERE person_id=? AND model_version=? ORDER BY id",
                (p["person_id"], mv)).fetchall()
            out_persons.append({
                "person_id": p["person_id"], "name": p["name"], "note": p["note"],
                "revision": p["revision"], "updated_at": p["updated_at"],
                "deleted": p["deleted"],
                "templates": [list(struct.unpack(f"<{DIMS}f", t[0])) for t in tpls],
            })
        rev = int(con.execute(
            "SELECT value FROM meta WHERE key='library_revision'").fetchone()[0])
        return {"ok": True, "library_revision": rev, "model_version": mv,
                "persons": out_persons, "merged": merged}
    finally:
        con.close()


def make_handler(root, keys, stop_flag, vault=None):
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, format, *args):  # noqa: A002
            pass

        def _send(self, code, obj=None, text=""):
            data = json.dumps(obj, ensure_ascii=False).encode("utf-8") if obj is not None else text.encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            try:
                self.wfile.write(data)
            except OSError:
                pass

        def do_GET(self):
            if self.path == "/health":
                self._send(200, {"ok": True})
            else:
                self._send(404, {"ok": False, "error": "not_found"})

        def do_POST(self):
            if self.path != "/sync":
                self._send(404, {"ok": False, "error": "not_found"})
                return
            auth = self.headers.get("Authorization", "")
            tok = auth[7:].strip() if auth.startswith("Bearer ") else ""
            if not tok or tok not in keys:
                self._send(401, {"ok": False, "error": "unauthorized"})
                return
            try:
                n = int(self.headers.get("Content-Length") or 0)
                payload = json.loads(self.rfile.read(n).decode("utf-8"))
                resp = handle_sync(root, payload, vault)
                # 手机推上来的新人脸要落到 git 通道（common wiki「人脸库/」），
                # 否则其它主机拉不到 —— 同步服务顺手 export 一次
                if vault:
                    try:
                        facevault.export_db(os.path.join(root, "face.db"), vault)
                    except Exception:  # noqa: BLE001
                        pass
            except Exception as e:  # noqa: BLE001
                self._send(500, {"ok": False, "error": str(e)})
                return
            self._send(200, resp)
            stop_flag["done"] = True

    return Handler


def serve(root, keys, port, idle, max_s, ready_path=None, vault=None):
    stop_flag = {"done": False}
    srv = ThreadingHTTPServer(("0.0.0.0", port), make_handler(root, keys, stop_flag, vault))
    srv.timeout = 1.0
    host = lan_ip()
    ready = {"sync": {"ready": True, "host": host, "port": srv.server_address[1]}}
    line = json.dumps(ready, ensure_ascii=False)
    print(line, flush=True)
    if ready_path:
        try:
            with open(ready_path, "w", encoding="utf-8") as f:
                f.write(line + "\n")
        except OSError:
            pass
    t0 = time.time()
    last = t0
    try:
        while time.time() - t0 < max_s:
            srv.handle_request()
            now = time.time()
            if stop_flag["done"]:
                break
            if last == t0 and now - t0 > idle:
                break
            last = now
    finally:
        srv.server_close()


def main():
    ap = argparse.ArgumentParser(description="灵津渡人脸库同步临时服务")
    ap.add_argument("--root", help="电脑端人脸库目录（默认 $CJ_LINGJINDU_DIR 或 <cwd>/cj-lingjindu）")
    ap.add_argument("--port", type=int, default=0, help="监听端口，默认 0 = 系统分配空闲高位端口")
    ap.add_argument("--idle", type=int, default=30, help="无人连接多少秒后退出")
    ap.add_argument("--max", type=int, default=120, help="最长存活秒数（连上后传完也退）")
    ap.add_argument("--detach", action="store_true", help="脱离当前进程后台启动，读完 ready 行后退出")
    ap.add_argument("--_serve", action="store_true", help=argparse.SUPPRESS)
    ap.add_argument("--_ready", help=argparse.SUPPRESS)
    ap.add_argument("--vault", help="common wiki 路径（默认 $CJ_FACE_VAULT 或各主机常见位置）")
    args = ap.parse_args()
    root, src = resolve_root(args.root)
    if not args._serve and args.detach:
        ready_file = os.path.join(
            os.environ.get("TEMP") or os.environ.get("TMPDIR") or "/tmp",
            f"lingjindu-sync-{os.getpid()}.json")
        cmd = [sys.executable, os.path.abspath(__file__), "--root", root, "--port", str(args.port),
               "--idle", str(args.idle), "--max", str(args.max), "--_serve", "--_ready", ready_file]
        if args.vault:
            cmd += ["--vault", args.vault]
        if os.name == "nt":
            subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                             stderr=subprocess.DEVNULL, creationflags=0x00000008 | 0x00000200)
        else:
            subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                             stderr=subprocess.DEVNULL, start_new_session=True)
        deadline = time.time() + 8
        text = ""
        while time.time() < deadline:
            if os.path.isfile(ready_file):
                try:
                    text = open(ready_file, encoding="utf-8").read().strip()
                except OSError:
                    pass
                if text:
                    break
            time.sleep(0.1)
        try:
            os.remove(ready_file)
        except OSError:
            pass
        if not text:
            print(json.dumps({"sync": {"ready": False, "error": "start_timeout"}}, ensure_ascii=False))
            sys.exit(1)
        print(text, flush=True)
        return
    keys = load_keys()
    if not keys:
        print(json.dumps({"sync": {"ready": False, "error": "no_api_key"}}, ensure_ascii=False))
        sys.exit(1)
    serve(root, keys, args.port, args.idle, args.max, args._ready, resolve_vault(args.vault))


if __name__ == "__main__":
    main()
