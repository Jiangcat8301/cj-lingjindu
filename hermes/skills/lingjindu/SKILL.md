---
name: lingjindu
description: Use when generating the Lingjindu phone app pairing QR.
version: 2.0.0
license: MIT
platforms: [windows, linux, macos]
metadata:
  hermes:
    tags: [lingjindu, qrcode, pairing, api-server, phone-app]
---

# 灵津渡配对码生成

给**灵津渡手机 App**（`cj-lingjindu/phone/`，包名 `com.youthimpacthub.lingjindu.mobile`）生成配对二维码，
把「哪个 Hermes agent」绑进手机本地 SQLite。

## When to Use

- **用**：用户说「出配对码」「生成二维码」「让手机连上 agent」「配一下 App」
- **不用**：眼镜↔手机的本地离线链路（那是 RFCOMM + 本地 Paraformer，不碰 Hermes）；
  眼镜端 AIUI 版的配对（那是另一套 AIUI 眼镜 App，payload 格式不同）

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

## 关联

- API server 通用规则（端点表 / 鉴权归属 / 记指纹不记明文）：`hermes-api-server-integration`
- 手机端实现（`App.kt` 的 `pair()` / `Net.kt` 的四步探活）：仓库 `cj-lingjindu/phone/`
