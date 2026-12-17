#!/usr/bin/env python3
"""灵津渡 · 网盘暂存（飞书云盘）中转脚本。

用途（agent 侧）：
  1. 生成网盘授权码二维码：`python netdisk.py qr`（由 gen-netdisk-qr.py 包一层也行）
  2. 上传 agent 生成的媒体/文件到飞书云盘 cj-lingjindu-temp，并打印可塞进回复的标记
  3. 收到手机发来的标记（[附件] …|feishu:<token>）→ 下载到本地，然后删云盘文件

飞书凭据从 Hermes profile 的 .env 读：FEISHU_APP_ID / FEISHU_APP_SECRET
（default profile 用根 .env；命名 profile 用它自己的 .env）。

标记格式（与手机端约定）：
  [附件] <文件名>|feishu:<file_token>                      ← 手机 → agent 的二进制附件
  [媒体] image|name|feishu:<token>                         ← agent → 手机的图片
  [媒体] video|name|feishu:<token>|thumb|feishu:<ttoken>   ← 视频（+首帧缩略图）
  [媒体] audio|name|feishu:<token>                         ← 音频

用法：
  python netdisk.py qr [--out x.png] [--terminal]
  python netdisk.py info
  python netdisk.py pull "<含标记的文本>" [--out DIR] [--keep]
  python netdisk.py upload <path> [--kind file|image|video|audio] [--thumb <png>]
  python netdisk.py upload-media <path> [--outdir DIR]      # 图片/视频/音频自动识别，视频先抽首帧
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import time
import urllib.parse
import urllib.request
import urllib.error
import uuid
from pathlib import Path

BASE = "https://open.feishu.cn/open-apis"
TEMP_DIR = "cj-lingjindu-temp"


# ---------- profile / env ----------

def hermes_home() -> Path:
    home = os.environ.get("HERMES_HOME")
    if home:
        return Path(home)
    local = os.environ.get("LOCALAPPDATA")
    if local:
        return Path(local) / "hermes"
    return Path.home() / ".hermes"


def resolve_dirs(profile: str, explicit_env: str | None) -> tuple[Path, Path]:
    home = hermes_home()
    if explicit_env:
        p = Path(explicit_env).parent
        return p, p
    root = home
    if root.parent.name == "profiles":
        root = root.parent.parent
    profiles_root = root / "profiles"
    if profile and (profiles_root / profile).is_dir():
        return profiles_root / profile, root
    return root, root


def read_env_value(env_file: Path, name: str) -> str:
    if not env_file.is_file():
        return ""
    for line in env_file.read_text(encoding="utf-8", errors="replace").splitlines():
        line = line.strip()
        if line.startswith("#") or "=" not in line:
            continue
        k, _, v = line.partition("=")
        if k.strip() == name:
            return v.strip().strip("\"'")
    return ""


def creds(profile: str = "", explicit_env: str | None = None) -> tuple[str, str]:
    profile = (profile or os.environ.get("HERMES_SESSION_PROFILE", "")).strip() or "default"
    pdir, rdir = resolve_dirs(profile, explicit_env)
    cands = [pdir / ".env"] if profile != "default" else [rdir / ".env"]
    if profile != "default":
        cands.append(rdir / ".env")  # 兜底：有的 profile 把凭据放根 .env
    for c in cands:
        aid = read_env_value(c, "FEISHU_APP_ID") or read_env_value(c, "FEISHU_APP_SECRET")
        if aid:
            return read_env_value(c, "FEISHU_APP_ID"), read_env_value(c, "FEISHU_APP_SECRET")
    return "", ""


def read_creds(profile: str, explicit_env: str | None, platform: str = "feishu"):
    if platform != "feishu":
        return None
    a, s = creds(profile, explicit_env)
    if not a or not s:
        return None
    return a, s


# ---------- HTTP ----------

def _req(method: str, path: str, token: str = "", body: bytes | None = None, ct: str = ""):
    r = urllib.request.Request(BASE + path, method=method, data=body)
    if token:
        r.add_header("Authorization", "Bearer " + token)
    if ct:
        r.add_header("Content-Type", ct)
    try:
        with urllib.request.urlopen(r, timeout=90) as resp:
            return resp.status, resp.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()


def api(method: str, path: str, token: str = "", body: bytes | None = None, ct: str = "",
        raw: bool = False):
    code, data = _req(method, path, token, body, ct)
    if raw and 200 <= code < 300:
        return data
    if code >= 300:
        raise RuntimeError(f"HTTP {code}: {data[:300].decode('utf-8', 'replace')}")
    j = json.loads(data.decode("utf-8", "replace"))
    if j.get("code", 0) != 0:
        raise RuntimeError(f"{j.get('code')}: {j.get('msg')}")
    return j


def tenant_token(app_id: str, app_secret: str) -> str:
    body = json.dumps({"app_id": app_id, "app_secret": app_secret}).encode()
    j = api("POST", "/auth/v3/tenant_access_token/internal", body=body, ct="application/json; charset=utf-8")
    t = j.get("tenant_access_token", "")
    if not t:
        raise RuntimeError("no tenant_access_token")
    return t


def ensure_temp_folder(token: str) -> str:
    j = api("GET", "/drive/explorer/v2/root_folder/meta", token)
    root = (j.get("data") or {}).get("token", "")
    if not root:
        raise RuntimeError("no root folder")
    q = urllib.parse.quote(root)
    j = api("GET", f"/drive/v1/files?folder_token={q}&page_size=50", token)
    for f in ((j.get("data") or {}).get("files") or []):
        if f.get("name") == TEMP_DIR and f.get("type") == "folder":
            return f.get("token", "")
    j = api("POST", "/drive/v1/files/create_folder", token,
            json.dumps({"name": TEMP_DIR, "folder_token": root}).encode(),
            "application/json; charset=utf-8")
    return (j.get("data") or {}).get("token", "")


def upload_file(token: str, folder: str, name: str, data: bytes) -> str:
    boundary = "----ljd" + uuid.uuid4().hex
    chunks: list[bytes] = []

    def field(k: str, v: str):
        chunks.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode())

    field("file_name", name)
    field("parent_type", "explorer")
    field("parent_node", folder)
    field("size", str(len(data)))
    chunks.append(
        (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{name}"\r\n'
         f'Content-Type: application/octet-stream\r\n\r\n').encode() + data + b"\r\n")
    chunks.append(f"--{boundary}--\r\n".encode())
    body = b"".join(chunks)
    j = api("POST", "/drive/v1/files/upload_all", token, body, f"multipart/form-data; boundary={boundary}")
    ft = (j.get("data") or {}).get("file_token", "")
    if not ft:
        raise RuntimeError("upload failed: no file_token")
    return ft


def download(token: str, file_token: str) -> bytes:
    return api("GET", f"/drive/v1/files/{file_token}/download", token, raw=True)


def delete(token: str, file_token: str) -> None:
    api("DELETE", f"/drive/v1/files/{file_token}?type=file", token)


# ---------- 标记 ----------

ATT_RE = re.compile(r"\[附件\]\s*([^\|\n\r]+?)\s*\|\s*feishu:([A-Za-z0-9]+)")
MEDIA_RE = re.compile(
    r"\[媒体\]\s*(video|image|audio)\|([^\|\n\r]+?)\|feishu:([A-Za-z0-9]+)(?:\|thumb\|feishu:([A-Za-z0-9]+))?")


def find_markers(text: str) -> list[dict]:
    out = []
    for m in ATT_RE.finditer(text):
        out.append({"kind": "file", "name": m.group(1).strip(), "token": m.group(2)})
    for m in MEDIA_RE.finditer(text):
        out.append({"kind": m.group(1), "name": m.group(2).strip(), "token": m.group(3),
                    "thumb": m.group(4) or ""})
    return out


# ---------- CLI ----------

def cmd_qr(a) -> None:
    creds_ = read_creds(a.profile, a.env, a.platform)
    if not creds_:
        raise SystemExit("未配置飞书网盘凭据（FEISHU_APP_ID / FEISHU_APP_SECRET）")
    aid, sec = creds_
    payload = f"LJD-NETDISK:1|{a.platform}|{aid}|{sec}"
    import qrcode
    if a.terminal:
        qr = qrcode.QRCode(border=1)
        qr.add_data(payload)
        qr.print_ascii(invert=True)
        print(f"\nplatform {a.platform}\napp_id {aid}")
        return
    out = Path(a.out or (Path(os.environ.get("TEMP", "/tmp")) / "lingjindu-netdisk-qr.png")).expanduser().resolve()
    out.parent.mkdir(parents=True, exist_ok=True)
    qrcode.make(payload).save(out)
    print(f"QR written to {out} ({out.stat().st_size} bytes)")
    print(f"platform {a.platform}")
    print(f"app_id {aid}")
    print("用手机灵津渡 App：设置 → 网盘暂存空间 → 扫码授权，扫完删掉这个 PNG。")


def cmd_info(a) -> None:
    aid, _ = creds(a.profile, a.env)
    print("feishu:", "configured" if aid else "not configured")
    if aid:
        print("app_id:", aid)


def cmd_pull(a) -> None:
    aid, sec = creds(a.profile, a.env)
    if not aid:
        raise SystemExit("未配置飞书网盘凭据")
    ms = find_markers(a.text)
    if not ms:
        print("no markers")
        return
    tok = tenant_token(aid, sec)
    outdir = Path(a.out).expanduser().resolve() if a.out else Path.cwd() / "lingjindu-inbox"
    outdir.mkdir(parents=True, exist_ok=True)
    for m in ms:
        safe = re.sub(r"[^\w.\-\u4e00-\u9fff]+", "_", m["name"])[:80] or "file"
        path = outdir / (f"{time.strftime('%H%M%S')}_{safe}")
        data = download(tok, m["token"])
        path.write_bytes(data)
        print(f"saved {path} ({len(data)} bytes) kind={m['kind']}")
        if not a.keep:
            try:
                delete(tok, m["token"])
            except Exception as e:  # noqa: BLE001
                print(f"delete failed for {m['token']}: {e}")


def _media_kind(path: Path) -> str:
    ext = path.suffix.lower().lstrip(".")
    if ext in ("png", "jpg", "jpeg", "gif", "webp", "bmp"):
        return "image"
    if ext in ("mp4", "mov", "mkv", "webm", "avi", "m4v"):
        return "video"
    if ext in ("wav", "mp3", "m4a", "aac", "ogg", "flac"):
        return "audio"
    return "file"


def cmd_upload(a) -> None:
    aid, sec = creds(a.profile, a.env)
    if not aid:
        raise SystemExit("未配置飞书网盘凭据")
    p = Path(a.path).expanduser().resolve()
    if not p.is_file():
        raise SystemExit(f"not a file: {p}")
    data = p.read_bytes()
    tok = tenant_token(aid, sec)
    folder = ensure_temp_folder(tok)
    kind = a.kind or "file"
    ft = upload_file(tok, folder, p.name, data)
    line = f"[媒体] {kind}|{p.name}|feishu:{ft}" if kind in ("image", "video", "audio") \
        else f"[附件] {p.name}|feishu:{ft}"
    if a.thumb:
        tp = Path(a.thumb).expanduser().resolve()
        tt = upload_file(tok, folder, tp.name, tp.read_bytes())
        line += f"|thumb|feishu:{tt}"
    print(line)
    print(f"# uploaded {len(data)} bytes token={ft}")


def cmd_upload_media(a) -> None:
    aid, sec = creds(a.profile, a.env)
    if not aid:
        raise SystemExit("未配置飞书网盘凭据")
    p = Path(a.path).expanduser().resolve()
    if not p.is_file():
        raise SystemExit(f"not a file: {p}")
    kind = a.kind or _media_kind(p)
    tok = tenant_token(aid, sec)
    folder = ensure_temp_folder(tok)
    ft = upload_file(tok, folder, p.name, p.read_bytes())
    line = f"[媒体] {kind}|{p.name}|feishu:{ft}"
    if kind == "video":
        outdir = Path(a.outdir).expanduser().resolve() if a.outdir else p.parent
        outdir.mkdir(parents=True, exist_ok=True)
        thumb = outdir / (p.stem + "_thumb.png")
        r = subprocess.run(["ffmpeg", "-y", "-i", str(p), "-frames:v", "1",
                            "-vf", "scale=320:-2", str(thumb)],
                           capture_output=True, text=True)
        if r.returncode == 0 and thumb.is_file():
            tt = upload_file(tok, folder, thumb.name, thumb.read_bytes())
            line += f"|thumb|feishu:{tt}"
            print(f"# thumb: {thumb} ({thumb.stat().st_size} bytes)")
        else:
            print(f"# frame extract failed: {r.stderr[-200:]}")
    print(line)
    print(f"# uploaded {p.stat().st_size} bytes token={ft}")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--profile", default=os.environ.get("HERMES_SESSION_PROFILE", ""))
    ap.add_argument("--env")
    sub = ap.add_subparsers(dest="cmd", required=True)

    q = sub.add_parser("qr")
    q.add_argument("--platform", default="feishu")
    q.add_argument("--out", default="")
    q.add_argument("--terminal", action="store_true")

    sub.add_parser("info")
    sub.add_parser("credentials")

    pl = sub.add_parser("pull")
    pl.add_argument("text")
    pl.add_argument("--out", default="")
    pl.add_argument("--keep", action="store_true")

    up = sub.add_parser("upload")
    up.add_argument("path")
    up.add_argument("--kind", default="")
    up.add_argument("--thumb", default="")

    um = sub.add_parser("upload-media")
    um.add_argument("path")
    um.add_argument("--kind", default="")
    um.add_argument("--outdir", default="")

    a = ap.parse_args()
    if a.cmd == "qr":
        cmd_qr(a)
    elif a.cmd == "info":
        cmd_info(a)
    elif a.cmd == "credentials":
        aid, sec = creds(a.profile, a.env)
        if not aid:
            raise SystemExit("not configured")
        print(json.dumps({"app_id": aid, "app_secret": sec}))
    elif a.cmd == "pull":
        cmd_pull(a)
    elif a.cmd == "upload":
        cmd_upload(a)
    elif a.cmd == "upload-media":
        cmd_upload_media(a)


if __name__ == "__main__":
    main()
