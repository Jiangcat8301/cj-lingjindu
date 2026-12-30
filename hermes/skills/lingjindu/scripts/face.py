#!/usr/bin/env python3
"""灵津渡 · 电脑端人脸库（运行时缓存）+ common wiki 向量库互转。

子命令：
  check    检查本机是否已初始化（venv / 依赖 / 模型 / 数据库），只读，stdlib-only
  init     初始化（建 venv、装依赖、下模型、建库），幂等，stdlib-only
  enroll   录入一张照片（检测→对齐→embedding→查重/冲突→写库），需在 venv python 下跑
  list     列出人脸库里的人
  export   本地 face.db → common wiki「人脸库/」目录（一条模板一文件），stdlib-only
  import   common wiki「人脸库/」目录 → 本地 face.db（跨机合并的落点），stdlib-only
  migrate  旧库随机 hex person_id → wiki 词条名（主键改造的一次性迁移），stdlib-only

子命令：
  check    检查本机是否已初始化（venv / 依赖 / 模型 / 数据库），只读，stdlib-only
  init     初始化（建 venv、装依赖、下模型、建库），幂等，stdlib-only
  enroll   录入一张照片（检测→对齐→embedding→查重/冲突→写库），需在 venv python 下跑
  list     列出人脸库里的人

数据全部落在 `--root`（默认 `<cwd>/cj-lingjindu`）：
  <root>/venv/              专用 virtualenv
  <root>/models/            det_500m.onnx（SCRFD 检测）+ ghostface_fp32.onnx（embedding）
  <root>/face.db            SQLite 人脸库（person / template / meta）

与手机端共用同一套模型与同一套 112x112 五点对齐，向量才能互认：
  - 手机端 FaceRecognizer.kt：ML Kit 检测 + 5 点 Umeyama 对齐 + GhostFaceNets fp32 (NHWC, (x-127.5)/128)
  - 本脚本：SCRFD det_500m 检测 + 同一套 5 点对齐 + 同一个 ghostface_fp32.onnx
"""
import argparse
import hashlib
import io
import json
import os
import shutil
import sqlite3
import subprocess
import sys
import urllib.request
import zipfile
from datetime import datetime, timezone

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import facevault  # noqa: E402

MODEL_VERSION = "ghostface_fp32"
GHOST_NAME = "ghostface_fp32.onnx"
GHOST_SHA = "e8c60ea19ec09ae0b1d30460426fac783c290b4e76c5c7e582e159c8906480ce"
GHOST_SIZE = 16210354
GHOST_URL = "https://modelscope.cn/models/jiangcat8301/GhostFaceNets-fp32/resolve/master/ghostface_fp32.onnx"
DET_NAME = "det_500m.onnx"
DET_SHA = "5e4447f50245bbd7966bd6c0fa52938c61474a04ec7def48753668a9d8b4ea3a"
DET_SIZE = 2524817
DET_ZIP_URL = "https://github.com/deepinsight/insightface/releases/download/v0.7/buffalo_sc.zip"

# 与手机端 FaceRecognizer.kt / face-bench 一致
TEMPLATE_PTS = [
    (38.2946, 51.6963), (73.5318, 51.5014), (56.0252, 71.7366),
    (41.5493, 92.3655), (70.7299, 92.2041),
]
MATCH_T = 0.275   # 认定「同一个人」的余弦阈值（GhostFaceNets fp32）
DUP_T = 0.80      # 同人多模板的重复判定（几乎同一张）
MAX_TEMPLATES = 10

SCHEMA = """
CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS person (
  person_id  TEXT PRIMARY KEY,
  name       TEXT NOT NULL,
  note       TEXT NOT NULL DEFAULT '',
  revision   INTEGER NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted    INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS template (
  id            INTEGER PRIMARY KEY AUTOINCREMENT,
  person_id     TEXT NOT NULL REFERENCES person(person_id),
  model_version TEXT NOT NULL,
  embedding     BLOB NOT NULL,
  source        TEXT NOT NULL DEFAULT '',
  created_at    TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_template_person ON template(person_id);
"""


def out(obj):
    sys.stdout.reconfigure(encoding="utf-8")
    print(json.dumps(obj, ensure_ascii=False, indent=1))


