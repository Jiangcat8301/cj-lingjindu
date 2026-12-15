# Changelog

All notable changes to the Lingjindu (cj-lingjindu) project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/),
and the project adheres to [Semantic Versioning](https://semver.org/lang/zh-CN/).

[中文](./CHANGELOG.md) | **English**

The current version is **v0.1.4** (both apps use `versionName` `0.1.4` and `versionCode` 6). The latest published release is v0.1.3.
Everything before v0.1.0 was developed on one line; the sections below are dated so you can trace when each
capability landed.

## [v0.1.4] — 2026-12-15

Both apps bump `versionName` by 0.0.1 from `0.1.3` to `0.1.4` and `versionCode` by 1 (5 → 6).

### Added — Phone app

- **Progress steps shown and persisted (reasoning / tool events)**: the phone SQLite moves to DB v4 with a new
  `step` table (`session_id` / `run_id` / `user_msg_id` / `message_id` / `seq` / `kind` / `name` /
  `tool_call_id` / `duration_ms` / `ts`; no reasoning text, tool arguments or results stored). From the
  `/v1/runs` event stream:
  - reasoning spans are inferred client-side (`runStart → first event`, `tool.completed → next event`) and
    only their duration is recorded;
  - `tool.started` / `tool.completed` record tool calls and durations (paired by `tool_call_id`);
  - `message.delta` streams the reply into a temporary bubble, then stores the final message and links the
    run's steps to its `message_id`;
  - cancelled / failed turns keep their steps (`message_id=0`, shown under the matching user message).
  Step lines have no bubble, dim colour, single line: `思考中…… 3s` / `调用工具：xxx`; switching to another
  session and back reloads them from SQLite so progress info is not lost. Every delete / clear path removes
  `step` rows too.
- **Phone chat no longer just spins while waiting**: step lines appear in the message stream; switching back
  to a running session resumes the live reasoning timer.

### Added — Glasses app

- **Progress phase display**: new frame `T_PROGRESS = 17` (phone → glasses, phase only:
  `thinking / tool / replying / idle`, no reasoning text or tool content). The glasses chat stream shows a
  dim single line at the bottom — `思考中…… 3s` (local timer) / `调用工具` / `正在回复…` — cleared on reply,
  `idle`, disconnect or session switch.

### Changed — both

- Both the phone and glasses UI emulators now demonstrate the progress steps (`?progress=1` plays it).

## [v0.1.3] — 2026-12-15

Work since v0.1.1: both apps now share `versionName` `0.1.3` with `versionCode` bumped individually (glasses 4 → 5, phone 4 → 5).

### Added — Phone app

- **The send path now goes through the API server's `/v1/runs`**: `Net.runStart()` submits a run
  (the server answers 202 Accepted), `Net.runEvents()` reads the SSE event stream
  (`message.delta` / `run.completed` / `run.cancelled`) until the outcome is known; `AppState.send()`
  opens a run instead of doing one `chat/completions` call.
- **"A new instruction drops the previous turn" (plan A)**: while the previous turn is still running,
  `Net.runStop()` calls `POST /v1/runs/{id}/stop`, the old event stream returns `run.cancelled` → nothing
  is stored (that `send()` returns 0), and a new run starts. The stopped `send()` no longer touches state
  or writes an error when it returns (generation guard `sendGen`).
- Temporary debug entry point:
  `adb shell am start -n com.youthimpacthub.lingjindu.mobile/.MainActivity --es debug_text "text"`
  sends text straight through `send()` (fresh session; `--es debug_keep 1` stays in the current session);
  this needed `onNewIntent` in `MainActivity` and `launchMode="singleTop"` in the manifest.
- **Current session context tokens in the chat header**: the latest turn's `usage.prompt_tokens`
  (for runs it is `run.completed.usage.input_tokens`; the fallback `chat/completions` path uses
  `usage.prompt_tokens`) is stored in `session.ctx_tokens` (DB v2→v3 migration). The phone shows
  `上下文 17.3k` on the right of the nav bar (left of the button), hidden on an empty session; the value is
  forwarded to the glasses in the `ctx` field of the T_TEXT / T_HISTORY payloads.
- **Optional ASR punctuation model (offlinePunctuation)**: a new "Punctuation model" card below the ASR model
  card explains the feature and downloads the CT-Transformer zh-en int8 model (~72MB) from ModelScope
  (ranger810 mirror) into `filesDir/punct/` only when the user taps download; once downloaded it is enabled,
  and recognized text goes through `OfflinePunctuation.addPunctuation` before being sent. The card offers an
  Enable/Disable segmented switch and Delete: disabling calls `Punctuator.release()` immediately (engine
  unloaded from memory, model kept), enabling reloads it in the background; Delete unloads and removes the
  file, back to not downloaded. Without the model / when disabled / on any error the text is returned unchanged.
- **Session list (phone drawer)**: each session card gets its own Delete button (with a confirmation dialog;
  deleting the current session starts a new one) and shows the session's total ctx (`上下文 17.3k`) at the
  bottom; the glasses Settings → Sessions list also shows `17k ctx · 共x条对话` per row.
- **Phone agent long-press menu: Clear session cache**: after confirmation it deletes that agent's local
  SQLite sessions/messages (agent info kept); if the agent is the active one, the chat page switches to a new session.
- **Phone settings: new Session cache card above About**: "Clear all session cache" (with confirmation)
  deletes every local session/message row (agents kept) and starts a new session.
- **Phone storage/context usage display**: the API Key row at the bottom of each agent card shows that
  agent's total ctx across all sessions plus local storage usage on the right; each session card shows
  its ctx and storage usage at the bottom right; the Settings "Session cache" card shows local storage usage.
  (Storage usage = UTF-8 bytes of message content, inline image data-URL text included.)
- **Phone chat-page center circular button icon is now a microphone** (other pages keep the chat-bubble icon).
- **Single-recording limit unified to 5 minutes** (phone long-press recording / glasses recording, same limit
  whether auto-stop is on or off); `Proto.MAX_PAYLOAD` 16MB → 24MB (5-minute stereo 16k WAV = 19.2MB).

### Fixed — Phone app

- `runStart` treated 202 as a failure (only 200/201 accepted) → the phone silently fell back to the old
  `chat/completions` path, so `/v1/runs` was never actually used. Any 2xx is accepted now.
- The request sends an empty `model` (use the profile default): passing the agent name makes the upstream
  gateway answer `model not authorized` (403), which Hermes surfaces as "API key rejected / Your request
  was not processed".
- **After a network switch the unreachable LAN address was still tried first**: `registerDefaultNetworkCallback`
  clears the probe cache `lanProbe` (now a `ConcurrentHashMap`) on `onAvailable` / `onLost`; `Net.health()`
  uses its own 2s connect timeout (business requests stay at 8s); the manifest adds `ACCESS_NETWORK_STATE`.

### Changed — Phone app

- The "sending" animation moved to the right of the agent name in the chat header (a spinning arc); the
  separate "sending…" text at the bottom of the page is gone.
- The chat page title on the left is now the active agent's display name (alias first) instead of "Chat";
  the small duplicate agent name on the right is gone (only the sending indicator and context tokens remain).
- The glasses only echo a reply whose id matches (`replyId > 0`); a turn stopped by a newer instruction is
  no longer echoed (the old `messages.lastOrNull()` lookup is gone).

### Fixed — Glasses app

- **Session list shows the current total ctx**: the T_SESSION_LIST payload now carries `ctx` per session
  (`session.ctx_tokens`), and Settings → Sessions renders `17k ctx · 共x条对话` per row.
- **The app exited after a long (≥30s) voice recording**: not memory — the glasses main thread wrote the
  whole WAV frame synchronously (`MainActivity.onDone` → `Link.sendWav` → `Proto.write`, ~2.7MB over
  RFCOMM, 12–15s measured) and tripped a 5s input-dispatch ANR (`dumpsys dropbox --print data_app_anr`
  shows the main thread stuck in `sendWav`). `sendWav` now writes on a background thread and every frame
  write is serialized with `writeLock`; recording completion switches to chat immediately.
- **The chat page never turns off automatically**: `applyKeepScreenOn()` is now `keepOn || page == "chat"`,
  regardless of the "keep screen on" setting; `LaunchedEffect(page, keepOn)` recomputes the flag when the
  page changes.
- **Current session context tokens in the chat header**: `17k ctx` right of the agent name (from the `ctx`
  field the phone forwards on T_TEXT / T_HISTORY); reset on session switch / agent switch / clear chat.

## [v0.1.1] — 2026-12-14

> This version was **re-published once**: the fix for "the chat history does not follow the agent you switch to"
> was folded into v0.1.1 (the app version number is unchanged, `versionCode` glasses 3 → 4 / phone 2 → 3), and the
> `v0.1.1` APK assets on GitHub now point at the new build.

Two "connected, but awkward to use" fixes: the glasses app used to pin the screen on forever while in the foreground,
and the phone app got reclaimed as soon as the screen went off, so the glasses could no longer reach it.

### Added — Glasses app

- New fifth settings item, **"keep screen on"** (main list 5 → 6 items, pairing moves to sixth): defaults to **off**
  = follow the system screen-off timeout; only when on does the app add `FLAG_KEEP_SCREEN_ON` while it is in the
  foreground. Stored in `SharedPreferences("settings").keepScreenOn` and applied immediately, no restart needed.

### Changed — Glasses app

- Removed the **unconditional** `FLAG_KEEP_SCREEN_ON` from `onCreate` — it used to override the system screen-off
  timeout outright, so the lens never turned off even with the glasses off your head. It is now controlled by the
  setting above.

### Fixed — Glasses app

- **Switching agents left the home / chat pages on the previous agent's conversation**: the glasses used to ask the
  phone for history exactly once per process (`askedFirstPage` was latched), while switching agents on the phone
  reconnects, re-handshakes and moves to the new agent's session — the glasses thought the history was already
  fetched, so the chat page and the home page's "last exchange" kept showing the old agent's content.
  The glasses now remember **which agent the current chat window belongs to** (judged by the agent name in the
  handshake frame) and, **whenever the agent name changes on connect**, clear the window and pull the latest page
  (20 messages) from the phone again. When the new agent has no session at all, the phone returns an empty page —
  which is equivalent to **starting a new session**: the next spoken message creates one as usual.
- Switching agents also clears the previous agent's session summaries and current session id from the settings
  page's "choose session" list, so you cannot pick a session belonging to another agent.

### Fixed — Phone app

- **Glasses could not connect once the phone screen went off / app went to background**: `AppState` (which owns the
  RFCOMM `Link` — data channel plus the pairing port) was an Activity `lazy` property; it is now a **process-level
  singleton** via `AppState.of()`, so Activity destruction no longer takes the Bluetooth link with it.
- New `LinkService` foreground service (`foregroundServiceType="connectedDevice"` + `PARTIAL_WAKE_LOCK` + ongoing
  notification, `START_STICKY`): the process keeps foreground priority and is not reclaimed, and a uid running a
  foreground service stays in the FGS state during Doze, so the network is not cut — the whole
  "receive WAV → local ASR → ask the agent → push the reply back" chain keeps working with the screen off.
- `AppState.init()` is now idempotent (`AtomicBoolean` + `CompletableDeferred`, later callers wait for the first to
  finish): the Activity and the foreground service share one initialisation, so there are never two pairing ports
  or two connections.
- Requests `BLUETOOTH_CONNECT` (API 31+) and `POST_NOTIFICATIONS` (API 33+) at first launch as needed; the former
  is a hard prerequisite for the `connectedDevice` foreground service type — without it `startForeground` throws
  `SecurityException`.
- Switching agents clears the "start new session" pending flag (`newSessionPending`): switching to an agent lands
  directly on that agent's most recent session instead of being dragged back by the previous pending flag.

### Changed — Phone app

- **Portrait locked**: `MainActivity` declares `android:screenOrientation="portrait"`, so landscape no longer
  reflows the layout.

### Changed — Pairing-QR skill (`hermes/skills/lingjindu/`)

- **Multi-profile QR codes**: `gen-pair-qr.py --profile <name>` now reads the `API_SERVER_KEY` from that profile's
  own `profiles/<name>/.env` and fails loudly (with the command to generate one) when it is missing — it no longer
  falls back to the root `.env`, because `/p/<profile>` only accepts its own key and a fallback would quietly
  produce a QR code that cannot authenticate. Only the default profile uses the root `.env`.
- SKILL.md examples now use `<Agent ID>` / `<LAN address>|<WAN address>` placeholders instead of hardcoding one
  profile.

### Compatibility

- The frame protocol is still **proto v3**, unchanged. v0.1.0 and v0.1.1 interoperate in any pairing (the handshake
  only checks the proto version, not the app version).
- This re-release only bumps `versionCode` (glasses 3 → 4 / phone 2 → 3); `versionName` stays `0.1.1`, so devices
  running the previous build can install over it directly.

## [v0.1.0] — 2026-12-14

The first usable version. Both native apps are running end to end: from "speak to your glasses" to "the agent's reply
on the lens".

### Added — Glasses app (`glasses/`, package `com.youthimpacthub.lingjindu.rokid`)

- Kotlin + Compose, **no Rokid SDK, no AIUI, no GMS** — a side-loaded APK is all it takes.
- Three logical pages: home / chat / settings. home shows the Lingjindu title, phone connection state, the current
  agent and the last exchange, plus a permanent gesture legend at the bottom; chat renders what you said
  right-aligned and what the agent said left-aligned, 7 latest entries; settings has 5 items
  (start new session / choose session / current agent / auto-stop / pairing).
- 8-channel `AudioRecord` (16kHz / `ChannelMask 0x6000FC`) and a **local VAD** that dodges all three traps:
  ① the threshold is never hardcoded — the first 200ms measure the noise floor and the threshold becomes
  `floor + 12dB`; ② ≥200ms of continuous voice counts as "started speaking", and silence isn't timed before that;
  ③ only after that does the 2s silence countdown begin, so a cough or a door slam never ends your sentence.
- Temple gesture layer (`Temple.kt`): single tap (start/stop recording), double tap (back / exit), forward and
  backward swipes (page / option). A single tap pulse is recognised only from `KeyEvent code=83`; a swipe is matched
  by **direction class** (DOWN/RIGHT = forward, UP/LEFT = backward), because one physical swipe emits a diagonal pair
  of direction keys.
- Rokid's default AI assistant is intercepted: `ACTION_AI_START` is an ordered broadcast and
  `abortBroadcast()` really does stop it — zero `openAiAssistant` lines in logcat.
- App-layer handshake with the phone (proto v3): the glasses act as an RFCOMM **server** on a custom UUID; on the
  first connection the glasses generate a random token and hand it over in HELLO_ACK. Both sides store it and verify
  it on every later connection — a mismatch disconnects.
- A dedicated **pairing invite channel** (`UUID_PAIR`, the opposite direction of the data channel: glasses client →
  phone server) that exchanges the pairing credential exactly once. It exists so a reinstalled app or a lost
  `pairing.xml` can be recovered from the glasses UI without adb.
- Conversation cached locally (`History.kt`, SharedPreferences) plus paging back through older history from the
  phone, 20 messages per page, cursor = the message table's auto-increment id.

### Added — Phone app (`phone/`, package `com.youthimpacthub.lingjindu.mobile`)

- Kotlin + Compose, Android 11+ (minSdk 30), bilingual (both key sets in `I18n.kt` stay in sync).
- Three tabs: chat / agents / settings. With no agent registered, the chat page shows a centred "Add agent" button
  that goes straight to the scanner.
- **Local ASR**: sherpa-onnx + Paraformer (trilingual Chinese / Cantonese / English, int8).
  The model is **no longer bundled in the APK** — on first launch it downloads from ModelScope (preferred) or
  HuggingFace (fallback) into the app's private directory, with resume support (`.part` + HTTP Range). Voice input
  stays disabled until the download finishes. APK size dropped from **304MB to 74MB**.
- Centre button gestures: press and hold to record, release to send; **swipe up before releasing** opens a confirm
  dialog (edit and send); **swipe down before releasing** cancels the input.
- Scanning binds an agent: CameraX + ML Kit (bundled, no GMS), with a flashlight and gallery pick; four steps run
  automatically — probe → fetch the model name → ask the agent to introduce itself → store.
- Scanning an **already registered Agent ID** asks "overwrite?" first: overwriting only refreshes the address, key,
  name and self-introduction — **alias, notes, sessions and messages are all preserved** (the local id is the foreign
  key of `session.agent_id`; changing it would orphan the history).
- SQLite (`lingjindu.db`, v2): `agent` / `session` / `message` tables holding the agent list, sessions and messages.
- **Two addresses (LAN + WAN)**: `base_lan` / `base_wan` columns, the first address in the code is the LAN one and
  the second is the WAN one. Sending uses **LAN first and falls back to WAN**; the route probe happens once per
  send and its result is reused for 10 minutes (`PROBE_TTL_MS`) — **there is no polling**, because polling makes the
  glasses display flip between the agent name and "not connected" over and over.
- Glasses device management: the settings dropdown lists `getBondedDevices()`, and a device only becomes selected
  after a successful HELLO handshake; unpairing is supported; on restart the phone reconnects to the last device.
- Long-pressing an agent card pops a menu (activate / edit / delete), positioned **under the finger**
  (`positionInWindow` + `Popup`).

### Added — Hermes Agent skill (`hermes/skills/lingjindu/`)

- Generates the pairing QR code: a three-line plain-text payload — `<Agent ID>` / `<LAN>|<WAN>` /
  `<API_SERVER_KEY>`.
- The address detection order is fixed: probe the agent's API server settings for the LAN address, then check
  whether this machine bridges to the outside world via frp for the WAN address. Each address is **probed for real**
  and one that doesn't answer is left out of the payload (a code carrying a dead address makes the phone wait out
  an extra timeout).
