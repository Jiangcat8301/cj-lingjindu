# Rokid Glasses: Hermes Bot

An AIUI agent for **Rokid Glasses** that lets you talk to your own
[Hermes Agent](https://hermes-agent.nousresearch.com/) hands-free, by voice
and the temple touchpad. Ask by voice; the reply streams onto the display and
is read aloud.

This is a trimmed fork of the upstream project
[`ShaBP/rokid-glasses-bots`](https://github.com/ShaBP/rokid-glasses-bots)
(MIT), which also ships Claude Bot and WhatsApp Bot. Only the Hermes app is
kept here.

```
Rokid Glasses ──Bluetooth──▶ Hi Rokid app on your phone ──internet──▶ your server
                                                                       └─ Hermes Agent API
```

The server side is reached over plain HTTP through an frp tunnel
(`frpc` on the server → `frps` → `ylpb360.com:<port>`), so the glasses work
both on Wi-Fi and through the phone's mobile connection.

> **Unofficial.** This project is not made by or affiliated with Rokid or Nous
> Research; their names are their trademarks (see
> [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)). It is a developer build,
> not a store app. MIT licensed ([LICENSE](LICENSE)).

## What you need

**Glasses and phone**

- **Rokid Glasses** (the AI glasses with a display, running YodaOS-Sprite).
  Developed and tested on the RV101 model; other models may need tweaks to
  key handling and text size.
- The **Hi Rokid** app on your phone (iOS or Android), signed in and paired
  with the glasses. It is what carries the glasses' requests out over the
  phone's data connection when the glasses have no Wi-Fi.

**To install the app**

- A **Rokid account** with access to **AIUI Studio Global**
  (<https://aiui-global.rokid.com/>), used in **Google Chrome** (it reads
  the app folder from your disk).
- No cable: apps go to the glasses through AIUI Studio and the Hi Rokid app.
  (The `aix install` command needs Rokid's separate development cable; the
  charging cable carries no data.)

**On your server** (the machine running Hermes)

- **Hermes Agent** running, with its API server turned on.
- **frp**: `frpc` on the server forwarding a public port to the local Hermes
  API server.
- **Python 3** with the `qrcode` module (`pip install qrcode`) for the setup
  QR code.
- The server must be **on and awake** when you use the glasses.

## Install, step by step

0. **Get the code**:

   ```bash
   git clone https://github.com/ShaBP/rokid-glasses-bots
   cd rokid-glasses-bots
   ```

1. **Set up the server side**: see [hermes-bot/README.md](hermes-bot/README.md#set-up-your-server).
2. **Put the app on the glasses**:
   1. In Chrome, open AIUI Studio Global → **New Agent** → **Import from
      local folder** → choose the `hermes-bot` folder and allow access.
   2. Open the agent → **Build & Review** → **AIX Packaging** → **Package
      AIX**. Wait until the agent shows **Synced** in the left sidebar. This
      does not submit anything to Rokid's store.
   3. On the glasses' main view: **Glasses Settings → Developer → AIUI →
      Update glasses resources**. A small antenna icon flashes in the bottom
      right; the app is then installed. (If there's no **Developer** entry,
      check Rokid's AIUI docs for turning on developer options for your
      model.)
3. **Connect it:** say "Hi Rokid, open Hermes Bot" or tap the temple. The
   first time it opens the QR scanner. On the server run
   `python rokid-utils/hermes-bot-qr.py`, look at the code on the screen and
   tap the temple.

**Updating the app:** in AIUI Studio, open the agent's **⋯** menu → **Import
from local folder** (Studio packages its own stored copy, not your folder, so
re-import after every change) → **Build & Review → AIX Packaging →
Repackage AIX**, then **Update glasses resources** on the glasses. The app
shows its version in small text, so you can check the update arrived. Never
use **Overwrite local files**: it copies Studio's old copy over yours.

## The key

One secret key:

| Key | Where it lives | What it unlocks |
|---|---|---|
| Hermes `API_SERVER_KEY` | the server's `.hermes` profile `.env` | Your Hermes agent with **all its tools**, including running terminal commands on that machine. |

How the key is handled:

- **The key never goes into the app package.** You hand it to the glasses
  once by scanning a QR code; the glasses keep it in their local storage.
  Packages you upload to AIUI Studio contain no keys.
- Anyone who can photograph the QR code gets the key. Show it only to your
  glasses and close it afterwards.
- **Rotating the key:** put a new `API_SERVER_KEY` in the profile `.env`,
  restart that profile's gateway, then show the new QR and say "scan".

## Repository layout

| Folder | What |
|---|---|
| [`hermes-bot/`](hermes-bot/README.md) | The Hermes Bot app (AIUI agent). |
| [`rokid-utils/`](rokid-utils/README.md) | Setup QR code and a version check. |

## Troubleshooting

**`hyper: Error(BodyWrite … send failed status=100002)` or
`IncompleteMessage` on the glasses:** the request never reached the server.
Check, retrying after each:

1. The **Hi Rokid app is open** on the phone, ideally in the foreground, with
   the glasses connected. Phones pause it in the background.
2. The **server is awake** and the frp tunnel is up (`frpc status`).
3. The public URL in the QR code is still the current one.

**"Key rejected":** the key changed on the server. Show the QR again and scan.

**The app on the glasses is an old version:** re-import the folder in AIUI
Studio before repackaging (see Updating above).

## Known limits

- Developer builds only: publishing to Rokid's Agent Store needs Rokid's
  review and a registered list of request domains, which a self-hosted server
  can't provide.
- Some behaviour depends on Rokid's runtime and was only tested in a
  simulator or with mocks; the app's README lists what is unverified.
- Installed apps can't be removed from the glasses (Rokid offers no
  uninstall short of a reset), so pick the agent name you want to keep.