def resolve_root(arg):
    if arg:
        return os.path.abspath(arg), "arg"
    if os.environ.get("CJ_LINGJINDU_DIR"):
        return os.path.abspath(os.environ["CJ_LINGJINDU_DIR"]), "env"
    return os.path.abspath(os.path.join(os.getcwd(), "cj-lingjindu")), "default"


def venv_python(root):
    if os.name == "nt":
        return os.path.join(root, "venv", "Scripts", "python.exe")
    return os.path.join(root, "venv", "bin", "python")


def clean_env():
    env = dict(os.environ)
    env.pop("PYTHONPATH", None)
    return env


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def file_ok(path, sha=None, size=None):
    if not os.path.isfile(path):
        return False
    if size is not None and os.path.getsize(path) != size:
        return False
    if sha is not None and sha256_file(path) != sha:
        return False
    return True


# ---------------------------------------------------------------- check / init

def cmd_check(args):
    root, src = resolve_root(args.root)
    py = venv_python(root)
    checks = {
        "root": os.path.isdir(root),
        "venv": os.path.isfile(py),
        "deps": False,
        "model_det": file_ok(os.path.join(root, "models", DET_NAME), DET_SHA, DET_SIZE),
        "model_ghost": file_ok(os.path.join(root, "models", GHOST_NAME), GHOST_SHA, GHOST_SIZE),
        "db": os.path.isfile(os.path.join(root, "face.db")),
    }
    if checks["venv"]:
        r = subprocess.run(
            [py, "-c", "import onnxruntime, numpy, PIL"],
            env=clean_env(), capture_output=True,
        )
        checks["deps"] = r.returncode == 0
    missing = [k for k in ("root", "venv", "deps", "model_det", "model_ghost", "db") if not checks[k]]
    db_info = None
    if os.path.isfile(os.path.join(root, "face.db")):
        con = sqlite3.connect(os.path.join(root, "face.db"))
        persons = con.execute("SELECT COUNT(*) FROM person WHERE deleted=0").fetchone()[0]
        templates = con.execute("SELECT COUNT(*) FROM template").fetchone()[0]
        rev = con.execute("SELECT value FROM meta WHERE key='library_revision'").fetchone()
        con.close()
        db_info = {"persons": persons, "templates": templates,
                   "library_revision": int(rev[0]) if rev else 0}
    out({"root": root, "root_source": src, "initialized": not missing, "checks": checks,
         "missing": missing, "db": db_info})


def download(url, dest, expect_sha, expect_size):
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    tmp = dest + ".part"
    print(f"download {url} -> {dest}", file=sys.stderr, flush=True)
    with urllib.request.urlopen(url, timeout=120) as r, open(tmp, "wb") as f:
        shutil.copyfileobj(r, f)
    if sha256_file(tmp) != expect_sha or os.path.getsize(tmp) != expect_size:
        os.remove(tmp)
        raise RuntimeError(f"sha/size mismatch for {url}")
    os.replace(tmp, dest)


def ensure_models(root):
    models = os.path.join(root, "models")
    ghost = os.path.join(models, GHOST_NAME)
    if not file_ok(ghost, GHOST_SHA, GHOST_SIZE):
        download(GHOST_URL, ghost, GHOST_SHA, GHOST_SIZE)
    det = os.path.join(models, DET_NAME)
    if not file_ok(det, DET_SHA, DET_SIZE):
        buf = io.BytesIO()
        print(f"download {DET_ZIP_URL}", file=sys.stderr, flush=True)
        with urllib.request.urlopen(DET_ZIP_URL, timeout=120) as r:
            shutil.copyfileobj(r, buf)
        with zipfile.ZipFile(io.BytesIO(buf.getvalue())) as z:
            data = z.read(DET_NAME)
        if hashlib.sha256(data).hexdigest() != DET_SHA:
            raise RuntimeError("det_500m sha mismatch")
        with open(det, "wb") as f:
            f.write(data)


def deps_ok(py):
    r = subprocess.run([py, "-c", "import onnxruntime, numpy, PIL"], env=clean_env(), capture_output=True)
    return r.returncode == 0