- After generating, the code must be **decoded and verified** (`verify-pair-qr.py`): decode the PNG with zxingcpp,
  reproduce the phone's parsing rules, and check that the base ends with `/p/<Agent ID>`. The key is reported only
  by length and the first 12 characters of its sha256 — **never in plaintext**.
- The repo contains **no plaintext secret**: the key is read from the local `.env` at runtime and the generated PNG
  is deleted after scanning.

### Added — Documentation

- This README (rewritten): organised around the new architecture and the real usage order (pair over Bluetooth →
  install the skill → generate the code → scan on the phone → install the glasses APK → start using), with the
  three-segment path explained, a frame protocol table, credential rules, troubleshooting and known limitations.
- This CHANGELOG (new).
- `README-en.md` and `CHANGELOG-en.md`: English counterparts.
- Design sources of truth: `glasses/project-ai-md/Design.md`, `phone/project-ai-md/Design.md`.
- `.github/workflows/ci.yml`: GitHub Actions — every push and PR builds both apps; a `v*` tag builds signed
  release APKs and uploads them to the GitHub release.

### Changed

- The project was rebuilt from the ground up: the old CXR-S single-app project
  (`github/cj-rokid-glasses/`, package `com.xiaokuku.glasses`) was dropped in favour of a two-app native project
  (`github/cj-lingjindu/`), with packages renamed to `com.youthimpacthub.lingjindu.*`.
