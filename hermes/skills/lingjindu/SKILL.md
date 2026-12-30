---
name: lingjindu
description: Use when a message has an [附件]/[媒体] feishu marker (pull first) or Lingjindu pairing/face.
version: 2.3.0
license: MIT
platforms: [windows, linux, macos]
metadata:
  hermes:
    tags: [lingjindu, qrcode, pairing, api-server, phone-app, face-library, feishu, attachment]
---

> **最优先规则 — 消息末尾带 `[附件] …|feishu:<token>` 或 `[媒体] …|feishu:<token>`**
> 看到标记后**第一件事、立即执行**（不要先在本机磁盘找文件、不要先问用户、不要自己调飞书 API）：
> `python scripts/netdisk.py pull "<含标记的原文>" --out <workspace>/temp/lingjindu-inbox`
> 然后读下载下来的文件再回答。详见「附件 / 媒体标记」一节。

# 灵津渡 · 配对码 与 电脑端人脸库

两件事：

1. **配对码**：给灵津渡手机 App（`cj-lingjindu/phone/`，包名 `com.youthimpacthub.lingjindu.mobile`）生成配对二维码，把「哪个 Hermes agent」绑进手机本地 SQLite。
2. **电脑端人脸库（真源）**：agent 用 TUI / Desktop 上传照片 → 分析并录入本机人脸库（见「电脑端人脸库」一节）。

## When to Use

- **用**：用户说「出配对码」「生成二维码」「让手机连上 agent」「配一下 App」
- **用**：用户说「生成飞书授权码」「生成网盘授权码」「生成授权码」 → 跑 `scripts/gen-netdisk-qr.py` 出二维码
- **用**：消息里出现 `[附件] …|feishu:<token>` 或 `[媒体] …|feishu:<token>` 标记 → **先跑 `scripts/netdisk.py pull`，再做别的**（见「附件 / 媒体标记」）
- **用**：用户说「录入人脸」「把这张照片里的人存进人脸库」「这是谁（录入）」「初始化人脸库」「看下人脸库里有谁」
- **用**：收到手机发来的 **`开始人脸库同步`** → 立刻 `python scripts/sync_server.py --detach` 并**只回它打印的那行 JSON**（见「人脸库同步」一节）
- **不用**：眼镜↔手机的本地离线链路（那是 RFCOMM + 本地 Paraformer，不碰 Hermes）；眼镜端 AIUI 版的配对（那是另一套 AIUI 眼镜 App，payload 格式不同）

## Payload 格式（三行纯文本，`\n` 分隔）

```
<Agent ID = 本 profile 名>
<内网地址>|<外网地址>
<API_SERVER_KEY>
```

| 行 | 内容 | 说明 |
|---|---|---|
| 1 | **Agent ID** | Hermes profile 名（默认 profile 写 `default`）。同时是路由段 `/p/<Agent ID>` |
| 2 | **地址行** | `<内网地址>|<外网地址>`，每个都是 `host[:port]` 或 `scheme://host[:port]`，**不含路径**。外网为空时写成 `内网地址|` |
| 3 | **Key** | 该 profile 自己的 `API_SERVER_KEY` |

手机端把两个地址分别拼成 `http://<addr>/p/<Agent ID>` 并存下来（`base_lan` / `base_wan`），
**两个至少有一个能通**就算配对成功；默认用内网，连不到自动落外网。

> **为什么第 1 行是 profile 名**：路由前缀和鉴权都按 profile 走。
> `/p/<profile>` 只认该 profile 自己那把 key，拿根 `.env` 的 key 去打 → 401（fail closed）。
> 实测：`/p/default` + 根 key → 200；`/p/xiaokuku` + 根 key → 401。

### 两个地址怎么来（探测顺序，不能反过来）

1. **先探 agent 的 api server 设置** → 内网地址：根 `.env` 的 `API_SERVER_PORT`（多路复用下端口只在根）＋本机 LAN IP。
2. **再检测本机是否通过 frp 桥接了外网** → 外网地址：扫 `frpc-*.toml`，找 `localPort == api_server 端口` 的 **tcp** 映射
   （`[[proxies]]` 段里的 `remotePort`）＋同一文件里的 `serverAddr`，拼成 `<serverAddr>:<remotePort>`。
   没找到 / `enabled = false` → 外网地址留空，payload 写成 `内网地址|`。
3. **两个地址各探活一次**，探不通的那个**不写进 payload** —— 一张带着死地址的码会让手机多等一轮超时。
   只有两个都探不通才拒出码。

