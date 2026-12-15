# 灵津渡 (LINGJINDU)

> **一语过津渡，万里问灵犀**
>
> *Words cross the glasses, ten thousand miles to reach your own Hermes agent*

[![Status](https://img.shields.io/badge/status-v0.1.3--alpha-blueviolet)]()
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

> 🚀 **[v0.1.3](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.3) is out** — 2026-12-15. See [CHANGELOG](./CHANGELOG-en.md).
>
> Highlights: fixes the glasses ANR that made long (≥30s) voice recordings kill the app (`sendWav` moved off the
> main thread); single-recording limit unified at 5 minutes on both ends; both session lists show total ctx
> (phone session cards also show local storage usage); phone delete-session / clear-agent-cache / clear-all-cache
> actions all ask for confirmation, with a new "Session cache" card above About in Settings; chat center button
> now shows a microphone icon. Both apps are `versionName` `0.1.3` / `versionCode` 5 (protocol-compatible with v0.1.1, mixable).
>
> | Artifact | Platform | Size | SHA-256 | Download |
> | --- | --- | --- | --- | --- |
> | Glasses app | Rokid Glasses (Android 12 / API 31+) | 17.3 MB | `69f7642d4dc6d2f2179936f12793c35cf6decda840318c5aa153dcf3eb00b964` | [download](https://github.com/Jiangcat8301/cj-lingjindu/releases/download/v0.1.3/lingjindu-glasses-v0.1.3.apk) |
> | Phone app | Android 11+ (arm64-v8a) | 65.4 MB | `ac528c700f9129396cf38d068d1b0dc77cafa624051a010c252a1526b95816c8` | [download](https://github.com/Jiangcat8301/cj-lingjindu/releases/download/v0.1.3/lingjindu-phone-v0.1.3.apk) |
>
> Both APKs are signed with the **same key** (30-year validity) — download and install, no signing setup needed.
> v0.1.1 is still at [releases/tag/v0.1.1](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.1), v0.1.0 at [releases/tag/v0.1.0](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.0).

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
| The real view through the lenses | Connection state, current agent, last exchange | What you said right-aligned, what the agent said left-aligned, swipe to page | Start new session / choose session / current agent / auto-stop / keep screen on / pairing |

### Phone app

<div align="center">
<img src="screenshots/phone-agents.png" width="240" alt="Phone agents page">
<img src="screenshots/phone-chat.png" width="240" alt="Phone chat page">
<img src="screenshots/phone-settings.png" width="240" alt="Phone settings page">
</div>

| agents | chat | settings |
|---|---|---|
| Bound agent, endpoint, API key | Hold the centre button to record and send, swipe up to confirm, swipe down to cancel | Display preferences, glasses device and pairing, recognition model download state, data cleanup |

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
| **Glasses app** | Rokid Glasses | Record voice, run VAD, push WAV to the phone, display replies and history on the lens; understands exactly 4 temple gestures |
| **Phone app** | Android phone (Android 11+) | Bluetooth client, local ASR, stores sessions and messages, manages the Hermes agent list and addresses |
| **Hermes API server** | the computer at home | The actual brain: receive messages, run the agent, reply |
| **Pairing QR skill** | Hermes Agent side | Read the key from the local `.env`, generate the three-line QR payload the phone app scans |

### Data flow (one complete question)

```
temple tap → record (VAD auto-stops) → WAV frame
   → phone receives → local Paraformer recognition → text
   → the instruction itself goes back to the glasses first (right-aligned bubble, so you immediately see "that's what I said")
   → text stored in the DB + HTTP sent to the Hermes agent
   → agent reply → back to the glasses (left-aligned bubble) + stored
```

### Glasses ↔ phone frame protocol (proto v3)

Frame = `[4B len][1B type][4B requestId][payload]`, symmetric on both ends (`glasses/…/Proto.kt` and
`phone/…/Proto.kt` each carry a copy).

| type | Direction | Payload |
|------|------|------|
| 1 HELLO / 2 HELLO_ACK | phone→glasses / glasses→phone | Handshake: version, device name, pairing token (issued by the glasses on first pairing) |
| 3 WAV | glasses→phone | 44-byte WAV header + interleaved ch0/ch1 PCM |
| 4 TEXT / 5 TEXT_ME | phone→glasses | `{"id":message id,"t":text,"ts":ms}`; TEXT_ME is what you said |
| 6 HISTORY_REQ / 7 HISTORY | glasses↔phone | Page back through older history (20 per page, cursor = message table auto-increment id) |
| 8/9 AGENT_LIST | glasses→phone / phone→glasses | The glasses settings page asks "which agents are registered on the phone" |
| 10 SET_AGENT | glasses→phone | Switch the current agent |
| 11 UNPAIR | glasses→phone | Cancel pairing; both sides drop the token |
| 12/13 SESSION_LIST | glasses↔phone | The glasses settings page lists the 10 most recent sessions |
| 14 SET_SESSION | glasses→phone | Switch session (empty id = start a new one) |
| 15/16 PAIR_REQ / PAIR_ACK | glasses→phone / phone→glasses | Pairing invite channel (separate UUID), exchanges the pairing credential once |

---

## Quick Start

### 1. Pair the glasses and the phone over system Bluetooth

This step is **not done by Lingjindu** — it's the Android / Rokid system's own Bluetooth bonding: on the glasses use
Rokid system settings or the Rokid AI app, on the phone use system Bluetooth settings. Once both sides are bonded,
each device shows up in the other's "bonded devices" list, and only then does Lingjindu have something to pick from.

### 2. Install the pairing QR skill into your Hermes Agent

`hermes/skills/lingjindu/` in this repo is that skill (it generates the pairing QR code). Copy the whole directory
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
- Long-press a card on the "Agents" page to switch the active agent, change the alias, edit the LAN/WAN addresses,
  or delete it.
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
- On the glasses, "Settings → item 5" switches by state: **paired → "Clear pairing"**; **not paired → "Choose a
  Bluetooth device"** (the glasses act as client and connect to the phone's separate pairing port; the phone accepts
  and then picks up the data channel).
- The phone app auto-reconnects to the last used device on restart.

### 6. Start using it

**Glasses side** (three logical pages, 4 temple gestures):

| Page | Single tap | Double tap | Swipe forward | Swipe back |
|------|------|------|------|------|
| **home** | Start recording (not connected / no agent → just a notice, no recording) | Quit Lingjindu | Enter settings | Open chat |
| **chat** | Record another one | Not at the bottom → scroll to the bottom; at the bottom → back to home | Scroll to older (ask for another page at the top) | Scroll to newer |
| **settings** | Enter / confirm | Back up one level | Option up | Option down |

The settings page has 6 items: start new session / choose session / current agent / auto-stop / keep screen on / pairing.

**Phone side** (three tabs: chat / agents / settings):

- The centre button: **press and hold to record**, release to send; **swipe up before releasing** opens a confirm
  dialog (edit and send); **swipe down before releasing** cancels the input.
- The "Agents" page manages the agent list; the "Settings" page handles theme, language, session timestamp display,
  the glasses device, the ASR model and data cleanup.
- The recognition model is **not bundled in the APK**: on first launch it downloads ~233MB from ModelScope (preferred)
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
| [`glasses/`](glasses/) | Glasses app: `MainActivity` page state machine, `Temple` gestures, `Recorder` recording + VAD, `Link` Bluetooth server, `HomeScreen` three logical pages |
| [`phone/`](phone/) | Phone app: `App.kt` full state and actions, `Pages` three-tab UI, `Db` SQLite (agent/session/message), `Net` HTTP, `ModelDownloader` model download, `ScanOverlay` scanning |
| [`hermes/`](hermes/) | The skill distributed to the Hermes Agent (pairing QR generator); the repo is the distribution source, the profile directory is the runtime copy |
| `glasses/project-ai-md/Design.md` | Glasses UI source of truth (hardware baseline, state machine, display constraints) — **local only, not in the repo** |
| `phone/project-ai-md/Design.md` | Phone UI source of truth (palette, metrics, feature list, pairing flow) — **local only, not in the repo** |

> The design docs and HTML prototypes are iterated on locally and are not committed (the root `.gitignore` blocks them).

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

- Both ends use `versionName` `0.1.0`; **versionCode only ever increases** (glasses 2 / phone 1), otherwise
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
generated a new one while the phone kept the old) → use the glasses' settings item 5 "Choose a Bluetooth device" to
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
- **The phone app targets Android 11+**; the recognition model needs a one-time ~233MB download.
- **frp is optional**: on the same LAN the phone only needs the LAN address; a tunnel is only needed across networks.

---

## Credits and License

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (k2-fsa, Apache-2.0): the on-device speech recognition runtime.
- [Paraformer](https://github.com/modelscope/paraformer) (ModelScope, Apache-2.0): the trilingual Chinese/Cantonese/English recognition model.
- [ModelScope](https://www.modelscope.cn/) (魔搭社区): hosts the model downloads and provides the domestic mirror — the **preferred download source** for the phone's recognition model.
- [Hugging Face](https://huggingface.co/): hosts the model — the **fallback download source** when ModelScope is unreachable.
- [Rokid Glasses](https://global.rokid.com/): this project is developed on top of them; not affiliated with Rokid.
- Hermes Agent ([hermes-agent.nousresearch.com](https://hermes-agent.nousresearch.com/docs)): the conversation backend.

> **Unofficial project.** Not affiliated with Rokid, Alibaba DAMO Academy or ModelScope; their names are their own
> trademarks.

## License

MIT