def ensure_venv(root):
    py = venv_python(root)
    venv_dir = os.path.join(root, "venv")
    uv = shutil.which("uv")
    if not os.path.isfile(py):
        if uv:
            subprocess.run([uv, "venv", "--python", "3.12", venv_dir])
        if not os.path.isfile(py):
            subprocess.check_call([sys.executable, "-m", "venv", venv_dir])
    if deps_ok(py):
        return py
    if uv:
        subprocess.check_call([uv, "pip", "install", "--python", py, "onnxruntime", "numpy", "pillow"])
    else:
        subprocess.check_call([py, "-m", "pip", "install", "onnxruntime", "numpy", "pillow"])
    return py


def ensure_db(root):
    path = os.path.join(root, "face.db")
    con = sqlite3.connect(path)
    con.executescript(SCHEMA)
    con.execute("INSERT OR IGNORE INTO meta(key,value) VALUES('schema_version','1')")
    con.execute("INSERT OR IGNORE INTO meta(key,value) VALUES('library_revision','0')")
    con.execute("INSERT OR IGNORE INTO meta(key,value) VALUES('model_version',?)",
                (f"{MODEL_VERSION}@{GHOST_SHA[:12]}",))
    con.commit()
    con.close()
    return path


def cmd_init(args):
    root, _src = resolve_root(args.root)
    os.makedirs(os.path.join(root, "models"), exist_ok=True)
    py = ensure_venv(root)
    ensure_models(root)
    db = ensure_db(root)
    out({"ok": True, "root": root, "venv_python": py, "db": db,
         "shared_hint": f"多 profile 共用这一个目录：设系统环境变量 CJ_LINGJINDU_DIR={root}，"
                        f"或每条命令带 --root {root}"})


# -------------------------------------------------------------------- pipeline

def load_pipeline(root):
    import numpy as np
    import onnxruntime as ort
    from PIL import Image
    return np, ort, Image


class SCRFD:
    def __init__(self, ort, np, path, input_size=(640, 640), thresh=0.5, nms_thresh=0.4):
        so = ort.SessionOptions()
        so.log_severity_level = 3
        so.intra_op_num_threads = 4
        self.sess = ort.InferenceSession(path, so, providers=["CPUExecutionProvider"])
        self.input_name = self.sess.get_inputs()[0].name
        self.input_size = input_size
        self.thresh = thresh
        self.nms = nms_thresh
        self.np = np

    @staticmethod
    def _d2b(np, pts, dist):
        return np.stack([pts[:, 0] - dist[:, 0], pts[:, 1] - dist[:, 1],
                         pts[:, 0] + dist[:, 2], pts[:, 1] + dist[:, 3]], -1)

    @staticmethod
    def _d2k(np, pts, dist):
        out = np.empty((dist.shape[0], 10), np.float32)
        for i in range(5):
            out[:, 2 * i] = pts[:, 0] + dist[:, 2 * i]
            out[:, 2 * i + 1] = pts[:, 1] + dist[:, 2 * i + 1]
        return out

    def detect(self, im, Image):
        np = self.np
        h, w = im.shape[:2]
        iw, ih = self.input_size
        ratio = h / w
        if ratio > ih / iw:
            nh = ih
            nw = int(nh / ratio)
        else:
            nw = iw
            nh = int(nw * ratio)
        det_scale = nh / h
        canvas = np.zeros((ih, iw, 3), np.uint8)
        canvas[:nh, :nw] = np.asarray(Image.fromarray(im).resize((nw, nh), Image.BILINEAR))
        blob = ((canvas.astype(np.float32) - 127.5) / 128.0).transpose(2, 0, 1)[None]
        outs = self.sess.run(None, {self.input_name: blob})
        all_bb, all_sc, all_kp = [], [], []
        for idx, stride in enumerate([8, 16, 32]):
            sc = outs[idx].reshape(-1)
            bb = outs[idx + 3].reshape(-1, 4) * stride
            kp = outs[idx + 6].reshape(-1, 10) * stride
            hh, ww = ih // stride, iw // stride
            ac = np.stack(np.mgrid[:hh, :ww][::-1], axis=-1).astype(np.float32)
            ac = (ac * stride).reshape(-1, 2)
            ac = np.stack([ac] * 2, axis=1).reshape(-1, 2)
            pos = np.where(sc >= self.thresh)[0]
            if pos.size == 0:
                continue
            all_sc.append(sc[pos])
            all_bb.append(self._d2b(np, ac[pos], bb[pos]))
            all_kp.append(self._d2k(np, ac[pos], kp[pos]).reshape(-1, 5, 2))
        if not all_sc:
            return []
        sc = np.concatenate(all_sc)
        bb = np.concatenate(all_bb) / det_scale
        kp = np.concatenate(all_kp) / det_scale
        order = np.argsort(-sc)[:1000]
        sc, bb, kp = sc[order], bb[order], kp[order]
        keep = []
        while sc.size:
            keep.append((bb[0], kp[0], float(sc[0])))
            iou = _iou(np, bb[0], bb[1:])
            m = iou <= self.nms
            sc, bb, kp = sc[1:][m], bb[1:][m], kp[1:][m]
        return keep


