"""灵津渡 · 人脸库 ↔ common wiki 桥（纯标准库）。

人脸向量落进 common wiki vault 的独立目录：

    <vault>/人脸库/<词条名>/tpl-<sha16>.json    一条模板一个文件
    <vault>/人脸库/<词条名>/person.json         这个人的元信息

**person_id = wiki 词条名**（不再是随机 hex）→ 跨主机天然同一个人同一条记录，
跨机归并这层基本不用做了；余弦只用于「同人多模板去重」与「词条不存在时判断新建」。

向量编解码：base64(float32 little-endian × 512)，与 face.db 的 embedding BLOB 同格式。
文件名用向量内容的 sha16 → 同一条模板在任何机器生成都是同名同内容 → git 直接合并。

本模块不依赖 numpy / onnxruntime / venv：**任何装了 python3 的主机都能跑**
（闹闹那台只做 git 中心，不装识别管线，也需要能 import/export）。
"""
import base64
import hashlib
import json
import os
import sqlite3
import struct

DIMS = 512
VAULT_ENV = "CJ_FACE_VAULT"
# 各主机上 common wiki 工作副本的常见位置（按顺序探测）
DEFAULT_VAULTS = [
    r"D:\Obsidian\hermes-common-wiki",
    "/data2/hermes/obsidian/common-wiki-work",
    "/data/hermes/obsidian/common-wiki",
]
PERSON_DIR = ("wiki", "人物")
FACE_DIR = "人脸库"


# ------------------------------------------------------------------ vault

def resolve_vault(arg=None):
    """定位 common wiki 工作副本；找不到返回 None。"""
    for c in (arg, os.environ.get(VAULT_ENV)):
        if c and os.path.isdir(c):
            return os.path.abspath(c)
    for c in DEFAULT_VAULTS:
        if os.path.isdir(c):
            return os.path.abspath(c)
    return None


def people_dir(vault):
    return os.path.join(vault, *PERSON_DIR)


def face_dir(vault):
    return os.path.join(vault, FACE_DIR)


def entry_stems(vault):
    """wiki/人物 下所有词条名（文件 stem）。"""
    d = people_dir(vault)
    try:
        return {f[:-3] for f in os.listdir(d) if f.endswith(".md")}
    except OSError:
        return set()


def resolve_entry(vault, name):
    """人名 → wiki 词条名。找不到返回 None。

    精确同名优先；否则取「唯一一个包含该名字」的词条；再否则 None（调用方回落用原名）。
    """
    if not name:
        return None
    n = name.strip()
    stems = entry_stems(vault)
    if n in stems:
        return n
    hits = [s for s in stems if n in s]
    if len(hits) == 1:
        return hits[0]
    low = n.lower()
    hits = [s for s in stems if s.lower() == low]
    if len(hits) == 1:
        return hits[0]
    return None


# ------------------------------------------------------------------ 向量

def pack_vec(vec):
    """list[float] → float32 little-endian bytes（与 face.db 的 embedding BLOB 一致）。"""
    if isinstance(vec, (bytes, bytearray)):
        return bytes(vec)
    return struct.pack("<%df" % len(vec), *[float(x) for x in vec])


def unpack_vec(blob):
    """float32 bytes → list[float]。"""
    n = len(blob) // 4
    return list(struct.unpack("<%df" % n, blob[: n * 4]))


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def cos(a, b):
    na = sum(x * x for x in a) ** 0.5
    nb = sum(x * x for x in b) ** 0.5
    if not na or not nb:
        return -1.0
    return dot(a, b) / (na * nb)


def vec_sha16(blob):
    """向量内容的 sha16 → 模板文件名用（同名同内容 → git 自动合并）。"""
    return hashlib.sha256(bytes(blob)).hexdigest()[:16]


def tpl_name(blob):
    return "tpl-%s.json" % vec_sha16(blob)


# ------------------------------------------------------------------ 文件

def read_json(path):
    with open(path, "rb") as f:
        return json.loads(f.read().decode("utf-8"))


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "wb") as f:
        f.write(json.dumps(obj, ensure_ascii=False, indent=1).encode("utf-8"))
    os.replace(tmp, path)


def person_dir(vault, pid):
    return os.path.join(face_dir(vault), pid)


def load_person(vault, pid):
    """读一个人在人脸库目录下的全部模板 + 元信息。

    返回 (meta, templates) —— templates 是 [{file, blob, created_at, source}]。
    """
    d = person_dir(vault, pid)
    meta = {}
    mp = os.path.join(d, "person.json")
    if os.path.isfile(mp):
        try:
            meta = read_json(mp)
        except (OSError, ValueError):
            meta = {}
    tpls = []
    try:
        files = sorted(f for f in os.listdir(d) if f.startswith("tpl-") and f.endswith(".json"))
    except OSError:
        files = []
    for fn in files:
        p = os.path.join(d, fn)
        try:
            obj = read_json(p)
            blob = base64.b64decode(obj["v"])
        except (OSError, ValueError, KeyError):
            continue
        if len(blob) != DIMS * 4:
            continue
        tpls.append({
            "file": fn,
            "path": p,
            "blob": blob,
            "mv": obj.get("mv", ""),
            "created_at": obj.get("created_at", ""),
            "source": obj.get("source", ""),
        })
    return meta, tpls


def list_persons(vault):
    """人脸库目录下所有人（目录名 = person_id = 词条名）。"""
    d = face_dir(vault)
    try:
        return sorted(x for x in os.listdir(d)
                      if os.path.isdir(os.path.join(d, x)))
    except OSError:
        return []


