---
name: rokid-glasses-pair
description: Pair Rokid Glasses with a Hermes profile via setup QR.
version: 1.0.0
author: xiaokuku
license: MIT
metadata:
  hermes:
    tags: [rokid, cj-dev, glasses, setup, qr, pairing]
    category: cj-dev
---

# Rokid Glasses 配对（setup QR）

> 给 Rokid Glasses 的 AIUI app（如本仓库的 灵津渡 (LINGJINDU)）生成配对二维码。
> 配套：`rokid-glasses-baremetal`（裸机 APK）·`aiui-dev`（AIUI agent 开发）·`frp-connection`（打洞）。

## When to Use

- **用**：眼镜 app 要连某个 Hermes profile（“给眼镜生成配对码”“眼镜连不上 Hermes”“重扫一次配置”）
- **不用**：写眼镜端代码（`aiui-dev` / `rokid-glasses-baremetal`）、裸机 App 联调

## 原理

眼镜端 app **不携带**服务器地址和密钥。码里是两份配置，扫一次写进眼镜的 localStorage：

```json
{"hermes": "http://<公网地址>", "key": "<API_SERVER_KEY>"}
```

- **生成端必须是跑 Hermes 的那台机器** —— 它才知道地址和 key。
- 眼镜端用 `BarcodeDetector` 解码；`takePhoto` 返回 WebP，所以还得先解 WebP（`lib/webp.js`）。
- 密钥永远不进 `.aix` 包 → **同一个包可以发给所有人**，每人自己扫自己的码。

## 步骤

### 1. 确认服务端就绪

```bash
# API server 必须开着（profile 级 .env）
grep API_SERVER <hermes-home>/profiles/<profile>/.env
```

缺这几项就先补上并重启该 profile 的 gateway：

```bash
API_SERVER_ENABLED=true
API_SERVER_HOST=127.0.0.1
API_SERVER_PORT=8642
API_SERVER_KEY=<openssl rand -hex 32>
```

公网可达靠 frp（见 `frp-connection`）。frpc 一条 `type = "tcp"` proxy 把 `127.0.0.1:8642` 转到公网端口；眼镜用 `http://<域名>:<端口>`。

### 2. 生成二维码

```bash
python <skill>/scripts/gen-setup-qr.py --url http://<域名>:<端口> --out <输出路径>
```

- `--url` 省略时读环境变量 `HERMES_BOT_URL`；再省略则用 `HERMES_BOT_HOST` + `HERMES_BOT_PORT`。
- key 自动从 profile `.env` 读 `API_SERVER_KEY`（`--profile` 指定 profile，默认 `xiaokuku`）。
- 脚本**只把 key 写进码里，不打印**。
- `--terminal` 打印 ASCII 码到终端（眼镜对着终端屏也能扫）。

### 3. 投递给用户

把生成的 PNG 用 `MEDIA:<绝对路径>` 发出去，桌面端会直接渲染成图片。附一句：

> 把眼镜对准这个二维码，进入 app 后它会自动开摄像头，再点一下镜腿（tap the temple）完成扫码。

### 4. 验证连通（可选但推荐）

```bash
curl -s -o /dev/null -w "%{http_code}\n" -H "Authorization: Bearer <key>" http://<域名>:<端口>/v1/capabilities
```

眼镜侧若报 `401` / “Key rejected”，说明码里的 key 过期了 → 重新生成（眼镜端会自动弹回扫码界面，不用重装）。

## 坑

- **码里含密钥**：生成后别把 PNG 留在磁盘上（用完删）；任何拍到这张图的人都能用你的 agent。
- **key 轮换**：改 `.env` → 重启 gateway → 重新生成码 → 眼镜重扫。眼镜端 401 会自动回到扫码界面。
- **眼镜端扫不出来**：`BarcodeDetector` 对屏幕反光/字号敏感。改成 `--terminal` 打印 ASCII 码，眼镜对着终端扫通常更稳；或把图片全屏放大。
- **同一个包多人用**：每人用自己服务器的码，app 代码不用改 —— 这是走二维码而不是写死 key 的全部意义。

## 关联

- 眼镜端 app：本仓库 `lingjindu/`
- 打包：AIUI Studio Global → Import from local folder → AIX Packaging → Package AIX → 眼镜「Glasses Settings → Developer → AIUI → Update glasses resources」