def _iou(np, box, boxes):
    x1 = np.maximum(box[0], boxes[:, 0])
    y1 = np.maximum(box[1], boxes[:, 1])
    x2 = np.minimum(box[2], boxes[:, 2])
    y2 = np.minimum(box[3], boxes[:, 3])
    inter = np.clip(x2 - x1, 0, None) * np.clip(y2 - y1, 0, None)
    a1 = (box[2] - box[0]) * (box[3] - box[1])
    a2 = (boxes[:, 2] - boxes[:, 0]) * (boxes[:, 3] - boxes[:, 1])
    return inter / np.maximum(a1 + a2 - inter, 1e-6)


def align(np, Image, im, kps):
    p = np.asarray(kps, dtype=np.float32).copy()
    if p[0, 0] > p[1, 0]:
        p[[0, 1]] = p[[1, 0]]
    if p[3, 0] > p[4, 0]:
        p[[3, 4]] = p[[4, 3]]
    tpl = np.array(TEMPLATE_PTS, dtype=np.float32)
    sx, sy = p.mean(0)
    dx, dy = tpl.mean(0)
    x = p[:, 0] - sx; y = p[:, 1] - sy
    u = tpl[:, 0] - dx; v = tpl[:, 1] - dy
    A = float(np.sum(x * u + y * v)); B = float(np.sum(x * v - y * u))
    norm = float(np.sum(x * x + y * y))
    theta = np.arctan2(B, A); s = np.hypot(A, B) / norm
    c, sn = np.cos(theta) * s, np.sin(theta) * s
    tx = dx - (c * sx - sn * sy); ty = dy - (sn * sx + c * sy)
    det = c * c + sn * sn
    ia, ib, ic = c / det, sn / det, -(c * tx + sn * ty) / det
    id_, ie, if_ = -sn / det, c / det, -(-sn * tx + c * ty) / det
    crop = Image.fromarray(im).transform(
        (112, 112), Image.AFFINE, data=(ia, ib, ic, id_, ie, if_), resample=Image.BILINEAR)
    return np.asarray(crop, dtype=np.uint8)


def embed(np, ort, model_path, crop):
    so = ort.SessionOptions()
    so.intra_op_num_threads = 4
    so.log_severity_level = 3
    sess = ort.InferenceSession(model_path, so, providers=["CPUExecutionProvider"])
    f = crop.astype(np.float32)
    f = (f - 127.5) / 128.0
    x = f[None]
    v = sess.run(None, {sess.get_inputs()[0].name: x})[0].reshape(-1).astype(np.float32)
    v = v / np.linalg.norm(v)
    return v


def compute_embedding(root, image_path, pick=None):
    np, ort, Image = load_pipeline(root)
    from PIL import ImageOps
    det = SCRFD(ort, np, os.path.join(root, "models", DET_NAME))
    img = ImageOps.exif_transpose(Image.open(image_path)).convert("RGB")
    im = np.asarray(img)
    faces = det.detect(im, Image)
    if not faces:
        return None, {"faces": 0}
    if pick is not None:
        # 多脸照片按人脸框左边缘从左到右排序，1 起
        if pick < 1 or pick > len(faces):
            return None, {"faces": len(faces), "pick": pick, "error": "pick_out_of_range"}
        bb, kp, _ = sorted(faces, key=lambda f: f[0][0])[pick - 1]
    else:
        bb, kp, _ = max(faces, key=lambda f: (f[0][2] - f[0][0]) * (f[0][3] - f[0][1]))
    crop = align(np, Image, im, kp)
    v = embed(np, ort, os.path.join(root, "models", GHOST_NAME), crop)
    return v, {"faces": len(faces)}


