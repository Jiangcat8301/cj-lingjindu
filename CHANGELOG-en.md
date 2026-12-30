# Changelog

All notable changes to the Lingjindu (cj-lingjindu) project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/),
and the project adheres to [Semantic Versioning](https://semver.org/lang/zh-CN/).

[中文](./CHANGELOG.md) | **English**

The current version is **phone 0.6.2 / `versionCode` 17, glasses 0.5.10 / `versionCode` 13** (released as [v0.6.2](https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.2)).
Everything before v0.1.0 was developed on one line; the sections below are dated so you can trace when each
capability landed.

## [v0.6.2] — 2026-12-30

Phone only: `versionName` `0.6.1` → `0.6.2`, `versionCode` 16 → 17; glasses untouched (`0.5.10` / 13). No protocol change (no new frame), so it can be mixed with an old glasses app.

### Added — Face box on phone chat preview + long-press to rename (phone)

- **Draw a box around the recognised face on chat previews**: `FaceRecognizer.analyze()` now returns the
  ML Kit `boundingBox` of the largest face as normalised `[l,t,r,b]` (0..1) through `Recog.box`; the `message`
  table (DB v10 → v11) adds `face_box TEXT`, written together with the result in `insertFaceImage`
  (`setFaceResult(..., box)`, 4 decimals); `ImageBubble` overlays a `Canvas(matchParentSize)` that draws a
  purple rounded stroke (`accent3`) at the normalised coords. Only the largest face is boxed; `face.unknown`
  gets a box too; `face.noface` / errors get none; old messages (`face_box=''`) show no box (no re-run).
- **Long-press a matched name chip to rename**: the `face.match|name` chip gets `combinedClickable` long-press →
  a "Change name" dialog (prefilled with the current name, Discard / Confirm) → the row's result becomes the
  new name, the image is re-analysed and the face is enrolled under the new name via `db.faceEnroll(newName, "", v)`
  (adds a template to an existing person or creates a new one; never renames or removes the old person's templates),
  then `T_FACE` is pushed to the glasses to refresh that row. `face.noface` / `face.error` rows cannot be edited.
  New i18n keys `face.rename.title` / `face.rename.done` (zh + en).

### Added — Automatic LAN address rediscovery on the phone (phone)

- New `ensureLan()` in `App.kt`: when the stored `base_lan` fails its health probe, scan the phone's current
  Wi-Fi / ethernet subnet (up to a /24, 48 concurrent) for that agent's port + `/p/<profile>/health`; on a hit the
  new base is written back to `base_lan` and a toast says "LAN address updated: <base>".
- On cellular (no LAN IPv4 prefix) go straight to the WAN base without probing; negative cache lasts 30s (`FAIL_TTL_MS`) and is cleared on network changes.
- New i18n key `agent.lanUpdated` (zh + en).

### Added — Face library sync across hosts via the common wiki (agent + phone)

- **Three new `face.py` subcommands: `export / import / migrate`** (stdlib-only, no venv needed): `face.db` is each
  host's local runtime cache; cross-host sharing goes through a dedicated directory in the common wiki,
  `人脸库/<entry-name>/` — `person.json` (metadata) plus one `tpl-<sha16>.json` per template (base64 float32×512).
  The filename is the sha16 of the vector, so the same template is identically named on any machine → git merges cleanly.
- **`person_id` is now the wiki entry name** (no more random hex) → the same person lands on the same record on any
  host. The phone uses the **person name** as the key for new enrolments; the desktop resolves it against the wiki on
  export/import. **No wiki entry → fall back to the name itself** (same rule in `sync_server` create,
  `face.py migrate` target and the `export_db` directory name; otherwise export writes a name-keyed directory while
  import cannot find the old hex row → duplicate people).
- **`migrate`** maps legacy hex ids to entry names once (reports `mapped` / `unmapped`, never overwrites an existing id).
- Person entries only carry metadata (template count / model version / time / template file path); vector bodies stay out of the entry.
- `sync_server.py` also runs `export` into the vault after accepting the phone's dirty payload (only if the vault can be located).
- New `hermes/skills/lingjindu/scripts/facevault.py` (shared stdlib-only db ↔ vault conversion layer).

### Changed — Phone face sync is now a full replace (phone)

- `App.kt` always sends `since: 0` (`library_revision` is per-library and not comparable across hosts → incremental sync
  could miss or duplicate records); `Db.faceApplySync(..., full=true)` clears the local `face_person` / `face_template`
  first and then applies the desktop result; `faceEnroll` creates new people with the name as id and also looks up by person_id.
- Verified on a real phone (0.6.2): 16 locally enrolled people pushed → desktop library 4 → 20 → export wrote 20
  directories → full pull back left the phone with 20 people / 31 templates, dirty cleared, no hex ids left; also fixed
  the duplicate-person bug (6 people with no wiki entry got name-keyed directories on export but import created duplicates, dupes=6).

## [v0.6.0] — 2026-12-18

Both apps bumped: phone `versionName` `0.5.7` → `0.6.0`, `versionCode` 13 → 15; glasses `versionName` `0.4.5` → `0.5.10`, `versionCode` 11 → 13. One new frame (29 `T_AGENT_CHANGED`) — **update both apps together** to get "phone switches agent, glasses follow immediately"; an old glasses app ignores the new frame and everything else keeps working.

### Added — Phone switches agent, glasses follow immediately (both apps)

- New protocol frame `T_AGENT_CHANGED = 29` (phone→glasses, payload `{agent, model}`).
  The phone sends it in `activateAgent()` **before** reconnecting; the glasses immediately clear the chat window,
  reload the new agent's latest page and update the agent name / model (no longer waiting for the Bluetooth re-handshake).
- Glasses `MainActivity` gains an `onAgentChanged` callback; `Link.kt` gains the parameter and dispatch.
- The original reconnect-handshake path is kept (it still carries agent name / model); the two do not clear twice.

### Fixed — Known defects (both apps)

- **Phone chat no longer auto-scrolls to the bottom**: the old `atBottom = !listState.canScrollBackward` was defeated by the reverseLayout anchor shift when a new row is inserted at index 0 (firstVisibleItemIndex 0→1) → always read "not at bottom" → never scrolled.
  Replaced with `followBottom`: only the user's own scroll (`isScrollInProgress` and not programmatic) updates whether we stick to the bottom; when new rows arrive and we are stuck → `animateScrollToItem(0)`. At bottom you see the newest; scrolled up you are not interrupted.
- **Glasses on the home page got yanked to chat when the phone received a new message**: removed the two unconditional `page = "chat"` assignments in `MainActivity`'s `onText` / `onImage`; home's "last exchange" already recomputes from `lines`, so it refreshes by itself.
  (Glasses-initiated voice / photo already set `page = "chat"` in `onDone` / `faceCapture`, unaffected.)
- **Glasses home did not show "charging" when plugged in**: the old check only accepted `EXTRA_PLUGGED != 0` and polled every 15s;
  now `plugged != 0 || status == CHARGING(2) || status == FULL(5)` (Rokid may report plugged=0), battery percentage prefers the sticky `EXTRA_LEVEL/EXTRA_SCALE`, and it is **event driven** (`DisposableEffect` + `ContextCompat.registerReceiver` on `ACTION_BATTERY_CHANGED` / `ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED`) with a 30s fallback poll.
- **`run.failed` / `run.interrupted` are no longer silently swallowed (phone)**: `Net.runEvents` used to lump `run.failed` / `run.interrupted` with `run.cancelled`, storing nothing, showing nothing, pushing nothing to the glasses.
  Now `run.cancelled` stays silent (user stopped it); `run.failed` / `run.interrupted` carry the error text (`error` / `turn_exit_reason`) into an error message in the store and push it to the glasses (any fallback `output` text is kept too).
- **Steps of a stopped turn show "Cancelled" (phone)**: a turn that was superseded by a new message or stopped by a model switch used to leave a static "Thinking… Ns" row under the user message. Now `Db.cancelRunSteps(runId)` keeps only the first step of that run and marks it `cancelled`; the UI shows "Cancelled" (`progress.cancelled`).
- **Phone session switch now syncs the glasses (phone)**: picking a session in the list / new session / deleting the current session also sends `T_SESSION_CHANGED` (previously only the glasses local command "new session" sent it) → the glasses clear the chat window and reload the current session's history.

### Changed — Switching model while a request is in flight drops it (phone)

- `setAgentModel()` now reuses "plan A" when `activeRunId` is set: `Net.runStop` + `sendGen++` +
  `sending=false` + clear the stream draft + `progress=idle` + toast "Stopped the previous turn".
  The glasses' settings model switch (`T_SET_MODEL`) goes through the same `setAgentModel`.

### Added — Approval / clarify cards (phone chat)

- `Net.runEvents` gained `approval.request` / `clarify.request` / `approval.settled` / `clarify.settled` callbacks;
  on a request it inserts a `role = approval|clarify` message into the chat stream (content = JSON: `pid`, `gen`, `run`,
  `base`, `command`, `description`, `choices` / `question`, `choices`, `multi`, `status`) — **stored in the chat DB for audit**.
- **Approval card**: breathing border + slight scale animation while pending; shows description / command; four buttons
  **Once / This session / Always / Deny** (filtered by the event's `choices`), mapped to `once/session/always/deny`;
  sends `POST /v1/runs/{id}/approval` (`{request_id, execution_generation, choice}`). Resolved cards look different:
  allowed = green border + "Allowed: Once", denied = red border + "Denied", expired = grey border + "Expired".
- **Clarify card**: shows the question, each option on its own full-width row button (no truncation, wraps fully),
  a single-line input below for another answer; bottom "Cancel" (sends empty `answer=""`) / "Send" (typed text wins,
  otherwise the selected option), posts `POST /v1/runs/{id}/clarify`; resolved shows "Answered: xxx" or "Cancelled".
- When a run ends (completed/cancelled/failed) or a `*.settled` event arrives, pending cards become "Expired".
- The answered clarify card keeps the **full question + full answer** (answer on its own line).
- **Glasses showing the same flow**: when an approval/clarify request arrives, the glasses chat shows "请在手机上审批 / 请在手机上澄清"; once answered or expired, the phone pushes the same message id again to update that row with the result (Allowed: Once / Denied / Expired / Answered: xxx / Cancelled); glasses history uses the same text.
- shortcut: `multi_select` is treated as single-select (the clarify answer is one string); add multi-select if ever needed.

### Known — still pending

- Approval/clarify cards were verified on real devices with injected card rows + a mock endpoint (the real Hermes clarify tool / approval policy was never triggered); the rest of the v0.6.0 list passed on real devices too.

## [v0.5.7] — 2026-12-18

Both apps bumped: phone `versionName` `0.4.7` → `0.5.7`, `versionCode` 12 → 13; glasses `versionName` `0.3.5` → `0.4.5`, `versionCode` 10 → 11. Two new frames (27/28) — **update both apps to get the new features** (an older glasses app simply ignores the new frames; it still works, it just won't show the notice card).

### Added — Local commands: say "command" to steer the glasses without waking the agent (both apps)

Say "**command**, switch agent, xiaokuku", "**command**, new session" or "**command**, face recognition" at the glasses and the
phone handles it locally — **nothing is sent to the api server and nothing is written to the agent conversation history**.
The glasses show the result immediately (agent switched / window cleared / thumbnail and recognition result pushed back).

- Only applies to **glasses input** (the check lives in the glasses speech path: WAV → local ASR on the phone → text goes
  through the local command parser first). Text you type on the phone is still sent to the agent as a normal message.
- Three commands, Chinese and English equally valid and mixable: **switch agent / change agent**, **new session**,
  **face recognition / face search**. Separators are forgiving (commas, spaces and colons are all optional).
- An unregistered command (e.g. "command, make me tea") answers "Unknown command" with the list of available commands and
  is **also not sent to the api server**.
- Success is silent (no pop-up); **only errors are surfaced**: a toast on the phone follows the UI language, and the
  glasses show a rounded-rectangle card over the whole UI (max 80vw wide, centered text, clear of the safe area,
  **auto-dismisses after 3 seconds**, double-tapping the temple closes it immediately; while it is up, a double tap
  only closes the card and does not run the page's normal double-tap action).

### Added — Pinyin tolerance: homophone slips from the ASR no longer break commands (phone)

The ASR often returns a homophone of the word you said (胖橘→胖桔, 老蒋→老将, 二皮脸→二皮连, 指令→指灵,
切换智能体→切換智能體). Command words and agent names are now additionally compared as **toneless pinyin**
(using Android's built-in `android.icu.text.Transliterator` — no third-party dependency).

- Agent name matching order: **exact match first** (first one wins on a tie) → **switch only on a unique pinyin match**
  → **on multiple matches, report an error and list the candidates instead of guessing**.
- Short forms work too ("胖橘" finds "希望胖橘").
- The pinyin-tolerant prefix only counts when a known command word follows it, so everyday phrases like "纸灵是什么"
  are still treated as normal conversation rather than a command.
- A self-check runs once at app start (failures are logged, never crash the app).

### Changed — Protocol

- `T_NOTICE = 27` (phone→glasses): the text of the error notice card.
- `T_SESSION_CHANGED = 28` (phone→glasses): the current session changed → the glasses clear the chat window and
  reload the history (a new session started on the phone previously did not reach the glasses).

## [v0.4.7] — 2026-12-17

Both apps bumped: phone `versionName` `0.3.2` → `0.4.7`, `versionCode` 11 → 12; glasses `versionName` `0.3.0` → `0.3.5`, `versionCode` 9 → 10. Two new frames (25/26), `T_TEXT_ME` / `T_HISTORY` carry attachment file names, and the phone DB goes to v10 — **update both apps together**.

### Added — Chat attachments and previews (both apps)

- **Attachment bar above the phone composer**: photo / camera / file (file only appears once cloud staging is configured in Settings), multi-select;
  the pending list shows one row per item (thumbnail or format icon + filename + size + delete X on the right); images go out as `image_url` data URLs.
- **Attachment messages preview on both ends**: images show a thumbnail (still a monochrome grayscale thumb on the glasses); other files
  (videos included) show one line — format icon + filename, ellipsised when long. Icons come from the iconfont shipped by 蒋老师
  (`res/font/iconfont.ttf`, same extension map in `FileGlyph.kt` on both apps, 80+ extensions, generic fallback icon).
- **Phone-sent messages (text / image / file) and the agent reply are pushed to the glasses chat in real time**
  (previously only rounds started on the glasses were mirrored).
- Fixed the "识别中" overlay sticking on user image bubbles (only shown while `faceTask` is set).

### Added — Local copies, tap-to-open, disk accounting (phone)

- Non-image files the user sends keep a local copy on the phone: `filesDir/face_img/a<msgId>_<i>_<original name>`; `message.attach` (DB v9) stores `[{n,p,b}]`.
- Tapping a file row in a chat bubble opens it with the system app for that format (FileProvider + `MimeTypeMap`).
- Deleting a session / clearing an agent's sessions / clearing all sessions / clearing history also removes the `a<id>_*` copies.
- DB v10 adds `message.att_bytes`; all four disk-usage totals (session list, agent card, settings, agent stats) include the attachment copy bytes.

### Added — Cloud staging and agent-returned media (phone + skill)

- New Settings card "网盘暂存空间": explanation + "扫码授权" (QR payload `LJD-NETDISK:1|feishu|<app_id>|<app_secret>`); once verified it reads
  "飞书网盘 yyyy.mm.dd 授权 [移除]"; credentials live in DataStore and the first auth auto-creates the `cj-lingjindu-temp` folder.
- Sending with attachments uploads them to Feishu Drive and appends `[附件] <filename>|feishu:<file_token>` to the message text; the `lingjindu`
  skill goes to 2.2.0 with new `scripts/gen-netdisk-qr.py` and `scripts/netdisk.py` (qr / pull / upload / upload-media with ffmpeg frame extraction),
  synced to 6 profiles; SKILL.md now states "run `netdisk.py pull` first when you see the marker". Upload → pull → byte-identical → cloud file deleted verified end to end.
- The phone parses `[媒体]` markers in agent replies → downloads from Feishu (with a first-frame thumbnail for video) → stores in DB (v8 `media_kind` /
  `media_path`) → deletes the cloud file → pushes the thumbnail to the glasses (video shows a play triangle); video/image bubbles on the phone open the
  system player / zoom view, audio shows a play button. **This path is compiled only; no real agent-returned media has been run yet.**

### Added — Glasses home status (on-device)

- New horizontal **battery icon** top right (positive nub on the left, filled by on-device percentage, `BatteryManager`, 15s refresh); while charging
  (`EXTRA_PLUGGED != 0`) the fill dims to 35% and a bright lightning bolt is drawn inside the battery.
- New **cellular signal bars** under the battery: four vertical bars ascending left to right, 24dp wide like the battery, top/bottom aligned with the
  date/time; the phone pushes `T_SIGNAL` right after connecting and then every 15s (`cellSignalLevel` reads the active data SIM, 0 bars without
  `READ_PHONE_STATE`); the phone manifest adds `READ_PHONE_STATE`.

### Added — Chat experience (both apps)

- Phone chat nav gains a switch icon + coral agent name on the left; tapping opens the registered agent list to switch; the model line is tappable and opens model selection.
- Process-step folding on both ends: on the phone, rounds with steps show "请求耗时 Ns 展开/收起"; expanding lists each step (thinking… / tool: xxx);
  collapsing keeps the bottom anchored, no auto-scroll when not at the bottom; new process rows / streaming drafts auto-scroll.
- Phone chat bubble text is selectable/copyable (`SelectionContainer`).
- Glasses gain `T_DEL_MSG=25`: delete a row by id (image too) with viewport anchoring instead of jumping to the bottom.
- Unrecognised faces: phone shows a "放弃" button under the photo (deletes message + image, notifies glasses to drop the row); Settings face card shows
  "未标识人脸：N 条" + "清空未标识人脸信息".
- Glasses home gains 10dp spacing above the "问" line.

### Changed — Protocol

- `T_DEL_MSG=25` (phone→glasses: `{id}` delete one message), `T_SIGNAL=26` (phone→glasses: `{level:0..4}` phone cellular signal bars).
- `T_TEXT_ME` payload gains `files` (array of non-image attachment file names); `T_HISTORY` item position 7 is the files array; `T_IMAGE` carries `kind` (image/video).

## [v0.3.2] — 2026-12-16

Both apps bumped: phone `versionName` `0.2.2` → `0.3.2`, `versionCode` 10 → 11; glasses `versionName` `0.2.0` → `0.3.0`, `versionCode` 8 → 9. Three new frames (22/23/24) and `HELLO` gains `model` — **update both apps together** (an old glasses app ignores unknown frames and loses model selection; an old phone app doesn't push models).

### Added — Model selection (phone app)

- **Per-agent LLM selection**: the agent card long-press menu gains "Choose LLM" (5-item menu); the dialog fetches the agent's
  `GET /p/<profile>/api/model/options` live — only `is_current` providers, model names only, embedding models filtered out by
  name (`embedding`, case-insensitive); first row "Agent default" (= send no `model`, use the profile default), the current one
  marked "current", with loading / failure states. Stored in `agent.model` (DB v6 → v7, `ALTER TABLE agent ADD COLUMN model`).
- **Agent card** gains a `模型 xxxx` line under LAN / WAN (shows "智能体默认" when unset).
- **Chat page top bar**: same nav height; the right side becomes two right-aligned rows (ctx icon/label style, vertically centred):
  model icon + current model name (ellipsis when long; `Ic.model` = the multi-subpath SVG from 蒋老师) over sending + context tokens.
- **Every turn carries the agent's `model`** (`/v1/runs` and the `/v1/chat/completions` fallback; empty = omit); the face-sync
  protocol phrase and the pairing self-intro reuse that agent's model too. Upstream rejections (403 / malformed / balance) fail
  loudly — no silent fallback to the default.

### Added — Model selection (glasses app)

- **Home page** gains a `当前使用模型` line under "当前 AGENT" (plain text; "智能体默认" when unset).
- **Settings page** gains "当前模型" below "当前智能体" (item 4, main list 6 → 7 items): the list is synced from the phone
  (= the current active agent's list), first row "智能体默认"; picking one sets **the active agent's** model (same store as
  the phone's choice for that agent).
- **Model list sub-page**: the list follows the temple swipes (selected row kept near the 4th visible line); when the selected
  name is too long (before confirming) it **scrolls horizontally** to show the full name (~40px/s, hold 2s at the end, back to
  the start, repeat; static when it fits); the current entry is marked "当前".
- The phone pushes "list + current" whenever it connects, when the phone changes the model, and after the glasses switch agent and re-handshake.

### Added — Protocol

- `T_MODEL_LIST_REQ=22` (glasses→phone: ask for the model list), `T_MODEL_LIST=23` (phone→glasses: `{models, current}`),
  `T_SET_MODEL=24` (glasses→phone: set model, empty = agent default); `HELLO` gains `model` (the active agent's model).

## [v0.2.2] — 2026-12-16

Phone only: `versionName` `0.2.1` → `0.2.2`, `versionCode` 9 → 10. The glasses app is unchanged (still `0.2.0` / 8); the protocol is unchanged, so the two can be mixed.

### Added — Phone app

- **Text input panel on the chat page**: **tap the centre round button** in chat to open it (press-and-hold is still voice) — a full-width bottom sheet with a fixed 6-line input
  (14u text / 1.45 line height, 145.8u tall, 14u side insets, 12u corners, `--control` fill) and the placeholder "输入消息… / Type a message…";
  the centre button switches to a **paper-plane send** icon (Jiang's SVG → `Ic.send`), and while the input is empty the button uses the opaque dim `--accent-off` (not an overall opacity, which would leak the background) and refuses to send.
  Sending uses the same path as voice (a new `sess-YYYYMMDD-HHmmss` session is created if none is active).
- **Draft persistence**: 500ms debounced save to DataStore (`Prefs.chatDraft`), flushed immediately on collapse / page switch, cleared and keys deleted after sending, restored on reopen;
  tapping anywhere outside the panel, another tab, sending, or switching pages collapses it.
- **Panel geometry**: while active the panel is flush to the left / right / bottom edges (16u top corners), the tab row grows to 60u (40u icons centred, aligned with the button centre),
  the round button sits 20u above the bottom and fully inside the panel, 10u between the input and the button top, panel height 247.8u (+ system safe area);
  the chat list's bottom inset grows accordingly (~178u). **No open/close animation** (instant switch).

### Changed — Phone app

- **Long-press recording and other bottom actions are disabled while the panel is open**; the bottom safe area now uses `windowInsetsPadding(WindowInsets.navigationBars ∪ WindowInsets.ime)`,
  fixing the extra ~18u added below the panel while the keyboard is up (it was stacking the navigation-bar inset on top of `imePadding`).

## [v0.2.1] — 2026-12-16

Phone only: `versionName` `0.2.0` → `0.2.1`, `versionCode` 8 → 9. The glasses app is unchanged (still `0.2.0` / 8); the protocol is unchanged, so the two can be mixed.

### Changed — Phone app

- **Recognize source menu reworked**: the old text dialog (title "Choose image source" + Cancel) is now an **orange-accent rounded icon panel** — no title, no Cancel, icon-only buttons ordered **camera / gallery / glasses** top to bottom (icons from the SVGs supplied by Jiang; `Icons.kt` gains `camera` / `album` / `glasses`; `FaceMenuRow` and the `face.pickTitle` strings are gone).
  The panel is positioned from the nav "Recognize" button's window coordinates so the bottom **glasses button sits exactly on top of it** (finger doesn't move: tap again to shoot with the glasses); the glasses icon dims while the glasses are disconnected.
- **Menu polish**: one 1u white-28% divider between each pair of buttons; open/close animates with fade + scale (140~160ms, origin at bottom centre so it unfolds upward from the glasses button; `MutableTransitionState` + `AnimatedVisibility`, so the `Popup` stays mounted until the exit animation finishes).
- **Face result row in chat**: now a purple-accent (`--accent3`) rounded rectangle with white 12sp Medium text; matched name / no face found / recognition failed / the "Enroll face" button all share this chip.

## [v0.2.0] — 2026-12-16

Both apps unify on `versionName` `0.2.0` with `versionCode` 8 each (glasses 7 → 8; the phone was already at 8).

### Added — Phone app

- **Photo face recognition**: the bottom nav now has five slots (agents / placeholder / centre mic / recognize / settings; the four icons are the design SVGs wired into `Icons.kt`). Tapping "Recognize" —
  if the face model is missing it offers to download it (`ghostface_fp32.onnx`, 16.2MB, ModelScope first / GitHub fallback, cancellable and deletable);
  once downloaded it offers three sources: glasses photo (only when the glasses are connected) / phone camera / gallery.
  - On-device pipeline: ML Kit face detection (bundled, largest face + 5 landmarks) → 5-point Umeyama alignment to 112×112 → ONNX Runtime `ghostface_fp32.onnx` (512-d, L2-normalised).
  - The image becomes a user bubble in chat (max 50vw, 2px padding, rounded, tap to zoom); while recognising it carries a 0.5-opacity scrim + 「识别中」; the result appears below the image when done.
  - SQLite v5: `message` gains `img_path / img_bytes / face_task / face_result` (images live in `filesDir/face_img/`, their bytes count toward disk usage and every cleanup path); Settings gains a "face recognition model" card (downloaded/pending + progress/cancel/delete).
- **On-phone face library (SQLite v6)**: new tables `face_person` / `face_template` (with dirty flag and revision; the computer stays the source of truth).
  Recognition takes the max cosine over all templates (threshold 0.25, one notch looser than the PC's 0.275 to absorb the ML Kit vs SCRFD alignment gap) → shows the name below the image;
  an unknown face (`face.unknown`) no longer shows "not enrolled" text — instead an "人脸入库 / Enroll face" action appears below the image → dialog with Name (single line) + Note (multi-line, ~5 rows high by default, max 10 lines, optional) → Discard / Confirm → stored locally (same name appends a template, cos ≥ 0.80 counts as duplicate and is rejected, max 10 templates per person), and the result switches to the name.
- **Sync section in the "face recognition model" Settings card**: shows "last sync" (only written after a successful sync; "never synced" otherwise), "people in local library" (distinct `person_id`), and a "sync face library" button;
  while syncing the button is disabled with a spinner + 「正在同步…」, running in the background without blocking the UI. Flow: on the same Wi-Fi, probe the LAN `/health` first (otherwise prompt to join the same Wi-Fi);
  if reachable, send the fixed message 「开始人脸库同步」 to the active agent → parse its reply `{"sync":{"ready":true,"host":…,"port":…}}` → POST `http://host:port/sync` with `API_SERVER_KEY` Bearer (uploads local dirty + pulls the delta since `since`) → applied to the local DB.
- **Agent connection mode (first Settings card)**: segmented 自动 / 仅局域网 / 仅外网 plus a hint line. "Auto" = the existing behaviour (probe LAN, prefer LAN, fall back to WAN);
  "LAN only" / "WAN only" tries only that address (falls back to "Auto" when the agent has just one address). Stored in DataStore; switching clears the route-probe cache.

### Added — Glasses app

- **Silent photo sent to the phone**: new frames `T_TAKE_PHOTO = 18` (phone → glasses, with requestId) and `T_PHOTO = 19` (glasses → phone, JPEG bytes).
  The glasses app now uses CameraX (custom `CameraSelector`, since the glasses camera does not report `LENS_FACING`) plus a resident `foregroundServiceType="camera"` foreground service (`CaptureService` / `SilentPhoto`) so it can shoot with the screen off / in background; `AndroidManifest` gains the `CAMERA` permission (grant or `pm grant` on first use).
- **Thumbnails in chat**: new frame `T_IMAGE = 20` (phone → glasses, `{id, ts, img}` base64 grayscale thumbnail); `T_HISTORY` rows gain a 5th field `img`;
  the glasses app draws it as brightness → green alpha over `0xFF8CFFB0` (`filesDir/chat_img/`; SharedPreferences keep only file names).
- **Five-page state machine and interaction revamp**: `home / chat / settings / tools / face`. **A tap on home now opens chat** (recording moved to a tap on chat),
  **swipe-back on home opens the new tools page** (previously it opened chat); swipe-forward still opens settings; the home footer hints were updated to match.
- **tools page**: a vertical list of `icon + name`; **the selected item is pinned to the centre of the safe area** and items further away scale down and dim (pseudo-3D; no inverted highlight: bright green when selected, dim green otherwise);
  swipe-forward moves the selection up, swipe-back down, tap enters, **double-tap returns home**. The first tool is 「人脸识别或录入」 (face recognition / enrolment) with the same SVG icon as the phone app (new `Icons.kt` on the glasses side).
- **face (face-recognition capture) page**: a static focus frame (four corner brackets) in the centre plus two hint lines at the bottom (`单击拍照识别` / `双击返回`); **no camera preview** (the lens is transparent).
  Tap → `SilentPhoto` takes one shot (longest side 1280 / JPEG q80, no cropping) → `T_PHOTO` to the phone → **the app then switches to chat automatically**; if the phone is not connected it stays on the page with `需连接手机`; **double-tap returns to tools**.
- **Face recognition result echoed on the glasses**: new frame `T_FACE = 21` (phone → glasses, `{id, result}`); `T_HISTORY` rows gain a 6th field `face`.
  In chat a single result line appears under the thumbnail: a matched name (bright green), `face.unknown` → small text `可在手机端录入`, `未检测到人脸`, `识别失败`;
  **home "last conversation"** shows `人脸识别结果：XXX` (name / 未录入 / 未检测到人脸 / 识别失败 / 识别中…) whenever the newest message is an image message.
  The phone pushes the result over `T_FACE` when recognition finishes (and after a phone-side enrolment renames the face), and history reloads carry the result too.

### Fixed — Glasses app

- **Photos came out rotated 90° clockwise** (both the glasses thumbnail and the phone-side image): `SilentPhoto.compress` re-encoded via `BitmapFactory.decodeFile`,
  which ignores the rotation CameraX stores in the temp file's EXIF → it now reads `ExifInterface` `TAG_ORIENTATION` and rotates the pixels upright before scaling/compressing.
- **Result line pushed out of the viewport**: after `onImage` / `onFace` made the last message taller the LazyColumn did not scroll back to the end → it now re-scrolls to the bottom when already at the bottom.

### Added — Hermes skill (`hermes/skills/lingjindu/`)

- **PC-side face library (source of truth)**: new `scripts/face.py` (`check` / `init` / `enroll` / `list`) — SCRFD det_500m → 5-point alignment 112×112 → GhostFaceNets fp32,
  SQLite `face.db` (`person` / `template` / `meta`, `library_revision`). Data lives in `cj-lingjindu/` under the executing agent's workspace
  (`--root` > env `CJ_LINGJINDU_DIR` > `<cwd>/cj-lingjindu`; several local profiles may share one copy). `init` idempotently builds the venv / downloads the models (sha256 checked) / creates the DB;
  `enroll` supports `--note`, `--pick N` (pick the N-th face left-to-right by box x on group photos), `--force`; same-person cos ≥ 0.80 is rejected as duplicate, matching someone else ≥ 0.275 reports `conflict_with_existing`; max 10 templates per person (oldest dropped).
- **On-demand sync server**: new `scripts/sync_server.py` (stdlib only, no venv python needed): `--detach` launches a temporary HTTP server detached from the session (`DETACHED_PROCESS`, OS-assigned port,
  exits after 30 s idle / 120 s max, and right after one successful `POST /sync`); `POST /sync` authenticates with `API_SERVER_KEY` (Bearer) read from the local hermes `.env`,
  merges uploaded dirty entries and returns the delta since `since` (including tombstones `deleted=1` and a `merged` id map); on the 「开始人脸库同步」 message the agent replies with the exact `{"sync":{...}}` JSON line the script printed.
- SKILL.md: description / When to Use extended to face enrolment and sync; new "face library sync" section (command, reply format, protocol, merge rules, pitfalls).

### Fixed — Phone app

- **ONNX Runtime vs sherpa-onnx `libonnxruntime.so` clash** (device `dlopen: cannot locate symbol "OrtGetApiBase"` → `face.error|model`):
  the Maven `onnxruntime-android:1.20.0` AAR's `.so` was renamed to `libortface.so` and repackaged as a local AAR (`phone/app/libs/ortface/`) so both runtimes coexist under distinct sonames (APK +17.5MB).

## [v0.1.5] — 2026-12-15

Both apps bump `versionName` by 0.0.1 from `0.1.4` to `0.1.5` and `versionCode` by 1 (6 → 7).

### Added — Glasses app

- **Date/time on the right of the home title**: two right-aligned lines beside the title — the date
  `yyyy.mm.dd (weekday)` (10sp, dim green) on top and the time `HH:mm` (24-hour, 16sp, bright green)
  below, refreshed every second; the two lines together match the height of the 「灵津渡」 title
  (matches the HTML emulator `glasses/ui-emulator`).

### Changed — Glasses app

- **Safe areas are now 30px top (20dp) / 80px bottom (53dp)** across home / chat / settings
  (previously 50px / 100px).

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

[Unreleased]: https://github.com/Jiangcat8301/cj-lingjindu/compare/v0.6.2...HEAD
[v0.6.2]: https://github.com/Jiangcat8301/cj-lingjindu/compare/v0.6.0...v0.6.2
[v0.6.0]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.6.0
[v0.5.7]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.5.7
[v0.1.5]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.5
[v0.1.4]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.4
[v0.1.3]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.3
[v0.1.0]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.0
[v0.1.1]: https://github.com/Jiangcat8301/cj-lingjindu/releases/tag/v0.1.1
