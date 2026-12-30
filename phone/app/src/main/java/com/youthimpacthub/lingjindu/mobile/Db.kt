package com.youthimpacthub.lingjindu.mobile

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Agent(
    val id: String,
    val name: String,      // = /v1/models 的 model id，也就是 agent 名
    val base: String,      // http://ip:port[/p/profile]，不带结尾斜杠（当前生效的地址）
    val key: String,
    val intro: String,
    val active: Boolean = false,
    /** 内网地址（host[:port] 形式，不含路径）。扫码得到的第一地址 */
    val baseLan: String = "",
    /** 外网地址（frp 穿透）。扫码得到的第二地址，可空 */
    val baseWan: String = "",
    /** 用户改的名字（alias）；空 = 用 name */
    val alias: String = "",
    /** 用户写的说明；可空 */
    val note: String = "",
    /** 该 agent 所有会话的当前总 ctx（= sum(session.ctx_tokens)） */
    val ctxTotal: Int = 0,
    /** 该 agent 占用本地存储的字节数（消息内容字节，含内联图片 data URL 文本） */
    val diskBytes: Long = 0,
    /** 该智能体指定的模型（空 = 智能体默认，不传 model） */
    val model: String = "",
) {
    /** 显示名：有 alias 用 alias */
    val displayName: String get() = alias.ifBlank { name }

    /**
     * 给眼镜端看的完整名：有 alias 时 = "别名 (id)"，否则就是 name。
     * id 用 name（= /v1/models 的 model id，实测就是 profile 名，如 xiaokuku）。
     */
    val label: String get() = if (alias.isBlank()) name else "$alias ($name)"
}

data class Session(
    val id: String,
    val agentId: String,
    val updatedAt: Long,
    val preview: String,
    /** 该会话最近一轮的上下文 token 数（= 当前总 ctx）；0 = 未知 */
    val ctx: Int = 0,
    /** 该会话占用本地存储的字节数（消息内容字节，含内联图片 data URL 文本） */
    val bytes: Long = 0,
)

data class Msg(
    val id: Long,
    val role: String,
    val content: String,
    val ts: Long,
    /** 图片消息的本地图片文件路径（空 = 纯文本消息） */
    val imgPath: String = "",
    /** 人脸识别任务 id（空 = 无任务） */
    val faceTask: String = "",
    /** 人脸识别结果：tf() 的 key（空 = 还在识别中） */
    val faceResult: String = "",
    /** 最大人脸的归一化框 "l,t,r,b"（0..1；空 = 无框/老消息） */
    val faceBox: String = "",
    /** 媒体类型：image / video / audio（空 = 普通消息/图片消息） */
    val mediaKind: String = "",
    /** 媒体完整文件路径（视频/音频落在这个文件；缩略图在 imgPath） */
    val mediaPath: String = "",
    /** 用户消息的附件清单 JSON：[{"k":"image|file","n":文件名}] */
    val attach: String = "",
)

/** 过程步骤事件（只有事件与耗时，不存 reasoning 文本/工具参数/结果） */
data class Step(
    val id: Long,
    val sessionId: String,
    val runId: String,
    val userMsgId: Long,
    val messageId: Long,
    val seq: Int,
    val kind: String,        // reasoning | tool
    val name: String,        // 工具名（reasoning 为空）
    val toolCallId: String,
    val durationMs: Long,
    val ts: Long,
)

/** 手机本地人脸库：待同步给电脑的人（person + 它的模板向量） */
class FaceDirtyPerson(
    val personId: String,
    val name: String,
    val note: String,
    val templates: List<FloatArray>,
)

/** 电脑端下发/合并回来的一个人（revision 定序；deleted=1 是墓碑） */
class FaceSyncPerson(
    val personId: String,
    val name: String,
    val note: String,
    val revision: Int,
    val updatedAt: String,
    val deleted: Boolean,
    val templates: List<FloatArray>,
)

/** 人脸库匹配常量：手机 ML Kit 对齐 vs 电脑 SCRFD 对齐约差 0.024 cos → 阈值比电脑端 0.275 放宽一档 */
const val FACE_MODEL_PREFIX = "ghostface_fp32"
const val FACE_MATCH_T = 0.25f
const val FACE_DUP_T = 0.80f
const val FACE_MAX_TEMPLATES = 10

