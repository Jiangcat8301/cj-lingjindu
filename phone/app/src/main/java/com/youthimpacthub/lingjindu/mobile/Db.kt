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

data class Msg(val id: Long, val role: String, val content: String, val ts: Long)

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

/**
 * 会话与智能体落 SQLite（Android 11 = SQLite 3.22：没有 UPSERT / 窗口函数 / STRICT）。
 * 时间显示方式、5 分钟分批复盘是渲染层偏好，存在 DataStore，不进这里。
 */
class Db(ctx: Context) : SQLiteOpenHelper(ctx, "lingjindu.db", null, 4) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE agent(id TEXT PRIMARY KEY, name TEXT NOT NULL, base TEXT NOT NULL, " +
                "api_key TEXT NOT NULL, intro TEXT NOT NULL DEFAULT '', " +
                "is_activated INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, " +
                // 双地址：扫码给的第 1 个 = 内网，第 2 个 = 外网（frp），可空
                "base_lan TEXT NOT NULL DEFAULT '', base_wan TEXT NOT NULL DEFAULT '', " +
                // 用户可编辑的显示名与说明
                "alias TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '')"
        )
        db.execSQL(
            "CREATE TABLE session(id TEXT PRIMARY KEY, agent_id TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, " +
                // 最近一轮响应的 usage.prompt_tokens（= 当前上下文长度）
                "ctx_tokens INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE message(id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, " +
                "role TEXT NOT NULL, content TEXT NOT NULL, ts INTEGER NOT NULL)"
        )
        db.execSQL("CREATE INDEX idx_message_session ON message(session_id, id)")
        db.execSQL("CREATE INDEX idx_session_agent ON session(agent_id, updated_at DESC)")
        createStepTable(db)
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
    }

    private fun agentRow(c: android.database.Cursor) = Agent(
        id = c.getString(0), name = c.getString(1), base = c.getString(2),
        key = c.getString(3), intro = c.getString(4), active = c.getInt(5) == 1,
        baseLan = c.getString(6), baseWan = c.getString(7),
        alias = c.getString(8), note = c.getString(9),
        ctxTotal = c.getInt(10), diskBytes = c.getLong(11),
    )

    private val AGENT_COLS =
        "id,name,base,api_key,intro,is_activated,base_lan,base_wan,alias,note," +
            "(SELECT IFNULL(SUM(s.ctx_tokens),0) FROM session s WHERE s.agent_id=agent.id)," +
            "(SELECT IFNULL(SUM(LENGTH(CAST(m.content AS BLOB))),0) FROM message m " +
            "JOIN session s ON s.id=m.session_id WHERE s.agent_id=agent.id)"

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
                    "base_lan,base_wan,alias,note) VALUES(?,?,?,?,?,1,?,?,?,?,?)",
                arrayOf<Any>(
                    a.id, a.name, a.base, a.key, a.intro, System.currentTimeMillis(),
                    a.baseLan, a.baseWan, a.alias, a.note,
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
            "IFNULL((SELECT content FROM message WHERE session_id=s.id ORDER BY id DESC LIMIT 1),''), " +
            "s.ctx_tokens, " +
            "IFNULL((SELECT SUM(LENGTH(CAST(m.content AS BLOB))) FROM message m WHERE m.session_id=s.id),0) " +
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
            "IFNULL((SELECT content FROM message m WHERE m.session_id=s.id AND m.role='user' ORDER BY m.id DESC LIMIT 1),''), " +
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

    /** 当前 agent 的消息条数与内容总字节数（设置页展示用）。 */
    fun stats(agentId: String): Pair<Int, Long> = readableDatabase.rawQuery(
        "SELECT COUNT(*), IFNULL(SUM(LENGTH(CAST(m.content AS BLOB))),0) FROM message m " +
            "JOIN session s ON s.id=m.session_id WHERE s.agent_id=?",
        arrayOf(agentId),
    ).use { c -> if (c.moveToNext()) c.getInt(0) to c.getLong(1) else 0 to 0L }

    /** 本地全部会话消息占用的字节数（设置页「会话缓存」卡展示用）。 */
    fun allBytes(): Long = readableDatabase.rawQuery(
        "SELECT IFNULL(SUM(LENGTH(CAST(content AS BLOB))),0) FROM message", null,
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

    fun messages(sessionId: String): List<Msg> = readableDatabase.rawQuery(
        "SELECT id,role,content,ts FROM message WHERE session_id=? ORDER BY id",
        arrayOf(sessionId),
    ).use { c -> buildList { while (c.moveToNext()) add(Msg(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) } }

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
            "SELECT id,role,content,ts FROM message WHERE session_id=? AND id<? ORDER BY id DESC LIMIT ?",
            arrayOf(sessionId, before.toString(), limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(Msg(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) } }
        val hasMore = readableDatabase.rawQuery(
            "SELECT 1 FROM message WHERE session_id=? AND id<? LIMIT 1",
            arrayOf(sessionId, (rows.firstOrNull()?.id ?: before).toString()),
        ).use { c -> c.moveToNext() }
        return rows.reversed() to hasMore
    }
}
