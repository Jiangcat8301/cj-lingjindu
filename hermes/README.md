# hermes/ — 给 Hermes Agent 的安装与使用说明（agent 看这份就够了）

这个目录装的是**给 Hermes agent 用**的东西（skill / plugin / tool），不是给眼镜或手机 App 用的代码。

| 路径 | 是什么 |
|---|---|
| `skills/lingjindu/` | 一个 skill，两件事：① 生成灵津渡手机 App 配对二维码 ② 电脑端人脸库真源（上传照片 → 分析录入 → `<数据目录>/face.db`） |

skill 目录内容：`SKILL.md`、`scripts/gen-pair-qr.py`、`scripts/verify-pair-qr.py`、`scripts/face.py`。

---

## 一、Agent 安装 skill（3 步照做）

**1. 复制 skill 到本 profile**（Windows 示例，bash）：

```bash
mkdir -p "$LOCALAPPDATA/hermes/profiles/<本profile>/skills/cj-dev/lingjindu/scripts"
cp -r <仓库>/hermes/skills/lingjindu/SKILL.md "$LOCALAPPDATA/hermes/profiles/<本profile>/skills/cj-dev/lingjindu/"
cp -r <仓库>/hermes/skills/lingjindu/scripts/* "$LOCALAPPDATA/hermes/profiles/<本profile>/skills/cj-dev/lingjindu/scripts/"
```

（POSIX/macOS 把 `$LOCALAPPDATA/hermes` 换成 `~/.hermes`；分类目录 `cj-dev` 可换成该 profile 的惯例目录，如 `jiangcat`。）

**2. 装二维码脚本的两个依赖**（缺了会报 `Needs the qrcode module` / `Needs the zxing-cpp module`）：

```bash
python -c "import qrcode, zxingcpp" 2>/dev/null || python -m pip install qrcode zxing-cpp
```

**3. 确认文件到位**：`ls <profile skills>/lingjindu/scripts/` 应看到 `gen-pair-qr.py`、`verify-pair-qr.py`、`face.py`。
然后 `skill_view(name="lingjindu")` 能加载到即可。

---

## 二、自动初始化人脸数据库目录

数据目录 = venv + 两个模型（共 ~30MB 下载）+ `face.db`。**不要擅自初始化**，先 check：

```bash
S=<本profile>/skills/cj-dev/lingjindu/scripts/face.py
python "$S" check
```

看 JSON 的 `initialized`：

- `true` → 已就绪，直接可用（`root` 就是库所在目录，`root_source` 说明路径来自 `arg` / `env` / `default`）。
- `false` → **问用户两件事**：① 要不要初始化人脸数据库？② 建在哪个目录？
  - 默认目录 = 当前 profile 的 workspace 下 `cj-lingjindu/`（即 `<cwd>/cj-lingjindu`，命令要带 `--root <该目录>`）；
  - 若同机多个 profile 想共用同一份库：让用户给一个共享目录（如 `D:\AI\hermes-workspace\cj-lingjindu`），并设**系统环境变量** `CJ_LINGJINDU_DIR=<该目录>`（Windows `setx CJ_LINGJINDU_DIR "..."`，重开 shell 生效；profile 的 `.env` 不透传到 terminal shell env）。
  - 用户同意后：

```bash
python "$S" init --root <用户指定的目录>     # 幂等：建 venv、装 onnxruntime/numpy/pillow、下模型并校验 sha、建空库
```

`init` 输出里的 `shared_hint` 原样转给用户（告诉他共享怎么设）。目录解析优先级：**`--root` > `$CJ_LINGJINDU_DIR` > `<cwd>/cj-lingjindu`**。

---

## 三、自动生成这个 agent 的配对二维码

前提：本机 Hermes API server 已启用（根 `.env` 的 `API_SERVER_PORT`/`API_SERVER_HOST`；本 profile 的 `.env` 要有自己的 `API_SERVER_KEY`）。
缺配置时脚本会报错——把错误原样转给用户，**不要回退去读别的 profile 的 key**。

```bash
S=<本profile>/skills/cj-dev/lingjindu/scripts
PROFILE=<本 profile 名>
python "$S/gen-pair-qr.py" --profile "$PROFILE" --check --out "$TMPDIR/lingjindu-pair-qr.png"
```

- 脚本自动探测：内网地址（LAN IP + 根 `.env` 端口）和外网地址（扫 `frpc*.toml` 里 `localPort == API_SERVER_PORT` 的 tcp 映射），
  两个候选各探活一次，探不通的不写进码；`--check` 另做 `/health`（不带 key）+ `/v1/models`（带 key）真实探活。
  探活失败不出码。
- **必须解图回验**（脚本 exit 0 不算完）：

```bash
python "$S/verify-pair-qr.py" "$TMPDIR/lingjindu-pair-qr.png" --expect-agent "$PROFILE"
```

- 两条都过才算完成。然后用 `MEDIA:<png 绝对路径>` 把图交给用户，提醒：**手机扫码添加 agent，扫完删图**（图里含 key，明文 key 不许打印/进仓库/进对话）。

---

## 四、人脸库怎么用（日常）

> `$S` = `<本profile>/skills/cj-dev/lingjindu/scripts`（同第三节）。

| 用户说 | 你做什么 |
|---|---|
| 「录入人脸 / 把这张照片存进人脸库」 | ① 确认照片本地真实路径 ② `python "$S/face.py" check` 看 `initialized`（false 就回第二节问用户）③ 用**venv 的 python**跑：`<root>/venv/Scripts/python.exe "$S/face.py" enroll --root <root> --image <照片> --name <人名> [--note <备注>]`（人名必填，没说就问；备注选填可留空）④ 按输出 JSON 回报 |
| 「看人脸库里有谁」 | `python "$S/face.py" list --root <root>` |
| 「初始化人脸库」 | 回第二节流程 |

`enroll` 输出怎么处理：

| 输出 | 怎么办 |
|---|---|
| `ok:true, action:"person_created"` / `"template_added"` | 回报姓名、模板数、库版本 |
| `ok:true, action:"duplicate"` | 告诉用户重复（cos ≥ 0.80），没写库 |
| `ok:false, error:"conflict_with_existing"` | 告诉用户这张脸像库里谁（`matched_name`/`cos`）；用户确认不是同一人才加 `--force` |
| `ok:false, error:"no_face"` | 没检测到脸，让用户换张清晰正面照 |
| `ok:false, error:"not_initialized"` | 没初始化，回第二节问用户 |

**坑（实测）**：在 Hermes 的 shell 里直接跑 venv python 时，`PYTHONPATH` 会指向 Hermes 自己的 site-packages，导致 `import onnxruntime` 报 `ImportError: DLL load failed`。
调用前清掉它：bash `env -u PYTHONPATH <venv-py> ...`、cmd `set PYTHONPATH=`、PowerShell `$env:PYTHONPATH=""`。

---

## 五、边界

- 只有**这个 agent 自己**能读它的 key / 用自己的 workspace：一个 profile 一份 skill 副本、一份数据目录（除非用户设了 `CJ_LINGJINDU_DIR` 共享）。
- 手机与电脑的人脸库同步还没实现（当前只有电脑端录入 + 手机端本地识别预留）。
- 详细的格式契约、多 profile 拓扑、pitfall 见 `skills/lingjindu/SKILL.md`；改 skill 记得同步回仓库 `hermes/skills/lingjindu/` 与各 profile 副本（`diff -r --strip-trailing-cr` 比对）。
