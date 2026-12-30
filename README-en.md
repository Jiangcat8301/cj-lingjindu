# 灵津渡 (LINGJINDU)

> **一语过津渡，万里问灵犀**
>
> *Words cross the glasses, ten thousand miles to reach your own Hermes agent*

[![Status](https://img.shields.io/badge/status-v0.6.0--alpha-blueviolet)]()
[![License](https://img.shields.io/badge/license-MIT-green)]()
[![Platform](https://img.shields.io/badge/platform-Android%2011%2B%20%7C%20Rokid%20Glasses-lightgrey)]()
[![Runtime](https://img.shields.io/badge/runtime-Kotlin%20%2B%20Jetpack%20Compose-47848F)]()
[![ASR](https://img.shields.io/badge/ASR-sherpa--onnx%20%2B%20Paraformer%20%28local%29-00ADD8)]()
[![Backend](https://img.shields.io/badge/backend-Hermes%20API%20server-003B57)]()

[中文](./README.md) | **English**

Rokid Glasses has no network of its own and leans heavily on Rokid's official phone app, communicating through
CXR-L/S or AIUI. Giving a voice command to your own Hermes agent at home has to travel through several system
paths, and the glasses-side button interaction is heavily constrained. This project exists to solve exactly that.

**Lingjindu** collapses the whole thing into two native apps plus one local Bluetooth link: tap the temple on the
glasses to speak, the phone transcribes it locally, hands it to the machine running your Hermes Agent, and pushes
the reply back onto the lens. No Rokid SDK, no AIUI, no GMS.

> 🚀 **[v0.6.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.0) is out** — 2026-12-18. See [CHANGELOG](./CHANGELOG-en.md).
>
> Highlights: **approval / clarify cards** in the phone chat (approval: 4 buttons Once / This session / Always / Deny;
> clarify: one full-width row per option plus a custom input; the glasses only show "approve / clarify on the phone" and
> mirror the result); **phone switches agent / session and the glasses follow immediately** (new protocol frame 29 `AGENT_CHANGED`);
> **glasses home shows charging immediately** (event-driven battery); phone chat auto-scrolls to new messages and the
> glasses no longer get yanked to chat; `run.failed` errors are no longer swallowed; switching model mid-run drops the
> in-flight request; a stopped turn's step row now reads "Cancelled".
> Current `versionName` / `versionCode`: glasses `0.5.10` / 13, phone `0.6.2` / 17 (the download table and checksums below are for the v0.6.0 release package; unreleased, no protocol change).
>
> | Artifact | Platform | Size | SHA-256 | Download |
> | --- | --- | --- | --- | --- |
> | Glasses app | Rokid Glasses (Android 12 / API 31+) | 18.7 MB | `aa1f26b39d1b3d9f8512084ff176a05f101cc76bfb1ce9b296509e53aa52f140` | [download](https://github.com/Jiangcat8301/cj-lingjindu/releases/download/v0.6.0/lingjindu-glasses-v0.6.0.apk) |
> | Phone app | Android 11+ (arm64-v8a) | 95.9 MB | `1774ffe380627bb618e0d8d91ed15797c31ac90935b342e9de1c2a2b78cb4465` | [download](https://github.com/Jiangcat8301/cj-lingjindu/releases/download/v0.6.0/lingjindu-phone-v0.6.0.apk) |
>
> Both APKs are signed with the **same key** (30-year validity) — download and install, no signing setup needed.
> v0.5.7 is still at [releases/tag/v0.5.7](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.5.7),
> v0.4.7 is still at [releases/tag/v0.4.7](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.4.7),
> v0.2.0 at [releases/tag/v0.2.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.2.0),
> v0.1.4 at [releases/tag/v0.1.4](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.4),
> v0.1.3 at [releases/tag/v0.1.3](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.3),
> v0.1.1 at [releases/tag/v0.1.1](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.1),
> v0.1.0 at [releases/tag/v0.1.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.0).

> In one line: **the glasses are input and output, the phone is the hub, your Hermes agent is the brain.**

> 👥 **Multiple profiles, switchable on the fly**: one phone can bind several Hermes profiles at once (each with its
> own API key, LAN/WAN address and alias) without interfering with each other. Long-press a card on the Agents page
> to switch the active profile, or switch straight from the glasses under *Settings → current agent* — no re-scanning
> a QR code and no re-pairing the glasses.

---

## 📸 Screenshots

### Glasses app

<div align="center">
<img src="screenshots/glasses-app.png" width="240" alt="Glasses app in the real world">
<img src="screenshots/glasses-home.png" width="240" alt="Glasses home page">
<img src="screenshots/glasses-chat.png" width="240" alt="Glasses chat page">
<img src="screenshots/glasses-settings.png" width="240" alt="Glasses settings page">
</div>

| app | home | chat | settings |
|---|---|---|---|
| The real view through the lenses | Connection state, current agent, current model, last exchange; on-device battery (bolt while charging) and phone cellular signal bars top right | What you said right-aligned, what the agent said left-aligned, swipe to page; image thumbnails, other files as "format icon + filename" | Start new session / choose session / current agent / current model / auto-stop / keep screen on / pairing |

> The glasses app also has a **tools** page (centred list with pseudo-3D scaling, first tool 「人脸识别或录入」) and a **face** page (static focus frame, no preview; returns to chat after shooting).

### Phone app

<div align="center">
<img src="screenshots/phone-agents.png" width="240" alt="Phone agents page">
<img src="screenshots/phone-chat.png" width="240" alt="Phone chat page">
<img src="screenshots/phone-settings.png" width="240" alt="Phone settings page">
</div>

| agents | chat | settings |
|---|---|---|
| **Multi-profile**: bound agent, LAN/WAN endpoints, API key, a per-agent LLM choice (long-press to switch / choose model / edit / clear cache / delete) | Tap the centre button to open the bottom **text input panel** (6-line box, auto-saved draft; attachment bar above it: photo / camera / file); hold it to record and send, swipe up to confirm, swipe down to cancel; the top bar switches agents and opens model selection, two rows (current model + context tokens); process steps fold/unfold; message text is selectable; "Recognize" takes a glasses photo / camera shot / gallery image to identify faces; attachment messages show a thumbnail or a "format icon + filename" row, tapping the file opens the local copy in the system app | Agent connection mode (auto / LAN only / WAN only), display preferences, glasses device and pairing, recognition model download, face library and sync, **cloud staging (Feishu QR auth)**, data cleanup |

> Device addresses and the API key have been masked in the screenshots.

---

## ☰ Preface · What Lingjindu Means

In the first year of Yuanfeng (1080) of the Song dynasty, the flood at Chanzhou was finally tamed and an imperial
edict raised the Lingjin Temple, with Sun Zhu writing the stele — *"澶州河平，作灵津庙，诏洙为之碑"*
(*History of Song, Biographies 80*). **Lingjin** means a ford under divine protection: a crossing that lets those
who need to pass actually get across.

**Lingjindu (LINGJINDU)** is a pair of native apps for Rokid Glasses: **the glasses app records your voice, the
phone app does recognition and dispatch, and each device handles the half it is good at, stitched together by a
self-built Bluetooth link.**

It does not judge right from wrong, does not host a model, does not parse anything on the network. It does exactly
one thing: **turn "speak to your glasses" into "ask your own agent".**

```
   ┌──────────────── Rokid Glasses（no network / 480×640 mono-green display）──────┐
   │  temple tap ──► 8ch AudioRecord ──► local VAD（noise floor +12dB / 2s silence）│
   │                                     │ stereo WAV                             │
   └──────────────────────┬──────────────┘                                       │
                          │ self-built RFCOMM SPP（UUID 4b1f3a8e-…）proto v3      │
   ┌──────────────────────┴──────────────┐                                       │
   │  Android phone                        │                                       │
   │  local ASR（sherpa-onnx + Paraformer）│                                       │
   │  → text → HTTP → Hermes API server    │                                       │
   │  ← reply text ────────────────────────┘                                       │
   └──────────────────────┬──────────────┘                                       │
                          │ HTTP(S)  http://<LAN|WAN>:<port>/p/<profile>            │
                          │         Bearer <API_SERVER_KEY>                       │
   ┌──────────────────────┴──────────────┐                                       │
   │  the machine running your Hermes Agent（API server + optional frp）           │
   └─────────────────────────────────────────┘
```

**Read the path in three separate segments**: glasses ↔ phone is **local and offline** (Bluetooth; recognition
happens on the phone); phone → agent **goes over the network** (HTTP, to the machine running Hermes). Don't mix
them up when debugging.

---

## Architecture

```
cj-lingjindu/
├── glasses/           # Glasses app (Kotlin + Compose, package …lingjindu.rokid)
├── phone/             # Phone app (Kotlin + Compose, package …lingjindu.mobile)
└── hermes/            # Things distributed to the Hermes Agent (a skill), not part of the app build
```

### Component responsibilities

| Component | Runs on | What it does |
|------|--------|--------|
| **Glasses app** | Rokid Glasses | Record voice, run VAD, push WAV to the phone, display replies and history on the lens; takes silent photos (CameraX, initiated by the phone or from the glasses tools → face page) and shows face recognition results; understands exactly 4 temple gestures |
| **Phone app** | Android phone (Android 11+) | Bluetooth client, local ASR and local face recognition (with an on-phone face library cache), stores sessions and messages, manages the Hermes agent list and addresses; parses and executes the **local commands** coming from the glasses (a "command" prefix: switch agent / new session / face recognition, with pinyin tolerance) — a hit runs locally and is never sent to the api server |
| **Hermes API server** | the computer at home | The actual brain: receive messages, run the agent, reply |
| **lingjindu skill** | Hermes Agent side | Reads the key from the local `.env` to generate the three-line pairing code; PC-side face library enrolment; starts a temporary HTTP server on 「开始人脸库同步」 so the phone can pull/push the face library |

### Data flow (one complete question)

```
temple tap → record (VAD auto-stops) → WAV frame
   → phone receives → local Paraformer recognition → text
   → starts with "command"? ── yes → run locally (switch agent / new session / face recognition); never sent to the api server
                          └─ no ↓
   → the instruction itself goes back to the glasses first (right-aligned bubble, so you immediately see "that's what I said")
   → text stored in the DB + HTTP sent to the Hermes agent
   → agent reply → back to the glasses (left-aligned bubble) + stored
```

### Glasses ↔ phone frame protocol (proto v3)

Frame = `[4B len][1B type][4B requestId][payload]`, symmetric on both ends (`glasses/…/Proto.kt` and
`phone/…/Proto.kt` each carry a copy).

| type | Direction | Payload |
|------|------|------|
| 1 HELLO / 2 HELLO_ACK | phone→glasses / glasses→phone | Handshake: version, device name, pairing token (issued by the glasses on first pairing); HELLO also carries `model` (the active agent's model, empty = agent default) |
| 3 WAV | glasses→phone | 44-byte WAV header + interleaved ch0/ch1 PCM |
| 4 TEXT / 5 TEXT_ME | phone→glasses | `{"id":message id,"t":text,"ts":ms}`; TEXT_ME is what you said and also carries `files` (non-image attachment file names) |
| 6 HISTORY_REQ / 7 HISTORY | glasses↔phone | Page back through older history (20 per page, cursor = message table auto-increment id); each row is a 7-tuple (7th = files array) |
| 8/9 AGENT_LIST | glasses→phone / phone→glasses | The glasses settings page asks "which agents are registered on the phone" |
| 10 SET_AGENT | glasses→phone | Switch the current agent |
| 11 UNPAIR | glasses→phone | Cancel pairing; both sides drop the token |
| 12/13 SESSION_LIST | glasses↔phone | The glasses settings page lists the 10 most recent sessions |
| 14 SET_SESSION | glasses→phone | Switch session (empty id = start a new one) |
| 15/16 PAIR_REQ / PAIR_ACK | glasses→phone / phone→glasses | Pairing invite channel (separate UUID), exchanges the pairing credential once |
| 17 PROGRESS | phone→glasses | `{phase}` = thinking / tool / replying / idle (progress phase line) |
| 18 TAKE_PHOTO | phone→glasses | Asks the glasses to take a silent photo (requestId assigned by the phone) |
| 19 PHOTO | glasses→phone | The captured JPEG bytes (same requestId) |
| 20 IMAGE | phone→glasses | `{id, ts, img, kind}` base64 grayscale thumbnail, rendered in the glasses chat (kind=video overlays a play triangle) |
| 21 FACE | phone→glasses | `{id, result}` face recognition result (`face.match\|name` / `face.unknown` / `face.noface` / `face.error\|reason`), attached to the image message; HISTORY rows carry it as the 6th field |
| 22 MODEL_LIST_REQ | glasses→phone | The glasses "current model" page asks for the active agent's model list |
| 23 MODEL_LIST | phone→glasses | `{models:[...], current:"..."}` (current empty = agent default) |
| 24 SET_MODEL | glasses→phone | `{model}` sets the active agent's model (empty = agent default) |
| 25 DEL_MSG | phone→glasses | `{id}` asks the glasses to drop that message row (thumbnail too); sent when the phone deletes a message or discards an unrecognised face |
| 26 SIGNAL | phone→glasses | `{level:0..4}` phone cellular signal bars (pushed immediately on connect, then every 15s) |
| 27 NOTICE | phone→glasses | the text of the error notice card (centered overlay on the glasses, auto-dismisses after 3s or closes on a double tap) |
| 28 SESSION_CHANGED | phone→glasses | the current session changed (session picked in the list / new session / current session deleted / glasses local command "new session") → the glasses clear the chat window and reload the history |
| 29 AGENT_CHANGED | phone→glasses | `{agent, model}` the active agent changed (sent when the phone switches agent, not waiting for the reconnect handshake) → the glasses clear the chat window, reload the new agent's latest page and update the agent name / model |

---

## Quick Start

### 1. Pair the glasses and the phone over system Bluetooth

This step is **not done by Lingjindu** — it's the Android / Rokid system's own Bluetooth bonding: on the glasses use
Rokid system settings or the Rokid AI app, on the phone use system Bluetooth settings. Once both sides are bonded,
each device shows up in the other's "bonded devices" list, and only then does Lingjindu have something to pick from.

### 2. Install the pairing QR skill into your Hermes Agent

`hermes/skills/lingjindu/` in this repo is that skill (pairing QR, Feishu staging QR `gen-netdisk-qr.py`, attachment pull/upload `netdisk.py`, PC face library `face.py`). Copy the whole directory
into the target profile's skills directory:

```
%LOCALAPPDATA%\hermes\profiles\<profile>\skills\<category>\lingjindu\
```

Then tell the agent: **"install this skill, then generate the pairing code"**.

> The repo contains **no plaintext secret**: the skill reads the key from the local `.env` at runtime, and the
> generated PNG is deleted right after scanning.

### 3. Let the agent generate the pairing QR code

The skill auto-detects addresses and **probes each one** — an address that doesn't answer is left out of the code:

| Step | What it does |
|------|-----------|
| ① Find the LAN address | Read `API_SERVER_PORT` from the root `.env` + the machine's LAN IP → `http://<LAN_IP>:<port>` |
| ② Find the WAN address (optional) | Scan `frpc-*.toml` for the **tcp** mapping whose `localPort == API_SERVER_PORT` → `<frps host>:<remotePort>` |
| ③ Probe | Hit `/health` and `/v1/models` on each address; **frp is not required** — without it the code only carries the LAN address |

The QR payload is three plain-text lines:

```
<Agent ID>            ← Hermes profile name, also the /p/<Agent ID> route segment
<LAN address>|<WAN address> ← WAN empty → write "<LAN address>|"
<API_SERVER_KEY>      ← that profile's own key
```

### 4. Scan on the phone and add the agent

Open the app → (the first-run screen has an **"Add agent"** button in the centre, or the viewfinder icon at the top
right of the "Agents" page) → scan → four steps run automatically: **probe → fetch the model name → ask the agent to
introduce itself → store it**.

- Scanning an **already registered Agent ID** asks "overwrite?" first; overwriting only refreshes the address, key
  and name — **alias, notes and all history are preserved**.
- Long-press a card on the "Agents" page to switch the active agent, **choose its LLM** (the list is fetched live from that agent's api server; per-agent only — there is no global model setting), change the alias / LAN / WAN addresses / notes, clear the session cache, or delete it. Each card shows a `模型 xxxx` line under LAN / WAN.
- Both addresses are stored: when sending, **LAN first, falling back to WAN**.

### 5. Install the APK on the glasses and pair

```bash
# Glasses (no network — the APK is side-loaded over adb)
adb -s <glasses> install -r glasses/app/build/outputs/apk/debug/app-debug.apk
# The glasses display has no touch focus, so permission dialogs can't be tapped → grant once over adb
adb -s <glasses> shell pm grant com.youthimpacthub.lingjindu.rokid android.permission.RECORD_AUDIO
adb -s <glasses> shell pm grant com.youthimpacthub.lingjindu.rokid android.permission.BLUETOOTH_CONNECT
adb -s <glasses> shell pm grant com.youthimpacthub.lingjindu.rokid android.permission.BLUETOOTH_SCAN

# Phone
adb -s <phone> install -r phone/app/build/outputs/apk/debug/app-debug.apk
```

**Pairing** (the first connection completes it automatically; the manual paths are the fallback):

- On the phone, "Settings → Glasses device" → pick the glasses → a successful handshake means paired (the **glasses**
  generate a random token on the first handshake and hand it over in the ACK; both sides store it and verify it on
  every later connection).
- On the glasses, "Settings → item 7" switches by state: **paired → "Clear pairing"**; **not paired → "Choose a
  Bluetooth device"** (the glasses act as client and connect to the phone's separate pairing port; the phone accepts
  and then picks up the data channel).
- The phone app auto-reconnects to the last used device on restart.

### 6. Start using it

**Glasses side** (five logical pages, 4 temple gestures):

| Page | Single tap | Double tap | Swipe forward | Swipe back |
|------|------|------|------|------|
| **home** | Enter chat | Quit Lingjindu | Enter settings | Open tools |
| **chat** | Start recording / stop and send while recording (not connected or no agent → just a notice, no recording) | Not at the bottom → scroll to the bottom; at the bottom → back to home | Scroll to older (ask for another page at the top) | Scroll to newer |
| **tools** | Enter the selected tool | Back to home | Option up | Option down |
| **face** | Take a photo and send it to the phone (switches to chat afterwards) | Back to tools | — | — |
| **settings** | Enter / confirm | Back up one level | Option up | Option down |

The settings page has 7 items: start new session / choose session / current agent / current model / auto-stop / keep screen on / pairing.
"当前模型" lists the **active agent's** models (synced from the phone) plus a first "智能体默认" row; picking one sets that agent's model (the same setting as the phone's long-press "Choose LLM"). A selected name that is too long scrolls horizontally to show the whole thing (to the end, hold 2s, scroll again).

- Glasses home top right shows the **on-device battery** (BatteryManager, event-driven: refreshes immediately on plug/unplug and battery changes, 30s fallback poll; a bolt inside while charging) and below it the **phone cellular signal bars** pushed by the phone (4 bars ascending, same 24dp width as the battery); in chat images show thumbnails and other files a "format icon + filename" row.
- On a new message the glasses **stay on the current page** (home stays home and its "last exchange" refreshes); the phone chat auto-scrolls to the bottom when already there, and leaves you alone when scrolled up.

**Face recognition from the glasses**: swipe back on home → tools → tap 「人脸识别或录入」 → on the face page (static focus frame) tap to shoot → the app switches to chat and waits; the result appears under the thumbnail (a name when matched; a small 「可在手机端录入」 line when not enrolled), and home's "last exchange" shows `人脸识别结果：XXX`.

**Phone side** (five bottom slots: agents / placeholder / centre mic button / recognize / settings):

- **Tap** the centre button on the chat page to open the bottom **text input panel** (fixed 6-line box, the button becomes a paper plane, full-width flush to the bottom, no open/close animation; tap outside / another tab / send to collapse; draft debounced 500ms and cleared after sending); **press and hold to record**, release to send; **swipe up before releasing** opens a confirm
  dialog (edit and send); **swipe down before releasing** cancels the input. Long-press recording is disabled while the panel is open.
- The "Agents" page manages the agent list; the "Recognize" slot opens an orange icon panel (camera / gallery / glasses — the bottom glasses button sits exactly on the nav button, so a second tap without moving the finger shoots with the glasses) and identifies faces on-device — download the face model first (~16.2MB, GhostFaceNets, ModelScope first); a match against the on-phone face library shows the name in a purple chip under the image and draws a purple rounded box around the largest face on the preview image; an unknown face shows an "Enroll face" action (name / note stored into the local library). **Long-press a matched name chip to rename** (the row's result becomes the new name, the face is enrolled under the new name in the local library, and the glasses row is refreshed).
- The first Settings card is "Agent connection mode" (auto / LAN only / WAN only), followed by theme & language, session timestamp display, glasses device, ASR model, face recognition model (download / delete / sync face library) and data cleanup.
- **Approval / clarify cards**: when the agent asks for approval (`approval.request`) or clarification (`clarify.request`) mid-run, a card is inserted into the chat stream and stored in the chat DB (for audit). The approval card shows the description and command with four buttons **Once / This session / Always / Deny**, then recolours by outcome — allowed (green) / denied (red) / expired (grey). The clarify card shows the question, each option as its own full-width row button (no truncation), a single-line input below for another answer, and Cancel (empty reply) / Send at the bottom. Pending cards become Expired when a `*.settled` event arrives or the turn ends. The answered clarify card keeps the full question and answer; the glasses show a line "请在手机上审批/澄清" on request, updated in place with the result once answered.
- **Model selection**: each agent carries its own LLM choice (long-press a card → "Choose LLM", first row "Agent default" = send no model); the chat top bar shows two rows (model icon + model name above sending + context tokens), the model name ellipsised when long. Every outgoing request (chat, face sync, pairing self-intro) sends that agent's `model`; an upstream rejection is reported as an error. The glasses home page and settings page mirror / change the active agent's model.
- **Attachments and cloud staging**: the attachment bar above the chat composer (photo / camera / file; the file button only appears once Feishu staging is configured under Settings → cloud staging). Sending with attachments uploads them to Feishu Drive first and appends `[附件] <filename>|feishu:<token>` to the message text, which the agent's `lingjindu` skill pulls via `netdisk.py pull`; the phone also keeps a local copy (`filesDir/face_img/a<msgId>_<i>_<original name>`). In chat bubbles images show a thumbnail and other files a "format icon + filename" row; tapping the row opens the local copy in the system app. Deleting a session removes its copies, and copy bytes count toward disk usage.
- **Agent-returned media**: `[媒体]` markers in replies are parsed → downloaded from Feishu (video also gets a first-frame thumbnail) → stored in the DB → the cloud file is deleted → the thumbnail is pushed to the glasses; video/image bubbles on the phone open the system player / zoom view, audio shows a play button (compiled only, not exercised with real agent-returned media).
- The face library's **source of truth is the computer**: the phone keeps a local cache. On the same Wi-Fi, tap "Sync face library" in the "face recognition model" card → send 「开始人脸库同步」 to the active agent → the agent starts a temporary HTTP server → the phone uploads its dirty entries and pulls the delta with the API key (revision-ordered, deletions delivered as tombstones). Enrol faces on the PC with the `lingjindu` skill (`hermes/skills/lingjindu/scripts/face.py`).
- The speech recognition model is **not bundled in the APK**: on first launch it downloads ~233MB from ModelScope (preferred)
  or HuggingFace (fallback) into the app's private directory; voice input stays disabled until it finishes.

---

## Credentials and Keys

| Key | Where it lives | What it unlocks |
|------|----------|----------|
| `API_SERVER_KEY` | `%LOCALAPPDATA%\hermes\.env` (default profile)<br>`%LOCALAPPDATA%\hermes\profiles\<profile>\.env` (named profile) | Every `/p/<profile>/...` endpoint of that profile |
| `API_SERVER_PORT` / `API_SERVER_HOST` | **the root `.env`** (under multiplexing only this one counts) | HTTP listen port and address |

- **Keys never enter an APK**: neither app hardcodes a key; the pairing code is generated by the skill reading the
  local `.env` at runtime, and the PNG is deleted after scanning.
- **Routing is per profile**: `/p/<profile>/...` only accepts that profile's own key — anything else gets a 401
  (fail closed).
- **Rotation**: change the key in `.env`, then **regenerate the code and rescan** — no reinstall needed.

---

## Layout

| Path | What it is |
|------|-----------|
| [`glasses/`](glasses/) | Glasses app: `MainActivity` page state machine, `Temple` gestures, `Recorder` recording + VAD, `Link` Bluetooth server, `SilentPhoto`/`CaptureService` photo capture, `HomeScreen` five logical pages (home/chat/tools/face/settings) |
| [`phone/`](phone/) | Phone app: `App.kt` full state and actions, `Pages` three-page UI, `Db` SQLite (agent/session/message/step + local face library), `Net` HTTP, `Netdisk` Feishu staging, `FileGlyph` attachment format icons, `ModelDownloader` model download, `FaceRecognizer` face recognition, `ScanOverlay` scanning |
| [`hermes/`](hermes/) | The `lingjindu` skill distributed to the Hermes Agent (pairing QR + Feishu staging `netdisk.py` / `gen-netdisk-qr.py` + PC-side face library `face.py` + sync server `sync_server.py`); the repo is the distribution source, the profile directory is the runtime copy |

---

## Development

```bash
# Glasses
cd glasses && env -u ANDROID_HOME ./gradlew :app:assembleDebug
# On Windows ANDROID_HOME is an empty string and AGP parses it as a path → unset it first

# Phone (needs one AAR on the first run)
cd phone && env -u ANDROID_HOME ./gradlew :app:assembleDebug
phone/fetch-deps.sh      # pulls the sherpa-onnx AAR (55MB); the model is downloaded at runtime, not bundled
```

- `versionName`: glasses `0.3.5` / phone `0.4.7` (unified at release). **versionCode only ever increases** (glasses 10 / phone 12 now), otherwise
  `adb install -r` refuses to install as a downgrade.
- Read the on-screen version from `BuildConfig.VERSION_NAME` — never hardcode the string.
- The pairing payload format (three-line plain text) is a **two-sided contract**: the skill's generator and the
  phone's `App.kt` `pair()` must change together.

### CI

`.github/workflows/ci.yml` builds both apps on every push and PR, and on a `v*` tag it builds signed release APKs
and uploads them to the GitHub release. The signing key lives in repository secrets
(`LINGJINDU_KEYSTORE_BASE64` / `LINGJINDU_STORE_PASSWORD` / `LINGJINDU_KEY_ALIAS` / `LINGJINDU_KEY_PASSWORD`).

---

## Troubleshooting

**The phone scans the code but can't connect**: first tell "wrong address" from "wrong key" — `/health` without a key
succeeds while `/v1/models` with the key returns 401 → you grabbed another profile's key; neither works → wrong
address or port. Different subnet, a firewall blocking the port, or `localhost` written as the server all cause this.

**The phone says "this isn't a Lingjindu pairing code"**: the code must be exactly three lines; anything else is
rejected.

**The glasses keep showing "not connected" while the phone connects fine**: the glasses' SDP record is only visible
to the phone while the glasses app is running — **the glasses app must be in the foreground**. This is inherent to
the "glasses as server" architecture.

**Handshake timeout / token mismatch**: the two sides hold different tokens (e.g. the glasses app was reinstalled and
generated a new one while the phone kept the old) → use the glasses' settings item 7 "Choose a Bluetooth device" to
re-pair, no adb needed.

**The glasses record but nothing happens**: recording is only allowed when the phone is connected **and** the phone
has an active agent; otherwise the screen says "needs a connected phone and an active agent".

**Reply timeout (`Read timed out`)**: the phone/glasses app and the current conversation **share one session id**,
and the api_server handles a session serially — when the agent does heavy work in one turn, later requests queue up
until they time out. Mitigated so far: HTTP read timeout 120s → 300s, plus a "sending…" indicator. The real fix is
separate sessions or an early placeholder reply from the agent — a product decision.

**Recognition never returns**: the model hasn't finished downloading (see the "ASR model" section in settings);
voice input is disabled until it does.

---

## Test environment

Verified only on the real hardware below; no other devices have been tested:

| Side | Device | OS |
| --- | --- | --- |
| Glasses | Rokid Glasses (1st gen, RV101) | Android 12 / API 31 |
| Phone | Sony Xperia 1 V (XQ-DQ72) | Android 15 |

---

## Known Limitations

- **The glasses app has no network** — every outbound request goes through the phone; when the glasses lose the
  link they can only show the locally cached conversation.
- **480×640 mono-green display, no touch focus, no scrolling**, roughly 7 lines per screen; long replies get cut.
- **The VAD threshold depends on the environment**: if the glasses apply AGC, the noise floor drifts and it becomes
  "harder to stop in a noisy place". Only tested in a quiet room.
- **Recognition output has no punctuation** (Paraformer whole-utterance decoding).
- **Apps installed on the glasses cannot be uninstalled** (Rokid offers no uninstall path — factory reset only) — so
  settle on the name before installing.
- **The phone app targets Android 11+**; the speech recognition model needs a one-time ~233MB download (automatic on first launch) and the face model ~16.2MB (only after you tap download).
- **The face library syncs manually**: on-phone cache + computer source of truth (`face.py` in the `lingjindu` skill); tap "Sync face library" on the same Wi-Fi — cross-network sync does not work; the phone-side match threshold (0.25) is one notch looser than the PC's (0.275) to absorb the cross-device alignment gap.
- **frp is optional**: on the same LAN the phone only needs the LAN address; a tunnel is only needed across networks.

---

## Credits and License

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (k2-fsa, Apache-2.0): the on-device speech recognition runtime.
- [Paraformer](https://github.com/modelscope/paraformer) (ModelScope, Apache-2.0): the trilingual Chinese/Cantonese/English recognition model.
- [GhostFaceNets](https://github.com/HamadYA/GhostFaceNets) (Mohamad Alansari et al., *GhostFaceNets: Lightweight Face Recognition Model From Cheap Operations*, IEEE Access 2023, **MIT License**): the phone-side face recognition model (`ghostface_fp32.onnx`, distributed via [Andes ModelZoo](https://github.com/andestech/ModelZoo), MIT). Suggested citation: Alansari, M., Abdul Hay, O., Javed, S., Shoufan, A., & Zweiri, Y. (2023). GhostFaceNets: Lightweight Face Recognition Model From Cheap Operations. *IEEE Access*, 11, 35429–35446. doi:10.1109/ACCESS.2023.3266200
- [ModelScope](https://www.modelscope.cn/) (魔搭社区): hosts the model downloads and provides the domestic mirror — the **preferred download source** for the phone's recognition model.
- [Hugging Face](https://huggingface.co/): hosts the model — the **fallback download source** when ModelScope is unreachable.
- [Rokid Glasses](https://global.rokid.com/): this project is developed on top of them; not affiliated with Rokid.
- Hermes Agent ([hermes-agent.nousresearch.com](https://hermes-agent.nousresearch.com/docs)): the conversation backend.

> **Unofficial project.** Not affiliated with Rokid, Alibaba DAMO Academy or ModelScope; their names are their own
> trademarks.

## License

MIT