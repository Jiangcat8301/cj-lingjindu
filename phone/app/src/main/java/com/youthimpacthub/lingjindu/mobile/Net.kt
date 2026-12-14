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

    class Reply(val text: String)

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
            val c = open("$base/health", null)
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
            .put("model", model)
            .put("stream", false)
            .put(
                "messages",
                org.json.JSONArray().put(JSONObject().put("role", "user").put("content", prompt)),
            )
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
            Reply(text)
        } finally {
            c.disconnect()
        }
    }

    private fun open(
        url: String,
        key: String?,
        method: String = "GET",
        sessionId: String? = null,
    ): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 8_000
        c.readTimeout = 300_000   // agent 跑多轮工具时回包常超 2 分钟，120s 会误报 timeout
        c.setRequestProperty("Accept", "application/json")
        if (key != null) c.setRequestProperty("Authorization", "Bearer $key")
        if (method == "POST") c.setRequestProperty("Content-Type", "application/json")
        if (sessionId != null) c.setRequestProperty("X-Hermes-Session-Id", sessionId)
        return c
    }

    private fun body(c: HttpURLConnection): String = c.inputStream.use(InputStream::readBytes).decodeToString()
}