/**
 * 会话与智能体落 SQLite（Android 11 = SQLite 3.22：没有 UPSERT / 窗口函数 / STRICT）。
 * 时间显示方式、5 分钟分批复盘是渲染层偏好，存在 DataStore，不进这里。
 */
class Db(ctx: Context) : SQLiteOpenHelper(ctx, "lingjindu.db", null, 11) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE agent(id TEXT PRIMARY KEY, name TEXT NOT NULL, base TEXT NOT NULL, " +
                "api_key TEXT NOT NULL, intro TEXT NOT NULL DEFAULT '', " +
                "is_activated INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, " +
                // 双地址：扫码给的第 1 个 = 内网，第 2 个 = 外网（frp），可空
                "base_lan TEXT NOT NULL DEFAULT '', base_wan TEXT NOT NULL DEFAULT '', " +
                // 用户可编辑的显示名与说明
                "alias TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', " +
                // 该智能体指定的模型（空 = 智能体默认）
                "model TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL(
            "CREATE TABLE session(id TEXT PRIMARY KEY, agent_id TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, " +
                // 最近一轮响应的 usage.prompt_tokens（= 当前上下文长度）
                "ctx_tokens INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE message(id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, " +
                "role TEXT NOT NULL, content TEXT NOT NULL, ts INTEGER NOT NULL, " +
                "img_path TEXT NOT NULL DEFAULT '', img_bytes INTEGER NOT NULL DEFAULT 0, " +
                "face_task TEXT NOT NULL DEFAULT '', face_result TEXT NOT NULL DEFAULT '', " +
                "media_kind TEXT NOT NULL DEFAULT '', media_path TEXT NOT NULL DEFAULT '', " +
                "attach TEXT NOT NULL DEFAULT '', att_bytes INTEGER NOT NULL DEFAULT 0, " +
                "face_box TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL("CREATE INDEX idx_message_session ON message(session_id, id)")
        db.execSQL("CREATE INDEX idx_session_agent ON session(agent_id, updated_at DESC)")
        createStepTable(db)
        createFaceTables(db)
    }

    /** 本地人脸库（电脑端为真源；dirty=1 表示还没同步给电脑）。 */
    private fun createFaceTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE face_person(person_id TEXT PRIMARY KEY, name TEXT NOT NULL, " +
                "note TEXT NOT NULL DEFAULT '', revision INTEGER NOT NULL DEFAULT 0, " +
                "updated_at TEXT NOT NULL DEFAULT '', deleted INTEGER NOT NULL DEFAULT 0, " +
                "dirty INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE face_template(id INTEGER PRIMARY KEY AUTOINCREMENT, person_id TEXT NOT NULL, " +
                "model_version TEXT NOT NULL, embedding BLOB NOT NULL, created_at INTEGER NOT NULL, " +
                "dirty INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_face_template_person ON face_template(person_id)")
    }

    private fun createStepTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE step(id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, " +
                "run_id TEXT NOT NULL DEFAULT '', user_msg_id INTEGER NOT NULL DEFAULT 0, " +
                "message_id INTEGER NOT NULL DEFAULT 0, seq INTEGER NOT NULL DEFAULT 0, " +
                "kind TEXT NOT NULL, name TEXT NOT NULL DEFAULT '', tool_call_id TEXT NOT NULL DEFAULT '', " +
                "duration_ms INTEGER NOT NULL DEFAULT 0, ts INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_step_session ON step(session_id, id)")
        db.execSQL("CREATE INDEX idx_step_run ON step(run_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // 2026-12-14：双地址 + alias/note。老库的 base 当作内网地址。
            db.execSQL("ALTER TABLE agent ADD COLUMN base_lan TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE agent ADD COLUMN base_wan TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE agent ADD COLUMN alias TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE agent ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            db.execSQL("UPDATE agent SET base_lan = base WHERE base_lan = ''")
        }
        if (oldVersion < 3) {
            // 2026-12-14：会话的上下文 token 数（chat 页顶部显示）
            db.execSQL("ALTER TABLE session ADD COLUMN ctx_tokens INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 4) {
            // 2026-12-15：过程步骤事件表（只有事件与耗时，切换会话不丢进度信息）
            createStepTable(db)
        }
        if (oldVersion < 5) {
            // 2026-12-15：聊天图片消息 + 人脸识别任务（图片落本地文件，字节数计入占用）
            db.execSQL("ALTER TABLE message ADD COLUMN img_path TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE message ADD COLUMN img_bytes INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE message ADD COLUMN face_task TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE message ADD COLUMN face_result TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 6) {
            // 2026-12-16：手机本地人脸库（入库 / 识别比对 / 与电脑真源同步）
            createFaceTables(db)
        }
        if (oldVersion < 7) {
            // 2026-12-16：每个智能体指定的模型（空 = 智能体默认）
            db.execSQL("ALTER TABLE agent ADD COLUMN model TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 8) {
            // 2026-12-17：agent 回传的媒体（网盘中转）：类型 image/video/audio + 完整媒体文件路径
            db.execSQL("ALTER TABLE message ADD COLUMN media_kind TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE message ADD COLUMN media_path TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 9) {
            // 2026-12-17：用户消息的附件清单（JSON 数组 [{"k":kind,"n":name},...]，聊天气泡显示预览用）
            db.execSQL("ALTER TABLE message ADD COLUMN attach TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 10) {
            // 2026-12-17：用户发来的文件本地副本字节数（计入会话磁盘占用）
            db.execSQL("ALTER TABLE message ADD COLUMN att_bytes INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 11) {
            // 2026-12-21：人脸框（归一化 "l,t,r,b"，chat 预览图上画框用；空 = 无框）
            db.execSQL("ALTER TABLE message ADD COLUMN face_box TEXT NOT NULL DEFAULT ''")
        }
    }

    private fun agentRow(c: android.database.Cursor) = Agent(
        id = c.getString(0), name = c.getString(1), base = c.getString(2),
        key = c.getString(3), intro = c.getString(4), active = c.getInt(5) == 1,
        baseLan = c.getString(6), baseWan = c.getString(7),
        alias = c.getString(8), note = c.getString(9),
        ctxTotal = c.getInt(10), diskBytes = c.getLong(11), model = c.getString(12),
    )

    private val AGENT_COLS =
        "id,name,base,api_key,intro,is_activated,base_lan,base_wan,alias,note," +
            "(SELECT IFNULL(SUM(s.ctx_tokens),0) FROM session s WHERE s.agent_id=agent.id)," +
            "(SELECT IFNULL(SUM(LENGTH(CAST(m.content AS BLOB)) + m.img_bytes + m.att_bytes),0) FROM message m " +
            "JOIN session s ON s.id=m.session_id WHERE s.agent_id=agent.id)," +
            "model"

    fun agents(): List<Agent> = readableDatabase.rawQuery(
        "SELECT $AGENT_COLS FROM agent ORDER BY is_activated DESC, created_at DESC",
        null,
    ).use { c -> buildList { while (c.moveToNext()) add(agentRow(c)) } }

    fun activeAgent(): Agent? = readableDatabase.rawQuery(
        "SELECT $AGENT_COLS FROM agent WHERE is_activated=1 LIMIT 1",
        null,
    ).use { c -> if (c.moveToNext()) agentRow(c) else null }

    /** 存一条并设为唯一激活项。 */
    fun saveAgent(a: Agent) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE agent SET is_activated=0")
            db.execSQL(
                "INSERT OR REPLACE INTO agent(id,name,base,api_key,intro,is_activated,created_at," +
                    "base_lan,base_wan,alias,note,model) VALUES(?,?,?,?,?,1,?,?,?,?,?,?)",
                arrayOf<Any>(
                    a.id, a.name, a.base, a.key, a.intro, System.currentTimeMillis(),
                    a.baseLan, a.baseWan, a.alias, a.note, a.model,
                ),
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun activate(id: String) =
        writableDatabase.execSQL("UPDATE agent SET is_activated = CASE WHEN id=? THEN 1 ELSE 0 END", arrayOf<Any>(id))

    /** 编辑 agent：显示名 alias / 内网地址 / 外网地址 / 说明。空串 = 不改该字段。 */
    fun updateAgent(id: String, alias: String, baseLan: String, baseWan: String, note: String) {
        writableDatabase.execSQL(
            "UPDATE agent SET alias=?, base_lan=?, base_wan=?, note=?, base=? WHERE id=?",
            arrayOf<Any>(alias, baseLan, baseWan, note, resolveBase(baseLan, baseWan, id), id),
        )
    }

    /** 这个智能体指定使用的模型（空串 = 智能体默认）。 */
    fun setAgentModel(id: String, model: String) =
        writableDatabase.execSQL("UPDATE agent SET model=? WHERE id=?", arrayOf<Any>(model, id))

    /** 删除 agent（连同它的会话与消息）。 */
    fun deleteAgent(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "DELETE FROM message WHERE session_id IN (SELECT id FROM session WHERE agent_id=?)",
                arrayOf<Any>(id),
            )
            db.execSQL(
                "DELETE FROM step WHERE session_id IN (SELECT id FROM session WHERE agent_id=?)",
                arrayOf<Any>(id),
            )
            db.execSQL("DELETE FROM session WHERE agent_id=?", arrayOf<Any>(id))
            db.execSQL("DELETE FROM agent WHERE id=?", arrayOf<Any>(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 内网优先、外网兜底：内网为空才用外网；两个都空返回空串。 */
    private fun resolveBase(baseLan: String, baseWan: String, id: String): String {
        if (baseLan.isNotBlank()) return baseLan
        return baseWan
    }

    fun sessions(agentId: String): List<Session> = readableDatabase.rawQuery(
        "SELECT s.id, s.agent_id, s.updated_at, " +
            "IFNULL((SELECT content FROM message WHERE session_id=s.id AND role IN ('user','assistant','error') ORDER BY id DESC LIMIT 1),''), " +
            "s.ctx_tokens, " +
            "IFNULL((SELECT SUM(LENGTH(CAST(m.content AS BLOB)) + m.img_bytes + m.att_bytes) FROM message m WHERE m.session_id=s.id),0) " +
            "FROM session s WHERE s.agent_id=? ORDER BY s.updated_at DESC",
        arrayOf(agentId),
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(Session(c.getString(0), c.getString(1), c.getLong(2), c.getString(3), c.getInt(4), c.getLong(5)))
            }
        }
    }

    /**
     * 会话摘要（眼镜端设置页"选择会话"用）：
     * id / 最后一条发给 agent 的指令 / 最后发送时间 / 该会话消息总条数 / 当前总 ctx。
     */
    fun sessionBriefs(agentId: String, limit: Int = 10): List<Proto.SessionBrief> = readableDatabase.rawQuery(
        "SELECT s.id, " +
            "IFNULL((SELECT CASE WHEN content<>'' THEN content WHEN attach<>'' THEN '[附件]' ELSE '' END FROM message m WHERE m.session_id=s.id AND m.role='user' ORDER BY m.id DESC LIMIT 1),''), " +
            "IFNULL((SELECT MAX(ts) FROM message m WHERE m.session_id=s.id), s.updated_at), " +
            "(SELECT COUNT(*) FROM message m WHERE m.session_id=s.id), " +
            "s.ctx_tokens " +
            "FROM session s WHERE s.agent_id=? ORDER BY s.updated_at DESC LIMIT ?",
        arrayOf(agentId, limit.toString()),
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(Proto.SessionBrief(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3), c.getInt(4)))
            }
        }
    }

    /** 删除一条会话及其消息（session 行 + message 行）。 */
    fun deleteSession(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM message WHERE session_id=?", arrayOf<Any>(id))
            db.execSQL("DELETE FROM step WHERE session_id=?", arrayOf<Any>(id))
            db.execSQL("DELETE FROM session WHERE id=?", arrayOf<Any>(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun createSession(id: String, agentId: String) {
        val now = System.currentTimeMillis()
        writableDatabase.execSQL(
            "INSERT OR IGNORE INTO session(id,agent_id,created_at,updated_at) VALUES(?,?,?,?)",
            arrayOf<Any>(id, agentId, now, now),
        )
    }

    /** 该会话最近一轮的上下文 token 数（0 = 还没收到过回复）。 */
    fun sessionCtx(id: String): Int = readableDatabase.rawQuery(
        "SELECT ctx_tokens FROM session WHERE id=?", arrayOf(id),
    ).use { c -> if (c.moveToNext()) c.getInt(0) else 0 }

    fun setSessionCtx(id: String, n: Int) =
        writableDatabase.execSQL("UPDATE session SET ctx_tokens=? WHERE id=?", arrayOf<Any>(n, id))

    /** 返回新消息的 id（眼镜端分页要靠 id 定位"更早的一页"） */
    fun addMessage(sessionId: String, role: String, content: String, ts: Long = System.currentTimeMillis()): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = android.content.ContentValues().apply {
                put("session_id", sessionId)
                put("role", role)
                put("content", content)
                put("ts", ts)
            }
            val id = db.insert("message", null, cv)
            db.execSQL("UPDATE session SET updated_at=? WHERE id=?", arrayOf<Any>(ts, sessionId))
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    /** 图片消息（content 用占位文本「[图片]」；图片文件与字节数稍后由 setMessageImage 回填）。 */
    fun addImageMessage(sessionId: String, taskId: String, content: String, ts: Long = System.currentTimeMillis()): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = android.content.ContentValues().apply {
                put("session_id", sessionId)
                put("role", "user")
                put("content", content)
                put("ts", ts)
                put("face_task", taskId)
            }
            val id = db.insert("message", null, cv)
            db.execSQL("UPDATE session SET updated_at=? WHERE id=?", arrayOf<Any>(ts, sessionId))
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    /** 图片消息落盘后回填本地路径与字节数（磁盘占用按它算）。 */
    fun setMessageImage(id: Long, path: String, bytes: Long) =
        writableDatabase.execSQL(
            "UPDATE message SET img_path=?, img_bytes=? WHERE id=?",
            arrayOf<Any>(path, bytes, id),
        )

    /** 写入用户消息的附件清单 JSON 与本地副本总字节数。 */
    fun setMessageAttach(id: Long, json: String, bytes: Long) =
        writableDatabase.execSQL("UPDATE message SET attach=?, att_bytes=? WHERE id=?", arrayOf<Any>(json, bytes, id))

    /** 写入 agent 回传媒体的类型与完整文件路径（缩略图走 setMessageImage）。 */
    fun setMessageMedia(id: Long, kind: String, path: String) =
        writableDatabase.execSQL(
            "UPDATE message SET media_kind=?, media_path=? WHERE id=?",
            arrayOf<Any>(kind, path, id),
        )

    /** 覆盖一条消息的内容（审批/澄清卡片状态更新用）。 */
    fun setMessageContent(id: Long, content: String) =
        writableDatabase.execSQL("UPDATE message SET content=? WHERE id=?", arrayOf<Any>(content, id))

    /** 写入人脸识别结果（按任务 id 找消息）；box 非空时一并写人脸框。 */
    fun setFaceResult(taskId: String, result: String, box: String? = null) {
        if (box == null) writableDatabase.execSQL(
            "UPDATE message SET face_result=? WHERE face_task=?",
            arrayOf<Any>(result, taskId),
        ) else writableDatabase.execSQL(
            "UPDATE message SET face_result=?, face_box=? WHERE face_task=?",
            arrayOf<Any>(result, box, taskId),
        )
    }

    /** 删一条消息（连同它的步骤行）。图片文件由调用方用 FaceRecognizer.deleteFiles 删。 */
    fun deleteMessage(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM step WHERE message_id=?", arrayOf<Any>(id))
            db.execSQL("DELETE FROM message WHERE id=?", arrayOf<Any>(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 未标识人脸（face.unknown）消息条数 / id 列表。 */
    fun unknownFaceCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM message WHERE face_result='face.unknown'", null,
    ).use { c -> if (c.moveToNext()) c.getInt(0) else 0 }

    fun unknownFaceIds(): List<Long> = readableDatabase.rawQuery(
        "SELECT id FROM message WHERE face_result='face.unknown' ORDER BY id", null,
    ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }

    /** 有图片的消息 id（清缓存时删图片文件用）：按会话 / 按 agent / 全部。 */
    fun imageIdsOfSession(sessionId: String): List<Long> = imageIds(
        "SELECT id FROM message WHERE session_id=? AND (img_path<>'' OR attach<>'')", arrayOf(sessionId),
    )

    fun imageIdsOfAgent(agentId: String): List<Long> = imageIds(
        "SELECT m.id FROM message m JOIN session s ON s.id=m.session_id WHERE s.agent_id=? AND (m.img_path<>'' OR m.attach<>'')",
        arrayOf(agentId),
    )

    fun allImageIds(): List<Long> = imageIds("SELECT id FROM message WHERE img_path<>'' OR attach<>''", null)

    private fun imageIds(sql: String, args: Array<String>?): List<Long> = readableDatabase.rawQuery(sql, args).use { c ->
        buildList { while (c.moveToNext()) add(c.getLong(0)) }
    }

    /** 当前 agent 的消息条数与内容总字节数（设置页展示用）。 */
    fun stats(agentId: String): Pair<Int, Long> = readableDatabase.rawQuery(
        "SELECT COUNT(*), IFNULL(SUM(LENGTH(CAST(m.content AS BLOB)) + m.img_bytes + m.att_bytes),0) FROM message m " +
            "JOIN session s ON s.id=m.session_id WHERE s.agent_id=?",
        arrayOf(agentId),
    ).use { c -> if (c.moveToNext()) c.getInt(0) to c.getLong(1) else 0 to 0L }

    /** 本地全部会话消息占用的字节数（设置页「会话缓存」卡展示用）。 */
    fun allBytes(): Long = readableDatabase.rawQuery(
        "SELECT IFNULL(SUM(LENGTH(CAST(content AS BLOB)) + img_bytes + att_bytes),0) FROM message", null,
    ).use { c -> if (c.moveToNext()) c.getLong(0) else 0L }

    /** 清空某 agent 的全部历史消息（消息 + 它的会话）。 */
    fun clearMessages(agentId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "DELETE FROM message WHERE session_id IN (SELECT id FROM session WHERE agent_id=?)",
                arrayOf<Any>(agentId),
            )
            db.execSQL(
                "DELETE FROM step WHERE session_id IN (SELECT id FROM session WHERE agent_id=?)",
                arrayOf<Any>(agentId),
            )
            db.execSQL("DELETE FROM session WHERE agent_id=?", arrayOf<Any>(agentId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 清空本地所有会话与消息（保留 agent 表）。 */
    fun clearAllSessions() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM message")
            db.execSQL("DELETE FROM step")
            db.execSQL("DELETE FROM session")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun msgRow(c: android.database.Cursor) = Msg(
        c.getLong(0), c.getString(1), c.getString(2), c.getLong(3),
        imgPath = c.getString(4), faceTask = c.getString(5), faceResult = c.getString(6),
        mediaKind = c.getString(7), mediaPath = c.getString(8), attach = c.getString(9),
        faceBox = c.getString(10),
    )

    fun messages(sessionId: String): List<Msg> = readableDatabase.rawQuery(
        "SELECT id,role,content,ts,img_path,face_task,face_result,media_kind,media_path,attach,face_box FROM message WHERE session_id=? ORDER BY id",
        arrayOf(sessionId),
    ).use { c -> buildList { while (c.moveToNext()) add(msgRow(c)) } }

    /** 插入一条步骤事件，返回自增 id。 */
    fun addStep(
        sessionId: String, runId: String, userMsgId: Long, seq: Int, kind: String,
        name: String = "", toolCallId: String = "",
    ): Long {
        val cv = android.content.ContentValues().apply {
            put("session_id", sessionId)
            put("run_id", runId)
            put("user_msg_id", userMsgId)
            put("message_id", 0L)
            put("seq", seq)
            put("kind", kind)
            put("name", name)
            put("tool_call_id", toolCallId)
            put("duration_ms", 0L)
            put("ts", System.currentTimeMillis())
        }
        return writableDatabase.insert("step", null, cv)
    }

    /** 步骤结束：写回耗时（ms）。 */
    fun finishStep(id: Long, durationMs: Long) =
        writableDatabase.execSQL("UPDATE step SET duration_ms=? WHERE id=?", arrayOf<Any>(durationMs, id))

    /** 被停掉的一轮：只留第一条步骤并标成 cancelled（UI 显示「已取消」），其余步骤删掉。 */
    fun cancelRunSteps(runId: String) {
        val keep = readableDatabase.rawQuery(
            "SELECT MIN(id) FROM step WHERE run_id=?", arrayOf(runId),
        ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L }
        if (keep <= 0L) return
        writableDatabase.execSQL("UPDATE step SET kind='cancelled' WHERE id=?", arrayOf<Any>(keep))
        writableDatabase.execSQL("DELETE FROM step WHERE run_id=? AND id<>?", arrayOf<Any>(runId, keep))
    }

    /** 本轮最终回复落库后，把该 run 的步骤挂到这条 assistant 消息上。 */
    fun linkSteps(runId: String, messageId: Long) =
        writableDatabase.execSQL("UPDATE step SET message_id=? WHERE run_id=?", arrayOf<Any>(messageId, runId))

    fun steps(sessionId: String): List<Step> = readableDatabase.rawQuery(
        "SELECT id,session_id,run_id,user_msg_id,message_id,seq,kind,name,tool_call_id,duration_ms,ts " +
            "FROM step WHERE session_id=? ORDER BY id",
        arrayOf(sessionId),
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(
                Step(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4),
                    c.getInt(5), c.getString(6), c.getString(7), c.getString(8), c.getLong(9), c.getLong(10))
            )
        }
    }

    /**
     * 更早的一页：id < before 的最后 limit 条（按 id 升序返回）。
     * hasMore = 还有更早的。
     */
    fun messagesBefore(sessionId: String, before: Long, limit: Int): Pair<List<Msg>, Boolean> {
        val rows = readableDatabase.rawQuery(
            "SELECT id,role,content,ts,img_path,face_task,face_result,media_kind,media_path,attach,face_box FROM message WHERE session_id=? AND id<? ORDER BY id DESC LIMIT ?",
            arrayOf(sessionId, before.toString(), limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(msgRow(c)) } }
        val hasMore = readableDatabase.rawQuery(
            "SELECT 1 FROM message WHERE session_id=? AND id<? LIMIT 1",
            arrayOf(sessionId, (rows.firstOrNull()?.id ?: before).toString()),
        ).use { c -> c.moveToNext() }
        return rows.reversed() to hasMore
    }

    // ---------------------------------------------------------------- 人脸库（本地缓存，电脑端为真源）

    /** 本地库人数（按 person_id 去重，不含墓碑）。 */
    fun faceCount(): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM face_person WHERE deleted=0", null,
    ).use { c -> if (c.moveToNext()) c.getInt(0) else 0 }

    /** 用 embedding 在本地库里查人：返回最像的姓名（cos ≥ threshold），否则 null。 */
    fun faceMatch(v: FloatArray, threshold: Float = FACE_MATCH_T): String? {
        val rows = readableDatabase.rawQuery(
            "SELECT p.name, t.embedding FROM face_template t JOIN face_person p ON p.person_id=t.person_id " +
                "WHERE p.deleted=0 AND t.model_version LIKE ?",
            arrayOf("$FACE_MODEL_PREFIX%"),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getBlob(1)) } }
        var bestName: String? = null
        var best = -2f
        for ((name, blob) in rows) {
            val e = floats(blob)
            if (e.size != v.size) continue
            var s = 0f
            for (i in v.indices) s += v[i] * e[i]
            if (s > best) { best = s; bestName = name }
        }
        return if (best >= threshold) bestName else null
    }

    /**
     * 手机端「人脸入库」：同名的人加模板，没有就新建。
     * 返回 "created" / "added" / "duplicate"（cos≥0.80，几乎同一张，不写库）。
     */
    fun faceEnroll(name: String, note: String, v: FloatArray, modelVersion: String = FACE_MODEL_PREFIX): String {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = isoNow()
            val pid = db.rawQuery(
                "SELECT person_id FROM face_person WHERE person_id=? AND deleted=0 LIMIT 1",
                arrayOf(name.trim()),
            ).use { c -> if (c.moveToNext()) c.getString(0) else null }
                ?: db.rawQuery(
                    "SELECT person_id FROM face_person WHERE name=? AND deleted=0 ORDER BY revision DESC LIMIT 1",
                    arrayOf(name),
                ).use { c -> if (c.moveToNext()) c.getString(0) else null }
            val existing = if (pid != null) db.rawQuery(
                "SELECT embedding FROM face_template WHERE person_id=?", arrayOf(pid),
            ).use { c -> buildList { while (c.moveToNext()) add(c.getBlob(0)) } } else emptyList()
            if (existing.any { cos(v, floats(it)) >= FACE_DUP_T }) {
                db.setTransactionSuccessful()
                return "duplicate"
            }
            val target: String
            val action: String
            if (pid != null) {
                target = pid
                action = "added"
                if (note.isNotBlank()) db.execSQL(
                    "UPDATE face_person SET note=? WHERE person_id=?", arrayOf<Any>(note, pid))
                db.execSQL(
                    "UPDATE face_person SET dirty=1, updated_at=? WHERE person_id=?", arrayOf<Any>(now, pid))
            } else {
                // 主键 = wiki 词条名（决策①）：跨主机天然同一个人同一条记录。
                // 手机端不知道 common wiki 有没有这个词条 → 先用人名本身当主键，
                // 电脑端 export 时会按 name 去 wiki 解析成词条名（见 face.py canonical_id）。
                target = name.trim().ifEmpty { randomHex(8) }
                action = "created"
                db.execSQL(
                    "INSERT INTO face_person(person_id,name,note,revision,updated_at,deleted,dirty) " +
                        "VALUES(?,?,?,?,?,0,1)",
                    arrayOf<Any>(target, name, note, 0, now),
                )
            }
            db.execSQL(
                "INSERT INTO face_template(person_id,model_version,embedding,created_at,dirty) VALUES(?,?,?,?,1)",
                arrayOf<Any>(target, modelVersion, f32(v), System.currentTimeMillis()),
            )
            // 最多 10 个模板：超了删最旧的
            val ids = db.rawQuery(
                "SELECT id FROM face_template WHERE person_id=? ORDER BY id DESC", arrayOf(target),
            ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
            for (old in ids.drop(FACE_MAX_TEMPLATES)) {
                db.execSQL("DELETE FROM face_template WHERE id=?", arrayOf<Any>(old))
            }
            db.setTransactionSuccessful()
            return action
        } finally {
            db.endTransaction()
        }
    }

    /** 待同步给电脑的人（dirty=1 的 person，带它所有模板向量）。 */
    fun faceDirty(): List<FaceDirtyPerson> {
        val db = readableDatabase
        val persons = db.rawQuery(
            "SELECT person_id,name,note FROM face_person WHERE dirty=1 AND deleted=0", null,
        ).use { c -> buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getString(2))) } }
        return persons.mapNotNull { (pid, name, note) ->
            val tpls = db.rawQuery(
                "SELECT embedding FROM face_template WHERE person_id=? AND model_version LIKE ? ORDER BY id",
                arrayOf(pid, "$FACE_MODEL_PREFIX%"),
            ).use { c -> buildList { while (c.moveToNext()) add(floats(c.getBlob(0))) } }
            if (tpls.isEmpty()) null else FaceDirtyPerson(pid, name, note, tpls)
        }
    }

    /** 应用电脑端同步结果：先按 merged 改名/删本地旧人，再按 revision 覆盖或删墓碑；全部清 dirty。 */
    fun faceApplySync(persons: List<FaceSyncPerson>, merged: Map<String, String>, full: Boolean = false) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // 全量同步：本地库整体以电脑端为准 → 先清空本地残留（电脑端没有的本地人/模板）
            if (full) {
                db.execSQL("DELETE FROM face_template")
                db.execSQL("DELETE FROM face_person")
            }
            for ((oldId, newId) in merged) {
                if (oldId == newId) continue
                db.execSQL("DELETE FROM face_template WHERE person_id=?", arrayOf<Any>(oldId))
                db.execSQL("DELETE FROM face_person WHERE person_id=?", arrayOf<Any>(oldId))
            }
            for (p in persons) {
                db.execSQL("DELETE FROM face_template WHERE person_id=?", arrayOf<Any>(p.personId))
                if (p.deleted) {
                    db.execSQL("DELETE FROM face_person WHERE person_id=?", arrayOf<Any>(p.personId))
                    continue
                }
                db.execSQL(
                    "INSERT OR REPLACE INTO face_person(person_id,name,note,revision,updated_at,deleted,dirty) " +
                        "VALUES(?,?,?,?,?,0,0)",
                    arrayOf<Any>(p.personId, p.name, p.note, p.revision, p.updatedAt),
                )
                val now = System.currentTimeMillis()
                for (v in p.templates) {
                    db.execSQL(
                        "INSERT INTO face_template(person_id,model_version,embedding,created_at,dirty) " +
                            "VALUES(?,?,?,?,0)",
                        arrayOf<Any>(p.personId, FACE_MODEL_PREFIX, f32(v), now),
                    )
                }
            }
            db.execSQL("UPDATE face_person SET dirty=0")
            db.execSQL("UPDATE face_template SET dirty=0")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun floats(b: ByteArray): FloatArray {
        val out = FloatArray(b.size / 4)
        java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out)
        return out
    }

    private fun f32(v: FloatArray): ByteArray {
        val bb = java.nio.ByteBuffer.allocate(v.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bb.asFloatBuffer().put(v)
        return bb.array()
    }

    private fun cos(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return -1f
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private fun randomHex(n: Int): String {
        val b = ByteArray(n)
        java.security.SecureRandom().nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    private fun isoNow(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).format(java.util.Date())
}