# ------------------------------------------------------------------------ enroll

def now_iso():
    return datetime.now(timezone.utc).astimezone().isoformat(timespec="seconds")


def resolve_vault(arg):
    """定位 common wiki 工作副本；找不到返回 None。"""
    return facevault.resolve_vault(arg)


def canonical_id(vault, name):
    """人名 → 人脸库主键：优先 wiki 词条名，其次原名（去空白）。

    返回 (pid, entry_found)：entry_found=False 表示 wiki 里还没有这个词条
    → 词条是主键与事实源，应先按 vault-common-wiki 规则把词条建出来。
    """
    n = (name or "").strip()
    if not vault:
        return n, False
    entry = facevault.resolve_entry(vault, n)
    if entry:
        return entry, True
    return n, False


def cmd_enroll(args):
    root, _src = resolve_root(args.root)
    db = os.path.join(root, "face.db")
    if not os.path.isfile(db):
        out({"ok": False, "error": "not_initialized"})
        sys.exit(2)
    if not os.path.isfile(args.image):
        out({"ok": False, "error": "image_not_found", "image": args.image})
        sys.exit(2)
    np, ort, Image = load_pipeline(root)
    v, info = compute_embedding(root, args.image, args.pick)
    if v is None:
        out({"ok": False, "error": info.get("error", "no_face"), **info})
        sys.exit(1)

    con = sqlite3.connect(db)
    con.row_factory = sqlite3.Row
    mv = con.execute("SELECT value FROM meta WHERE key='model_version'").fetchone()[0]
    rows = con.execute(
        "SELECT t.id, t.person_id, t.embedding, p.name, p.deleted FROM template t "
        "JOIN person p ON p.person_id=t.person_id WHERE t.model_version=? AND p.deleted=0",
        (mv,),
    ).fetchall()
    best = None
    for r in rows:
        e = np.frombuffer(r["embedding"], dtype=np.float32)
        cos = float(np.dot(v, e))
        if best is None or cos > best["cos"]:
            best = {"cos": cos, "name": r["name"], "person_id": r["person_id"], "template_id": r["id"]}

    now = now_iso()
    # 主键 = wiki 词条名 → 先按 person_id 找，找不到再按 name 找（旧库遗留）
    pid_new, entry_found = canonical_id(resolve_vault(args.vault), args.name)
    same = con.execute(
        "SELECT person_id, revision FROM person WHERE person_id=? AND deleted=0",
        (pid_new,),
    ).fetchone()
    if same is None:
        same = con.execute(
            "SELECT person_id, revision FROM person WHERE name=? AND deleted=0 ORDER BY revision DESC LIMIT 1",
            (args.name,),
        ).fetchone()

    if same:
        if best and best["person_id"] == same["person_id"] and best["cos"] >= DUP_T:
            con.close()
            out({"ok": True, "action": "duplicate", "person_id": same["person_id"], "name": args.name,
                 "cos": round(best["cos"], 4), "faces": info["faces"]})
            return
        pid = same["person_id"]
        action = "template_added"
        con.execute(
            "INSERT INTO template(person_id,model_version,embedding,source,created_at) VALUES(?,?,?,?,?)",
            (pid, mv, v.astype(np.float32).tobytes(), args.source, now),
        )
        # 最多 10 个模板：超了删最旧的
        ids = [r[0] for r in con.execute(
            "SELECT id FROM template WHERE person_id=? ORDER BY id DESC", (pid,)).fetchall()]
        for old in ids[MAX_TEMPLATES:]:
            con.execute("DELETE FROM template WHERE id=?", (old,))
    else:
        if best and best["cos"] >= MATCH_T and not args.force:
            con.close()
            out({"ok": False, "error": "conflict_with_existing",
                 "matched_name": best["name"], "cos": round(best["cos"], 4),
                 "hint": "这张脸已命中库里的人；确认不是同一人请加 --force"})
            sys.exit(1)
        # 主键 = wiki 词条名（决策①）：跨主机天然同一个人同一条记录。
        # wiki 里没有对应词条时先回落用原名，并报 needs_entry 让 agent 去建词条。
        pid = pid_new
        action = "person_created"
        con.execute(
            "INSERT INTO person(person_id,name,note,revision,created_at,updated_at,deleted) "
            "VALUES(?,?,?,?,?,?,0)",
            (pid, args.name, args.note or "", 0, now, now),
        )
        con.execute(
            "INSERT INTO template(person_id,model_version,embedding,source,created_at) VALUES(?,?,?,?,?)",
            (pid, mv, v.astype(np.float32).tobytes(), args.source, now),
        )

    rev = int(con.execute("SELECT value FROM meta WHERE key='library_revision'").fetchone()[0]) + 1
    con.execute("UPDATE meta SET value=? WHERE key='library_revision'", (str(rev),))
    if args.note is not None:
        con.execute("UPDATE person SET note=? WHERE person_id=?", (args.note, pid))
    con.execute("UPDATE person SET revision=?, updated_at=? WHERE person_id=?", (rev, now, pid))
    con.commit()
    count = con.execute("SELECT COUNT(*) FROM template WHERE person_id=?", (pid,)).fetchone()[0]
    con.close()
    out({"ok": True, "action": action, "person_id": pid, "name": args.name,
         "templates": count, "revision": rev, "faces": info["faces"],
         "wiki_entry": bool(entry_found),
         "needs_entry": None if entry_found else args.name,
         "best_match": None if not best else {"name": best["name"], "cos": round(best["cos"], 4)}})