- The glasses' "current agent" now shows **`alias (id)`** (the phone assembles it via `Agent.label` and ships it down;
  the glasses side displays it unchanged). After switching agents, renaming an alias or rescanning, the phone
  re-handshakes to refresh it.
- The glasses' chat messages are no longer capped at 90% of the screen width — they now use the full width.
- Double-tapping in the glasses' chat page is now two-tiered: not at the bottom → scroll to the latest; already at
  the bottom → return home.
- HTTP read timeout 120s → **300s**: an agent running several tool rounds often takes longer than two minutes to
  reply, and 120s produced false timeouts. The screen also shows "sending…" while a request is in flight.
- Both apps use `versionName` `0.1.0`, with `versionCode` only ever increasing (glasses 2 / phone 1).
- App icons are now generated mipmaps from `icon.png` in each project root (no more the system placeholder icon).

### Fixed

- The glasses must call `link.stop()` in `onDestroy` to close the RFCOMM server — otherwise, when the app is
  reopened in the same process, the new server can't claim the SDP record and the screen shows "not connected" even
  though the phone connects successfully.
- The phone's auto-reconnect now uses a connection generation (`gen`): an `InterruptedException` reported by an
  interrupted old worker is no longer treated as a real error, which removes the infinite 2.5s reconnect loop.
