package com.youthimpacthub.lingjindu.rokid

import android.content.Context
import org.json.JSONArray

/**
 * 一条聊天消息：id（手机端 SQLite 的 message.id，0 = 无 id）+ 文本 + 是不是我说的 + 时间戳（毫秒）。
 */
data class ChatMsg(val id: Long, val text: String, val mine: Boolean, val ts: Long = 0L)

/**
 * chat 历史本地缓存：眼镜 App 被杀/重启后 home 的「最后对话」和 chat 页不该变空。
 * 只留最近 200 条（够翻几页），存 SharedPreferences 一个 JSON 串。
 */
object History {
    private const val PREF = "chat"
    private const val KEY = "lines"
    private const val KEEP = 200

    fun load(ctx: Context): List<ChatMsg> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                ChatMsg(o.optLong("i"), o.optString("t"), o.optBoolean("m"), o.optLong("ts"))
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun save(ctx: Context, lines: List<ChatMsg>) {
        val arr = JSONArray()
        lines.takeLast(KEEP).forEach { m ->
            arr.put(org.json.JSONObject().put("i", m.id).put("t", m.text).put("m", m.mine).put("ts", m.ts))
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, arr.toString()).apply()
    }
}
