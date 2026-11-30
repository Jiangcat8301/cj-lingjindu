#!/usr/bin/env python3
"""Generates the Rokid Glasses setup QR code: the Hermes API URL plus the
profile's API_SERVER_KEY.

    python gen-setup-qr.py --url http://ylpb360.com:19000 --out qr.png
    python gen-setup-qr.py --url http://ylpb360.com:19000 --terminal

The key is written into the QR payload but never printed.

Options / environment:
    --url        Hermes API URL (default: $HERMES_BOT_URL)
    --host/--port  or $HERMES_BOT_HOST / $HERMES_BOT_PORT
    --profile    Hermes profile whose .env to read (default: $HERMES_PROFILE or xiaokuku)
    --env        explicit path to the .env file
    --out        output PNG path (default: hermes-setup-qr.png)
    --terminal   print an ASCII QR instead of writing a PNG
"""
import argparse
import json
import os
import sys
from pathlib import Path


def find_env(explicit: str | None, profile: str) -> Path:
    if explicit:
        return Path(explicit)
    home = Path(os.environ.get("HERMES_HOME") or Path(os.environ["LOCALAPPDATA"]) / "hermes")
    candidates = [
        home / "profiles" / profile / ".env",
        home / ".env",
        Path.home() / ".hermes" / ".env",
    ]
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    raise SystemExit("No .env found; pass --env or set HERMES_HOME.")


def read_key(env_file: Path) -> str:
    for line in env_file.read_text(encoding="utf-8", errors="replace").splitlines():
        if line.startswith("API_SERVER_KEY="):
            key = line.split("=", 1)[1].strip().strip("\"'")
            if key:
                return key
    raise SystemExit(f"No API_SERVER_KEY in {env_file}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--url")
    parser.add_argument("--host")
    parser.add_argument("--port")
    parser.add_argument("--profile")
    parser.add_argument("--env")
    parser.add_argument("--out", default="hermes-setup-qr.png")
    parser.add_argument("--terminal", action="store_true")
    args = parser.parse_args()

    url = (args.url or os.environ.get("HERMES_BOT_URL", "")).strip().rstrip("/")
    if not url:
        host = args.host or os.environ.get("HERMES_BOT_HOST", "ylpb360.com")
        port = args.port or os.environ.get("HERMES_BOT_PORT", "19000")
        url = f"http://{host}:{port}"
    if not url.startswith(("http://", "https://")):
        raise SystemExit(f"--url must start with http:// or https:// (got {url!r})")

    profile = args.profile or os.environ.get("HERMES_PROFILE", "xiaokuku")
    key = read_key(find_env(args.env, profile))

    payload = json.dumps({"hermes": url, "key": key}, ensure_ascii=False)

    try:
        import qrcode
    except ImportError:
        raise SystemExit("Needs the qrcode module: pip install qrcode")

    if args.terminal:
        qr = qrcode.QRCode(border=1)
        qr.add_data(payload)
        qr.print_ascii(invert=True)
        print(f"\n{url}")
        return

    out = Path(args.out).resolve()
    out.parent.mkdir(parents=True, exist_ok=True)
    qrcode.make(payload).save(out)
    print(f"QR written to {out} ({out.stat().st_size} bytes)")
    print(f"URL: {url}")
    print("Delete the file after the glasses have scanned it (it contains the key).")


if __name__ == "__main__":
    main()
