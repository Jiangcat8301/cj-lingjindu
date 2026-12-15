package com.youthimpacthub.lingjindu.rokid

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import java.io.File

/**
 * 一条聊天消息：id（手机端 SQLite 的 message.id，0 = 无 id）+ 文本 + 是不是我说的 + 时间戳（毫秒）
 * + img（眼镜端本地小图文件名，空 = 纯文本消息）+ face（人脸识别结果，空 = 无）。
 */
data class ChatMsg(
    val id: Long, val text: String, val mine: Boolean, val ts: Long = 0L,
    val img: String = "", val face: String = "",
)

/**
 * chat 历史本地缓存：眼镜 App 被杀/重启后 home 的「最后对话」和 chat 页不该变空。
 * 只留最近 200 条（够翻几页），存 SharedPreferences 一个 JSON 串。
 * 小图存文件（filesDir/chat_img/），JSON 里只存文件名（不把 base64 塞进 prefs）。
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
                ChatMsg(o.optLong("i"), o.optString("t"), o.optBoolean("m"), o.optLong("ts"), o.optString("g"), o.optString("f"))
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun save(ctx: Context, lines: List<ChatMsg>) {
        val arr = JSONArray()
        lines.takeLast(KEEP).forEach { m ->
            arr.put(
                org.json.JSONObject()
                    .put("i", m.id).put("t", m.text).put("m", m.mine).put("ts", m.ts).put("g", m.img).put("f", m.face),
            )
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, arr.toString()).apply()
    }

    fun imgDir(ctx: Context): File = File(ctx.filesDir, "chat_img").also { it.mkdirs() }

    fun imgFile(ctx: Context, name: String): File = File(imgDir(ctx), name)

    /** 把手机发来的 base64 小图写到本地文件，返回文件名（失败返回空串）。 */
    fun saveImage(ctx: Context, id: Long, base64: String): String {
        if (base64.isBlank()) return ""
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val name = "img_$id.jpg"
            imgFile(ctx, name).writeBytes(bytes)
            name
        } catch (t: Throwable) {
            ""
        }
    }

    fun clearImages(ctx: Context) {
        try { imgDir(ctx).listFiles()?.forEach { it.delete() } } catch (_: Throwable) {}
    }
}
