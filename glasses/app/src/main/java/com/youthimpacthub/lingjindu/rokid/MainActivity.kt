package com.youthimpacthub.lingjindu.rokid

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 眼镜端入口。
 *
 * 交互（4 个手势）：
 *  - home 单击：进入 chat 页；home 前滑：进 settings；后滑：进 tools 页；双击：退出 App
 *  - chat 单击：开始录音（未连手机 / 没有激活 agent → 只提示不录）；录音中单击：停录并发送
 *  - chat 双击：已上滚 → 回到底部；在底部 → 回 home
 *  - tools：前滑 = 选项向上，后滑 = 选项向下，单击 = 进入选中工具，双击 = 回 home
 *  - face（拍照识别）：单击 = 拍照并发给手机（拍完自动进 chat 页），双击 = 回 tools
 *  - settings：前滑 = 选项向上，后滑 = 选项向下，单击 = 确认，双击 = 返回上层
 *  - chat 前滑：往更早翻（到头再要一页）／后滑：往更新翻
 */
class MainActivity : ComponentActivity() {

    private var linkState by mutableStateOf(Link.State())
    private var page by mutableStateOf("home")          // home | chat | settings | tools | face
    /** settings 的子页："" = 主列表；"agent" / "autoStop" / "keepOn" / "unpair" / "sessions" / "pair" */
    private var settingsSub by mutableStateOf("")           // "" | "agent" | "autoStop" | "keepOn" | "unpair" | "sessions" | "pair"
    /** settings 当前选中项下标 */
    private var settingsSel by mutableStateOf(0)
    /** tools 当前选中项下标 */
    private var toolsSel by mutableStateOf(0)
    /** 拍照中（防连点重复触发） */
    private var capturing = false
    /**
     * 已配对手机 = 本地有 token **且** 这份 token 已被手机确认过（握过手）。
     *
     * 死锁场景（两端 token 不一致，每次握手被拒）本地也有 token，
     * 但从没握过手 → 走"选择蓝牙设备配对"分支，用户能自救。
     */
    private var paired by mutableStateOf(false)
    /** 眼镜端已配对的蓝牙设备（名字 → MAC），"选择蓝牙设备配对"子页用 */
    private var btDevices by mutableStateOf<List<Pair<String, String>>>(emptyList())
    /** 手机上已注册的智能体：id → 名字 */
    private var agents by mutableStateOf<List<Pair<String, String>>>(emptyList())
    /** 手机端的会话摘要（设置页"选择会话"用） */
    private var sessions by mutableStateOf<List<Proto.SessionBrief>>(emptyList())
    /** 当前会话 id（空 = 新会话） */
    private var curSession by mutableStateOf("")
    /** 当前激活智能体指定的模型（空 = 智能体默认） */
    private var curModel by mutableStateOf("")
    /** 当前激活智能体的模型清单（手机同步过来的） */
    private var curModels by mutableStateOf<List<String>>(emptyList())
    /** 手机卡信号格数（0..4，手机推送） */
    private var signalLevel by mutableStateOf(0)
    /** 自动停录（默认开） */
    private var autoStop by mutableStateOf(true)
    /**
     * App 在前台时保持眼镜长亮（默认关 = 跟系统息屏时间走）。
     * 开了才加 FLAG_KEEP_SCREEN_ON，否则系统到点正常息屏。
     */
    private var keepOn by mutableStateOf(false)
    /** chat 页消息（带 id，用于向手机要更早的一页） */
    private var lines by mutableStateOf<List<ChatMsg>>(emptyList())
    /** 当前会话的上下文 token（手机端随回复帧/历史帧带过来；0 = 不显示） */
    private var ctxTokens by mutableStateOf(0)
    private var notice by mutableStateOf("")
    /** 提示浮层文字（本地指令出错时手机推来）；空 = 不显示。3 秒自动消失，双击镜腿可提前关闭 */
    private var noticeCard by mutableStateOf("")
    private var waiting by mutableStateOf(false)        // 等手机/LLM 回复 → 标题右侧转圈
    /** 运行进度阶段（thinking / tool / replying / 空=无）+ 本轮起点（elapsedRealtime） */
    private var progressPhase by mutableStateOf("")
    private var progressSince by mutableStateOf(0L)
    private var hasEarlier by mutableStateOf(false)     // 还有更早的历史可要
    private var historyReplace = false                  // 这次要的是"最新一页"（替换）而不是"更早一页"（前插）
    private var discard = false                         // 双击取消：丢掉这一段的录音结果
    private var entryPage = "home"                      // 这次录音从哪一页发起（取消时回这里）
    // shortcut: 拿握手帧里的 agent 名当身份，两个同名 agent 会认成同一个（别名已带 id，正常不会撞）
    private var chatAgent = ""                          // 这份 chat 窗口属于哪个 agent（换 agent 就重拉）
    private var prependCount by mutableStateOf(0)        // 最近一次往前插了几条（保持滚动位置）
    /** 最近一次删除的序号（行数变少时 ChatScreen 据此跳过"新消息滚到底"） */
    private var delTick by mutableStateOf(0)

