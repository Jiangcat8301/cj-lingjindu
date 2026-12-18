package com.youthimpacthub.lingjindu.mobile

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 手机端 RFCOMM client：连眼镜的 server（眼镜端 Link.kt 监听同一个 UUID）。
 *
 * 配对（2026-12-13 定，proto v2）：token 由眼镜端首次连接时随机生成并随 HELLO_ACK 下发，
 * 手机存 DataStore；之后每次 HELLO 带上它，眼镜比对不符就断开。
 *
 * 眼镜的 SPP 记录只有眼镜 App 在跑时才对手机可见 → **眼镜 App 必须在前台**，
 * 否则手机连不上（这是"眼镜当 server"架构的固有约束，要常驻得改前台服务）。
 */
class Link(
    private val onState: (State) -> Unit,
    private val onWav: (ByteArray, Int) -> Unit,
    /** 眼镜要更早的一页历史：before = 眼镜手上最早那条消息的 id（0 = 从最新开始） */
    private val onHistoryReq: (Long) -> Unit,
    /** 眼镜设置页问"手机上有哪些已注册的智能体" */
    private val onAgentListReq: () -> Unit,
    /** 眼镜设置页切换当前智能体（id） */
    private val onSetAgent: (String) -> Unit,
    /** 眼镜设置页点"清除配对" → 手机端也忘掉这台眼镜 */
    private val onUnpair: () -> Unit,
    /** 眼镜设置页问"最近有哪些会话" */
    private val onSessionListReq: () -> Unit,
    /** 眼镜设置页切换当前会话（id 为空 = 开始新会话） */
    private val onSetSession: (String) -> Unit,
    /** 眼镜拍照回传：JPEG 字节（requestId 是手机 T_TAKE_PHOTO 时分配的） */
    private val onPhoto: (Int, ByteArray) -> Unit = { _, _ -> },
    /** 眼镜设置页问"当前智能体的模型列表" */
    private val onModelListReq: () -> Unit = {},
    /** 眼镜设置页切换当前智能体的模型（空 = 智能体默认） */
    private val onSetModel: (String) -> Unit = {},
) {
    data class State(
        val connected: Boolean = false,
        val glassesVersion: String = "",
        val deviceName: String = "",
        /** 错误：tf() 的 key（`err.link.*|原文`），UI 渲染时才翻 → 切语言跟着变 */
        val error: String = "",
        /** 首次配对时眼镜下发的新 token（空 = 沿用旧 token，没换） */
        val newToken: String = "",
    )

    private var sock: BluetoothSocket? = null
    private var out: DataOutputStream? = null
    private var worker: Thread? = null

    /**
     * 连接代次：每次 connect() 自增。
     *
     * 主动重连（换 agent / 用户重选设备）会 interrupt 旧 worker，旧 worker 报的
     * InterruptedException **不是真错误**。若不区分，错误 → scheduleReconnect() → 又打断新 worker →
     * 无限 2.5s 重连循环（实测）。只有"当前代次"的失败才上报。
     */
    @Volatile
    private var gen = 0

    /** 配对端口 server 的停止标志。 */
    @Volatile
    private var stopped = false

    @Volatile
    var connected = false
        private set

    @Volatile
    var glassesVersion = ""
        private set

    /**
     * 已配对的蓝牙设备（名字 + MAC），设置页的"眼镜设备"下拉列表用它。
     */
    fun bondedDevices(): List<Pair<String, String>> = try {
        BluetoothAdapter.getDefaultAdapter().bondedDevices
            .map { (it.name ?: it.address) to it.address }
            .sortedBy { it.first }
    } catch (t: Throwable) {
        Log.w(TAG, "bondedDevices: $t")
        emptyList()
    }

    /**
     * 配对邀请端口（server）：眼镜端主动发起配对时连这里。
     *
     * 与数据通道相反的方向 —— 眼镜 client → 手机 server。
     * 收到 T_PAIR_REQ（眼镜带着它生成的 token）→ 存下这个 token + 眼镜地址 → 回 T_PAIR_ACK。
     * 之后眼镜走数据通道连过来时带的就是这个 token。
     */
    fun startPairServer(onPaired: (glassesAddress: String, token: String, glassesVersion: String) -> Unit) {
        Thread({
            val adapter = BluetoothAdapter.getDefaultAdapter()
            while (!stopped) {
                var srv: BluetoothServerSocket? = null
                try {
                    adapter.cancelDiscovery()
                    srv = adapter.listenUsingRfcommWithServiceRecord("lingjindu-pair", UUID.fromString(Proto.UUID_PAIR))
                    val sock = srv.accept()
                    Thread({
                        try {
                            val inp = DataInputStream(sock.inputStream)
                            val out = DataOutputStream(sock.outputStream)
                            val frame = Proto.read(inp)
                            if (frame.type != Proto.T_PAIR_REQ) {
                                Log.w(TAG, "配对端口收到非 T_PAIR_REQ：${frame.type}")
                                return@Thread
                            }
                            val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                            if (j.optInt("proto") != Proto.VERSION) {
                                Log.w(TAG, "配对协议版本不一致")
                                return@Thread
                            }
                            val token = j.optString("token")
                            val ack = JSONObject()
                                .put("proto", Proto.VERSION)
                                .put("phoneVersion", BuildConfig.VERSION_NAME)
                                .put("deviceName", Build.MODEL)
                            Proto.write(out, Proto.T_PAIR_ACK, 0, ack.toString().toByteArray(Charsets.UTF_8))
                            onPaired(sock.remoteDevice.address, token, j.optString("glassesVersion"))
                        } catch (t: Throwable) {
                            Log.w(TAG, "pair server handle: $t")
                        } finally {
                            try { sock.close() } catch (_: Throwable) {}
                        }
                    }, "pair-conn").start()
                } catch (t: Throwable) {
                    if (stopped) break
                    Log.w(TAG, "pair server: $t")
                    try { Thread.sleep(2000) } catch (_: InterruptedException) {}
                } finally {
                    try { srv?.close() } catch (_: Throwable) {}
                }
            }
        }, "pair-server").start()
    }

    /** 连某个设备并握手。token 为空 = 首次配对（眼镜会下发新 token）。 */
    fun connect(device: BluetoothDevice, token: String, agent: String, model: String = "") {
        gen++
        val myGen = gen
        worker?.interrupt()
        close()
        worker = Thread({ runConnect(device, token, agent, model, myGen) }, "rfcomm-client").also { it.start() }
    }

    private fun runConnect(device: BluetoothDevice, token: String, agent: String, model: String, myGen: Int) {
        var s: BluetoothSocket? = null
        val reportedDead = java.util.concurrent.atomic.AtomicBoolean(false)
        try {
            BluetoothAdapter.getDefaultAdapter().cancelDiscovery()
            s = device.createRfcommSocketToServiceRecord(UUID.fromString(Proto.UUID_SPP))
            s.connect()                       // 实测 ~900ms
            val inp = DataInputStream(s.inputStream)
            val o = DataOutputStream(s.outputStream)

            // 单读者线程 + 队列：握手要等 ACK（可能永远不来），不能阻塞在 read 里
            val frames = LinkedBlockingQueue<Proto.Frame>()
            Thread({
                try {
                    while (true) frames.put(Proto.read(inp))
                } catch (t: Throwable) {
                    Log.w(TAG, "read end: $t")
                    // 关键：读线程死了要通知上层，否则主循环永远阻塞在 take()，
                    // 连接断开就没人知道，也就没人触发重连（眼镜 App 重启即断）
                    frames.put(Proto.Frame(TYPE_DEAD, 0, ByteArray(0)))
                    reportedDead.set(true)
                    // 只有当前代次才上报（被新 connect() 顶掉的旧连接不报，否则触发重连循环）
                    if (myGen == gen) onState(
                        State(error = "err.link.disconnected|" + (t.message ?: t.javaClass.simpleName)),
                    )
                }
            }, "rfcomm-reader").start()

            val hello = JSONObject()
                .put("proto", Proto.VERSION)
                .put("phoneVersion", BuildConfig.VERSION_NAME)
                .put("phoneName", Build.MODEL)
            if (token.isNotBlank()) hello.put("token", token)     // 已配对才带
            if (agent.isNotBlank()) hello.put("agent", agent)     // 当前激活的 agent 名，眼镜用来判断能否说话
            hello.put("model", model)                             // 当前激活 agent 的模型（空 = 智能体默认），眼镜首页显示
            Proto.write(o, Proto.T_HELLO, 0, hello.toString().toByteArray())

            // 握手期间只认 HELLO_ACK；其余帧先攒着（万一顺序乱了也不丢）
            var ack: Proto.Frame? = null
            val deadline = System.currentTimeMillis() + HANDSHAKE_TIMEOUT_MS
            while (ack == null && System.currentTimeMillis() < deadline) {
                val f = frames.poll(deadline - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: break
                if (f.type == Proto.T_HELLO_ACK) ack = f
            }
            if (ack == null) {
                throw IllegalStateException(
                    if (token.isBlank()) "err.link.timeoutUnpaired" else "err.link.timeoutToken",
                )
            }
            val ackJson = JSONObject(String(ack.payload, Charsets.UTF_8))
            if (ackJson.optInt("proto") != Proto.VERSION) throw IllegalStateException("err.link.proto")
            val ver = ackJson.optString("glassesVersion")
            val name = ackJson.optString("deviceName")
            val fresh = ackJson.optString("token")      // 首次配对才有

            sock = s
            out = o
            connected = true
            glassesVersion = ver
            onState(State(true, ver, name, newToken = fresh))

            // 之后眼镜推 WAV 过来，或要更早一页历史
            while (true) {
                val f = frames.take()
                if (f.type == TYPE_DEAD) throw IllegalStateException("err.link.closed")   // 交给 catch 收尾
                when (f.type) {
                    Proto.T_WAV -> onWav(f.payload, f.requestId)
                    Proto.T_PHOTO -> onPhoto(f.requestId, f.payload)
                    Proto.T_HISTORY_REQ -> {
                        val before = JSONObject(String(f.payload, Charsets.UTF_8)).optLong("before")
                        onHistoryReq(before)
                    }
                    Proto.T_AGENT_LIST_REQ -> onAgentListReq()
                    Proto.T_SET_AGENT ->
                        onSetAgent(JSONObject(String(f.payload, Charsets.UTF_8)).optString("id"))
                    Proto.T_UNPAIR -> onUnpair()
                    Proto.T_SESSION_LIST_REQ -> onSessionListReq()
                    Proto.T_SET_SESSION ->
                        onSetSession(JSONObject(String(f.payload, Charsets.UTF_8)).optString("id"))
                    Proto.T_MODEL_LIST_REQ -> onModelListReq()
                    Proto.T_SET_MODEL ->
                        onSetModel(JSONObject(String(f.payload, Charsets.UTF_8)).optString("model"))
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "connect: $t")
            if (myGen == gen) connected = false
            // 读线程已报过断开就别再报一次（避免重连被取消）；
            // 被新 connect() 顶掉的旧代次也不报（否则每次主动重连都会引爆一轮重连循环）
            if (!reportedDead.get() && myGen == gen) {
                val msg = t.message ?: t.javaClass.simpleName
                onState(State(error = if (msg.startsWith("err.")) msg else "err.link.unknown|$msg"))
            }
            try { s?.close() } catch (_: Throwable) {}
        }
    }

    /** 眼镜发来"要更早的一页历史"：before = 眼镜手上最早那条消息的 id（0 = 从最新开始）。 */
    fun requestHistory(before: Long): Boolean = sendFrame(
        Proto.T_HISTORY_REQ, 0, JSONObject().put("before", before).toString().toByteArray(Charsets.UTF_8)
    )

    /** agent 回复（眼镜端左对齐）。载荷 = {"id":消息id,"t":文本,"ts":毫秒,"ctx":上下文token} */
    fun sendText(text: String, requestId: Int, msgId: Long = 0L, ts: Long = 0L, ctx: Int = 0): Boolean =
        sendFrame(Proto.T_TEXT, requestId, textPayload(msgId, text, ts, ctx))

    /** 用户指令本身（眼镜端右对齐显示） */
    fun sendMine(text: String, requestId: Int, msgId: Long = 0L, ts: Long = 0L, files: List<String> = emptyList()): Boolean {
        val obj = JSONObject().put("id", msgId).put("t", text).put("ts", ts).put("ctx", 0)
        if (files.isNotEmpty()) {
            val arr = org.json.JSONArray()
            files.forEach { arr.put(it) }
            obj.put("files", arr)
        }
        return sendFrame(Proto.T_TEXT_ME, requestId, obj.toString().toByteArray(Charsets.UTF_8))
    }

    private fun textPayload(msgId: Long, text: String, ts: Long, ctx: Int = 0): ByteArray =
        JSONObject().put("id", msgId).put("t", text).put("ts", ts).put("ctx", ctx)
            .toString().toByteArray(Charsets.UTF_8)

    /** 一页历史：items = [[id, 文本, 是不是我说的, ts, 眼镜小图base64, 人脸结果], ...]（旧→新），hasMore = 还有更早的没有；ctx = 该会话上下文 token */
    fun sendHistory(items: List<Proto.HistItem>, hasMore: Boolean, ctx: Int = 0): Boolean {
        val arr = org.json.JSONArray()
        items.forEach { h ->
            val fa = org.json.JSONArray()
            h.files.forEach { fa.put(it) }
            arr.put(org.json.JSONArray().put(h.id).put(h.text).put(h.mine).put(h.ts).put(h.img).put(h.face).put(fa))
        }
        val payload = JSONObject().put("items", arr).put("hasMore", hasMore).put("ctx", ctx).toString()
        return sendFrame(Proto.T_HISTORY, 0, payload.toByteArray(Charsets.UTF_8))
    }

    /** 让眼镜静默拍照（requestId 用于 T_PHOTO 回传时对应） */
    fun sendTakePhoto(requestId: Int): Boolean = sendFrame(Proto.T_TAKE_PHOTO, requestId, ByteArray(0))

    /** 把图片消息的小图（base64 PNG）推给眼镜 chat 显示 */
    fun sendImage(msgId: Long, ts: Long, imgBase64: String, kind: String = ""): Boolean =
        sendFrame(
            Proto.T_IMAGE, 0,
            JSONObject().put("id", msgId).put("ts", ts).put("img", imgBase64).put("kind", kind)
                .toString().toByteArray(Charsets.UTF_8),
        )

    /** 人脸识别结果回传眼镜（挂在对应图片消息下方）：face.match|姓名 / face.unknown / face.noface / face.error|原因 */
    fun sendFaceResult(msgId: Long, result: String): Boolean =
        sendFrame(
            Proto.T_FACE, 0,
            JSONObject().put("id", msgId).put("result", result)
                .toString().toByteArray(Charsets.UTF_8),
        )

    /** 会话摘要列表（眼镜端设置页"选择会话"用）：current = 手机当前会话 id（空 = 新会话） */
    fun sendSessions(sessions: List<Proto.SessionBrief>, current: String): Boolean {
        val arr = org.json.JSONArray()
        sessions.forEach { s ->
            arr.put(org.json.JSONObject()
                .put("id", s.id).put("last", s.last).put("ts", s.ts).put("count", s.count).put("ctx", s.ctx))
        }
        val payload = JSONObject().put("sessions", arr).put("current", current).toString()
        return sendFrame(Proto.T_SESSION_LIST, 0, payload.toByteArray(Charsets.UTF_8))
    }

    /** 当前激活智能体的模型列表 + 当前选的模型（空 = 智能体默认）。 */
    fun sendModels(models: List<String>, current: String): Boolean {
        val arr = org.json.JSONArray()
        models.forEach { arr.put(it) }
        val payload = JSONObject().put("models", arr).put("current", current).toString()
        return sendFrame(Proto.T_MODEL_LIST, 0, payload.toByteArray(Charsets.UTF_8))
    }

    /** 眼镜设置页问"手机上有哪些已注册的智能体"：回一份 id + 名字列表。 */
    fun sendAgents(agents: List<Pair<String, String>>): Boolean {
        val arr = org.json.JSONArray()
        agents.forEach { (id, name) -> arr.put(org.json.JSONObject().put("id", id).put("name", name)) }
        val payload = JSONObject().put("agents", arr).toString().toByteArray(Charsets.UTF_8)
        return sendFrame(Proto.T_AGENT_LIST, 0, payload)
    }

    /** 运行进度（只发阶段，不发内容）：thinking / tool / replying / idle */
    fun sendProgress(phase: String): Boolean =
        sendFrame(Proto.T_PROGRESS, 0, JSONObject().put("phase", phase).toString().toByteArray(Charsets.UTF_8))

    /** 通知眼镜删掉这些消息（按 message id） */
    fun sendDelMsg(ids: List<Long>): Boolean {
        if (ids.isEmpty()) return false
        val arr = org.json.JSONArray()
        ids.forEach { arr.put(it) }
        return sendFrame(Proto.T_DEL_MSG, 0, JSONObject().put("ids", arr).toString().toByteArray(Charsets.UTF_8))
    }

    /** 手机卡信号格数（0..4）：眼镜 home 电池下方显示 */
    fun sendSignal(level: Int): Boolean =
        sendFrame(Proto.T_SIGNAL, 0, JSONObject().put("level", level.coerceIn(0, 4)).toString().toByteArray(Charsets.UTF_8))

    /** 提示文字（本地指令出错时）：眼镜端显示居中浮层卡片 */
    fun sendNotice(text: String): Boolean =
        sendFrame(Proto.T_NOTICE, 0, JSONObject().put("text", text).toString().toByteArray(Charsets.UTF_8))

    /** 当前会话变了（本地指令「新会话」）：眼镜端清窗口并重拉历史 */
    fun sendSessionChanged(): Boolean = sendFrame(Proto.T_SESSION_CHANGED, 0, ByteArray(0))

    /** 当前智能体变了：眼镜端立刻清窗重拉（不等重连握手），并更新 agent 名 / 模型 */
    fun sendAgentChanged(agent: String, model: String = ""): Boolean =
        sendFrame(
            Proto.T_AGENT_CHANGED, 0,
            JSONObject().put("agent", agent).put("model", model).toString().toByteArray(Charsets.UTF_8),
        )

    private fun sendFrame(type: Int, requestId: Int, payload: ByteArray): Boolean {
        val o = out ?: return false
        return try {
            Proto.write(o, type, requestId, payload)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "send: $t")
            connected = false
            false
        }
    }

    fun close() {
        connected = false
        try { sock?.close() } catch (_: Throwable) {}
        sock = null
        out = null
    }

    companion object {
        private const val TAG = "Link"
        private const val HANDSHAKE_TIMEOUT_MS = 8000L
        private const val TYPE_DEAD = 255          // 内部哨兵：读线程已死
    }
}
