#!/usr/bin/env python3
"""生成灵津渡「网盘授权码」二维码（第一版只支持飞书网盘）。

二维码 payload（单行，| 分隔）:
    LJD-NETDISK:1|feishu|<app_id>|<app_secret>

凭据从当前 Hermes profile 的 .env 读 FEISHU_APP_ID / FEISHU_APP_SECRET。
没有配置就报错退出（不生成空码）。默认 profile 用根 .env。

用法:
    python gen-netdisk-qr.py                         # 默认平台 feishu，写到缓存目录
    python gen-netdisk-qr.py --out D:/x/y.png
    python gen-netdisk-qr.py --terminal               # 终端 ASCII 码（调试用）
    python gen-netdisk-qr.py --platform baidu         # 暂不支持
"""
import argparse
import os
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import netdisk  # noqa: E402

SUPPORTED = ("feishu",)


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("--platform", default="feishu")
    p.add_argument("--profile", default=os.environ.get("HERMES_SESSION_PROFILE", ""))
    p.add_argument("--env")
    p.add_argument("--out", default="")
    p.add_argument("--terminal", action="store_true")
    a = p.parse_args()
    plat = a.platform.strip().lower()
    if plat not in SUPPORTED:
        raise SystemExit(f"暂不支持：{plat}（第一版只支持 feishu）")

    profile = (a.profile or "").strip() or "default"
    creds = netdisk.read_creds(profile, a.env, plat)
    if not creds:
        raise SystemExit(f"未配置 {plat} 网盘凭据（profile {profile} 的 .env 缺 FEISHU_APP_ID / FEISHU_APP_SECRET）")
    app_id, app_secret = creds
    payload = f"LJD-NETDISK:1|{plat}|{app_id}|{app_secret}"

    try:
        import qrcode
    except ImportError:
        raise SystemExit("Needs the qrcode module: pip install qrcode")

    if a.terminal:
        qr = qrcode.QRCode(border=1)
        qr.add_data(payload)
        qr.print_ascii(invert=True)
        print(f"\nplatform {plat}\napp_id {app_id}")
        return

    out = a.out or str(Path(os.environ.get("TEMP", "/tmp")) / "lingjindu-netdisk-qr.png")
    out_p = Path(out).expanduser().resolve()
    out_p.parent.mkdir(parents=True, exist_ok=True)
    qrcode.make(payload).save(out_p)
    print(f"QR written to {out_p} ({out_p.stat().st_size} bytes)")
    print(f"platform {plat}")
    print(f"app_id {app_id}")
    print("用手机灵津渡 App：设置 → 网盘暂存空间 → 扫码授权，扫完删掉这个 PNG。")


if __name__ == "__main__":
    main()
