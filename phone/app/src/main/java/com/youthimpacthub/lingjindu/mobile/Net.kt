package com.youthimpacthub.lingjindu.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class ApiException(val code: Int, msg: String) : IOException(msg)

/**
 * 配对码 → 探活 → 取名 → 自我介绍 → 对话，四步都直连 Hermes API server。
 * 探活不带 key（能分开报"地址错"和"key 错"）；对话按 X-Hermes-Session-Id 续接。
 */
object Net {

    class Reply(val text: String, val promptTokens: Int = 0)

    /**
     * 两个地址（内网 / 外网）的可达性。
     *
     * 规则（2026-12-14 蒋老师要求）：
     * - 默认用**内网**；内网连不到 → fallback 到**外网**。
     * - 选路靠发送前探一次内网（10 分钟内复用），不轮询。
     */
    data class Endpoints(val lan: String = "", val wan: String = "")

    /** 探活：返回能用的那个 base（内网优先），两个都不通返回空串。 */
    suspend fun pickBase(ep: Endpoints): String = withContext(Dispatchers.IO) {
        if (ep.lan.isNotBlank() && health(ep.lan)) return@withContext ep.lan
        if (ep.wan.isNotBlank() && health(ep.wan)) return@withContext ep.wan
        ""
    }

    /** 单个地址探活（不带 key）。 */
    suspend fun health(base: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val c = open("$base/health", null, connectTimeoutMs = 2_000)   // 探活别等满 8s
            try {
                c.responseCode == 200
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun models(base: String, key: String): List<String> = withContext(Dispatchers.IO) {
        val c = open("$base/v1/models", key)
        try {
            val code = c.responseCode
            if (code != 200) throw ApiException(code, "models HTTP $code")
            val root = JSONObject(body(c))
            val arr = root.optJSONArray("data") ?: return@withContext emptyList()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id")?.ifBlank { null } }
        } finally {
            c.disconnect()
        }
    }

    /**
     * 模型清单：`GET /api/model/options`，只取 is_current 的 provider（未激活的 provider 的模型不可用），
     * 只要模型名；排除 embedding 模型（payload 里没有类型字段，只能按名字含 "embedding" 判断）。
     */
    suspend fun modelOptions(base: String, key: String): List<String> = withContext(Dispatchers.IO) {
        val c = open("$base/api/model/options", key)
        try {
            val code = c.responseCode
            if (code != 200) throw ApiException(code, "options HTTP $code")
            val arr = JSONObject(body(c)).optJSONArray("providers") ?: return@withContext emptyList()
            val out = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                if (!p.optBoolean("is_current")) continue
                val models = p.optJSONArray("models") ?: continue
                for (j in 0 until models.length()) {
                    val id = models.optString(j)
                    if (id.isBlank() || id.contains("embedding", ignoreCase = true)) continue
                    out.add(id)
                }
            }
            out.toList()
        } finally {
            c.disconnect()
        }
    }

    /**
     * 对话：**按顺序试多个 base**（内网优先、外网兜底），第一个成功的就是本次用的地址。
     * 全部失败 → 抛最后一个异常。
     */
    suspend fun chatAny(
        bases: List<String>,
        key: String,
        model: String,
        sessionId: String?,
        prompt: String,
    ): Reply {
        var last: Throwable = IOException("err.net.noEndpoint")
        for (b in bases) {
            if (b.isBlank()) continue
            try {
                return chat(b, key, model, sessionId, prompt)
            } catch (e: Throwable) {
                last = e
            }
        }
        throw last
    }

    suspend fun chat(
        base: String,
        key: String,
        model: String,
        sessionId: String?,
        prompt: String,
    ): Reply = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("stream", false)
            .put(
                "messages",
                org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt)),
            )
        if (model.isNotBlank()) payload.put("model", model)
        val c = open("$base/v1/chat/completions", key, "POST", sessionId)
        try {
            c.doOutput = true
            c.outputStream.use { it.write(payload.toString().toByteArray()) }
            val code = c.responseCode
            if (code != 200) throw ApiException(code, "chat HTTP $code")
            val root = JSONObject(body(c))
            val text = root.optJSONArray("choices")
                ?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
            if (text.isBlank()) throw IOException("empty reply")
            // 本轮送进模型的完整上下文长度（= 下一轮要发的量）
            Reply(text, root.optJSONObject("usage")?.optInt("prompt_tokens") ?: 0)
        } finally {
            c.disconnect()
        }
    }

    // ---- /v1/runs：让"后一条指令订前一条"成立（steer 需要 run_id，chat/completions 没有）----

    /** 一次运行：run_id + 服务端会话 id */
    class Run(val runId: String, val sessionId: String)

    /** 提交一个 run（按 session_id 续接上下文） */
    suspend fun runStart(
        base: String, key: String, model: String, sessionId: String, input: String,
        imageParts: List<String> = emptyList(),
    ): Run = withContext(Dispatchers.IO) {
        val inp: Any = if (imageParts.isEmpty()) input else org.json.JSONArray().put(
            JSONObject().put("role", "user").put("content", org.json.JSONArray().apply {
                if (input.isNotBlank()) put(JSONObject().put("type", "text").put("text", input))
                imageParts.forEach { u ->
                    put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", u)))
                }
            })
        )
        val payload = JSONObject().put("input", inp).put("session_id", sessionId)
        if (model.isNotBlank()) payload.put("model", model)
        val c = open("$base/v1/runs", key, "POST")
        try {
            c.doOutput = true
            c.outputStream.use { it.write(payload.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) throw ApiException(code, "run HTTP $code")   // 服务端返回 202 Accepted
            val root = JSONObject(body(c))
            val rid = root.optString("run_id")
            if (rid.isBlank()) throw IOException("no run_id")
            Run(rid, root.optString("session_id", sessionId))
        } finally {
            c.disconnect()
        }
    }

    /**
     * 停掉正在跑的 run（方案 A：新指令来了就丢掉上一轮）。
     * 服务端返回 200 {status:"stopping"}，随后事件流会收到 run.cancelled。
     */
    suspend fun runStop(base: String, key: String, runId: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val c = open("$base/v1/runs/$runId/stop", key, "POST")
                try {
                    c.doOutput = true
                    c.outputStream.use { it.write("{}".toByteArray()) }
                    val ok = c.responseCode in 200..299
                    if (!ok) android.util.Log.i("lingjindu", "stop $runId HTTP ${c.responseCode}")
                    ok
                } finally {
                    c.disconnect()
                }
            } catch (e: Throwable) {
                android.util.Log.i("lingjindu", "stop $runId failed: $e")
                false
            }
        }

    /**
     * 回答审批 / 澄清（canonical 路径要求恰好 3 个字段）。
     * 返回 null = 成功；否则为错误文案（含 HTTP 码与响应体）。generation < 0 表示旧式事件没带代号 → 不传该字段。
     */
    suspend fun runApproval(
        base: String, key: String, runId: String,
        promptId: String, generation: Int, choice: String,
    ): String? = withContext(Dispatchers.IO) {
        val body = JSONObject().put("request_id", promptId).put("choice", choice)
        if (generation >= 0) body.put("execution_generation", generation)
        postControl(base, key, "$base/v1/runs/$runId/approval", body)
    }

    suspend fun runClarify(
        base: String, key: String, runId: String,
        promptId: String, generation: Int, answer: String,
    ): String? = withContext(Dispatchers.IO) {
        val body = JSONObject().put("request_id", promptId).put("answer", answer)
        if (generation >= 0) body.put("execution_generation", generation)
        postControl(base, key, "$base/v1/runs/$runId/clarify", body)
    }

    private fun postControl(base: String, key: String, url: String, body: JSONObject): String? {
        val c = open(url, key, "POST")
        return try {
            c.doOutput = true
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code in 200..299) null
            else {
                val err = try { c.errorStream?.use { it.readBytes().decodeToString() } ?: "" } catch (_: Throwable) { "" }
                "HTTP $code $err".trim()
            }
        } catch (e: Throwable) {
            e.message ?: "error"
        } finally {
            c.disconnect()
        }
    }

    /** 一轮的结果：cancelled = 被 stop 掉了（没有回答，别当正常回复落库）；promptTokens = 本轮上下文长度；error = run.failed / run.interrupted 的错误文案（空 = 正常） */
    class RunResult(val text: String, val cancelled: Boolean, val promptTokens: Int = 0, val error: String = "")

    /** 读事件流直到 run.completed / run.cancelled；onDelta 逐段回调，工具事件回调只带 id 与工具名 */
    suspend fun runEvents(
        base: String, key: String, runId: String,
        onDelta: (String) -> Unit = {},
        onToolStart: (String, String) -> Unit = { _, _ -> },
        onToolComplete: (String, String) -> Unit = { _, _ -> },
        onFirstDelta: () -> Unit = {},
        onApproval: (JSONObject) -> Unit = {},
        onClarify: (JSONObject) -> Unit = {},
        onSettled: (String) -> Unit = {},
    ): RunResult = withContext(Dispatchers.IO) {
        val c = open("$base/v1/runs/$runId/events", key, "GET")
        try {
            c.setRequestProperty("Accept", "text/event-stream")
            val acc = StringBuilder()
            var out = ""
            var cancelled = false
            var failed = ""
            var promptTokens = 0
            var sawDelta = false
            val reader = c.inputStream.bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue      // ": keepalive" 之类直接跳过
                val raw = line.removePrefix("data:").trim()
                if (raw.isEmpty() || raw == "[DONE]") continue
                val ev = try { JSONObject(raw) } catch (e: Throwable) { continue }
                when (ev.optString("event")) {
                    "message.delta" -> ev.optString("delta").takeIf { it.isNotEmpty() }?.let {
                        if (!sawDelta) { sawDelta = true; onFirstDelta() }
                        acc.append(it); onDelta(it)
                    }
                    "tool.started" -> {
                        val id = ev.optString("tool_call_id")
                        if (id.isNotBlank()) onToolStart(id, ev.optString("tool"))
                    }
                    "tool.completed" -> {
                        val id = ev.optString("tool_call_id")
                        if (id.isNotBlank()) onToolComplete(id, ev.optString("tool"))
                    }
                    "run.completed" -> {
                        out = ev.optString("output")
                        // runs 的 usage.input_tokens = 本轮 prompt_tokens（实测同会话逐轮递增）
                        promptTokens = ev.optJSONObject("usage")?.optInt("input_tokens") ?: 0
                        break
                    }
                    "run.cancelled" -> {
                        cancelled = true
                        break
                    }
                    "approval.request" -> onApproval(ev)
                    "clarify.request" -> onClarify(ev)
                    "approval.settled", "clarify.settled" ->
                        ev.optString("prompt_id").ifBlank { ev.optString("request_id") }
                            .takeIf { it.isNotBlank() }?.let { onSettled(it) }
                    "run.failed", "run.interrupted" -> {
                        // 失败/中断：错误文案透出（上游报错 / 网关中断 / 迭代预算用尽）；不当作 cancelled 静默
                        out = ev.optString("output")
                        failed = ev.optString("error")
                            .ifBlank { ev.optString("turn_exit_reason") }
                            .ifBlank { "run.failed" }
                        break
                    }
                }
            }
            if (out.isBlank() && !cancelled && failed.isBlank()) out = acc.toString()
            RunResult(out, cancelled, promptTokens, failed)
        } finally {
            c.disconnect()
        }
    }

    /**
     * 人脸库同步拉取：POST http://host:port/sync（Authorization: Bearer <API_SERVER_KEY>）。
     * host/port 来自 agent 回复里 {"sync":{"host":...,"port":...}}。
     */
    suspend fun syncPost(host: String, port: Int, key: String, json: String): String =
        withContext(Dispatchers.IO) {
            val c = URL("http://$host:$port/sync").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 5_000
            c.readTimeout = 60_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer $key")
            try {
                c.outputStream.use { it.write(json.toByteArray()) }
                val code = c.responseCode
                if (code != 200) throw ApiException(code, "sync HTTP $code")
                body(c)
            } finally {
                c.disconnect()
            }
        }

    private fun open(
        url: String,
        key: String?,
        method: String = "GET",
        sessionId: String? = null,
        connectTimeoutMs: Int = 8_000,
    ): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = connectTimeoutMs
        c.readTimeout = 300_000   // agent 跑多轮工具时回包常超 2 分钟，120s 会误报 timeout
        c.setRequestProperty("Accept", "application/json")
        if (key != null) c.setRequestProperty("Authorization", "Bearer $key")
        if (method == "POST") c.setRequestProperty("Content-Type", "application/json")
        if (sessionId != null) c.setRequestProperty("X-Hermes-Session-Id", sessionId)
        return c
    }

    private fun body(c: HttpURLConnection): String = c.inputStream.use(InputStream::readBytes).decodeToString()
}