def cmd_list(args):
    root, _src = resolve_root(args.root)
    db = os.path.join(root, "face.db")
    if not os.path.isfile(db):
        out({"ok": False, "error": "not_initialized"})
        sys.exit(2)
    con = sqlite3.connect(db)
    con.row_factory = sqlite3.Row
    rows = con.execute(
        "SELECT p.person_id, p.name, p.note, p.revision, p.updated_at, "
        "(SELECT COUNT(*) FROM template t WHERE t.person_id=p.person_id) AS templates "
        "FROM person p WHERE p.deleted=0 ORDER BY p.name"
    ).fetchall()
    rev = int(con.execute("SELECT value FROM meta WHERE key='library_revision'").fetchone()[0])
    con.close()
    out({"ok": True, "persons": [dict(r) for r in rows],
         "count": len(rows), "library_revision": rev})



# ------------------------------------------------- common wiki 向量库互转
#
# 目录结构（common vault 根下，决策②独立目录）：
#   <vault>/人脸库/<词条名>/person.json      元信息（name/note/revision/updated_at）
#   <vault>/人脸库/<词条名>/tpl-<sha16>.json 一条模板一文件（向量 base64）
#
# git 通道：common wiki 仓本身就是通道 → pull 完 import，录完 export + commit。
# 文件名用向量内容的 sha16 → 同一条模板在任何机器生成都是同名同内容 → git 自动合并。

def _open_db(root):
    db = os.path.join(root, "face.db")
    if not os.path.isfile(db):
        out({"ok": False, "error": "not_initialized"})
        sys.exit(2)
    con = sqlite3.connect(db)
    con.row_factory = sqlite3.Row
    return con, db


def cmd_export(args):
    """本地 face.db → common wiki「人脸库/」目录。"""
    root, _src = resolve_root(args.root)
    vault = resolve_vault(args.vault)
    if not vault:
        out({"ok": False, "error": "vault_not_found",
             "hint": "用 --vault <common wiki 路径> 指定，或设环境变量 CJ_FACE_VAULT"})
        sys.exit(2)
    db = os.path.join(root, "face.db")
    if not os.path.isfile(db):
        out({"ok": False, "error": "not_initialized"})
        sys.exit(2)
    written, missing_entry = facevault.export_db(db, vault)
    out({"ok": True, "vault": vault, "written": written,
         "missing_entry": missing_entry,
         "hint": None if not missing_entry else
                 "这些人在 common wiki 里还没有词条 → 先建词条（vault-common-wiki），再 export"})