> 本机实测：内网 `192.168.1.250:20090`、外网 `ylpb360.com:20090`（frps 的 multiplexer tcp 映射）。
> **不要把外网地址写死成 IP**：frps 是域名时用域名（换 IP 时不用重出码）。

## 用法

```bash
python scripts/gen-pair-qr.py --check --out ~/lingjindu-pair-qr.png
```

出图后用 `MEDIA:` 把 PNG 交给用户，用户拿手机扫。

| 选项 | 作用 |
|---|---|
| `--profile <name>` | profile 名（默认取环境变量 `HERMES_SESSION_PROFILE`） |
| `--host` / `--port` | 内网地址（默认自动探测本机 LAN IP + 根 `.env` 的 `API_SERVER_PORT`） |
| `--lan <addr>` | 显式指定内网地址 |
| `--wan <addr>` | 显式指定外网地址（默认自动探测 frp 桥接） |
| `--no-wan` | 只出内网地址（payload 写成 `内网|`） |
| `--server <addr>` | 兼容旧参数，等价于 `--lan` |
| `--env <path>` | 显式指定 dotenv 路径 |
| `--out <path>` | 输出 PNG（默认 `hermes-pair-qr.png`） |
| `--terminal` | 打印 ASCII 二维码，不写文件 |
| `--check` | **出码前真实探活**：`/health` 不带 key、`/v1/models` 带 key |

**Rule:** 默认带 `--check`。探活失败就不出码 —— 一张扫不通的码比没有码更费时间。

## 密钥规则（硬约束）

- **密钥只从本机 dotenv 读**（`API_SERVER_KEY`），**永不作为命令行参数传入，永不打印**。
  脚本已经这么做了，不要改。
- **不进仓库**：生成的 PNG 含 key，扫完即删。仓库里一个明文密钥都不许放。
- **写文档只写指纹**：需要确认「是不是同一把 key」时，写 `sha256(key)` 前 12 位，
  不写明文（见 `hermes-api-server-integration` 的「记指纹不记明文」）。
- 密钥轮换后旧码直接失效 → 重新出码重扫，不用卸载重装。

## 多 profile / 路由（本机拓扑，多路复用）

| 东西 | 归属 |
|---|---|
| HTTP 监听端口 / host | **根 `.env`**（`API_SERVER_PORT` / `API_SERVER_HOST`）——多路复用下只有这一份生效 |
| `API_SERVER_KEY` | **各 profile 自己的 `.env`** |

- 无前缀 `/v1/...` = 默认 profile，只认根 `.env` 那把 key。
- `/p/<profile>/...` = 只认**该 profile 自己**那把 key，拿别的一律 401（fail closed）。
- `/p/default` 也认根 key（等价于无前缀路由）。
- **只配命名 profile 不配默认 profile → 监听器根本不启动**（启动守卫缺凭证拒绝 bind）。
- **model 字段其实不校验**：随便填个 model 名也照跑，路由和鉴权只看路径 + key。

本机实测（根 `.env` 端口 20090）：`http://<LAN IP>:20090/p/<profile>`。

### 各 profile 的 key 现状（2026-12-14）

本机 6 个命名 profile **全部**各自配了一把 `API_SERVER_KEY`（`cash` / `hopecharity` /
`laojiang` / `mio` / `pangya` / `xiaokuku`），写在各自 `profiles/<name>/.env` 里。
所以手机 App 可以把**任意一个** agent 单独配对绑定，出码时 `--profile <name>` 指定即可。

新增一个 profile 要做的两件事：① 往 `profiles/<name>/.env` 加 `API_SERVER_KEY=<openssl rand -hex 32>`；
② 把本 skill 复制到它的 `skills/<分类>/lingjindu/`。

> 写完 key **不用重启 gateway** —— `/p/<profile>` 的鉴权按请求现读该 profile 的 `.env`（实测即时生效）。
> 但**根 `.env` 的端口/host 改动要重启**（那是监听器 bind 参数）。

## 网盘暂存空间（飞书云盘，2026-12-17 加）

用户说 **「生成飞书授权码」/「生成网盘授权码」** → 运行：

```bash
python scripts/gen-netdisk-qr.py --out <workspace>/temp/lingjindu-netdisk-qr.png
```

