# rokid-utils

Small helpers for the 灵津渡 (LINGJINDU) AIUI app.

## check-versions.py

Checks that the app's `app.json` version matches the version shown on the
glasses (`lib/version.js`) and the version stated in `AGENTS.md`.

```bash
python rokid-utils/check-versions.py
```

Exits `0` when everything matches, `1` otherwise. Bump all three together
when you cut a release.

The setup QR code is **not** generated here — it is produced by the
`rokid-glasses-pair` Hermes skill, so no secret ever lives in this
repository.