- The glasses' accept loop is now resident (`while(true){ accept(); Thread{handle(sock)}.start() }`): handling the
  connection inline blocked the accept thread, so a second connection could be established but nobody would read it.
- The handshake ACK must be written before any business frame — otherwise the client's first frame isn't the ACK and
  the handshake fails.
- Swipe pairing is judged by direction class, fixing the real-device bug where forward/backward swipes did nothing.
- The model download progress bar always uses the remote `Content-Length` / `Content-Range` for its denominator, so
  the percentage no longer jumps to 100% early.
- HTTP 302 redirects are followed manually so the `Range` header survives — without that, resuming a download
  silently restarted from zero every time.

### Known Issues

- The glasses app has no network; all outbound traffic goes through the phone. When the glasses lose the link they
  can only show the locally cached conversation.
- 480×640 mono-green display with no touch focus and no scrolling, roughly 7 lines per screen; long replies get cut.
- The VAD threshold depends on how quiet the environment is: if the glasses apply AGC, the noise floor drifts and it
  becomes "harder to stop in a noisy place". Only tested in a quiet room.
- Recognition output has no punctuation.
- Apps installed on the glasses cannot be uninstalled (Rokid offers no uninstall path — factory reset only).
- The phone/glasses app and the current conversation share one session id, and the api_server handles a session
  serially — when the agent does heavy work in one turn, later requests queue up until they time out. Mitigated with
  a 300s read timeout and a "sending…" indicator; the real fix (separate sessions, or an early placeholder reply from
  the agent) is a product decision.
- The public wiki entry `wiki/物品/灵津渡.md` describes this bare-metal two-app version (formerly "小裤裤眼镜版",
  renamed 2026-12-01) — a different implementation from the same-named AIUI version. Don't mix them up.

[v0.1.4]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.4
[v0.1.3]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.3
[v0.1.0]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.0
[v0.1.1]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.1