然后 `MEDIA:<路径>` 把 PNG 交给用户（手机设置 → 网盘暂存空间 → 扫码授权）。
- payload：`LJD-NETDISK:1|feishu|<app_id>|<app_secret>`
- 第一版只支持 feishu；其它平台明确回「暂不支持」。没配 `FEISHU_APP_ID` / `FEISHU_APP_SECRET` 就报「未配置」不出码。
- 凭据从 profile `.env` 读，**不打印、不写进聊天正文**。PNG 含凭据，扫完删掉。

## 附件 / 媒体标记（手机 ↔ agent，飞书云盘中转）— 硬规则

手机发来的消息尾部带 `[附件] <文件名>|feishu:<file_token>` 或 `[媒体] <类型>|<文件名>|feishu:<file_token>`。
**看到标记 = 立即按下面三步做，不要先探索本机、不要先问用户。**

1. **只跑这一条命令**（把消息里含标记的那一段原文整体传进去）：
   ```bash
   python scripts/netdisk.py pull "<含标记的文本>" --out <workspace>/temp/lingjindu-inbox
   ```
   脚本会下载到 `<workspace>/temp/lingjindu-inbox/<原文件名>` 并**自动删除云盘里的中转文件**（**不要加 `--keep`**）。
2. 读 `<workspace>/temp/lingjindu-inbox/<原文件名>` 的内容再回答。
3. 收尾自查：文件在 `temp/lingjindu-inbox/` 下、文件名是原名、云盘 `cj-lingjindu-temp/` 里那条已消失。

**禁止（都是实测踩过的）**：

- ❌ 先去本机磁盘 `find` / `grep` 同名文件（浪费 1~2 分钟，根本找不到）
- ❌ 自己调 `netdisk.download(token)` 或飞书 drive API 手写下载 —— 落盘名/目录不对，且**不会删云盘中转文件**
- ❌ 把文件写到 `temp/` 根目录或别的路径（必须落在 `temp/lingjindu-inbox/` 且保留原文件名）
- ❌ 加 `--keep`（中转文件必须删）

**反例（真实发生，2026-12-17 实测）**：agent 收到 `[附件] xxx.pdf|feishu:CNwtb…` 后先在本机
`find/grep` 了 90 秒，最后自己用 `netdisk.download()` 存到 `temp/attach-test.pdf` 且没删云盘文件 →
违规。唯一正确路径是第 1 步的 `netdisk.py pull`。

**出站（agent → 手机）**：`python scripts/netdisk.py upload-media <path>`（视频会用 ffmpeg 抽首帧并一起上传），
把打印出的 `[媒体] …` 行原样放进回复里，手机自动下载。
中介目录固定为云盘根目录下 `cj-lingjindu-temp/`。

## Pitfall 速查

| # | 症状 | 原因 / 解法 |
|---|---|---|
| L-1 | 探活 `timed out` | 本机设了 `HTTP_PROXY`，urllib 默认走代理。脚本已用 `ProxyHandler({})` 显式绕过 |
| L-2 | 探活 `WinError 10061` 拒绝连接 | 端口取错了。多路复用下端口只在**根** `.env`；`HERMES_HOME` 在 profile 会话里指向 `<hermes>/profiles/<name>`，脚本会往上跳一层找根 |
| L-3 | `/v1/models` 返回 401 | key 拿错了 profile 的。`/p/<profile>` 只认该 profile 自己那把 |
| L-4 | 手机扫了连不上 | 手机与电脑不在同一网段 / 电脑防火墙挡了端口 / Server 行写成了 localhost |
| L-5 | 手机报「不是灵津渡的配对码」 | 码不是三行。手机端 `App.kt` 的 `pair()` 按 `\n` 切三段，行数不对直接拒 |
| L-6 | 手机能连但模型名不对 | 模型 id = agent 名，手机端从 `/v1/models` 自己取，码里不带 |
| L-7 | Server 行带了路径 | 第 2 行**只放 `host[:port]`**，路径由手机端按 Agent ID 拼。多写路径会变成双前缀 |
| L-8 | 解图脚本报 `Barcode object is not subscriptable` | zxingcpp 新版本 `read_barcode()` 返回单个对象而非 list，兼容写法见「验证出码结果」一节 |
| L-9 | 手机端解析与码格式对不上 | payload 格式是**双边契约**，改了格式必须同时改生成脚本与手机端 `pair()`，见下节 |
| L-10 | 外网地址探测为空 | frpc 里那条映射不是 `type = "tcp"`，或 `localPort` 与 api server 端口不一致（A2A 端口≠HTTP 端口）。脚本按 `localPort == API_SERVER_PORT` 匹配，自己去 toml 里核一遍 |
| L-11 | 老码（只有一个地址）扫了还能用 | 手机端解析是 `addrLine.split("|")`，只给一个地址时它当内网、外网为空 → 能配对但没 fallback。**向后兼容是故意的**，不是 bug |
| L-12 | 解图脚本没识别双地址 | `verify-pair-qr.py` 也要按 `|` 切开打印 LAN/WAN 并分别校验 `base` 以 `/p/<Agent ID>` 结尾；只按三行校验会漏掉外网格式错误 |
| L-13 | 命名 profile 出码时脚本说找不到 key | 该 profile 自己 `.env` 里没有 `API_SERVER_KEY`。**不能回退根 `.env` 的 key**（`/p/<profile>` 只认自己那把，根 key 必然 401，出码必扫不通）——给该 profile 生成一把写进它自己的 `.env` |
| L-14 | 收到 `[附件] …|feishu:<token>` 后到处找本地文件 / 自己手写下载 / 云盘中转文件残留 | 必须是 `netdisk.py pull`（下载 + 落 `temp/lingjindu-inbox/<原名>` + 删云盘文件）。手写 `netdisk.download()` 不会删云盘、路径也不对 |

