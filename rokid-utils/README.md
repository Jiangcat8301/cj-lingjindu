# rokid-utils

Small helpers for the Hermes Bot AIUI app. Run them on the machine that hosts
the Hermes API server.

| Script | What it does |
|---|---|
| `hermes-bot-qr.py [--terminal]` | Shows the Hermes Bot setup QR code: your Hermes API URL and your Hermes `API_SERVER_KEY`. Writes a PNG by default; `--terminal` prints the code instead. |
| `check-versions.py` | Checks each app's `app.json` version matches the version shown on the glasses (`lib/version.js`) and `AGENTS.md`. |

The QR script needs the `qrcode` module (`pip install qrcode`).
**The QR code contains your key**: show it only to your glasses and close it
afterwards.

Settings are environment variables:

| Variable | Meaning |
|---|---|
| `HERMES_ENV` | Path to the `.env` holding `API_SERVER_KEY`. |
| `HERMES_HOME` | Hermes home folder (default `%LOCALAPPDATA%\hermes`). |
| `HERMES_PROFILE` | Profile whose `.env` to read (default `xiaokuku`). |
| `HERMES_BOT_URL` | Full URL of the Hermes API server; overrides host/port. |
| `HERMES_BOT_HOST` / `HERMES_BOT_PORT` | Host and port of the URL (default `ylpb360.com:19000`). |
| `HERMES_BOT_QR` | Output PNG path (default `hermes-bot-qr.png`). |

Example (Windows, from the repository root):

```powershell
$env:HERMES_BOT_URL = "http://ylpb360.com:19000"
python rokid-utils/hermes-bot-qr.py
```

The upstream project's `hermes-bot-qr` and `check-versions` scripts are
zsh/macOS-only and were replaced by the Python versions above.
