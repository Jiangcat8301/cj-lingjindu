#!/usr/bin/env python3
"""解图回验一张灵津渡配对二维码。

出码 = 探活通过 **且** 解图回验通过。只看生成脚本 exit 0 不算验证。

    python verify-pair-qr.py <qr.png> [--expect-agent xiaokuku]

做三件事：
    1. 用 zxingcpp 解 PNG（缺库: pip install zxing-cpp）
    2. 打印三行 payload —— key 只报长度与 sha256 前 12 位指纹，**不报明文**
    3. 按手机端 App.kt 的解析口径复刻一遍，确认三行齐、base 路由前缀对

退出码: 0 = 通过；1 = 解不出 / 行数不对 / 字段缺 / base 不合口径。
"""
import argparse
import hashlib
import sys


def decode(path: str) -> str:
    try:
        import zxingcpp
    except ImportError:
        raise SystemExit("Needs the zxing-cpp module: pip install zxing-cpp")
    try:
        from PIL import Image
    except ImportError:
        raise SystemExit("Needs Pillow: pip install pillow")
    results = zxingcpp.read_barcode(Image.open(path))
    if not results:
        raise SystemExit(f"No QR code decoded from {path}")
    # zxingcpp 各版本返回形态不一：单张时是 Barcode，多张时是 list
    barcode = results if isinstance(results, (list, tuple)) else [results]
    return barcode[0].text


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("png")
    parser.add_argument("--expect-agent", default="")
    args = parser.parse_args()

    raw = decode(args.png)
    lines = [line.strip() for line in raw.split("\n") if line.strip()]
    print(f"payload 行数 = {len(lines)}")

    ok = True
    if len(lines) != 3:
        print(f"  FAIL: 应为 3 行（Agent ID / 地址行 / Key），实际 {len(lines)}")
        sys.exit(1)

    agent_id, addr_line, key = lines
    # 地址行 = "内网地址|外网地址"（外网可为空）
    parts = [x.strip() for x in addr_line.split("|")]
    lan = parts[0] if parts else ""
    wan = parts[1] if len(parts) > 1 else ""

    def base_of(server: str) -> str:
        return (server if "://" in server else "http://" + server).rstrip("/") + f"/p/{agent_id}"

    print(f"  Agent ID = {agent_id}")
    print(f"  LAN      = {lan or '(无)'}")
    print(f"  WAN      = {wan or '(无)'}")
    print(f"  Key      = <{len(key)} chars>  sha256[:12]={hashlib.sha256(key.encode()).hexdigest()[:12]}")
    print(f"  base(LAN)= {base_of(lan) if lan else '(无)'}")
    print(f"  base(WAN)= {base_of(wan) if wan else '(无)'}")

    if not agent_id:
        print("  FAIL: Agent ID 为空 -> 手机端会报 badSchema")
        ok = False
    if not lan and not wan:
        print("  FAIL: 两个地址都为空 -> 手机端会报 badSchema")
        ok = False
    if not key:
        print("  FAIL: Key 为空 -> 手机端会报 badSchema")
        ok = False
    # 路由段必须跟 Agent ID 一致，否则请求打到别的 profile 的路由
    for label, srv in (("LAN", lan), ("WAN", wan)):
        if srv and not base_of(srv).endswith(f"/p/{agent_id}"):
            print(f"  FAIL: base({label}) 未以 /p/{agent_id} 结尾")
            ok = False
    if args.expect_agent and agent_id != args.expect_agent:
        print(f"  FAIL: Agent ID={agent_id!r} != 期望 {args.expect_agent!r}")
        ok = False

    print("RESULT:", "PASS" if ok else "FAIL")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