## 校验清单（出码前过一遍）

- [ ] `--check` 两项都 200
- [ ] `/v1/models` 返回的 id 就是要绑的那个 agent（不是别的 profile）
- [ ] Agent ID 行的 profile 名和路由段一致
- [ ] 地址行是两个 `host[:port]` 用 `|` 分隔，没有路径（外网没有就留空尾）
- [ ] 内网/外网**各自**探活过，死地址没写进 payload
- [ ] PNG 存在且能扫（三行文本很短，容量绰绰有余）
- [ ] 交付后提醒用户扫完删文件

## 验证出码结果（别只看脚本 exit 0）

脚本跑通 ≠ 出的码能被手机读出来。**必须解图回验**：

```bash
python scripts/verify-pair-qr.py ~/lingjindu-pair-qr.png --expect-agent xiaokuku
```

它做四件事：① 用 zxingcpp 解 PNG（缺库时 `pip install zxing-cpp`）；
② 按 `|` 把地址行拆成 LAN / WAN 分别打印（key 只报长度与 sha256 前 12 位指纹，**不报明文**）；
③ 按手机端 `App.kt` 的解析口径复刻，确认行数为 3、Agent ID/key 非空、**至少一个地址非空**、每个 `base` 都以 `/p/<Agent ID>` 结尾；
④ 期望 agent 名不符时判失败。

**Rule:** 出码 = 探活通过 **且** 解图回验通过，两条都过才算完成。只跑 `--check` 就交付 = 没验。

**zxingcpp 各版本返回形态不同**：新版本 `read_barcode()` 返回单个 `Barcode` 对象，老版本返回 list。写 `results[0].text` 在新版本上会报
`'zxingcpp.zxingcpp.Barcode' object is not subscriptable`。兼容写法：

```python
res = zxingcpp.read_barcode(Image.open(path))
barcode = res if isinstance(res, (list, tuple)) else [res]
text = barcode[0].text
```

## 配对码格式 = skill 与手机端的双边契约

**改 payload 格式必须同时改两边**，否则手机扫出来直接被拒（本项目当前格式就是从 JSON 改成了三行纯文本）。

| 改哪边 | 改什么 |
|---|---|
| 本 skill 的生成脚本 | payload 的拼装逻辑 + SKILL.md 的格式章节 |
| 手机端 `App.kt` 的 `pair()` | 解析逻辑（行数校验、地址行按 `|` 拆、两个 base 拼法、至少一个能通） |
| 手机端 `Db.kt` / `Net.kt` | 存 `base_lan` + `base_wan` 两列；发送走“内网优先、失败落外网”；**选路探活只在发消息时做一次，结果 10 分钟内复用（不轮询）** |
| 手机端 agents 列表 | 卡片上**同时列出内网与外网地址**（有哪个显示哪个），别只显当前生效那个 |
| 手机端 `project-ai-md/Design.md` | 扫码配对流程一节（设计真源，不改会漂） |
| 仓库 `hermes/skills/lingjindu/` 与 profile 副本 | 两边内容保持一致 |

手机端两个地址的完整行为约定（以后改任一边都要对照）：