def dump_person(vault, pid, meta, templates):
    """写一个人到人脸库目录（覆盖式；调用方负责删掉不再需要的旧模板文件）。"""
    d = person_dir(vault, pid)
    os.makedirs(d, exist_ok=True)
    write_json(os.path.join(d, "person.json"), meta)
    keep = set()
    for t in templates:
        fn = tpl_name(t["blob"])
        keep.add(fn)
        write_json(os.path.join(d, fn), {
            "mv": t.get("mv", ""),
            "v": base64.b64encode(t["blob"]).decode("ascii"),
            "created_at": t.get("created_at", ""),
            "source": t.get("source", ""),
        })
    # 清掉不再存在的模板文件（删除要传播出去，不能只加不减）
    try:
        for fn in os.listdir(d):
            if fn.startswith("tpl-") and fn.endswith(".json") and fn not in keep:
                os.remove(os.path.join(d, fn))
    except OSError:
        pass
    return sorted(keep)


# ------------------------------------------------------------------ face.db 互转
#
# 这两个函数是 face.py export/import 与 sync_server.py 的共同底座：
#   export_db()  face.db → vault「人脸库/」
#   import_db()  vault「人脸库/」→ face.db
# 放在这里而不是 face.py 里，因为 sync_server.py（手机推送落库后要自动写 vault）
# 也需要用，而 sync_server 必须保持纯标准库、不能依赖 numpy。

MATCH_T = 0.275
DUP_T = 0.80
MAX_TEMPLATES = 10


def _db_meta(con, key):
    row = con.execute("SELECT value FROM meta WHERE key=?", (key,)).fetchone()
    return row[0] if row else None


def export_db(db_path, vault):
    """face.db → vault「人脸库/」。返回 (written, missing_entry)。

    written: [{person_id, name, templates, files}]
    missing_entry: wiki 里还没有词条的人名（应先建词条再 export）
    """
    con = sqlite3.connect(db_path)
    con.row_factory = sqlite3.Row
    mv = _db_meta(con, "model_version") or ""
    written, missing_entry = [], []
    for p in con.execute("SELECT * FROM person WHERE deleted=0 ORDER BY name").fetchall():
        entry = resolve_entry(vault, p["name"])
        if entry:
            pid = entry
        elif p["name"].strip():
            pid = p["name"].strip()
            missing_entry.append(p["name"])
        else:
            continue
        tpls = con.execute(
            "SELECT embedding, created_at, source FROM template "
            "WHERE person_id=? AND model_version=? ORDER BY id",
            (p["person_id"], mv)).fetchall()
        if not tpls:
            continue
        meta = {"person_id": pid, "name": p["name"], "note": p["note"],
                "revision": p["revision"], "updated_at": p["updated_at"],
                "model_version": mv, "templates": len(tpls)}
        files = dump_person(vault, pid, meta, [
            {"blob": t["embedding"], "created_at": t["created_at"],
             "source": t["source"], "mv": mv} for t in tpls])
        written.append({"person_id": pid, "name": p["name"], "templates": len(tpls),
                        "files": files})
    con.close()
    return written, missing_entry


def import_db(db_path, vault, now=None):
    """vault「人脸库/」→ face.db。返回 imported 列表。

    合并规则：person_id（= wiki 词条名）相同 → 同一个人；模板按向量 sha16 去重，
    再按余弦 ≥DUP_T 去重；每人最多 MAX_TEMPLATES 条（超了删最旧的）。
    """
    if not os.path.isdir(face_dir(vault)):
        return []
    con = sqlite3.connect(db_path)
    con.row_factory = sqlite3.Row
    mv = _db_meta(con, "model_version") or ""
    imported = []
    for pid in list_persons(vault):
        meta, tpls = load_person(vault, pid)
        if not tpls:
            continue
        now = now or ""
        row = con.execute("SELECT * FROM person WHERE person_id=?", (pid,)).fetchone()
        if row is None:
            con.execute(
                "INSERT INTO person(person_id,name,note,revision,created_at,updated_at,deleted) "
                "VALUES(?,?,?,?,?,?,0)",
                (pid, meta.get("name", pid), meta.get("note", ""), 0, now, now))
            target = pid
            existing = []
        else:
            target = row["person_id"]
            if meta.get("name") and meta["name"] != row["name"]:
                con.execute("UPDATE person SET name=? WHERE person_id=?", (meta["name"], target))
            if meta.get("note") and not row["note"]:
                con.execute("UPDATE person SET note=? WHERE person_id=?", (meta["note"], target))
            existing = [r[0] for r in con.execute(
                "SELECT embedding FROM template WHERE person_id=? AND model_version=?",
                (target, mv)).fetchall()]
        added = 0
        for t in tpls:
            blob = t["blob"]
            sha = vec_sha16(blob)
            if any(vec_sha16(e) == sha for e in existing):
                continue
            v = unpack_vec(blob)
            if any(cos(v, unpack_vec(e)) >= DUP_T for e in existing):
                continue
            con.execute(
                "INSERT INTO template(person_id,model_version,embedding,source,created_at) "
                "VALUES(?,?,?,?,?)",
                (target, mv, blob, t.get("source") or "wiki-import", t.get("created_at") or now))
            existing.append(blob)
            added += 1
        ids = [r[0] for r in con.execute(
            "SELECT id FROM template WHERE person_id=? ORDER BY id DESC", (target,)).fetchall()]
        for old in ids[MAX_TEMPLATES:]:
            con.execute("DELETE FROM template WHERE id=?", (old,))
        if added:
            rev = int(_db_meta(con, "library_revision") or 0) + 1
            con.execute("UPDATE meta SET value=? WHERE key='library_revision'", (str(rev),))
            con.execute("UPDATE person SET revision=?, updated_at=? WHERE person_id=?",
                        (rev, now, target))
        imported.append({"person_id": target, "name": meta.get("name", target),
                         "added": added, "templates": len(tpls)})
    con.commit()
    con.close()
    return imported
