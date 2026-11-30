#!/usr/bin/env python3
"""Shows the Hermes Bot setup QR code: your Hermes API URL plus your Hermes
API_SERVER_KEY. Open Hermes Bot on the glasses (it opens the scanner the first
time, or say "scan"), look at the code, tap.

    python rokid-utils/hermes-bot-qr.py            # write a PNG and print its path
    python rokid-utils/hermes-bot-qr.py --terminal  # print the code in the terminal

The QR holds the key: anyone who can photograph it can use your Hermes agent.
Show it only to your glasses, and close it afterwards.

Settings (environment variables):
    HERMES_ENV       path to the .env holding API_SERVER_KEY
    HERMES_HOME      Hermes home folder (default: %LOCALAPPDATA%/hermes)
    HERMES_PROFILE   profile whose .env to read (default: xiaokuku)
    HERMES_BOT_URL   full URL; overrides the default
    HERMES_BOT_PORT  port of a plain http://host:port URL (default 19000)
"""
import os
import sys
from pathlib import Path

DEFAULT_URL = "http://ylpb360.com:19000"


def find_env() -> Path:
    """The .env that holds API_SERVER_KEY."""
    explicit = os.environ.get("HERMES_ENV")
    if explicit:
        return Path(explicit)
    home = Path(
        os.environ.get("HERMES_HOME")
        or Path(os.environ["LOCALAPPDATA"]) / "hermes"
    )
    profile = os.environ.get("HERMES_PROFILE", "xiaokuku")
    for candidate in (
        home / ".env",
        home / "profiles" / profile / ".env",
        Path.home() / ".hermes" / ".env",
    ):
        if candidate.is_file():
            return candidate
    raise SystemExit(
        "No .env found. Set HERMES_ENV to the file that has API_SERVER_KEY."
    )


def read_key(env_file: Path) -> str:
    for line in env_file.read_text(encoding="utf-8", errors="replace").splitlines():
        if line.startswith("API_SERVER_KEY="):
            key = line.split("=", 1)[1].strip().strip("\"'")
            if key:
                return key
    raise SystemExit(f"No API_SERVER_KEY in {env_file}")


def main() -> None:
    url = os.environ.get("HERMES_BOT_URL", "").strip().rstrip("/")
    if not url:
        host = os.environ.get("HERMES_BOT_HOST", "ylpb360.com")
        url = f"http://{host}:{os.environ.get('HERMES_BOT_PORT', '19000')}"

    key = read_key(find_env())

    payload = '{"hermes": "%s", "key": "%s"}' % (url, key)

    try:
        import qrcode
    except ImportError:
        raise SystemExit("Needs the qrcode module: pip install qrcode")

    if "--terminal" in sys.argv:
        qr = qrcode.QRCode(border=1)
        qr.add_data(payload)
        qr.print_ascii(invert=True)
        print(f"\n{url}")
        return

    out = Path(os.environ.get("HERMES_BOT_QR", "hermes-bot-qr.png")).resolve()
    img = qrcode.make(payload)
    img.save(out)
    print(f"QR written to {out} ({out.stat().st_size} bytes)")
    print(f"URL: {url}")
    print("Close it after the glasses have scanned it.")


if __name__ == "__main__":
    main()