| 场景 | 行为 |
|---|---|
| 扫码 | 两个 base 都存；**至少一个** `/health` 通就算配对成功 |
| 发消息 | 内网在前、外网在后依次试，第一个成功的就是本次用的地址 |
| 每次发消息 | 先探一次内网 `/health`（10 分钟内探过的结果直接复用）→ 通就用内网，否则用外网。**不做定时轮询**：轮询期反复重连会让眼镜屏上的 agent 名与「未连接」狂闪 |
| 两个都不通 | 报错，但**不删已存的地址**（同网/换网后能自愈） |

改完的验证口径：**生成 → zxingcpp 解图 → 按手机端解析口径复刻 → 真打一次 `/health` + `/v1/models` + `/v1/chat/completions`**，
四步全通才算这次格式变更落地。只验证脚本跑通不算。

## 多份副本：仓库是分发源，各 profile 的运行副本

- **仓库** `hermes/skills/lingjindu/` = 分发源（跟项目源码同仓，给别人/别的机器上的 agent 用），随 git 走。
- **profile 副本** `skills/<分类>/lingjindu/` = 运行副本（这台机器上每个装了它的 agent 各加载自己那份；
  xiaokuku 在 `skills/cj-dev/lingjindu/`，其余 profile 在 `skills/jiangcat/lingjindu/`）。
- 改一边要改另一边。所有副本内容必须一致 —— 但 `skill_manage` 写的副本是 **CRLF**、仓库那份是 LF，
  比对用 `diff -r --strip-trailing-cr`；直接 `diff -r` 会把每一行都报成不同，白查一轮。
- **改了脚本正文但只拿到 skill 编辑工具时**（无法写仓库路径）：SKILL.md 里写清“仓库版是最新、profile 副本待同步”，
  下次有终端时先跑 `diff -r --strip-trailing-cr` 对比再抱一份过去 —— 否则 profile 副本里跑的是旧脚本，
  会安静地产出**旧格式的码**（手机端能扫，但丢外网 fallback，最难察觉）。

## 电脑端人脸库（真源 · agent 录入）

脚本 `scripts/face.py`：check / init / enroll / list。数据全部落在**执行本 skill 的 agent 的 workspace** 下的 `cj-lingjindu/` 目录。

```
<workspace>/cj-lingjindu/
  venv/        专用 virtualenv（onnxruntime + numpy + pillow）
  models/      det_500m.onnx（SCRFD 检测）+ ghostface_fp32.onnx（GhostFaceNets embedding）
  face.db      SQLite 人脸库（person / template / meta）
```

`--root` 解析顺序：**`--root` 参数 > 环境变量 `CJ_LINGJINDU_DIR` > 当前 profile workspace 下的 `cj-lingjindu/`**（`<cwd>/cj-lingjindu`）。
workspace 就是本 agent 的工作目录根（Hermes 的系统提示里写着那个路径）。

**同机多 profile 要共用一份人脸库（推荐）**：初始化时让用户指定一个共享目录（例如 `D:\AI\hermes-workspace\cj-lingjindu`），
目录本身随便；然后**设系统环境变量 `CJ_LINGJINDU_DIR=<那个目录>`**（Windows `setx CJ_LINGJINDU_DIR "..."`，重开 shell 生效）——
这样所有 profile 的 agent 不传 `--root` 也落到同一份 venv/模型/`face.db`。
不设环境变量、也不传 `--root` 时每个 profile 会各建各的库（互不可见），这点**必须告诉用户**。

> **本机现状（2026-12-16）**：用户环境变量 `CJ_LINGJINDU_DIR=D:\AI\hermes-workspace\cj-lingjindu` 已设，venv/模型/`face.db` 都在那儿，所有 profile 共用这一份库。
> 注意 `setx` 只对**之后新启动**的进程生效：已跑着的 Hermes/terminal 里读不到它，这种会话每条命令显式带 `--root D:/AI/hermes-workspace/cj-lingjindu`。
（Hermes profile 的 `.env` 不会透传到 terminal 的 shell env——实测 `API_SERVER_KEY` 就不在 shell env 里，所以共享靠系统环境变量或每条命令带 `--root`。）

**把已有库迁到共享目录（不要重跑 init 重下模型）**：

1. 整目录 `mv <旧 root> <新 root>`（venv 自寻址，`models/`、`face.db` 原样带走）；
2. 设用户环境变量（git-bash 下必须走 PowerShell，`cmd //c 'setx ...'` 会报「无效语法」）：
   `powershell -NoProfile -Command "[Environment]::SetEnvironmentVariable('CJ_LINGJINDU_DIR','<新 root>','User'); [Environment]::GetEnvironmentVariable('CJ_LINGJINDU_DIR','User')"`；
