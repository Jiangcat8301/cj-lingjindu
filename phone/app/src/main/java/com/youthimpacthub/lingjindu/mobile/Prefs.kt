package com.youthimpacthub.lingjindu.mobile

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.settings by preferencesDataStore("settings")

/** 两个设置项：会话时间显示方式、语言。纯渲染层偏好。 */
object Prefs {
    private val TIME = stringPreferencesKey("timeMode")
    private val LANG = stringPreferencesKey("language")
    private val THEME = stringPreferencesKey("theme")
    private val GLASSES_ADDR = stringPreferencesKey("glassesAddress")
    private val GLASSES_VER = stringPreferencesKey("glassesVersion")
    private val GLASSES_TOKEN = stringPreferencesKey("glassesToken")
    private val PUNCT_DISABLED = booleanPreferencesKey("punctDisabled")
    private val NET_MODE = stringPreferencesKey("netMode")
    private val FACE_SYNC_AT = longPreferencesKey("faceSyncAt")
    private val FACE_SYNC_REV = stringPreferencesKey("faceSyncRev")
    private val CHAT_DRAFT = stringPreferencesKey("chatDraft")
    private val ND_ID = stringPreferencesKey("netdiskFeishuId")
    private val ND_SECRET = stringPreferencesKey("netdiskFeishuSecret")
    private val ND_AT = longPreferencesKey("netdiskFeishuAt")
    private val ND_FOLDER = stringPreferencesKey("netdiskFeishuFolder")

    /** 已配对网盘（目前只有飞书）：(app_id, app_secret, 授权时刻 ms)；未配置 = null。 */
    suspend fun readNetdisk(ctx: Context): Triple<String, String, Long>? {
        val p = ctx.settings.data.first()
        val id = p[ND_ID] ?: return null
        val sec = p[ND_SECRET] ?: return null
        return Triple(id, sec, p[ND_AT] ?: 0L)
    }

    suspend fun setNetdisk(ctx: Context, id: String, secret: String, at: Long) {
        ctx.settings.edit {
            it[ND_ID] = id
            it[ND_SECRET] = secret
            it[ND_AT] = at
        }
    }

    suspend fun clearNetdisk(ctx: Context) {
        ctx.settings.edit {
            it.remove(ND_ID); it.remove(ND_SECRET); it.remove(ND_AT); it.remove(ND_FOLDER)
        }
    }

    suspend fun readNetdiskFolder(ctx: Context): String = ctx.settings.data.first()[ND_FOLDER] ?: ""

    suspend fun setNetdiskFolder(ctx: Context, token: String) {
        ctx.settings.edit { it[ND_FOLDER] = token }
    }

    /** chat 输入框草稿（空串 = 没有草稿，key 已删）。 */
    suspend fun readChatDraft(ctx: Context): String =
        ctx.settings.data.first()[CHAT_DRAFT] ?: ""

    suspend fun setChatDraft(ctx: Context, text: String) {
        ctx.settings.edit {
            if (text.isEmpty()) it.remove(CHAT_DRAFT) else it[CHAT_DRAFT] = text
        }
    }

    /** 选定的眼镜端 MAC + 版本 + 配对 token（token 由眼镜端首次连接时下发）。 */
    suspend fun readGlasses(ctx: Context): Triple<String?, String, String> {
        val p = ctx.settings.data.first()
        return Triple(p[GLASSES_ADDR], p[GLASSES_VER] ?: "", p[GLASSES_TOKEN] ?: "")
    }

    suspend fun setGlasses(ctx: Context, address: String, version: String, token: String) {
        ctx.settings.edit {
            it[GLASSES_ADDR] = address
            it[GLASSES_VER] = version
            it[GLASSES_TOKEN] = token
        }
    }

    /** 忘掉配对（token 一起清），下次连接会重新配对。 */
    suspend fun clearGlasses(ctx: Context) {
        ctx.settings.edit {
            it.remove(GLASSES_ADDR)
            it.remove(GLASSES_VER)
            it.remove(GLASSES_TOKEN)
        }
    }

    suspend fun read(ctx: Context): Triple<TimeMode, Lang, ThemeMode> {
        val p = ctx.settings.data.first()
        return Triple(TimeMode.of(p[TIME]), Lang.of(p[LANG]), ThemeMode.of(p[THEME]))
    }

    suspend fun setTime(ctx: Context, mode: TimeMode) {
        ctx.settings.edit { it[TIME] = TimeMode.code(mode) }
    }

    suspend fun setLang(ctx: Context, lang: Lang) {
        ctx.settings.edit { it[LANG] = lang.code }
    }

    suspend fun setTheme(ctx: Context, theme: ThemeMode) {
        ctx.settings.edit { it[THEME] = ThemeMode.code(theme) }
    }

    /** 连接智能体方式：自动 / 仅局域网 / 仅外网。 */
    suspend fun readNetMode(ctx: Context): NetMode =
        NetMode.of(ctx.settings.data.first()[NET_MODE])

    suspend fun setNetMode(ctx: Context, mode: NetMode) {
        ctx.settings.edit { it[NET_MODE] = NetMode.code(mode) }
    }

    /** 标点模型被用户禁用？（模型还在、只是不用；删掉模型靠文件判断，不走这里） */
    suspend fun punctDisabled(ctx: Context): Boolean =
        ctx.settings.data.first()[PUNCT_DISABLED] ?: false

    suspend fun setPunctDisabled(ctx: Context, disabled: Boolean) {
        ctx.settings.edit { it[PUNCT_DISABLED] = disabled }
    }

    /** 人脸库上次同步：(成功时刻 ms, 当时电脑端 library_revision)。0 / 0 = 还没同步过。 */
    suspend fun faceSync(ctx: Context): Pair<Long, Int> {
        val p = ctx.settings.data.first()
        return (p[FACE_SYNC_AT] ?: 0L) to (p[FACE_SYNC_REV]?.toIntOrNull() ?: 0)
    }

    suspend fun setFaceSync(ctx: Context, at: Long, rev: Int) {
        ctx.settings.edit {
            it[FACE_SYNC_AT] = at
            it[FACE_SYNC_REV] = rev.toString()
        }
    }
}