def cmd_import(args):
    """common wiki「人脸库/」目录 → 本地 face.db（跨机合并的落点）。"""
    root, _src = resolve_root(args.root)
    vault = resolve_vault(args.vault)
    if not vault:
        out({"ok": False, "error": "vault_not_found"})
        sys.exit(2)
    db = os.path.join(root, "face.db")
    if not os.path.isfile(db):
        out({"ok": False, "error": "not_initialized"})
        sys.exit(2)
    imported = facevault.import_db(db, vault, now=now_iso())
    out({"ok": True, "vault": vault, "imported": imported, "count": len(imported)})


def cmd_migrate(args):
    """旧库随机 hex person_id → wiki 词条名（主键改造的一次性迁移）。

    按 person.name 去 common wiki 找词条；找到就把 person_id 与其模板的 person_id 一起改。
    找不到的保持原样并在输出里列出（需先建词条）。
    """
    root, _src = resolve_root(args.root)
    vault = resolve_vault(args.vault)
    if not vault:
        out({"ok": False, "error": "vault_not_found"})
        sys.exit(2)
    con, _db = _open_db(root)
    persons = con.execute("SELECT person_id, name, revision FROM person").fetchall()
    mapped, unmapped = [], []
    for p in persons:
        # 词条名优先；wiki 没这个词条时退回用名字本身当主键（与 export 的目录名一致）
        entry = facevault.resolve_entry(vault, p["name"]) or (p["name"] or "").strip()
        if not entry or entry == p["person_id"]:
            if not entry:
                unmapped.append({"person_id": p["person_id"], "name": p["name"]})
            continue
        # 目标 id 已被别人占用 → 跳过，不覆盖
        if con.execute("SELECT 1 FROM person WHERE person_id=?", (entry,)).fetchone():
            unmapped.append({"person_id": p["person_id"], "name": p["name"],
                             "error": "target_taken", "target": entry})
            continue
        con.execute("UPDATE template SET person_id=? WHERE person_id=?",
                    (entry, p["person_id"]))
        con.execute("UPDATE person SET person_id=? WHERE person_id=?", (entry, p["person_id"]))
        mapped.append({"old": p["person_id"], "new": entry, "name": p["name"]})
    con.commit()
    con.close()
    out({"ok": True, "mapped": mapped, "unmapped": unmapped,
         "note": "unmapped 的人要么 wiki 里没词条（先建词条再跑一次），要么目标 id 已被占用"})


def main():
    ap = argparse.ArgumentParser(description="灵津渡电脑端人脸库")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def add_root(p):
        p.add_argument("--root", help="数据目录（默认 $CJ_LINGJINDU_DIR 或 <cwd>/cj-lingjindu）")

    def add_vault(p):
        p.add_argument("--vault", help="common wiki 路径（默认 $CJ_FACE_VAULT 或各主机常见位置）")

    add_root(sub.add_parser("check"))
    add_root(sub.add_parser("init"))
    add_root(sub.add_parser("list"))
    p = sub.add_parser("enroll")
    add_root(p)
    add_vault(p)
    p.add_argument("--image", required=True)
    p.add_argument("--name", required=True)
    p.add_argument("--pick", type=int, default=None, help="多脸照片选第 N 张脸（从左到右，1 起）；默认取最大框")
    p.add_argument("--note", default=None)
    p.add_argument("--source", default="hermes-agent")
    p.add_argument("--force", action="store_true", help="命中已有其他人的脸时仍然写入")

    p = sub.add_parser("export")
    add_root(p)
    add_vault(p)
    p = sub.add_parser("import")
    add_root(p)
    add_vault(p)
    p = sub.add_parser("migrate")
    add_root(p)
    add_vault(p)

    args = ap.parse_args()
    {"check": cmd_check, "init": cmd_init, "enroll": cmd_enroll, "list": cmd_list,
     "export": cmd_export, "import": cmd_import, "migrate": cmd_migrate}[args.cmd](args)


if __name__ == "__main__":
    main()