3. 验证：`env -u PYTHONPATH <新 root>/venv/Scripts/python.exe -c "import onnxruntime,numpy,PIL"`，再从别的 cwd 带该 env 跑 `face.py check`，确认 `root_source` 是 `env`、`initialized: true`。

> 共享目录建议放 `<workspace 根>\cj-lingjindu`（如 `D:\AI\hermes-workspace\cj-lingjindu`），不要把 `venv/ models/ face.db` 直接铺在工作区根上——会和各 profile 目录混在一起。

### Step 1 — 先 check（每次录入前都要）

```bash
python scripts/face.py check [--root <目录>]
```

输出 JSON：`root` + `root_source`（`arg` / `env` / `default`，告知这个路径怎么来的）+ `initialized`；
`initialized: true` 才可直接录入；`initialized: false` 时看 `missing`（`venv` / `deps` / `model_det` / `model_ghost` / `db`）。

**Rule（缺配置先问，别擅自初始化）**：`initialized: false` → 告诉用户缺什么，**问用户要不要「初始化人脸库」**，
并且**问初始化到哪个目录**（默认当前 profile workspace 下的 `cj-lingjindu/`；若要同机多 profile 共用，让用户给一个共享目录并设 `CJ_LINGJINDU_DIR`）。
用户同意后再跑 `init`（会建 venv、装依赖、下模型约 30MB、建空库，可重复跑）：

```bash
python scripts/face.py init [--root <目录>]
```

`init` 的 JSON 里带 `shared_hint`（怎么设 `CJ_LINGJINDU_DIR` 共享），原样转给用户即可。

### Step 2 — 录入一张照片

```bash
<root>/venv/Scripts/python.exe scripts/face.py enroll --root <root> \
    --image <照片路径> --name <人名> [--note <备注>] [--pick <N>] [--force]
```

- 人名必填；用户没说就问。备注选填，可留空（不传 `--note`）。
- **多脸照片**（合影/证件照里含证件小像）：默认取最大人脸框，**不一定是要录的那个人**；
  用 `--pick N` 指定按人脸框左边缘从左到右排序的第 N 张脸（1 起）。先输出带编号的标注图让用户确认编号再录，别凭猜。
- 必须用 **venv 的 python** 跑（`<root>/venv/Scripts/python.exe`，POSIX 为 `<root>/venv/bin/python`）——检测/对齐/embedding 要 onnxruntime + numpy + pillow。
- 管线与手机端同源：SCRFD det_500m 检测（默认取最大框，`--pick` 按 x 排序取第 N 张）→ 5 点 Umeyama 对齐 112×112 → GhostFaceNets fp32（NHWC，`(x-127.5)/128`）→ 512 维 L2 归一化。
- 输出 JSON 处理表：

| 输出 | 含义 | 怎么办 |
|---|---|---|
| `ok:true, action:"person_created"` | 新建了一个人 | 回报姓名 / 模板数 / 库版本 |
| `ok:true, action:"template_added"` | 给已有的人加了一张模板（同人也取多模板） | 回报当前模板数 |
| `ok:true, action:"duplicate"` | 这张脸和本人已有模板几乎一样（cos ≥ 0.80），没写库 | 告诉用户重复，不新增 |
| `ok:false, error:"conflict_with_existing"` | 这张脸命中了**库里另一个人**（cos ≥ 0.275） | 告诉用户像谁（`matched_name`/`cos`），确认不是同一人再 `--force` |
| `ok:false, error:"pick_out_of_range"` | `--pick N` 超出检测到的人脸数 | 看返回的 `faces` 数量，重新确认编号 |
| `ok:false, error:"no_face"` | 没检测到脸 | 换张清晰正面照 |
| `ok:false, error:"not_initialized"` | 还没初始化 | 回 Step 1 问用户初始化 |
| `ok:false, error:"image_not_found"` | 路径不对 | 让用户重发图或核对路径 |

- 规则：每人最多 10 个模板（超了删最旧）；模板带 `model_version`（`ghostface_fp32@<sha12>`）不可跨版本混比；
  每次写入递增 `meta.library_revision` 并写 `person.revision` / `updated_at`（以后手机同步按 revision 合并）。
- 脚本不存原图，只存 embedding 向量。

### Step 3 — 看库里有谁

```bash
python scripts/face.py list --root <root>
```

返回 `persons[]`（person_id / name / note / revision / updated_at / templates）+ `count` + `library_revision`。

### 本机坑（实测）

