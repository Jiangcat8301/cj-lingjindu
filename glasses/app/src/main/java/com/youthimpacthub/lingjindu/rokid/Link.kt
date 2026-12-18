package com.youthimpacthub.lingjindu.rokid

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.util.Log
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/**
 * 眼镜端 RFCOMM server：手机 App 连进来（实测双向跑通，不需要 Rokid SDK / 平台签名）。
 *
 * 配对（2026-12-13 定，proto v2）：首次连接时眼镜端生成随机 token 落库并随 HELLO_ACK 下发，
 * 手机存下来；之后每次 HELLO 带上同一个 token，眼镜比对不符就断开。
 * 手机端"重置配对"= 删本地 token 后连不上 → 需在眼镜端清 Pairing（见 README）。
 *
 * 之后业务帧：
 *  - 眼镜 → 手机：T_WAV（录音）
 *  - 手机 → 眼镜：T_TEXT_ME（用户指令本身）+ T_TEXT（agent 回复），requestId 与对应 WAV 一致
 */
class Link(
    private val ctx: android.content.Context,
    private val onState: (State) -> Unit,
    /** mine=true 是我说的（右对齐），false 是 agent 说的（左对齐）；ctx = 该会话上下文 token（0 = 未知） */
    private val onText: (String, Boolean, Long, Long, Int, List<String>) -> Unit,
    /** 一页更早的历史（旧→新）+ 是否还有更早的 + 该会话上下文 token */
    private val onHistory: (List<Proto.HistItem>, Boolean, Int) -> Unit,
    /** 手机上已注册的智能体列表：id → 名字 */
    private val onAgents: (List<Pair<String, String>>) -> Unit,
    /** 手机端会话摘要列表（设置页"选择会话"用）+ 当前会话 id */
    private val onSessions: (List<Proto.SessionBrief>, String) -> Unit,
    /** 运行进度阶段：thinking / tool / replying / idle（不带内容） */
    private val onProgress: (String) -> Unit = {},
    /** 手机让眼镜静默拍照（requestId 放在回复帧 T_PHOTO 里） */
    private val onTakePhoto: (Int) -> Unit = {},
    /** 手机推来图片消息小图：id / ts / base64（白底 alpha=亮度 PNG） */
    private val onImage: (Long, Long, String, String) -> Unit = { _, _, _, _ -> },
    /** 手机推来人脸识别结果：图片消息 id / result（face.match|姓名 等） */
    private val onFace: (Long, String) -> Unit = { _, _ -> },
    /** 当前激活智能体的模型清单 + 当前所选（空 = 智能体默认） */
    private val onModels: (List<String>, String) -> Unit = { _, _ -> },
    /** 手机删了哪些消息（message id） */
    private val onDel: (List<Long>) -> Unit = {},
    /** 手机卡信号格数（0..4；0 = 无信号/未获得） */
    private val onSignal: (Int) -> Unit = {},
    /** 手机推来的提示文字（本地指令出错时）→ 眼镜端居中浮层卡片 */
    private val onNotice: (String) -> Unit = {},
    /** 手机端会话变了（本地指令「新会话」）→ 眼镜清窗口重拉 */
    private val onSessionChanged: () -> Unit = {},
    /** 手机端当前智能体变了（含手机端切 agent）→ 眼镜清窗口重拉并换名字/模型 */
    private val onAgentChanged: (agent: String, model: String) -> Unit = { _, _ -> },
) {
    data class State(
        val connected: Boolean = false,
        val phoneVersion: String = "",
        val phoneName: String = "",
        /** 手机端当前激活的 agent 名（空 = 没有激活的 agent） */
        val agentName: String = "",
        val message: String = "",
        /** 本次连接是否刚完成配对（首次连接，token 是新生成的） */
        val justPaired: Boolean = false,
        /** 手机端当前激活智能体指定的模型（空 = 智能体默认），home 页显示 */
        val model: String = "",
    )

    @Volatile private var out: DataOutputStream? = null
    private var nextRequestId = 1
    /** 串行化整帧写出：sendWav 在后台线程写，其它帧在主线程写，交错会写坏帧 */
    private val writeLock = Any()
    /** 当前活跃的连接（新连接顶掉旧的） */
    @Volatile private var oldSock: BluetoothSocket? = null
    /** 当前正在 handle 的 socket：旧连接收尾时只允许清自己那一代的状态 */
    @Volatile private var curSock: BluetoothSocket? = null
    /** listen 出来的 server（stop() 要关它，否则退出 App 后同进程重开起不来） */
    @Volatile private var server: BluetoothServerSocket? = null
    @Volatile private var stopped = false

    @Volatile
    var connected = false
        private set

    fun start() {
        stopped = false
        Thread({
            val adapter = BluetoothAdapter.getDefaultAdapter()
            while (!stopped) {
                var srv: BluetoothServerSocket? = null
                try {
                    adapter.cancelDiscovery()
                    srv = adapter.listenUsingRfcommWithServiceRecord("lingjindu", UUID.fromString(Proto.UUID_SPP))
                    server = srv
                    onState(State(message = "等待手机连接"))
                    // accept 循环必须常驻：handle() 会一直阻塞在读帧上，
                    // 若在同一个线程里跑，手机重连时 SDP 记录还在、socket 能建，
                    // 但没人读数据 → 手机报 "read failed, socket might closed or timeout"
                    while (!stopped) {
                        val sock = srv.accept()   // 不能带超时：超时异常会把整个 server 关掉
                        // 新连接顶掉旧连接：手机重连前会先断旧的
                        try { oldSock?.close() } catch (_: Throwable) {}
                        oldSock = sock
                        curSock = sock
                        Thread({ handle(sock) }, "rfcomm-conn").start()
                    }
                } catch (t: Throwable) {
                    if (stopped) break            // stop() 主动关的 server，不是故障
                    // 蓝牙栈资源释放有延迟，立刻 re-listen 会再失败 → 退避后整体重建
                    out = null
                    connected = false
                    Log.w(TAG, "rfcomm: $t")
                    onState(State(message = "蓝牙未连通：${t.message}"))
                    try { srv?.close() } catch (_: Throwable) {}
                    try { Thread.sleep(2000) } catch (_: InterruptedException) {}
                }
            }
        }, "rfcomm-server").start()
    }

    /** Activity 销毁时调：关 server 与当前连接，否则同进程重开 App 时新 server 抢不到 SDP 记录。 */
    fun stop() {
        stopped = true
        try { server?.close() } catch (_: Throwable) {}
        try { oldSock?.close() } catch (_: Throwable) {}
        server = null
        oldSock = null
        curSock = null
        out = null
        connected = false
    }

    private fun handle(sock: BluetoothSocket) {
        val input = DataInputStream(sock.inputStream)
        val output = DataOutputStream(sock.outputStream)
        try {
            // 第一帧必须是 HELLO，否则不是我们的手机 App → 直接断开
            val first = Proto.read(input)
            if (first.type != Proto.T_HELLO) {
                Log.w(TAG, "第一帧不是 HELLO：type=${first.type}")
                sock.close()
                return
            }
            val hello = JSONObject(String(first.payload, Charsets.UTF_8))
            if (hello.optInt("proto") != Proto.VERSION) {
                Log.w(TAG, "协议版本不一致：${hello.optInt("proto")} ≠ ${Proto.VERSION}")
                sock.close()
                return
            }
            val phoneVersion = hello.optString("phoneVersion")
            val phoneName = hello.optString("phoneName")
            val agentName = hello.optString("agent")
            val agentModel = hello.optString("model")

            // 配对凭证：本地没有就生成（首次配对），有就必须对上
            val stored = Pairing.token(ctx)
            val sent = hello.optString("token")
            val fresh: String?
            if (stored == null) {
                fresh = Pairing.newToken(ctx, phoneName)
                Log.i(TAG, "首次配对，生成新 token（手机 $phoneName）")
            } else if (sent != stored) {
                Log.w(TAG, "token 不匹配，拒绝连接（手机 $phoneName）")
                sock.close()
                return
            } else {
                fresh = null
                // token 对上了 = 这份凭证被手机认了（设置页据此显示"清除配对"）
                Pairing.markHandshaked(ctx)
            }

            out = output
            connected = true

            // ACK 必须先于任何业务帧发出：onState 回调里会触发 requestHistory，
            // 若顺序反了，手机端握手时先读到业务帧就认不出对方了
            val ack = JSONObject()
                .put("proto", Proto.VERSION)
                .put("glassesVersion", BuildConfig.VERSION_NAME)
                .put("deviceName", android.os.Build.MODEL)
            if (fresh != null) ack.put("token", fresh)      // 只在首次配对时下发
            sendFrame(output, Proto.T_HELLO_ACK, 0, ack.toString().toByteArray())

            onState(State(true, phoneVersion, phoneName, agentName,
                if (fresh != null) "已配对 ${phoneName.ifBlank { "手机" }}" else "已连接 ${phoneName.ifBlank { "手机" }}",
                fresh != null, agentModel))

            while (true) {
                val frame = Proto.read(input)
                when (frame.type) {
                    Proto.T_TEXT -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        onText(j.optString("t"), false, j.optLong("id"), j.optLong("ts"), j.optInt("ctx"), emptyList())
                    }
                    Proto.T_TEXT_ME -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val fa = j.optJSONArray("files")
                        val files = if (fa != null) (0 until fa.length()).map { fa.optString(it) } else emptyList()
                        onText(j.optString("t"), true, j.optLong("id"), j.optLong("ts"), 0, files)
                    }
                    Proto.T_HISTORY -> {
                        val json = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val arr = json.getJSONArray("items")
                        val items = (0 until arr.length()).map {
                            val t = arr.getJSONArray(it)
                            val fa = if (t.length() > 6) t.optJSONArray(6) else null
                            Proto.HistItem(
                                t.getLong(0), t.getString(1), t.getBoolean(2), t.optLong(3),
                                if (t.length() > 4) t.optString(4) else "",
                                if (t.length() > 5) t.optString(5) else "",
                                if (fa != null) (0 until fa.length()).map { fa.optString(it) } else emptyList(),
                            )
                        }
                        onHistory(items, json.optBoolean("hasMore"), json.optInt("ctx"))
                    }
                    Proto.T_AGENT_LIST -> {
                        val json = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val arr = json.optJSONArray("agents") ?: org.json.JSONArray()
                        val list = (0 until arr.length()).map {
                            val o = arr.getJSONObject(it)
                            o.optString("id") to o.optString("name")
                        }.filter { it.first.isNotBlank() }
                        onAgents(list)
                    }
                    Proto.T_SESSION_LIST -> {
                        val json = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val arr = json.optJSONArray("sessions") ?: org.json.JSONArray()
                        val list = (0 until arr.length()).map {
                            val o = arr.getJSONObject(it)
                            Proto.SessionBrief(
                                o.optString("id"), o.optString("last"),
                                o.optLong("ts"), o.optInt("count"),
                                o.optInt("ctx"),
                            )
                        }.filter { it.id.isNotBlank() }
                        onSessions(list, json.optString("current"))
                    }
                    Proto.T_PROGRESS -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        onProgress(j.optString("phase"))
                    }
                    Proto.T_TAKE_PHOTO -> onTakePhoto(frame.requestId)
                    Proto.T_IMAGE -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        onImage(j.optLong("id"), j.optLong("ts"), j.optString("img"), j.optString("kind"))
                    }
                    Proto.T_FACE -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        onFace(j.optLong("id"), j.optString("result"))
                    }
                    Proto.T_MODEL_LIST -> {
                        val json = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val arr = json.optJSONArray("models") ?: org.json.JSONArray()
                        val list = (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }
                        onModels(list, json.optString("current"))
                    }
                    Proto.T_SIGNAL -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        onSignal(j.optInt("level"))
                    }
                    Proto.T_DEL_MSG -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val arr = j.optJSONArray("ids")
                        val ids = if (arr != null) (0 until arr.length()).map { arr.optLong(it) }
                                  else listOf(j.optLong("id"))
                        if (ids.isNotEmpty()) onDel(ids.filter { it > 0 })
                    }
                    Proto.T_NOTICE -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        val txt = j.optString("text")
                        if (txt.isNotBlank()) onNotice(txt)
                    }
                    Proto.T_SESSION_CHANGED -> onSessionChanged()
                    Proto.T_AGENT_CHANGED -> {
                        val j = JSONObject(String(frame.payload, Charsets.UTF_8))
                        onAgentChanged(j.optString("agent"), j.optString("model"))
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "handle end: $t")
        } finally {
            try { sock.close() } catch (_: Throwable) {}
            // 只有"自己还是当前连接"才清状态：被新连接顶掉时不能把新连接的状态清掉
            if (curSock === sock) {
                out = null
                connected = false
                onState(State(message = "连接断开，等待手机重连"))
            }
        }
    }

    /** 整帧写出（互斥）：所有业务帧都走这里，别直接调 Proto.write */
    private fun sendFrame(o: DataOutputStream, type: Int, requestId: Int, payload: ByteArray) {
        synchronized(writeLock) { Proto.write(o, type, requestId, payload) }
    }

    /** 要更早的一页历史：before = 手上最早那条消息的 id（0 = 从最新开始）。 */
    fun requestHistory(before: Long): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_HISTORY_REQ, 0,
                JSONObject().put("before", before).toString().toByteArray(Charsets.UTF_8))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "requestHistory: $t")
            out = null
            connected = false
            false
        }
    }

    /**
     * 发一段录音给手机；返回 requestId（手机回的 TEXT 会带同一个 id）。
     *
     * 大帧写 RFCOMM 要十几秒（40s 录音 ≈ 2.7MB），**不能在主线程写** ——
     * 主线程被 write 卡住 >5s 会触发 ANR（16:28 的 ANR 栈就是 sendWav → Proto.write）。
     */
    fun sendWav(wav: ByteArray): Int {
        val o = out ?: return -1
        val id = nextRequestId++
        Thread({
            try {
                sendFrame(o, Proto.T_WAV, id, wav)
            } catch (t: Throwable) {
                Log.w(TAG, "sendWav: $t")
                out = null
                connected = false
                onState(State(message = "发送失败：${t.message ?: "蓝牙断开"}"))
            }
        }, "wav-send").start()
        return id
    }

    /**
     * 静默拍照结果回传（JPEG 字节，reqId = 手机 T_TAKE_PHOTO 里那个）。
     * 与 sendWav 一样在后台线程写（大头不占主线程）；空字节 = 拍照失败。
     */
    fun sendPhoto(jpeg: ByteArray, reqId: Int) {
        val o = out ?: return
        Thread({
            try {
                sendFrame(o, Proto.T_PHOTO, reqId, jpeg)
            } catch (t: Throwable) {
                Log.w(TAG, "sendPhoto: $t")
            }
        }, "photo-send").start()
    }

    /** 问手机："你上有哪些已注册的智能体？"（设置页用） */
    fun requestAgents(): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_AGENT_LIST_REQ, 0, ByteArray(0))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "requestAgents: $t")
            out = null; connected = false
            false
        }
    }

    /** 切换手机端的当前智能体（设置页选完回传） */
    fun setAgent(id: String): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_SET_AGENT, 0,
                JSONObject().put("id", id).toString().toByteArray(Charsets.UTF_8))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "setAgent: $t")
            out = null; connected = false
            false
        }
    }

    /** 取消与手机的配对：告诉手机删它的 token，同时本地也删。 */
    fun unpair(): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_UNPAIR, 0, ByteArray(0))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "unpair: $t")
            out = null; connected = false
            false
        }
    }

    /** 问手机：要最近 N 条会话（设置页"选择会话"用） */
    fun requestSessions(): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_SESSION_LIST_REQ, 0, ByteArray(0))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "requestSessions: $t")
            out = null; connected = false
            false
        }
    }

    /** 切换手机端的当前会话（id 为空 = 开始新会话） */
    fun setSession(id: String): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_SET_SESSION, 0,
                JSONObject().put("id", id).toString().toByteArray(Charsets.UTF_8))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "setSession: $t")
            out = null; connected = false
            false
        }
    }

    /** 问手机：当前激活智能体的模型清单 */
    fun requestModels(): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_MODEL_LIST_REQ, 0, ByteArray(0))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "requestModels: $t")
            out = null; connected = false
            false
        }
    }

    /** 设置手机端当前激活智能体的模型（空 = 智能体默认） */
    fun setModel(model: String): Boolean {
        val o = out ?: return false
        return try {
            sendFrame(o, Proto.T_SET_MODEL, 0,
                JSONObject().put("model", model).toString().toByteArray(Charsets.UTF_8))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "setModel: $t")
            out = null; connected = false
            false
        }
    }

    /**
     * 眼镜端已配对的蓝牙设备（名字 → MAC）：设置页"选择蓝牙设备配对"子页用。
     * 眼镜系统层的 bonded 列表（TuLuLu / 陈一橙 / Chris' Xperia …）。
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
     * 眼镜端**主动**向手机发起配对：作 RFCOMM client 连手机端的配对端口（UUID_PAIR）。
     *
     * 角色与数据通道相反：数据通道是"手机 client → 眼镜 server"，这里是一次性的
     * "眼镜 client → 手机 server"，只用来交换一次配对凭证。
     *
     * token 由眼镜端生成（配对凭证的持有者是眼镜端，与数据通道一致）：
     * 眼镜发 T_PAIR_REQ 带 token → 手机存下并回 T_PAIR_ACK → 眼镜落库。
     */
    fun pairInvite(address: String, onResult: (Boolean, String) -> Unit) {
        Thread({
            var sock: BluetoothSocket? = null
            try {
                val adapter = BluetoothAdapter.getDefaultAdapter()
                adapter.cancelDiscovery()
                val dev = adapter.getRemoteDevice(address)
                sock = dev.createRfcommSocketToServiceRecord(UUID.fromString(Proto.UUID_PAIR))
                sock.connect()
                val out = DataOutputStream(sock.outputStream)
                val inp = DataInputStream(sock.inputStream)
                val token = Pairing.generateToken()
                val req = JSONObject()
                    .put("proto", Proto.VERSION)
                    .put("glassesVersion", BuildConfig.VERSION_NAME)
                    .put("deviceName", android.os.Build.MODEL)
                    .put("token", token)
                Proto.write(out, Proto.T_PAIR_REQ, 0, req.toString().toByteArray(Charsets.UTF_8))
                val frame = Proto.read(inp)
                if (frame.type != Proto.T_PAIR_ACK) {
                    onResult(false, "手机端没有回应")
                    return@Thread
                }
                val ack = JSONObject(String(frame.payload, Charsets.UTF_8))
                Pairing.setToken(ctx, token, ack.optString("deviceName"), address)
                onResult(true, "已配对 ${ack.optString("deviceName").ifBlank { "手机" }}")
            } catch (t: Throwable) {
                Log.w(TAG, "pairInvite: $t")
                onResult(false, "配对失败：${t.message ?: "连接被拒绝"}")
            } finally {
                try { sock?.close() } catch (_: Throwable) {}
            }
        }, "pair-invite").start()
    }

    companion object {
        private const val TAG = "Link"
    }
}
