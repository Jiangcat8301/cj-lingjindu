# 灵津渡 (LINGJINDU) · 眼镜端

Talk to your own [Hermes Agent](https://hermes-agent.nousresearch.com/)
from Rokid Glasses. Ask by voice; the reply streams onto the display and is
read aloud, then it listens again so you can keep the conversation going.

应用名 **灵津渡**（英文 `LINGJINDU`），AIUI 应用清单在 `app.json`。

本应用早期基于 [`ShaBP/rokid-glasses-bots`](https://github.com/ShaBP/rokid-glasses-bots)
的 Hermes Bot 开发，**衷心感谢原作者及所有贡献者**。

See the [main README](../README.md) for requirements, installing on the
glasses, the key and the tunnel.

## Using it

| You do | It does |
|---|---|
| "Hi Rokid, open 灵津渡" | Opens on your last exchange and starts listening. |
| Speak | Sends it once you've been quiet for about 3 seconds (short pauses are fine). |
| Tap the temple | Talk now · send now (while listening) · cancel (while thinking) · interrupt a spoken reply and talk. |
| Swipe | Next / previous page of a long reply; before page 1, earlier exchanges. While it's listening, a swipe stops listening (nothing is sent) so you can read. |
| Swipe past the last page | Opens the **menu**. |
| Double tap (Back) | Steps out of a submenu, or closes the app. |

**Menu:** Talk · Earlier replies › (this conversation, newest first) · New
conversation · Past conversations › · Quick asks › (weather, headlines) ·
More › (repeat last reply, ask again, Fast/Smart mode, Settings › (speak
replies, keep listening, scan setup QR), close).

**Voice commands** (say them instead of a question):

- "new conversation" / "new chat" / "start over": a fresh conversation.
  Shorter history means faster replies.
- "smart mode" / "fast mode": switch model (see below).
- "scan" / "setup": reopen the QR scanner.

**Replies are kept short.** Every request tells your agent it is answering on
glasses: very short replies, no markdown, and that your words come from
speech-to-text, so it should work out misheard words, say up front if it
assumed something ("Assuming you meant Paris: …"), or ask one short
question. This is sent as the request's `instructions`
(`GLASSES_INSTRUCTIONS` in `lib/hermes.js`), so your agent's own settings
don't change.

**History:** the glasses keep your last 10 conversations (30 exchanges each)
so the app opens where you left off. Hermes keeps the full history on your
server, so resuming a past conversation continues it with its context.

## Set up your server

1. **Turn on Hermes' API server**, bound to localhost only. In the profile's
   `.env` (Windows: `%LOCALAPPDATA%\hermes\profiles\<profile>\.env`):

   ```bash
   API_SERVER_ENABLED=true
   API_SERVER_HOST=127.0.0.1
   API_SERVER_PORT=8642
   API_SERVER_KEY=<a long random value: openssl rand -hex 32>
   ```

   Restart that profile's gateway so it picks this up (however you run it, for
   example `hermes -p <profile> gateway restart`).

2. **Publish it with frp.** The server's `frpc` forwards a public port to the
   local API server; the glasses then talk to `http://<your-domain>:<port>`.
   One proxy in `frpc.toml`:

   ```toml
   [[proxies]]
   name = "lingjindu"
   type = "tcp"            # plain TCP forward: the glasses send plain HTTP
   localIP = "127.0.0.1"
   localPort = 8642
   remotePort = 19000      # the public port on the frps server
   ```

   `type = "tcp"` forwards the byte stream untouched, which is what plain
   HTTP needs. (`type = "http"` is frp's vhost reverse proxy — it routes by
   Host header and needs a domain with a matching vhost entry, not a bare
   port.) Reload without dropping the other tunnels:

   ```bash
   frpc verify -c frpc.toml && frpc reload -c frpc.toml
   ```

3. **Show the setup QR code** when the app asks for it:

   Ask your Hermes agent for a pairing code — it runs the
   [`rokid-glasses-pair` skill](../skills/rokid-glasses-pair/SKILL.md), reads
   `API_SERVER_KEY` from its own profile's `.env`, and hands you the code as
   an image. Point the glasses at it and tap the temple.

   The QR holds the URL and the API key; the glasses keep them in local
   storage, so nothing secret is baked into the app package.

### Optional: fast and smart models

The app asks for the model `glasses` (fast mode) or `glasses-smart` (smart
mode). If your Hermes config has no routes with those names, both use your
agent's normal model. To pick models for the glasses, add routes to the
profile's `config.yaml` and restart that profile's gateway:

```yaml
platforms:
  api_server:
    model_routes:
      glasses:          # fast mode: pick your quickest model
        model: <fast-model>
        provider: <provider>
      glasses-smart:    # smart mode: slower, more careful
        model: <smart-model>
        provider: <provider>
```

Fast mode also turns the model's thinking step off
(`reasoning_effort: "none"`), which saved about a second per reply in
testing. A short, quick model makes the glasses feel much better than a
smart, slow one.

## How it works

- `POST /v1/responses` on your Hermes API server, streamed, with a named
  `conversation` so Hermes keeps the history. Tool use shows as "Using …".
- Cancel closes the stream, so Hermes stops the turn too.
- `lib/listen.js` keeps listening across pauses: the glasses' recognizer
  stops at the first pause, so a new segment is started and the words are
  joined. Tune `PAUSE_MS` there.
- Nothing scrolls from code on the glasses, so long replies are split into
  pages (`LINE_UNITS` and `PAGE_ROWS` in the page set the size).
- Settings (URL, key, conversation, modes) and history live in the glasses'
  local storage, never in the package.

## Developing

- `npx @yodaos-pkg/aix-cli show .` checks the app definition;
  `npx @yodaos-pkg/aix-cli pack . -o lingjindu.aix` builds a package.
- `npx @yodaos-pkg/aix-cli preview --dev .` runs Rokid's web simulator (no
  microphone or camera, and it can't reach your server, so it's for layout
  and keys only).
- Bump `version` in `app.json`, `lib/version.js` and `AGENTS.md` together
  (`python rokid-utils/check-versions.py` checks they match).

## Not yet verified on the glasses

- Speak-then-listen timing: Rokid has no "finished speaking" event, so
  `lib/speak.js` watches the audio player with a backup timer.
- Restarting recognition right after a pause (`lib/listen.js`): if the
  glasses refuse, it sends what it heard so far.
- Requests passed in by Rokid's assistant ("Hi Rokid, ask 灵津渡 …") or
  an AI Shortcut, via the page's `prompt` input.