| # | 症状 | 原因 / 解法 |
|---|---|---|
| F-1 | venv python 里 `import onnxruntime` 报 `ImportError: DLL load failed` | Hermes 的 shell 里 `PYTHONPATH` 指向 Hermes 自己的 site-packages，会盖到独立 venv 的包上。**调 venv python 前清掉 `PYTHONPATH`**：bash `env -u PYTHONPATH <py> ...`，cmd `set PYTHONPATH=`，PowerShell `$env:PYTHONPATH=""`。脚本自己起的子进程已清理，但主进程 import 前被污染仍会炸 |
| F-2 | `init` 下载模型失败 | 模型源：`ghostface_fp32.onnx` 来自 ModelScope `jiangcat8301/GhostFaceNets-fp32`；`det_500m.onnx` 从 insightface `buffalo_sc.zip` 解出；脚本校验 sha256，不一致会删掉重下 |
| F-3 | 想手工拷模型 | 文件名必须正好是 `det_500m.onnx` / `ghostface_fp32.onnx`，sha256 见 `scripts/face.py` 顶部常量 |
| F-4 | 迁目录后担心 venv 坏 | Windows venv 里 `python.exe`/`pyvenv.cfg` 自寻址，整目录搬完 `import onnxruntime` 照通；只有 `Scripts/*.exe` 启动器嵌了旧绝对路径——要用 pip 时走 `<venv>/Scripts/python.exe -m pip`，不行就重跑 `face.py init` 重建 venv |
| F-5 | git-bash 里 `cmd //c 'setx VAR "路径"'` 报「无效语法」 | git-bash 到 cmd 的引号被吃掉。写/读用户环境变量统一用 `powershell -NoProfile -Command "[Environment]::SetEnvironmentVariable(...)"` |

## 人脸库同步（手机 ↔ 电脑，按需临时 HTTP 服务）

手机**每次只同步一次**：手机 settings「同步人脸库」→ 给当前 agent 发一条消息 **`开始人脸库同步`** →
本 skill 起临时 HTTP 服务把端口回给手机 → 手机带 Bearer 直接 POST 拉/推一次 → 服务端处理完自己退出。
**收到 literally「开始人脸库同步」的消息时，照下面做，不要问用户问题**：

```bash
python scripts/sync_server.py --detach [--root <root>]
```

（纯标准库，**不需要 venv python**；`--root` 规则同 `face.py`，默认 `$CJ_LINGJINDU_DIR` 或 `<cwd>/cj-lingjindu`。）
脚本 1~2 秒内打印**一行 JSON**，例如：

```json
{"sync": {"ready": true, "host": "192.168.1.250", "port": 58662}}
```

**回复手机时把这一行原样输出（不要改写字段、不要翻译、不要解释；可只回这一行）。** 手机正则抠
`{"sync":{"ready":true,"host":...,"port":N}}` 再连 `http://host:port/sync`。

| 选项 / 字段 | 说明 |
|---|---|
| `--detach` | 脱离当前进程后台启动（`DETACHED_PROCESS`），读完 ready 行父进程即退出 —— **agent 必须带它**，否则回合结束进程被回收 |
| `--idle 30` / `--max 120` | 无连接 30s 自动退 / 最长活 120s（传完一次就退） |
| `--port 0` | 默认系统分配空闲高位端口，不写死 |
| 鉴权 | `Authorization: Bearer <API_SERVER_KEY>`；服务端从本机 hermes `.env`（根 + 各 profile）读 key 比对，401 拒绝 |
| 协议 | `POST /sync {"since":<上次 library_revision>, "dirty":[{"person_id","name","note","templates":[[512 floats]]}]}` → `{"ok":true,"library_revision":N,"model_version":"...","persons":[...],"merged":{老id:新id}}`；`GET /health` 仅探活 |

合并规则（电脑=真源，revision 定序）：`dirty` 里 `person_id` 已在库 → 追加模板；否则**同名且 cos≥0.275** 才并入；
否则新建（用手机给的 person_id）。模板与已有 cos≥0.80 视为重复不收；每人最多 10 个模板（超了删最旧）；
有改动才递增 `library_revision` 并刷新 `person.revision`。手机按 `since` 拿增量，删人下发墓碑（`deleted:1`）。

