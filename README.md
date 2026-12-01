# 灵津渡 (LINGJINDU)

> **一语过津渡，万里问灵犀**
>
> *A Word Crosses the Ford, Ten Thousand Li to Ask Your Own Agent*

[![Status](https://img.shields.io/badge/status-v0.1.0--alpha-blueviolet)]()
[![License](https://img.shields.io/badge/license-MIT-green)](./LICENSE)
[![Platform](https://img.shields.io/badge/platform-Rokid%20Glasses%20%28RV101%29-00ADD8)]()
[![Runtime](https://img.shields.io/badge/runtime-YodaOS--Sprite%20%2F%20AIUI-47848F)]()
[![Backend](https://img.shields.io/badge/backend-Hermes%20API%20server-003B57)]()
[![Tunnel](https://img.shields.io/badge/tunnel-frp%20%28frps%20%E2%86%92%20frpc%29-lightgrey)]()
[![Based on](https://img.shields.io/badge/based%20on-ShaBP%2Frokid--glasses--bots-47848F)](https://github.com/ShaBP/rokid-glasses-bots)

> 本项目早期基于 [`ShaBP/rokid-glasses-bots`](https://github.com/ShaBP/rokid-glasses-bots)
> 开发，**衷心感谢原作者及所有贡献者**。详见[致谢与授权](#致谢与授权)。

Rokid Glasses 是一副有屏眼镜，但它自己不会思考——它只是把你说的话送到别处，
再把答复显示在镜片上。中间这段路怎么走，决定了它是"一个会说话的遥控器"，
还是"你随身携带的那个 Agent"。

**灵津渡**把这段路修通了：眼镜端跑一个 Rokid AIUI 应用（`lingjindu/`），
家里那台跑着 [Hermes Agent](https://hermes-agent.nousresearch.com/) 的机器开一个
API server，两者之间用一条 frp 隧道连起来。你对眼镜说话，眼镜把语音转成文字
发给 Hermes，Hermes **流式**吐回答复，眼镜边显示边念给你听。

> 一句话：**给 Rokid Glasses 装上你自己的 Hermes Agent，说话就行。**

---

## ☰ 卷首 · 何谓灵津渡

> "津"，渡口也。古者河津要冲，皆设祠以报功。宋·苏洙《澶州灵津庙碑》记
> 熙宁十年河决，筑堤塞之毕，"名埽曰灵平，立庙曰灵津，归功于神也"。
> 《鸡肋集》亦云"济澶渊之灵津"——**津者，渡也；灵津者，济人之渡口也。**

**灵津渡 (LINGJINDU)** 是一个 Rokid Glasses 的 **AIUI 应用**，也是一条从眼镜
到你自己 Agent 的**链路**。

它不裁断是非，只做一件事：**把你的话原样送到你的 Hermes 那里，把 Hermes
的回答原样送回你的眼前。** 不夹带私货，不改写你的意图，不替你的 Agent 换脑子。

```
Rokid Glasses ──语音──▶ 灵津渡 (AIUI) ──HTTP/流式──▶ frps ──▶ frpc ──▶ Hermes API server
       ▲                                                                       │
       └──────────────── 显示 + 朗读 ◀─────────── 流式回包 ◀────────────────┘
```

眼镜本身**不联网**。请求走 Rokid 的 "Hi Rokid" 手机 App 出去（Wi-Fi 或移动数据
都行），所以你在外面、在地铁、在没有 Wi-Fi 的地方，都能叫到自己家里那个 Agent。

## 架构

```
cj-lingjindu/
├── lingjindu/          # 眼镜端 AIUI 应用（.ink 单页 + JS 库）
│   ├── app.json        # AIUI 应用清单（agentName = 灵津渡）
│   ├── AGENTS.md       # 眼镜端 Agent 自述（AIUI 运行时读）
│   ├── pages/index/    # 主页面：听、说、翻页、菜单、扫码
│   └── lib/            # listen 续听 / speak 朗读 / hermes 客户端 / 设置 / 历史 / webp 解码
├── skills/
│   └── rokid-glasses-pair/   # Hermes skill：由 Agent 生成配对二维码
├── rokid-utils/        # 版本一致性检查
└── LICENSE
```

### 组件职责

| 组件 | 跑在哪 | 干什么 |
|------|--------|--------|
| **`lingjindu/`** | Rokid Glasses (RV101, YodaOS-Sprite) | 录音 → 转文字 → 调 Hermes → 流式显示 → TTS 朗读；扫码配对 |
| **Hermes API server** | 你自己的机器 | 真正的 Agent，带着它的全部工具、记忆和 profile |
| **`skills/rokid-glasses-pair/`** | 你的 Hermes profile | 让 Agent 自己读 `.env`、自己生成配对二维码交给用户 |
| **frp 隧道** | frps 服务器 + 你机器上的 frpc | 把本机 `127.0.0.1:8642` 暴露成一个公网域名端口 |

### 数据流

```
眼镜麦克风
   │  ASR（眼镜系统自带）
   ▼
语音文本 ──► 灵津渡（拼接停顿分段）──► POST /v1/responses（stream=true）
                                          │  Authorization: Bearer <API_SERVER_KEY>
                                          ▼
                                     Hermes Agent ──► 你的工具 / 记忆 / 模型
                                          │
                                          ▼  SSE 流式分片
                                    眼镜分页显示 + TTS 朗读
```

眼镜端**不缓冲**整段答复：分片到达就显示、就念。取消（敲镜腿）会直接关闭
HTTP 流，Hermes 那边的这一轮也会停。

## 快速开始

### 1. 你的机器：开 Hermes API server

在对应 profile 的 `.env`（Windows：`%LOCALAPPDATA%\hermes\profiles\<profile>\.env`）：

```bash
API_SERVER_ENABLED=true
API_SERVER_HOST=127.0.0.1     # 只听本机，外部走 frp
API_SERVER_PORT=8642
API_SERVER_KEY=<openssl rand -hex 32>
```

重启该 profile 的 gateway。

### 2. 你的机器：frp 公网转发

`frpc.toml`：

```toml
[[proxies]]
name = "lingjindu"
type = "tcp"              # 纯 TCP 转发：眼镜发的是普通 HTTP
localIP = "127.0.0.1"
localPort = 8642
remotePort = 19000        # frps 上的公网端口
```

眼镜侧要访问的就是 `http://<你的域名>:<公网端口>`。

### 3. 装到眼镜上

1. Chrome 打开 [AIUI Studio Global](https://aiui-global.rokid.com/) → **New Agent**
   → **Import from local folder** → 选 `lingjindu/` 目录并授权访问。
2. 打开该 Agent → **Build & Review** → **AIX Packaging** → **Package AIX**。
   等左侧栏显示 **Synced**（这一步**不**会提交到 Rokid 应用商店）。
3. 眼镜主界面：**眼镜设置 → 开发者 → AIUI → 更新眼镜资源**。右下角小天线图标
   闪一下即安装完成。
4. 说 "Hi Rokid, open 灵津渡" 或敲一下镜腿。首次打开会进扫码界面 —— 继续第 4 步。

### 4. 配对（不手抄密钥）

安装 `skills/rokid-glasses-pair/` 到你的 Hermes profile，然后**直接问你的
Agent 要一个配对码**。它会读自己 profile 的 `.env`、生成二维码图片交给你。

眼镜扫一下即可。二维码里是 `{"hermes":"<url>","key":"<API_SERVER_KEY>"}`，
眼镜把它存在本地存储里。

> **密钥永远不进应用包。** 你上传给 AIUI Studio 的 `.aix` 里不含任何密钥。
> 谁拍到二维码谁就能用你的 Agent —— 只对自己的眼镜展示，看完就关掉。

## 触发方式

| 你做的 | 发生的 |
|--------|--------|
| "Hi Rokid, open 灵津渡" | 打开应用，接着上次对话开始听 |
| 说话 | 静默约 3 秒后发送（中间短停顿不影响） |
| 敲镜腿 | 立即说 / 听的过程中立即发 / 思考时取消 / 朗读时打断并说话 |
| 滑动 | 长答复翻页；回到第一页之前翻到更早的对话 |
| 滑过最后一页 | 打开**菜单** |
| 双击（Back） | 退出子菜单，或关闭应用 |

**快捷指令**：Rokid App 里可把"双指长按镜腿"设为 AI 快捷指令（Rokid App →
手势交互 → 双指交互 → 长按）。裸机层的双指长按被系统快捷指令占用，AIUI 收不到
原始按键事件，所以应用内用**单击镜腿**作为可靠入口。

**语音命令**：说 "new conversation" 开新对话、"smart mode" / "fast mode" 换模型、
"scan" 重新扫码。

## 快慢两档模型

应用请求的模型名是 `glasses`（快）或 `glasses-smart`（慢）。没有这两条路由时，
两者都用你 Agent 的默认模型。要指定，在 profile 的 `config.yaml` 加：

```yaml
platforms:
  api_server:
    model_routes:
      glasses:          # 快档：挑最快的模型
        model: <fast-model>
        provider: <provider>
      glasses-smart:    # 慢档：更谨慎的模型
        model: <smart-model>
        provider: <provider>
```

快档还会关掉模型的思考步（`reasoning_effort: "none"`），实测每条回复省约一秒。
**眼镜上短而快的模型，体验远好过聪明但慢的模型。**

## 目录

| 路径 | 是什么 |
|------|--------|
| [`lingjindu/`](lingjindu/README.md) | 眼镜端 AIUI 应用本体 |
| [`skills/rokid-glasses-pair/`](skills/rokid-glasses-pair/SKILL.md) | 让 Agent 生成配对二维码的 Hermes skill |
| [`rokid-utils/`](rokid-utils/README.md) | 版本号一致性检查 |

## 开发

```bash
# 检查应用定义
npx @yodaos-pkg/aix-cli show .

# 打包
npx @yodaos-pkg/aix-cli pack . -o ../lingjindu.aix

# Rokid 官方网页模拟器（无麦克风、无摄像头、连不上你的服务器，只看布局和按键）
npx @yodaos-pkg/aix-cli preview --dev .

# 版本号三处同步：app.json / lib/version.js / AGENTS.md
python rokid-utils/check-versions.py
```

**改完要重新导入**：AIUI Studio 的 **⋯ → Import from local folder**（Studio 打包的是
它自己那份副本，不是你的目录，改完必须重新导入）→ **Build & Review → AIX
Packaging → Repackage AIX** → 眼镜上 **更新眼镜资源**。**千万别用 Overwrite
local files**，那会把 Studio 的旧副本盖回你的目录。

## 排障

**`hyper: Error(BodyWrite … send failed status=100002)` 或 `IncompleteMessage`：**
请求根本没到服务器。按顺序查：

1. 手机上的 **Hi Rokid App 开着**（最好在前台），眼镜已连接。后台会被系统挂起。
2. **服务器醒着**，frp 隧道在（`frpc status`）。
3. 二维码里的公网 URL 还是当前那个。

**"Key rejected"**：服务器侧密钥变了。重新出码、重新扫。

**眼镜上还是旧版本**：打包前先重新导入目录（见上）。

## 已知限制

- **开发者构建**：上 Rokid 应用商店需要 Rokid 审核 + 域名白名单，自建服务器
  给不了。
- 部分行为依赖 Rokid 运行时，只在模拟器或 mock 下验过，见
  [`lingjindu/README.md`](lingjindu/README.md#not-yet-verified-on-the-glasses)。
- 眼镜上的应用**无法卸载**（Rokid 没提供卸载，只能恢复出厂），所以名字想好了再装。

## 致谢与授权

### 上游项目

本项目**早期基于** [`ShaBP/rokid-glasses-bots`](https://github.com/ShaBP/rokid-glasses-bots)
（MIT 许可）开发，并**衷心感谢原作者及所有贡献者**。

- 上游项目：<https://github.com/ShaBP/rokid-glasses-bots>
- 原仓库同时包含 Hermes Bot、Claude Bot、WhatsApp Bot 三套应用；本项目在其基础上
  **只保留并深度改造了 Hermes 那一套**，删除了 Claude Bot、WhatsApp Bot 及其
  桥接服务与配套脚本
- 本项目新增/重写的内容包括：Windows 版工具链、frp 隧道方案、
  `rokid-glasses-pair` 配对二维码 skill、以及「灵津渡」品牌化的应用与文档

> 上游项目的著作权归原作者所有。本仓库保留上游的完整 git 历史
> （`git log` 可追溯），MIT 许可协议一并沿用（见 [LICENSE](LICENSE)）。

WebP 解码来自 [WebPJS](https://github.com/chaspellen/webp.js)（MIT）。

> **非官方项目。** 与 Rokid、Nous Research 无关，其名称为各自商标，详见
> [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。MIT 许可
> ([LICENSE](LICENSE))。

## License

MIT