    /** 滚动命令：序号 + 方向（true = 往更早）。chat 页用它驱动 LazyColumn。 */
    private var scrollCmd by mutableStateOf(0)
    private var scrollEarlier by mutableStateOf(true)
    /** chat 页消息区是否停在底部（false = 已上滚）→ 双击先回底部 */
    private var chatAtBottom by mutableStateOf(true)
    /** 回到底部的命令序号（双击时 +1） */
    private var scrollToBottomCmd by mutableStateOf(0)
    /** 本轮请求开始时间（算「请求耗时 Ns」用；0 = 没在跑） */
    private var runStartMs by mutableStateOf(0L)

    private lateinit var link: Link
    private lateinit var recorder: Recorder
    private lateinit var temple: Temple

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyKeepScreenOn()          // 默认关 = 系统到点正常息屏（见设置页「保持长亮」）

        // 已授权的不要再 request，否则 Rokid 的 AiGrantPermissionsActivity 会顶在最前面挡住 App
        val need = listOf(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.CAMERA,
        ).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)

        // App 在前台时拉起常驻 camera 类型前台服务：之后手机让眼镜静默拍照（屏幕熄灭也在后台）才能 open 相机
        try {
            startForegroundService(android.content.Intent(this, CaptureService::class.java))
        } catch (t: Throwable) {
            android.util.Log.w("CaptureService", "start", t)
        }

        lines = History.load(this)          // 上次的对话，home 的「问」靠它
        autoStop = Prefs.autoStop(this)
        keepOn = Prefs.keepScreenOn(this)
        applyKeepScreenOn()
        // 有 token 且上次握过手 = 已配对；否则视为需要重新配对
        paired = Pairing.paired(this) && Pairing.handshaked(this)

        link = Link(
            ctx = applicationContext,
            onState = { st ->
                linkState = st
                if (!st.connected) { progressPhase = ""; progressSince = 0L }
                if (st.connected && st.agentName.isNotBlank()) notice = ""   // 恢复连接后清掉旧提示
                // 握手成功 = 这次配对被手机认了（记下来）；断开不清（已配对状态仍成立）
                if (st.connected) {
                    paired = true
                    Pairing.markHandshaked(this)
                }
                if (st.connected) curModel = st.model       // 握手帧带的当前模型（home 立即可显示）
                // 连上手机（含切换 agent 后的重连）→ 把 chat/home 换成这个 agent 的最新一页；
                // 这个 agent 没有会话时手机回空 → 等价于开始新会话
                if (st.connected && st.agentName != chatAgent) {
                    chatAgent = st.agentName
                    curModels = emptyList()     // 旧 agent 的模型清单作废，等手机推新的
                    clearChat()
                    historyReplace = true      // 下一帧历史 = 替换窗口
                    if (!link.requestHistory(0L)) chatAgent = ""   // 没发出去 → 下次连上重来
                }
            },
            onText = { t, mine, id, ts, ctx, files ->
                // agent 的回复（mine=false）才结束等待；指令回显只是"手机收到了"
                prependCount = 0        // 新消息追加在尾部，不用再补位置偏移
                val idx = if (id > 0) lines.indexOfFirst { it.id == id } else -1
                if (idx >= 0) {
                    // 同一条消息的第二帧（T_IMAGE / T_TEXT_ME 谁先到都行）：补文字与附件
                    val old = lines[idx]
                    val newText = if (t.isNotBlank()) t else old.text
                    val newFiles = if (files.isNotEmpty()) files else old.files
                    if (newText != old.text || newFiles != old.files) {
                        lines = lines.toMutableList().also { it[idx] = old.copy(text = newText, files = newFiles) }
                    }
                } else {
                    val dur = if (!mine && runStartMs > 0) android.os.SystemClock.elapsedRealtime() - runStartMs else 0L
                    lines = lines + ChatMsg(id, t, mine, ts, dur = dur, files = files)
                    if (!mine) runStartMs = 0L
                }
                History.save(this, lines)          // 持久化：重启后 home 的「问」还在
                notice = ""
                if (!mine) {
                    waiting = false
                    progressPhase = ""
                    progressSince = 0L
                    if (ctx > 0) ctxTokens = ctx
                }
            },
            onHistory = { items, more, ctx ->
                val fresh = items.map { h ->
                    val img = if (h.img.isNotBlank()) History.saveImage(this, h.id, h.img) else ""
                    ChatMsg(h.id, h.text, h.mine, h.ts, img, h.face, files = h.files)
                }
                ctxTokens = ctx
                if (historyReplace) {
                    // 首次向手机要最新一页 → 直接作为窗口（本地缓存是兜底，手机才是真源）
                    historyReplace = false
                    lines = fresh
                    prependCount = 0
                } else {
                    // 更早的一页：插到最前面，去掉与已有重复的 id
                    val have = lines.map { it.id }.toSet()
                    val added = fresh.filter { it.id !in have }
                    prependCount = added.size
                    lines = added + lines
                }
                History.save(this, lines)
                hasEarlier = more
                waiting = false
            },
            onAgents = { list ->
                agents = list
                if (list.isEmpty()) notice = "手机上没有已注册的智能体"
            },
            onSessions = { list, current ->
                sessions = list
                curSession = current
            },
            onProgress = { phase ->
                when (phase) {
                    "thinking" -> {
                        progressPhase = "thinking"
                        val nowMs = android.os.SystemClock.elapsedRealtime()
                        progressSince = nowMs
                        if (runStartMs == 0L) runStartMs = nowMs
                    }
                    "tool" -> progressPhase = "tool"
                    "replying" -> progressPhase = "replying"
                    else -> {
                        progressPhase = ""; progressSince = 0L
                        if (phase == "idle") runStartMs = 0L
                    }
                }
            },
            onTakePhoto = { reqId -> capturePhoto(reqId) },
            onImage = { id, ts, img, kind ->
                val name = History.saveImage(this, id, img)
                if (name.isNotBlank() && id > 0) {
                    val idx = lines.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        lines = lines.toMutableList().also { it[idx] = it[idx].copy(img = name, kind = kind) }
                    } else {
                        lines = lines + ChatMsg(id, "[图片]", true, ts, name, kind = kind)
                    }
                    History.save(this, lines)
                    notice = ""
                    waiting = false        // 收到图 = 这一轮有回音了（本地指令「人脸识别」走这里）
                    // 缩略图让最后一条变高：已在底部就重新顶到底，否则新内容被挤出视口
                    if (chatAtBottom) scrollToBottomCmd++
                }
            },
            onFace = { id, result ->
                val idx = lines.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    lines = lines.toMutableList().also { it[idx] = it[idx].copy(face = result) }
                    History.save(this, lines)
                    // 结果行让最后一条变高 → 同上，已停在底部就再顶一次
                    if (chatAtBottom) scrollToBottomCmd++
                }
            },
            onModels = { list, current ->
                curModels = list
                curModel = current
                if (list.isEmpty() && settingsSub == "model") notice = "无法获取模型列表"
            },
            onDel = { ids ->
                val gone = lines.filter { it.id in ids }
                if (gone.isNotEmpty()) {
                    lines = lines.filter { it.id !in ids }
                    gone.forEach { if (it.img.isNotBlank()) History.deleteImage(this, it.img) }
                    History.save(this, lines)
                    delTick++
                }
            },
            onSignal = { signalLevel = it },
            onNotice = { txt ->
                runOnUiThread {
                    noticeCard = txt
                    waiting = false      // 本地指令没有 agent 回复 → 别一直转圈
                    notice = ""
                }
            },
            onSessionChanged = {
                runOnUiThread {
                    // 手机端切了会话（本地指令「新会话」）→ 眼镜窗口也换成新的
                    clearChat()
                    historyReplace = true
                    if (!link.requestHistory(0L)) historyReplace = false
                    page = "chat"
                    waiting = false      // 本地指令没有 agent 回复 → 别一直转圈
                    notice = ""
                }
            },
            onAgentChanged = { agent, model ->
                runOnUiThread {
                    // 手机端切了智能体 → 不等重连握手，立刻清窗重拉并换名字/模型
                    if (agent.isNotBlank()) {
                        linkState = linkState.copy(agentName = agent, model = model)
                        chatAgent = agent
                        curModel = model
                        curModels = emptyList()
                        clearChat()
                        historyReplace = true
                        if (!link.requestHistory(0L)) chatAgent = ""
                        notice = ""
                    }
                }
            },
        )
        recorder = Recorder(
            context = this,
            onState = { notice = it },
            onDone = { wav ->
                when {
                    discard -> { discard = false; notice = "已取消" }
                    wav == null -> notice = "没听到语音，再单击一次"
                    else -> {
                        val id = link.sendWav(wav)
                        if (id < 0) {
                            notice = "手机未连接，没发出去"
                        } else {
                            page = "chat"
                            notice = "已发送，等待识别…"
                            waiting = true
                            runStartMs = android.os.SystemClock.elapsedRealtime()
                        }
                    }
                }
            },
            // 每次开录时读一次：设置页改了自动停录，下一次录音就生效
            autoStop = { this.autoStop },
        )
        temple = Temple(
            this,
            onTap = ::onTap,
            onDoubleTap = ::onDoubleTap,
            onSwipe = ::onSwipe,
        )
        temple.register()
        link.start()

        setContent {
            // 页面变了就重算常亮标志（chat 页永不熄屏，其余按「保持长亮」设置）
            LaunchedEffect(page, keepOn) { applyKeepScreenOn() }
            Box(Modifier.fillMaxSize()) {
            when (page) {
                "chat" -> ChatScreen(
                    lines = lines,
                    agentName = linkState.agentName,
                    ctxTokens = ctxTokens,
                    notice = notice,
                    waiting = waiting,
                    progressPhase = progressPhase,
                    progressSince = progressSince,
                    scrollCmd = scrollCmd,
                    scrollEarlier = scrollEarlier,
                    onScrollDone = { atTop ->
                        // 往更早翻到头了 → 再要一页
                        if (atTop) loadEarlier()
                    },
                    prependCount = prependCount,
                    onAtBottomChange = { chatAtBottom = it },
                    scrollToBottomCmd = scrollToBottomCmd,
                    delTick = delTick,
                )
                "settings" -> SettingsScreen(
                    SettingsUiState(
                        phoneVersion = linkState.phoneVersion,
                        agentName = linkState.agentName,
                        model = curModel,
                        models = curModels,
                        agents = agents,
                        autoStop = autoStop,
                        keepOn = keepOn,
                        sub = settingsSub,
                        sel = settingsSel,
                        notice = notice,
                        sessions = sessions,
                        curSession = curSession,
                        paired = paired,
                        btDevices = btDevices,
                    ),
                )
                "tools" -> ToolsScreen(toolsSel)
                "face" -> FaceCaptureScreen(notice = notice)
                else -> {
                    // 「最后对话」取真实历史：最后一条是带图消息就显示人脸识别结果，否则问=我最后说的 / 答=agent 最后说的
                    val lastImg = lines.lastOrNull()?.takeIf { it.img.isNotBlank() }
                    val lastMine = lines.lastOrNull { it.mine }?.text ?: ""
                    val lastAgent = if (lastImg != null) {
                        "人脸识别结果：" + faceResultLine(lastImg.face)
                    } else {
                        lines.lastOrNull { !it.mine }?.text ?: "还没有对话"
                    }
                    HomeScreen(
                        HomeUiState(
                            phoneConnected = linkState.connected,
                            glassesVersion = BuildConfig.VERSION_NAME,
                            phoneVersion = linkState.phoneVersion,
                            agentName = linkState.agentName,
                            model = curModel,
                            signalLevel = signalLevel,
                            lastAnswer = lastAgent,
                            lastQuestion = lastMine,
                            lastAt = "刚刚",
                            notice = notice,
                        ),
                    )
                }
            }
            // 提示浮层盖在所有页之上（本地指令出错的提示卡片）
            if (noticeCard.isNotBlank()) {
                // 3 秒自动消失
                LaunchedEffect(noticeCard) {
                    kotlinx.coroutines.delay(3000)
                    noticeCard = ""
                }
                NoticeOverlay(noticeCard)
            }
            }
        }
    }

    /** 清空 chat 窗口（home 的「最后对话」跟着空）；换 agent 与开始新会话都用它。 */
    private fun clearChat() {
        prependCount = 0
        hasEarlier = false
        lines = emptyList()
        ctxTokens = 0
        progressPhase = ""
        progressSince = 0L
        runStartMs = 0L
        waiting = false            // 换 agent / 换会话 = 上一轮结束，别留着转圈
        History.clearImages(this)
        History.save(this, lines)
    }

    /** 手机让眼镜静默拍照：CameraX 后台拍 → 压缩 → T_PHOTO 回传；失败回空帧。
     *  相机权限受 Android 12 后台限制，靠 CaptureService（常驻 camera 类型前台服务）兜住。 */
    private fun capturePhoto(reqId: Int) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            runOnUiThread { notice = "请先授权眼镜相机权限" }
            if (::link.isInitialized) link.sendPhoto(ByteArray(0), reqId)
            return
        }
        SilentPhoto.capture(this) { bytes ->
            if (::link.isInitialized) link.sendPhoto(bytes ?: ByteArray(0), reqId)
            if (bytes == null) runOnUiThread { notice = "拍照失败" }
        }
    }

    /** 往更早翻一页：向手机要"我手上最早那条之前"的 20 条。 */
    private fun loadEarlier() {
        if (!hasEarlier) return
        val before = lines.firstOrNull { it.id > 0 }?.id ?: return
        historyReplace = false
        if (!link.requestHistory(before)) notice = "取历史失败"
    }

    private fun onTap() {
        when (page) {
            "settings" -> settingsTap()
            "tools" -> toolsTap()
            "face" -> faceCapture()
            "home" -> {
                // home 单击不再录音 → 进 chat 页（录音入口在 chat 页单击）
                notice = ""
                page = "chat"
            }
            else -> {
                if (recorder.recording) {          // 录音中单击 = 停录并发送
                    recorder.stop()
                    return
                }
                if (!linkState.connected || linkState.agentName.isBlank()) {
                    notice = "需连接手机并激活智能体"
                    return
                }
                notice = "正在听…"
                entryPage = page
                recorder.start()
            }
        }
    }

    /** tools 页单击 = 进入选中的工具。 */
    private fun toolsTap() {
        when (toolsSel) {
            0 -> { page = "face"; notice = "" }
        }
    }

    /**
     * 人脸识别拍照页单击：拍一张 → 发手机识别 → 自动进 chat 页等结果。
     * 相机沿用手机端"静默拍照"那条链路（SilentPhoto：无预览、1280/q80、靠 CaptureService 兜权限）。
     */
    private fun faceCapture() {
        if (capturing) return
        if (!linkState.connected) { notice = "需连接手机"; return }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            notice = "请先授权眼镜相机权限"
            return
        }
        capturing = true
        notice = "拍照中…"
        SilentPhoto.capture(this) { bytes ->
            capturing = false
            when {
                bytes == null -> notice = "拍照失败"
                !linkState.connected -> notice = "需连接手机"
                else -> {
                    link.sendPhoto(bytes, 0)
                    notice = "已发送，等待识别…"
                    page = "chat"
                }
            }
        }
    }

    /**
     * 按开关设置窗口的常亮标志：开 = 常亮；关 = 交给系统息屏策略。
     * **chat 页例外**：聊天记录页永远不自动熄屏（优先级高于「保持长亮」设置项）。
     */
    private fun applyKeepScreenOn() {
        if (keepOn || page == "chat") window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** 设置页的行数（滑动选择的范围）。unpair 是确认框，没有可选项。 */
    private fun settingsRows(): Int = when (settingsSub) {
        "" -> 7
        "agent" -> agents.size
        "model" -> curModels.size + 1       // + 首项「智能体默认」
        "autoStop" -> 2
        "keepOn" -> 2
        "sessions" -> sessions.size
        "pair" -> btDevices.size
        else -> 0
    }

    /** 设置页单击 = 确认：主列表进入选中项；子页确认选项并返回上层。 */
    private fun settingsTap() {
        when (settingsSub) {
            "" -> when (settingsSel) {
                0 -> {                                     // 开始新会话
                    if (!link.setSession("")) { notice = "手机未连接"; return }
                    curSession = ""
                    clearChat()
                    historyReplace = true
                    page = "chat"
                    notice = "已开始新会话"
                }
                1 -> {                                     // 选择会话
                    settingsSub = "sessions"
                    settingsSel = 0
                    if (!link.requestSessions()) notice = "手机未连接"
                }
                2 -> {
                    settingsSub = "agent"; settingsSel = 0
                    if (!link.requestAgents()) notice = "手机未连接"
                }
                3 -> {                                     // 当前模型（只作用于当前激活智能体）
                    settingsSub = "model"
                    settingsSel = if (curModel.isBlank()) 0 else curModels.indexOf(curModel) + 1
                    if (settingsSel < 0) settingsSel = 0
                    if (!link.requestModels()) notice = "手机未连接"
                }
                4 -> {
                    settingsSub = "autoStop"
                    settingsSel = if (autoStop) 0 else 1
                }
                5 -> {
                    settingsSub = "keepOn"
                    settingsSel = if (keepOn) 0 else 1
                }
                else -> {
                    // 第 7 项按配对状态切换：已配对 → 清除配对；未配对 → 选设备主动配对
                    if (paired) {
                        settingsSub = "unpair"
                    } else {
                        settingsSub = "pair"; settingsSel = 0
                        btDevices = link.bondedDevices()
                        if (btDevices.isEmpty()) notice = "没有已配对的蓝牙设备"
                    }
                }
            }
            "pair" -> {                                    // 选一台蓝牙设备 → 眼镜端主动发起配对
                val pick = btDevices.getOrNull(settingsSel)
                if (pick == null) { settingsBack(); return }
                val (name, addr) = pick
                notice = "正在配对 $name…"
                link.pairInvite(addr) { ok, msg ->
                    runOnUiThread {
                        notice = msg
                        if (ok) {
                            paired = true
                            settingsSub = ""
                            settingsSel = 0
                        }
                    }
                }
            }
            "sessions" -> {                                // 选中会话 → 切过去并回 chat
                val pick = sessions.getOrNull(settingsSel)
                if (pick == null) { settingsBack(); return }
                if (!link.setSession(pick.id)) { notice = "手机未连接"; return }
                curSession = pick.id
                clearChat()                                // 换成新会话的窗口
                historyReplace = true                      // 下一帧历史 = 替换窗口
                link.requestHistory(0L)
                page = "chat"
                settingsSub = ""
                settingsSel = 0
                notice = "已切换会话"
            }
            "agent" -> {
                val pick = agents.getOrNull(settingsSel)
                if (pick != null) {
                    if (link.setAgent(pick.first)) {
                        notice = "已切换到 ${pick.second}"
                        // 会话列表与 chat 窗口都是旧 agent 的，先清掉；手机重连握手后按新 agent 重拉
                        sessions = emptyList()
                        curSession = ""
                        chatAgent = ""
                        clearChat()
                    } else {
                        notice = "手机未连接"
                    }
                }
                settingsBack()
            }
            "model" -> {                                   // 选模型：0 = 智能体默认，其余 = curModels[sel-1]
                val pick = if (settingsSel == 0) "" else curModels.getOrNull(settingsSel - 1)
                if (pick == null) {
                    settingsBack(); return
                }
                if (!link.setModel(pick)) {
                    notice = "手机未连接"
                } else {
                    curModel = pick
                    notice = "模型：" + pick.ifBlank { "智能体默认" }
                }
                settingsBack()
            }
            "autoStop" -> {
                autoStop = settingsSel == 0
                Prefs.setAutoStop(this, autoStop)
                notice = if (autoStop) "自动停录：开（2 秒无语音即停）" else "自动停录：关（手动停）"
                settingsBack()
            }
            "keepOn" -> {
                keepOn = settingsSel == 0
                Prefs.setKeepScreenOn(this, keepOn)
                applyKeepScreenOn()
                notice = if (keepOn) "保持长亮：开（App 在前台时常亮）" else "保持长亮：关（跟随系统息屏）"
                settingsBack()
            }
            else -> {                              // 清除配对：确认框单击 = 确认
                link.unpair()
                Pairing.clear(this)
                paired = false
                notice = "已取消与手机的配对"
                settingsBack()
            }
        }
    }

    /** 从设置子页退到主列表。 */
    private fun settingsBack() {
        settingsSub = ""
        settingsSel = 0
    }

    private fun onDoubleTap() {
        // 提示浮层显示时：双击只关卡片，不做别的（翻页/退 app 等都让位）
        if (noticeCard.isNotBlank()) { noticeCard = ""; return }
        if (recorder.recording) {          // 取消这一段：停录 + 丢弃结果
            discard = true
            recorder.stop()
            notice = "已取消"
            page = entryPage
            return
        }
        when (page) {
            // chat 双击：已上滚 → 先滚回最后一条；在底部 → 回 home
            "chat" -> {
                if (!chatAtBottom) scrollToBottomCmd++ else page = "home"
            }
            // tools 双击 = 回 home
            "tools" -> page = "home"
            // 拍照页双击 = 回 tools
            "face" -> page = "tools"
            // settings 双击 = 返回上层：子页回主列表，主列表回 home
            "settings" -> if (settingsSub.isEmpty()) page = "home" else settingsBack()
            else -> finish()                 // home 双击 → 退出 App
        }
    }

    private fun onSwipe(forward: Boolean) {
        if (recorder.recording) return       // 录音中滑动不切页/不乱跳
        when (page) {
            // chat：前滑 = 往更早翻，后滑 = 往更新翻
            "chat" -> {
                scrollEarlier = forward
                scrollCmd++
            }
            // 设置页：前滑 = 选项向上，后滑 = 选项向下
            "settings" -> {
                val n = settingsRows()
                if (n > 0) settingsSel = (settingsSel + if (forward) -1 else 1).coerceIn(0, n - 1)
            }
            // tools 页：前滑 = 选中项上移，后滑 = 选中项下移
            "tools" -> {
                if (TOOLS.isNotEmpty()) {
                    toolsSel = (toolsSel + if (forward) -1 else 1).coerceIn(0, TOOLS.lastIndex)
                }
            }
            // 拍照页没有可滚动项
            "face" -> {}
            // home：前滑进设置，后滑进小工具（单击才是进入对话）
            "home" -> page = if (forward) {
                settingsSub = ""; settingsSel = 0
                "settings"
            } else {
                toolsSel = 0
                "tools"
            }
        }
    }

    override fun onDestroy() {
        temple.unregister()
        link.stop()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        if (temple.dispatch(event)) true else super.dispatchKeyEvent(event)
}