- 服务只绑 `0.0.0.0` 并回报**局域网 IP**，手机不在同一 Wi-Fi 时手机侧先 `health` 内网地址就会提示不同步（不会白起服务）。
- Windows 防火墙对新端口首次监听可能弹窗，**首次同步前先放行 python**。
- agent 回复若不是那行 JSON（被模型改写/截断），手机会报「同步失败：...」并把回复前 60 字打出来 → 重试一次即可。
- 坑 F-6：`--detach` 打印 `{"sync":{"ready":false,"error":"no_api_key"}}` → 这台机器 hermes `.env` 里没有 `API_SERVER_KEY`（或 `HERMES_HOME`/`LOCALAPPDATA` 都找不到），先确认 profile `.env` 有 key。
- 坑 F-7：`--detach` 报 `start_timeout` → 子进程起不来（python 路径/权限）；直接前台跑 `python scripts/sync_server.py` 看报错。

## 跨主机共享：人脸库 ↔ common wiki（git 通道，2026-12-29）

**搞清一件事**：`face.db` 是**每台主机各自的运行时缓存**；跨主机共享的唯一通道是
common wiki 仓（裸仓在闹闹机 `hermes@huifangyaji.com:/data2/hermes/obsidian/common-wiki`，
本机/旺旺都有 clone）。谁录了脸 → 导出成文本文件 → commit/push；别的机 `git pull` →
import 回本地 `face.db`。**不用另开仓、不用另配端口**（手机同步的口子另算，见上一节）。

**目录（独立目录，不塞进 wiki/人物/）**：

```
<common wiki>/
├─ wiki/人物/<词条名>.md        词条里的「## 人脸库」一节只写原信息（模板数 / 模型版本 / 时间）
└─ 人脸库/<词条名>/
   ├─ person.json               {person_id,name,note,revision,updated_at,model_version,templates}
   └─ tpl-<sha16>.json          {"mv":"ghostface_fp32@sha12","v":"<base64 float32×512>",...}
```

- **文件名 = 向量内容的 sha16** → 同一条模板在任何机器生成都是同名同内容 → git 自动合并、零冲突。
- **`person_id` = wiki 词条名**（不再是随机 hex）→ 跨主机同一个人天然同一条记录，
  「同一人只能靠余弦猜」这层基本不用了。手机端新建人物时用**人名**当 person_id，
  电脑端 export/import 时按 name 去 wiki 解析成词条名。

**子命令（都是 stdlib-only，**不需要 venv python**）**：

```bash
python scripts/face.py export  [--root <root>] [--vault <common wiki>]   # face.db → 人脸库/
python scripts/face.py import  [--root <root>] [--vault <common wiki>]   # 人脸库/ → face.db
python scripts/face.py migrate [--root <root>] [--vault <common wiki>]   # 旧库 hex id → 词条名（一次性）
```

- `--vault` 省略时按 `$CJ_FACE_VAULT` → 各主机常见路径自动探测
  （`D:\Obsidian\hermes-common-wiki` / `/data2/hermes/obsidian/common-wiki-work` / `/data/hermes/obsidian/common-wiki`）。
- **export 输出的 `missing_entry`**：这些人 wiki 里还没有词条 → **先按 `vault-common-wiki` 规则把词条建出来**，
  再跑一次 export（词条是主键与事实源，别造 `未建档-xxx` 这种假主键）。
- `import` 的合并规则：person_id 相同 → 同一人；模板按向量 sha16 去重 + 余弦 ≥0.80 去重；
  每人最多 10 条（超了删最旧）。**重复 import 是幂等的**（加 0 条、不涨 revision）。
- `migrate` 输出 `mapped` / `unmapped`：unmapped 的要么 wiki 没词条，要么目标 id 已被占用（不会覆盖）。

**手机同步**：`sync_server.py` 现在也会在手机推 dirty 之后顺手 export 一次（要能定位到 vault）；
它的 `since` 语义已废 —— 手机端**改成 since=0 全量同步**（`library_revision` 是每库自己的计数，
跨主机不可比，多主下增量会漏拉/重复拉）。全量覆盖：`faceApplySync(..., full=true)` 先清空本地再落库。

**一个不可逆点**：向量一旦 commit 进 git 历史就**永久留存**。删词条/删文件只删工作副本，
历史里的 base64 向量仍可 `git log` 翻出来。仓库是私有 SSH 裸仓、不推 GitHub；
但**删除 ≠ 消失**，别指望删了能抹掉。

## 关联

- API server 通用规则（端点表 / 鉴权归属 / 记指纹不记明文）：`hermes-api-server-integration`
- 手机端实现（`App.kt` 的 `pair()` / `Net.kt` 的四步探活）：仓库 `cj-lingjindu/phone/`
