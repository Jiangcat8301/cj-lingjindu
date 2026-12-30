# 灵津渡 (LINGJINDU)

> **一语过津渡，万里问灵犀**
>
> *Words cross the glasses, ten thousand miles to reach your own Hermes agent*

[![Status](https://img.shields.io/badge/status-v0.6.2--alpha-blueviolet)]()
[![License](https://img.shields.io/badge/license-MIT-green)]()
[![Platform](https://img.shields.io/badge/platform-Android%2011%2B%20%7C%20Rokid%20Glasses-lightgrey)]()
[![Runtime](https://img.shields.io/badge/runtime-Kotlin%20%2B%20Jetpack%20Compose-47848F)]()
[![ASR](https://img.shields.io/badge/ASR-sherpa--onnx%20%2B%20Paraformer%20%28local%29-00ADD8)]()
[![Backend](https://img.shields.io/badge/backend-Hermes%20API%20server-003B57)]()

[中文](./README.md) | [English](./README-en.md)

Rokid Glasses 本身不联网，且重度依赖 Rokid 官方手机端 App，通过 CXR-L/S 或 AIUI 进行通讯。
想对着眼镜用语音给家里的 Hermes Agent 下达指令需要经过多道系统路径，眼镜端按键操作也受到诸多限制。
这就是本项目的起源和要解决的问题。

**灵津渡**把这条链路收成两台原生 App 加一条本地蓝牙通道：眼镜上单击镜腿说话，手机本地把语音转成文字、
转手交给家里那台跑着 Hermes Agent 的电脑，回包再推回镜片上。全程不用 Rokid SDK、不用 AIUI、不依赖 GMS。

> 🚀 **[v0.6.2](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.2) 已发布** — 2026-12-30。详见 [CHANGELOG](./CHANGELOG.md)。
>
> 本版要点：**人脸库跨主机同步**（agent 端 `face.py export/import/migrate` 让 `face.db` 与 common wiki 的 `人脸库/<词条名>/` 互转，`person_id` 改用 wiki 词条名，手机端同步改 since=0 全量覆盖）；
> **识别到的人脸在 chat 预览图上画紫色框**、**长按已识别的姓名结果行可改人名**（同时把这张脸学到新名字名下）；
> 手机**自动探测 / 回写内网地址**（换 Wi-Fi 后按网段扫端口找回内网 base）。本版只改手机端（眼镜端 `0.5.10` 未动，协议未变，可与旧眼镜端混装）。
> 当前 `versionName` / `versionCode`：眼镜端 `0.5.10` / 13，手机端 `0.6.2` / 17。
>
> | 产物 | 平台 | 大小 | SHA-256 | 下载 |
> | --- | --- | --- | --- | --- |
> | 眼镜端 App | Rokid Glasses (Android 12 / API 31+) | 18.7 MB | `3136b070e8bea4cd6d6da8a23c1b134d36d4c0f2ce3f6bfd777b85f47b7b76a6` | [下载](https://github.com/Jiangcat8301/cj-lingjindu/releases/download/v0.6.2/lingjindu-glasses-v0.6.2.apk) |
> | 手机端 App | Android 11+ (arm64-v8a) | 96.0 MB | `2a024534770180cddf82c7951d09d1763aae4ac1808f5b270d63cd096e2bf619` | [下载](https://github.com/Jiangcat8301/cj-lingjindu/releases/download/v0.6.2/lingjindu-phone-v0.6.2.apk) |
>
> 两个 APK 用**同一把签名密钥**（有效期 30 年），下载后直接安装即可，无需申请或配置任何签名；
> v0.6.0 在 [releases/tag/v0.6.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.0)、
> v0.5.7 在 [releases/tag/v0.5.7](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.5.7)、
> v0.4.7 在 [releases/tag/v0.4.7](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.4.7)、
> v0.2.0 在 [releases/tag/v0.2.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.2.0)、
> v0.1.4 在 [releases/tag/v0.1.4](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.4)、
> v0.1.3 在 [releases/tag/v0.1.3](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.3)、
> v0.1.1 在 [releases/tag/v0.1.1](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.1)、
> v0.1.0 在 [releases/tag/v0.1.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.0)。

> 一句话：**眼镜当输入输出，手机当中枢，你的 Hermes Agent 当大脑。**

> 👥 **支持多 profile 切换**：一台手机可以同时绑定多个 Hermes profile（每个 profile 各有自己的 API Key、
> 内网/外网地址与别名），互不干扰。「智能体」页长按卡片即可切换当前 profile，眼镜端「设置 → 当前智能体」
> 也能直接切 —— 换 profile 不用重新扫码、不用重新配对眼镜。

---

## 📸 界面

### 眼镜端

<div align="center">
<img src="screenshots/glasses-app.png" width="240" alt="眼镜端 App 实景">
<img src="screenshots/glasses-home.png" width="240" alt="眼镜端 home 页">
<img src="screenshots/glasses-chat.png" width="240" alt="眼镜端 chat 页">
<img src="screenshots/glasses-settings.png" width="240" alt="眼镜端设置页">
</div>

| app | home | chat | settings |
|---|---|---|---|
| 眼镜里的真实画面 | 连接状态、当前 agent、当前使用模型、最后一段对话；右上角本机电量（充电带闪电）、下方手机卡信号柱 | 我说的右对齐、agent 说的左对齐，可滑动翻页；图片缩略图，其它文件「格式图标 文件名」 | 开始新会话 / 选择会话 / 当前智能体 / 当前模型 / 自动停录 / 保持长亮 / 配对项 |

> 眼镜端另有 **tools（小工具）** 页（列表居中、伪 3D，首个工具「人脸识别或录入」）与 **face（人脸识别拍照）** 页（中央对焦框、静态无预览，拍完自动进 chat）。

### 手机端

<div align="center">
<img src="screenshots/phone-agents.png" width="240" alt="手机端智能体页">
<img src="screenshots/phone-chat.png" width="240" alt="手机端对话页">
<img src="screenshots/phone-settings.png" width="240" alt="手机端设置页">
</div>

| 智能体 | 对话 | 设置 |
|---|---|---|
| **多 profile**：绑定的 agent、双地址、API Key、每个智能体各自指定的大语言模型（长按卡片切换 / 指定模型 / 编辑 / 清缓存 / 删除） | 单击圆钮展开底部**文字输入面板**（6 行输入框，草稿自动暂存；上方附件按钮排：图片 / 相机 / 附件）；长按圆钮录音直发，上滑可待确认、下滑可取消；顶部可切换 agent、点模型名切换模型，两行显示当前模型与上下文 token；过程行可折叠展开；消息可选中复制；「识别」可眼镜拍照 / 相机 / 相册选图识人；带附件的消息显示图片缩略图或「格式图标 文件名」行，点文件行用系统 App 打开本地副本 | 连接智能体方式（自动 / 仅局域网 / 仅外网）、显示偏好、眼镜设备与配对、识别模型下载、人脸库与同步、**网盘暂存空间（飞书扫码授权）**、数据清理 |

> 截图中设备地址与 API Key 已做脱敏处理。

---

## ☰ 卷首 · 何谓灵津渡

北宋元丰初，澶州河患平定，诏立灵津庙，孙洙为之作碑 ——「澶州河平，作灵津庙，诏洙为之碑」
（*《宋史·列传·卷八十》*）。**灵津**者，灵验之津也：一条被神看顾的渡口，让该过河的人过得去。

**灵津渡 (LINGJINDU)** 是给 Rokid Glasses 做的一套双端原生应用：**眼镜端录语音，手机端做识别与调度，
两台设备各干各擅长的一半，中间用一条自建蓝牙通道缝起来。**

它不裁断是非、不做模型、不出网解析 —— 只做一件事：**把「对着眼镜说话」变成「问自己的 Agent」。**

```
   ┌──────────────── Rokid Glasses（不联网 / 480×640 单绿屏）────────────────┐
   │  镜腿单击 ──► 8ch AudioRecord ──► 本地 VAD（噪底+12dB / 静音 2s 停）      │
   │                                     │ 双声道 WAV                          │
   └──────────────────────┬──────────────┘                                  │
                          │ 自建 RFCOMM SPP（UUID 4b1f3a8e-…）帧协议 v3      │
   ┌──────────────────────┴──────────────┐                                  │
   │  Android 手机                          │                                  │
   │  本地 ASR（sherpa-onnx + Paraformer）  │                                  │
   │  → 文本 → HTTP → Hermes API server     │                                  │
   │  ← 回复文本 ───────────────────────────┘                                  │
   └──────────────────────┬──────────────┘                                  │
                          │ HTTP(S)  http://<内网|外网>:<port>/p/<profile>      │
                          │         Bearer <API_SERVER_KEY>                   │
   ┌──────────────────────┴──────────────┐                                  │
   │  跑着 Hermes Agent 的电脑（API server + frp 可选）                       │
   └─────────────────────────────────────────┘
```

**三段链路要分开看**：眼镜 ↔ 手机是**本地离线**的（蓝牙，识别在手机本地做）；
手机 → Agent 是**走网络**的（HTTP，落到跑着 Hermes 的那台机器）。排查问题时别把这两段混着看。

---

## 架构

```
cj-lingjindu/
├── glasses/           # 眼镜端原生 App（Kotlin + Compose，包名 …lingjindu.rokid）
├── phone/             # 手机端原生 App（Kotlin + Compose，包名 …lingjindu.mobile）
└── hermes/            # 分发给 Hermes Agent 的东西（skill），不参与 App 构建
```

### 组件职责

| 组件 | 跑在哪 | 干什么 |
|------|--------|--------|
| **眼镜端 App** | Rokid Glasses | 录语音、跑 VAD、把 WAV 推给手机、把回复与历史显示在镜片上；静默拍照回传（CameraX，手机发起或眼镜 tools → 人脸识别页发起）、显示人脸识别结果；只认镜腿 4 个手势 |
| **手机端 App** | Android 手机（Android 11+） | 蓝牙 client、跑本地 ASR 与人脸识别（本地人脸库缓存）、存会话与消息、管 Hermes agent 列表与地址；解析并执行眼镜端的**本地指令**（「指令」前缀：切换智能体 / 新会话 / 人脸识别，带拼音容错），命中即本地执行，不上报 api server |
| **Hermes API server** | 家里那台电脑 | 真正干活的大脑：收消息、跑 Agent、回包 |
| **lingjindu skill** | Hermes Agent 侧 | 从本机 `.env` 取 key 生成三行配对码；电脑端人脸库录入；「开始人脸库同步」时起临时 HTTP 服务给手机拉/推人脸库 |

### 数据流（一次完整提问）

```
镜腿单击 → 眼镜录音（VAD 自动停）→ WAV 帧
   → 手机收到 → 本地 Paraformer 识别 → 文本
   → 以「指令」/command 开头？── 是 → 本地执行（切换智能体 / 新会话 / 人脸识别），不上报 api server
                              └─ 否 ↓
   → 指令文本先回眼镜（右对齐气泡，让用户立刻看到「我说对了」）
   → 文本落库 + 发 HTTP 给 Hermes agent
   → agent 回复 → 回眼镜（左对齐气泡）+ 落库
```

### 眼镜 ↔ 手机帧协议（proto v3）

帧 = `[4B len][1B type][4B requestId][payload]`，两端同构（`glasses/…/Proto.kt` 与 `phone/…/Proto.kt` 各一份）。

| type | 方向 | 载荷 |
|------|------|------|
| 1 HELLO / 2 HELLO_ACK | 手机→眼镜 / 眼镜→手机 | 握手：版本号、设备名、配对 token（首次配对时由眼镜下发）；HELLO 另带 `model`（当前激活智能体的模型，空 = 智能体默认） |
| 3 WAV | 眼镜→手机 | 44 字节 WAV 头 + ch0/ch1 交错 PCM |
| 4 TEXT / 5 TEXT_ME | 手机→眼镜 | `{"id":消息id,"t":文本,"ts":毫秒}`；TEXT_ME 是用户自己说的话，另带 `files`（非图片附件文件名数组） |
| 6 HISTORY_REQ / 7 HISTORY | 眼镜↔手机 | 翻更早一页历史（20 条/页，游标用 message 表自增 id）；每项 7 元组（第 7 位为 files 数组） |
| 8/9 AGENT_LIST | 眼镜→手机 / 手机→眼镜 | 眼镜设置页问「手机上有哪些智能体」 |
| 10 SET_AGENT | 眼镜→手机 | 切换当前智能体 |
| 11 UNPAIR | 眼镜→手机 | 取消配对，两端同时清 token |
| 12/13 SESSION_LIST | 眼镜↔手机 | 眼镜设置页列最近 10 条会话 |
| 14 SET_SESSION | 眼镜→手机 | 切换会话（空 id = 开始新会话） |
| 15/16 PAIR_REQ / PAIR_ACK | 眼镜→手机 / 手机→眼镜 | 配对邀请通道（独立 UUID），只交换一次配对凭证 |
| 17 PROGRESS | 手机→眼镜 | `{phase}` = thinking / tool / replying / idle（过程进度阶段行） |
| 18 TAKE_PHOTO | 手机→眼镜 | 让眼镜静默拍照（requestId 由手机分配） |
| 19 PHOTO | 眼镜→手机 | 拍到的 JPEG 字节（requestId 同上） |
| 20 IMAGE | 手机→眼镜 | `{id, ts, img, kind}` 灰度小图 base64，眼镜 chat 显示缩略图（kind=video 时叠播放三角） |
| 21 FACE | 手机→眼镜 | `{id, result}` 人脸识别结果（`face.match\|姓名` / `face.unknown` / `face.noface` / `face.error\|原因`），挂在对应图片消息下；HISTORY 每行第 6 项也带它 |
| 22 MODEL_LIST_REQ | 眼镜→手机 | 眼镜设置页「当前模型」要当前激活智能体的模型清单 |
| 23 MODEL_LIST | 手机→眼镜 | `{models:[...], current:"..."}`（current 空 = 智能体默认） |
| 24 SET_MODEL | 眼镜→手机 | `{model}` 设置当前激活智能体的模型（空 = 智能体默认） |
| 25 DEL_MSG | 手机→眼镜 | `{id}` 让眼镜删掉指定消息行（含缩略图），手机端删消息/放弃未识别人脸时发 |
| 26 SIGNAL | 手机→眼镜 | `{level:0..4}` 手机卡信号格数（手机连上后立即推一次，之后每 15s 推） |
| 27 NOTICE | 手机→眼镜 | 错误提示卡片文字（眼镜端居中浮层，3 秒自动消失或双击镜腿关闭） |
| 28 SESSION_CHANGED | 手机→眼镜 | 当前会话变了（会话列表点选 / 新建会话 / 删除当前会话 / 眼镜本地指令「新会话」）→ 眼镜清空 chat 窗口并重拉历史 |
| 29 AGENT_CHANGED | 手机→眼镜 | `{agent, model}` 当前智能体变了（手机端切 agent 时发，不等重连握手）→ 眼镜清空 chat 窗口、重拉新 agent 最新一页、更新 agent 名 / 模型 |

---

## 快速开始

### 1. 先让眼镜和手机在系统层蓝牙配对

这一步**不是灵津渡做的**，是 Android / Rokid 系统自己的蓝牙绑定：眼镜用 Rokid 系统设置或 Rokid AI App，
手机用系统蓝牙设置。两边都绑定完成后，两台设备互相出现在对方的「已配对设备」列表里，灵津渡才有得选。

### 2. 给 Hermes Agent 装配对二维码 skill

仓库里 `hermes/skills/lingjindu/` 就是这个 skill（生成配对二维码、飞书网盘授权码 `gen-netdisk-qr.py`、附件拉取/上传 `netdisk.py`、电脑端人脸库 `face.py`）。把它整个目录拷到目标 profile 的 skills 目录：

```
%LOCALAPPDATA%\hermes\profiles\<profile>\skills\<category>\lingjindu\
```

然后对 agent 说一句「**装这个 skill，然后出配对码**」。

> 仓库里**不放任何明文密钥**：key 由 skill 在运行时从本机 `.env` 读，扫完即删生成的 PNG。

### 3. 让 Agent 生成配对二维码

skill 会自动探测地址并**逐个探活**，探不通的地址不会写进码里：

| 步骤 | 干什么 |
|------|--------|
| ① 探内网 | 读根 `.env` 的 `API_SERVER_PORT` + 本机 LAN IP → `http://<LAN_IP>:<port>` |
| ② 探外网（可选） | 扫 `frpc-*.toml`，找 `localPort == API_SERVER_PORT` 的 **tcp** 映射 → `<frps 地址>:<remotePort>` |
| ③ 探活 | 两个地址各打一次 `/health` + `/v1/models`；**frp 不是必须的**，没配 frp 就只带内网地址 |

二维码里是三行纯文本：

```
<Agent ID>            ← Hermes profile 名，也是路由段 /p/<Agent ID>
<内网地址>|<外网地址> ← 外网为空时写成「内网地址|」
<API_SERVER_KEY>      ← 该 profile 自己的 key
```

### 4. 手机扫码，添加 Agent

手机打开 App →（首用态正中就是「**添加智能体**」按钮，或「智能体」页右上角取景框图标）→ 扫码 →
自动完成四步：**探活 → 取模型名 → 让 agent 自我介绍 → 落库**。

- 扫到**已注册过的同一个 Agent ID** 会先问「是否覆盖」；覆盖只刷新地址/密钥/名称，**别名、说明、历史会话全部保留**。
- 手机端在「智能体」页长按卡片可以切激活项、**指定大语言模型**（模型清单实时来自该 agent 的 api server；每个智能体各自一份，不存在全局模型设置）、改别名 / 内网 / 外网地址 / 说明、清除会话缓存、删除。卡片「内网 / 外网」下面有 `模型 xxxx` 一行。
- 内外网两套地址都存着：发消息时**内网优先、连不上自动落外网**。

### 5. 眼镜端安装 APK 并配对

```bash
# 眼镜端（不联网，APK 走 adb 侧载）
adb -s <眼镜> install -r glasses/app/build/outputs/apk/debug/app-debug.apk
# 眼镜屏没有触控焦点，权限对话框点不了 → 装完必须授一次
adb -s <眼镜> shell pm grant com.youthimpacthub.lingjindu.rokid android.permission.RECORD_AUDIO
adb -s <眼镜> shell pm grant com.youthimpacthub.lingjindu.rokid android.permission.BLUETOOTH_CONNECT
adb -s <眼镜> shell pm grant com.youthimpacthub.lingjindu.rokid android.permission.BLUETOOTH_SCAN

# 手机端
adb -s <手机> install -r phone/app/build/outputs/apk/debug/app-debug.apk
```

**配对**（首次连接自动完成，手工路径是兜底）：

- 手机端「设置 → 眼镜设备」下拉里选那台眼镜 → 握手成功即配好（首次握手由**眼镜端**生成随机 token 随 ACK 下发，两端各存一份，之后每次连接都校验）。
- 眼镜端「设置 → 第 7 项」按状态二选一：**已配对 = 清除配对**；**未配对 = 选择蓝牙设备配对**（眼镜作 client 连手机端的独立配对端口，手机自动收下并接上数据通道）。
- 手机端 App 重启后会自动用上次存的设备重连。

### 6. 开始用

**眼镜端**（五个逻辑页，镜腿 4 个手势）：

| 页面 | 单击 | 双击 | 前滑 | 后滑 |
|------|------|------|------|------|
| **home** | 进入 chat | 退出灵津渡 | 进设置 | 进小工具 |
| **chat** | 开始录音 / 录音中停录发送（未连手机或无智能体 → 只提示不录） | 不在底部→回到底部；在底部→回 home | 往更早翻（到头再要一页） | 往更新翻 |
| **tools** | 进入选中工具 | 回 home | 选项向上 | 选项向下 |
| **face** | 拍照并发给手机（拍完自动进 chat） | 回 tools | — | — |
| **settings** | 进入 / 确认 | 返回上层 | 选项向上 | 选项向下 |

设置页 7 项：开始新会话 / 选择会话 / 当前智能体 / 当前模型 / 自动停录 / 保持长亮 / 配对项。
「当前模型」列的是**当前激活智能体**的模型清单（手机同步过来）加首项「智能体默认」；选中就改该智能体的模型（与手机端长按「指定大语言模型」是同一份设置）。选中项名字太长时会横向滚动看全名（滚到末尾停 2 秒再滚）。

- 眼镜端 home 右上角是**本机电量**（BatteryManager，事件驱动：插拔电源 / 电量变化即时刷新，30s 兜底轮询；充电时电池里画闪电），下方是手机推来的**手机卡信号柱**（4 根由矮到高，与电池同宽）；chat 里图片显示缩略图，其它文件显示「格式图标 文件名」行。
- 收到新消息时眼镜**停在当前页不跳转**（在 home 就留在 home，「最后对话」随之刷新）；手机 chat 页贴底时新消息 / 过程行自动滚到底，翻上去时不打扰。

**眼镜端人脸识别**：home 后滑进 tools → 单击「人脸识别或录入」→ face 页（静态对焦框）单击拍照 → 自动进 chat 等结果；缩略图下方显示识别结果（命中显示姓名，未录入显示小字「可在手机端录入」），home「最后对话」也显示 `人脸识别结果：XXX`。

**手机端**（底部 5 格：智能体 / 占位 / 中间话筒圆钮 / 识别 / 设置）：

- 中间圆钮**单击**在 chat 页展开底部**文字输入面板**（固定 6 行输入框，圆钮变纸飞机发送，面板全宽贴底、无开关动画；点面板外 / 其它 tab / 发送后收起；草稿 500ms 防抖暂存，发送清空）；**长按录音**，松手直接发出去；**上滑抬起**进待确认对话框（可改再发）；**下滑抬起**取消这次输入。面板展开时长按录音被禁用。
- 「智能体」页管 agent 列表；「识别」弹出橘色图标面板（相机 / 相册 / 眼镜，最下面眼镜按钮正好盖住识别按钮，手指不用动再点一下就是眼镜拍照）拍一张照片本地认人——先下载人脸识别模型（GhostFaceNets，约 16.2MB，ModelScope 主源），命中手机本地人脸库就在图下紫色块里显示姓名（并在预览图上用紫色圆角框框出最大那张脸），未录入的图下出「人脸入库」按钮（填人名 / 备注存入手机本地库）；命中姓名那块**长按可改人名**（本条结果改成新名，同时把这张脸以新名字学到本地库并回推眼镜）。
- 「设置」页首卡是「连接智能体方式」（自动 / 仅局域网 / 仅外网），下面还有主题与语言、会话时间显示方式、眼镜设备、ASR 模型、人脸识别模型（下载 / 删除 / 同步人脸库）、数据清理。
- **审批 / 澄清卡片**：agent 中途请求审批（`approval.request`）或澄清（`clarify.request`）时，chat 消息流里插一张卡片并落 chat 数据库（可审计）。审批卡片显示说明与命令，底部 4 个按钮 **单次 / 本会话 / 永久 / 拒绝**，回答后边框颜色区分允许（绿）/ 拒绝（红）/ 失效（灰）；澄清卡片问题下方每个选项独占一行按钮（不缩字），再下面是单行输入框填其它回复，底部「取消」（空回复）/「发送」。服务端 `*.settled` 或本轮结束时未答卡片标「已失效」。澄清卡片答完后保留完整问题与完整回答；眼镜端收到请求时 chat 显示一行「请在手机上审批/澄清」，答完后同一行更新为结果。
- **模型选择**：每个智能体各自指定模型（长按卡片 →「指定大语言模型」，首项「智能体默认」= 不传 model）；chat 页顶部两行（上：模型图标 + 模型名；下：sending + 上下文 token），模型名太长截断成省略号。发出去的每一轮请求（对话、人脸同步、配对自我介绍）都带该智能体的 `model`；上游拒了就直接报错。眼镜端 home 与设置页同步显示 / 修改当前智能体的模型。
- **附件与网盘暂存**：chat 输入框上方附件按钮排（图片 / 相机 / 附件；「附件」仅在设置页「网盘暂存空间」配好飞书网盘后出现）。发送带附件时先上传飞书云盘，消息文本追加 `[附件] <文件名>|feishu:<token>`，agent 侧 `lingjindu` skill 用 `netdisk.py pull` 拉下来；手机端同时留一份本地副本（`filesDir/face_img/a<msgId>_<i>_<原名>`），聊天气泡里图片显示缩略图、其余文件显示「格式图标 文件名」，点文件行用系统默认 App 打开；删会话时副本一起删，副本字节数计入磁盘占用。
- **agent 回传媒体**：回复里解析 `[媒体]` 标记 → 飞书下载（视频同时抽首帧缩略图）→ 落库 → 删云盘文件 → 缩略图推眼镜；手机端视频/图片气泡可点开播放/放大，音频显示播放按钮（只通过编译，未实跑真实回传）。
- 人脸库以**电脑端为真源**：手机本地缓存一份；同一 Wi-Fi 下在「人脸识别模型」卡点「同步人脸库」→ 给当前 agent 发「开始人脸库同步」→ agent 起临时 HTTP 服务 → 手机带 key 上传新录入的 dirty 并拉增量（revision 定序，删除用墓碑下发）。电脑端录入用 `lingjindu` skill（`hermes/skills/lingjindu/scripts/face.py`）。
- 语音识别模型**不捆在 APK 里**，首次启动自动从 ModelScope（优先）/ HuggingFace（兜底）下载约 233MB 到应用私有目录；下完之前语音功能禁用。

---

## 凭据与密钥

| 密钥 | 存放位置 | 解锁什么 |
|------|----------|----------|
| `API_SERVER_KEY` | `%LOCALAPPDATA%\hermes\.env`（默认 profile）<br>`%LOCALAPPDATA%\hermes\profiles\<profile>\.env`（命名 profile） | 该 profile 的 `/p/<profile>/...` 全部端点 |
| `API_SERVER_PORT` / `API_SERVER_HOST` | **根 `.env`**（多路复用下只在这份生效） | HTTP 监听端口与地址 |

- **密钥永远不进 APK**：眼镜端与手机端都不硬编码任何 key；配对码由 skill 在运行时从 `.env` 读，扫完删 PNG。
- **路由按 profile 走**：`/p/<profile>/...` 只认该 profile 自己那把 key，拿别的一律 401（fail closed）。
- **轮换**：改 `.env` 里的 key 后**重新出码重扫**即可，不用卸载重装。

---

## 目录

| 路径 | 是什么 |
|------|--------|
| [`glasses/`](glasses/) | 眼镜端原生 App：`MainActivity` 页面状态机、`Temple` 镜腿手势、`Recorder` 录音+VAD、`Link` 蓝牙 server、`SilentPhoto`/`CaptureService` 拍照、`HomeScreen` 五个逻辑页（home/chat/tools/face/settings） |
| [`phone/`](phone/) | 手机端原生 App：`App.kt` 全量状态与动作、`Pages` 三页 UI、`Db` SQLite（agent/session/message/step + 本地人脸库）、`Net` HTTP、`Netdisk` 飞书网盘暂存、`FileGlyph` 附件格式图标、`ModelDownloader` 模型下载、`FaceRecognizer` 人脸识别、`ScanOverlay` 扫码 |
| [`hermes/`](hermes/) | 分发给 Hermes Agent 的 `lingjindu` skill（配对二维码 + 飞书网盘 `netdisk.py` / `gen-netdisk-qr.py` + 电脑端人脸库 `face.py` + 同步服务 `sync_server.py`）；仓库是分发源，profile 目录是运行副本 |

---

## 开发

```bash
# 眼镜端
cd glasses && env -u ANDROID_HOME ./gradlew :app:assembleDebug
# Windows 上 ANDROID_HOME 是空字符串，AGP 会拿它当路径解析 → 先 unset

# 手机端（首次需要拉一个 AAR）
cd phone && env -u ANDROID_HOME ./gradlew :app:assembleDebug
phone/fetch-deps.sh      # 拉 sherpa-onnx AAR（55MB）；模型已改为运行时下载，不再打进 APK
```

- `versionName`：眼镜端 `0.3.5` / 手机端 `0.4.7`（发版时统一）；**versionCode 只增不减**（眼镜 10 / 手机 12），否则 `adb install -r` 判降级拒装。
- 屏上版本号一律读 `BuildConfig.VERSION_NAME`，别写死字符串。
- 改 payload 格式（配对码三行文本）是**双边契约**：skill 的生成脚本与手机端 `App.kt` 的 `pair()` 必须同时改。

### CI

`.github/workflows/ci.yml` 每次 push 与 PR 都编译两端；打 `v*` tag 时构建**签名** release APK 并上传到
GitHub Release。签名密钥放在仓库 Secret 里
（`LINGJINDU_KEYSTORE_BASE64` / `LINGJINDU_STORE_PASSWORD` / `LINGJINDU_KEY_ALIAS` / `LINGJINDU_KEY_PASSWORD`）。

---

## 排障

**手机扫了码连不上**：先分清是「地址不对」还是「key 不对」——`/health` 不带 key 通、`/v1/models` 带 key 报 401 = 拿错 profile 的 key 了；两个都不通 = 地址/端口不对。手机和电脑不在同一网段、电脑防火墙挡端口、server 行写成了 `localhost` 都会导致连不上。

**手机报「不是灵津渡的配对码」**：码必须是三行，行数不对直接拒。

**眼镜一直显示「未连接」，手机却 connect 成功**：眼镜的 SDP 记录只有眼镜 App 在跑时才对手机可见 —— **眼镜 App 必须在前台**。这是「眼镜当 server」架构的固有约束。

**握手超时 / token 不匹配**：两端 token 不一致（例如眼镜重装 APK 换了新 token，手机还留着旧的）→ 用眼镜端设置页第 7 项「选择蓝牙设备配对」重新配一次，不用开 adb。

**眼镜录完没反应**：眼镜只有在「已连上手机」且「手机侧有激活的 agent」时才允许录音，否则屏上提示「需连接手机并激活智能体」。

**回包超时（`Read timed out`）**：手机/眼镜 App 与当前交互会话**共用同一个 session id**，api_server 对同一 session 串行处理；agent 单轮跑重活时后面几条就排队等到超时。已缓解：HTTP 读超时 120s → 300s，屏上显示「发送中…」。根治要靠独立 session 或 agent 侧先回占位，属产品决策。

**识别一直没结果**：模型还没下完（设置页「ASR 模型」区有进度条）；下完前语音功能是禁用的。

---

## 测试环境

项目只在下列真实设备上验证过，别的机型没测：

| 端 | 设备 | 系统 |
| --- | --- | --- |
| 眼镜 | Rokid Glasses 1 代（RV101） | Android 12 / API 31 |
| 手机 | Sony Xperia 1 V（XQ-DQ72） | Android 15 |

---

## 已知限制

- **眼镜端不联网**，所有对外请求都从手机走；眼镜与手机之间断链时眼镜只能显示本地缓存的对话。
- **眼镜屏 480×640 单绿**，无触控焦点、不能滚动，一屏约 7 行；长回复会被截断。
- **VAD 阈值依赖环境**：眼镜若有 AGC，噪底会随环境漂，表现是「越吵越难停」。只在安静房间实测过。
- **识别结果没有标点**（Paraformer 整段识别输出）。
- **眼镜上装过的应用卸不掉**（Rokid 不提供卸载接口，只能恢复出厂）——名字定了再装。
- **手机端只做 Android 11+**；语音识别模型约 233MB、人脸识别模型约 16.2MB 需要下载（语音模型首次启动自动下，人脸模型点了下载才下）。
- **人脸库要手动同步**：手机本地库 + 电脑真源（`lingjindu` skill 的 `face.py`）；同一 Wi-Fi 下在设置页点「同步人脸库」才换数据，跨网同步不了；手机端匹配阈值 0.25 比电脑端 0.275 放宽一档（抵跨端对齐差）。
- **frp 是可选的**：手机与电脑同局域网时只用内网地址即可，跨网才需要穿透。

---

## 致谢与授权

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)（k2-fsa，Apache-2.0）：端侧语音识别运行时。
- [Paraformer](https://github.com/modelscope/paraformer)（ModelScope，Apache-2.0）：中英粤语三语识别模型。
- [GhostFaceNets](https://github.com/HamadYA/GhostFaceNets)（Mohamad Alansari 等，*GhostFaceNets: Lightweight Face Recognition Model From Cheap Operations*，IEEE Access 2023，**MIT License**）：手机端人脸识别模型（`ghostface_fp32.onnx`，经 [Andes ModelZoo](https://github.com/andestech/ModelZoo) 分发，MIT）。引用格式示例：Alansari, M., Abdul Hay, O., Javed, S., Shoufan, A., & Zweiri, Y. (2023). GhostFaceNets: Lightweight Face Recognition Model From Cheap Operations. *IEEE Access*, 11, 35429–35446. doi:10.1109/ACCESS.2023.3266200
- [魔搭社区 ModelScope](https://www.modelscope.cn/)：提供模型下载托管与国内镜像，手机端识别模型的**首选下载源**。
- [Hugging Face](https://huggingface.co/)：提供模型托管，手机端识别模型的**兜底下载源**（ModelScope 不可达时自动切换）。
- [Rokid Glasses](https://global.rokid.com/)：本项目在其上做二次开发，与 Rokid 无隶属关系。
- Hermes Agent（[hermes-agent.nousresearch.com](https://hermes-agent.nousresearch.com/docs)）：本项目的对话后端。

> **非官方项目。** 与 Rokid、阿里达摩院、ModelScope 等无关，其名称为各自商标。

## License

MIT