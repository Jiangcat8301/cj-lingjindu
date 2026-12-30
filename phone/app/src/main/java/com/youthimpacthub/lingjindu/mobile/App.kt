package com.youthimpacthub.lingjindu.mobile

import android.Manifest
import android.net.Uri
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

enum class Page { Chat, Agent, Settings }

/** 长按录音的拖动方向。 */
enum class VoiceDrag { None, Up, Down }

/** 全量状态 + 动作。够小就不上 ViewModel。 */
class AppState(private val ctx: Context) {

    companion object {
        @Volatile
        private var inst: AppState? = null

        /**
         * 进程级单例。
         *
         * 必须是进程级的：AppState 持有 RFCOMM Link（眼镜↔手机数据通道 + 配对端口），
         * 挂在 Activity 上 → Activity 一销毁（息屏 / 切后台被回收）链路就死，眼镜连不上。
         * 前台服务 LinkService 与 Activity 共用这一个实例，进程活着链路就在。
         */
        fun of(ctx: Context): AppState = inst ?: synchronized(this) {
            inst ?: AppState(ctx.applicationContext).also { inst = it }
        }
    }

    /** init 已跑过？（Activity 与保活服务都会调 init，只能跑一次） */
    private val inited = java.util.concurrent.atomic.AtomicBoolean(false)

    /** init 完成信号：后来的调用方等它，保证读到的是初始化后的状态 */
    private val initDone = kotlinx.coroutines.CompletableDeferred<Unit>()

    val db = Db(ctx)

    var lang by mutableStateOf(Lang.Zh)
        private set
    var timeMode by mutableStateOf(TimeMode.PerMsg)
        private set
    var theme by mutableStateOf(ThemeMode.System)
        private set
    /** 连接智能体方式：自动 / 仅局域网 / 仅外网（默认自动 = 原来的内网优先外网兜底） */
    var netMode by mutableStateOf(NetMode.Auto)
        private set
    var page by mutableStateOf(Page.Chat)

    var agents by mutableStateOf<List<Agent>>(emptyList())
        private set
    var active by mutableStateOf<Agent?>(null)
        private set
    var sessions by mutableStateOf<List<Session>>(emptyList())
        private set
    var sessionId by mutableStateOf<String?>(null)
        private set

    /**
     * 眼镜端点了"开始新会话"：下一次发消息必须新建 session，
     * 不能被 refreshSessions() 自动选回最近那条。
     */
    var newSessionPending by mutableStateOf(false)
        private set
    var messages by mutableStateOf<List<Msg>>(emptyList())
        private set

    /** 当前会话的过程步骤（reasoning / tool 事件，不含内容）；与 messages 一起重载 */
    var steps by mutableStateOf<List<Step>>(emptyList())
        private set

    /** 正在流式返回的回复文本（仅当前跑着的那轮；不落库，结束时以正式消息替换） */
    var streamText by mutableStateOf("")
        private set
    var streamSid by mutableStateOf<String?>(null)
        private set

    /** 正在计时的步骤（reasoning）id 与起点（elapsedRealtime）；0 = 无 */
    var liveStepId by mutableStateOf(0L)
        private set
    var liveStepSince by mutableStateOf(0L)
        private set

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** 从 IO 回调切回主线程更新 Compose 状态 */
    private fun ui(block: () -> Unit) { mainHandler.post(block) }

    /** 当前会话最近一轮的上下文 token 数（= 下一轮会带上的量）；0 = 还没有回复，不显示 */
    var ctxTokens by mutableStateOf(0)
        private set

    /** 当前活跃 agent 的本地历史：条数与内容总字节数（设置页展示）。 */
    var msgCount by mutableStateOf(0)
        private set
    var msgBytes by mutableStateOf(0L)
        private set

    /** 本地全部会话消息占用的字节数（设置页「会话缓存」卡展示）。 */
    var cacheBytes by mutableStateOf(0L)
        private set

    /* ---------- 眼镜端（蓝牙） ---------- */
    /** 已配对的蓝牙设备：名字 → MAC */
    var bondedDevices by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    /** 选中的眼镜端 MAC（握手成功才落库） */
    var glassesAddress by mutableStateOf<String?>(null)
        private set
    /** 眼镜端 App 版本（来自 HELLO_ACK） */
    var glassesVersion by mutableStateOf("")
        private set
    /** 配对凭证（眼镜端首次连接时下发；空 = 还没配对过） */
    var glassesToken by mutableStateOf("")
        private set
    /**
     * 正在重连。**必须 @Volatile**：它在 Link 的 worker 线程里置位、在 IO 协程里清零，
     * 不加 @Volatile 时跨线程可能读到旧值 → 一次失败被多路 onState 各排一个重连队列，
     * 连接被反复 interrupt/重建 = 眼镜屏上"名字 ↔ 未连接"狂闪（2026-12-14 定位）。
     */
    @Volatile
    private var reconnecting = false
    /** 眼镜端连接状态：存 tf() 的 key（渲染时才翻，切语言跟着变；`err.` 开头 = 出错） */
    var glassesStatus by mutableStateOf("")
        private set
    /** 正在探活 */
    var glassesProbing by mutableStateOf(false)
        private set
    /** 眼镜端数据通道当前是否连着（Link 的 connected 状态映射） */
    var glassesConnected by mutableStateOf(false)
        private set

    /** 正在探活的设备 MAC；握手成功才落库 */
    private var pendingAddress: String? = null

    /** 刚执行了"取消配对"：断开是预期的，别再自动重连（跨线程读写，理由同 reconnecting） */
    @Volatile
    private var unpairing = false

    // 显式标注类型：lambda 里引用 link 会造成类型推断递归
    private val link: Link = Link(
        onState = { st ->
            glassesConnected = st.connected
            if (st.connected) {
                glassesVersion = st.glassesVersion
                // 首次配对才有 newToken；沿用旧 token 时保持原值
                if (st.newToken.isNotBlank()) glassesToken = st.newToken
                glassesStatus = if (st.newToken.isNotBlank())
                    "glasses.paired|${st.deviceName}|${st.glassesVersion}"
                else
                    "glasses.connected|${st.deviceName}|${st.glassesVersion}"
                pushModelList()          // 连上就把模型清单与当前所选推给眼镜（home/设置页要用）
                link.sendSignal(cellSignalLevel(ctx))   // 连上先把信号格数推过去，别等下一轮 15s
                val addr = pendingAddress
                if (addr != null) {
                    glassesAddress = addr
                    val tok = glassesToken
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        Prefs.setGlasses(ctx, addr, st.glassesVersion, tok)
                    }
                }
            } else if (st.error.isNotBlank()) {
                if (unpairing) {
                    // 取消配对后的断开是预期的，别覆盖"已取消配对"提示，也别重连
                    unpairing = false
                } else {
                    glassesStatus = st.error           // Link 给的就是 err.* key
                    scheduleReconnect()          // 眼镜 App 重启 → 断了自动重连
                }
            } else {
                glassesStatus = ""
            }
            glassesProbing = false
        },
        onWav = { wav, reqId ->
            // 眼镜录音到了：本地 ASR → 指令本身先回眼镜（chat 页显示）→ 存 session 并问 agent
            glassesWav(wav, reqId)
        },
        onHistoryReq = { before ->
            val (items, hasMore) = historyPage(before)
            link.sendHistory(items, hasMore, ctxTokens)
        },
        onAgentListReq = {
            // 眼镜设置页要看"手机上已注册的智能体"：回 id + 名字（有别名时 = "别名 (id)"）
            link.sendAgents(db.agents().map { it.id to it.label })
        },
        onSetAgent = { id ->
            if (id.isNotBlank()) {
                // UI 状态要在主线程刷（activateAgent 会改 Compose 状态并重连）
                ui { activateAgent(id) }
            }
        },
        onUnpair = {
            // 眼镜端点"清除配对"：手机端也忘掉这台眼镜
            unpairing = true
            glassesAddress = null
            glassesVersion = ""
            glassesToken = ""
            glassesStatus = "glasses.unpaired"
            glassesConnected = false
            link.close()
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                Prefs.clearGlasses(ctx)
            }
        },
        onSessionListReq = {
            // 眼镜端设置页"选择会话"：回最近 10 条会话摘要 + 当前会话 id
            val a = active
            val briefs = if (a == null) emptyList() else db.sessionBriefs(a.id, 10)
            link.sendSessions(briefs, sessionId ?: "")
        },
        onSetSession = { id ->
            // 眼镜端切换会话：id 为空 = 开始新会话（下一条消息自己建 session）
            if (id.isBlank()) newSessionPending = true      // 别被 refreshSessions 自动选回去
            messageOf(id.ifBlank { null })
            val a = active
            val briefs = if (a == null) emptyList() else db.sessionBriefs(a.id, 10)
            link.sendSessions(briefs, sessionId ?: "")
        },
        onPhoto = { _, bytes -> handleGlassesPhoto(bytes) },
        onModelListReq = { pushModelList() },
        onSetModel = { model ->
            val a = active
            if (a != null) setAgentModel(a.id, model)
        },
    )

    /** 眼镜端 App 重启后 socket 会断，手机这边没有重连 → 断线后按已选设备自动重连。 */
    private fun scheduleReconnect() {
        val addr = glassesAddress ?: return
        if (reconnecting) return
        reconnecting = true
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            kotlinx.coroutines.delay(2500)
            reconnecting = false
            try {
                val dev = android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice(addr)
                pendingAddress = addr
                link.connect(dev, glassesToken, active?.label ?: "", active?.model ?: "")
            } catch (_: Throwable) {
            }
        }
    }

    /** 重新读已配对蓝牙设备（设置页打开时调） */
    fun refreshBonded() {
        bondedDevices = link.bondedDevices()
    }

    /**
     * 选一个已配对设备当眼镜端：连上去做 HELLO 握手，交换版本号与配对凭证。
     *
     * token 只在"选的就是上次配对的那台"时才带；选别的设备、或本地还没配对过 → 空 token，
     * 眼镜端会把它当首次配对，生成新 token 下发。探活失败就不选中（glassesAddress 不变）。
     */
    fun selectGlasses(address: String, scope: CoroutineScope) {
        val dev = try {
            android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address)
        } catch (t: Throwable) {
            glassesStatus = "err.glasses.deviceMissing"
            return
        }
        pendingAddress = address
        glassesProbing = true
        val paired = address == glassesAddress
        glassesStatus = if (paired) "glasses.connecting" else "glasses.pairing"
        link.connect(dev, if (paired) glassesToken else "", active?.label ?: "", active?.model ?: "")
    }

    /** 眼镜录音 → 本地 ASR → 指令先回眼镜 → 存进当前 session 并问 agent → 回复也回眼镜。 */
    private val asr = AsrRunner(ctx.applicationContext)
    private fun glassesWav(wav: ByteArray, reqId: Int) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            val text = try { asr.run(wav) } catch (t: Throwable) { null }
            if (text.isNullOrBlank()) {
                link.sendText(t("voice.notHeard", lang), reqId)
                return@launch
            }
            handleGlassesText(text, reqId)
        }
    }

    /**
     * 眼镜端发来的一段文字（ASR 结果）→ 本地指令优先，否则当普通对话发给 api server。
     *
     * reqId = 对应的录音请求号（正常语音路径传进来；调试/测试路径传 0）。
     */
    suspend fun handleGlassesText(text: String, reqId: Int) {
        // 本地指令（2026-12-18）：以「指令」开头 → 手机本地执行，不上报 api server
        if (runLocalCmd(text)) return
        val replyId = send(text) { userId, ts ->
            link.sendMine(text, reqId, userId, ts)   // 指令本身先回眼镜的 chat 页（右对齐）
        }
        // replyId=0 = 这条是"订正"，并进了正在跑的那一轮；回复由那一轮给出，这里不重复回屏
        if (replyId > 0) {
            val reply = messages.firstOrNull { it.id == replyId }
            if (reply != null && reply.role != "user") {
                link.sendText(reply.content, reqId, reply.id, reply.ts, ctxTokens)
            }
        }
    }

    /**
     * 本地指令执行（2026-12-18 蒋老师定稿）。
     *
     * 触发：以「指令」/command 开头 → 手机本地执行，**不上报 api server、不写 chat 历史**。
     * 以「指令」开头但命令没注册 → 不上报，返回「未知指令」toast + 眼镜浮层卡片。
     * 不以「指令」开头 → 不是本地命令，返回 false（照常当普通对话发给 api server）。
     *
     * 成功不推眼镜 chat 行（眼镜端直接看到效果：agent 名变了 / 会话空了 / 识别出缩略图）。
     * 失败才推眼镜浮层卡片（长文案放得下）。
     */
    fun runLocalCmd(text: String): Boolean {
        when (val r = LocalCmd.parse(text)) {
            LocalCmd.Result.NotLocal -> return false
            LocalCmd.Result.Unknown -> {
                localCmdError(
                    t("cmd.unknown", lang) + "\n" + t("cmd.available", lang),
                    LocalCmd.MSG_UNKNOWN,
                )
                return true
            }
            is LocalCmd.Result.Hit -> {
                when (val c = r.cmd) {
                    is LocalCmd.Cmd.SwitchAgent -> switchAgentLocal(c.name)
                    LocalCmd.Cmd.NewSession -> newSessionLocal()
                    LocalCmd.Cmd.FaceRecognition -> faceRecognitionLocal()
                }
                return true
            }
        }
    }

    /**
     * 本地指令出错：手机 toast + 眼镜端居中浮层卡片。
     *
     * 两端文案不同：手机 toast 跟随界面语言（phoneMsg）；眼镜卡片**中英并列**
     * （glassesMsg）—— 眼镜是单绿小屏且用户可能说英文指令，列表要能对照着念。
     * 眼镜端只在出错时才提示，所以成功路径不调这里。
     */
    private fun localCmdError(phoneMsg: String, glassesMsg: String = phoneMsg) {
        toast = phoneMsg
        if (glassesConnected) link.sendNotice(glassesMsg)
    }

    /**
     * 「切换智能体」：在已注册的 agent 库里按 profile 名（id/name）或 alias 匹配。
     *
     * 匹配顺序（2026-12-18 蒋老师拍板）：
     *  1. **精确匹配**（id/name/alias，忽略大小写）→ 重名取第一个；
     *  2. **拼音匹配**（ASR 同音错字：胖橘→胖桔、老蒋→老将）→ **只有唯一命中才切**，
     *     多个命中就报错并列出候选，不瞎猜；
     *  3. 都没命中 → 「未找到该智能体」。
     *
     * 命中 → 切换并落到该 agent 最近一次会话（activateAgent 已是这个语义）；
     * 没给名字 → 提示「缺少智能体名称」。
     */
    private fun switchAgentLocal(name: String) {
        val n = name.trim()
        if (n.isEmpty()) {
            localCmdError(t("cmd.missingAgent", lang), LocalCmd.MSG_MISSING_AGENT)
            return
        }
        val agents = db.agents()
        val exact = agents.firstOrNull {
            it.id.equals(n, true) || it.name.equals(n, true) || it.alias.equals(n, true)
        }
        // 精确 miss 才走拼音容错；多候选 → 报错列候选，不瞎切
        val cands = if (exact == null) pinyinAgentHits(agents, n) else emptyList()
        val hit = exact ?: cands.singleOrNull()
        if (hit == null) {
            if (cands.size > 1) {
                // 多个候选 → 报错列出，不瞎切
                val names = cands.joinToString("、") { it.displayName }
                localCmdError(
                    String.format(Locale.getDefault(), t("cmd.agentAmbiguous", lang), names),
                    LocalCmd.MSG_AGENT_AMBIGUOUS + "\n" + names,
                )
            } else {
                localCmdError(
                    String.format(Locale.getDefault(), t("cmd.agentNotFound", lang), n),
                    LocalCmd.MSG_AGENT_NOT_FOUND + "\n" + n,
                )
            }
            return
        }
        // activateAgent 会重连（换 agent 要重新握手），不能在读帧线程里做
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            activateAgent(hit.id)
        }
        toast = String.format(Locale.getDefault(), t("cmd.switched", lang), hit.displayName)
    }

    /**
     * 拼音匹配的候选 agent 列表（精确匹配已 miss 才走这里）。
     *
     * 命中条件（收紧过）：候选名拼音与输入拼音**相同**，或输入拼音是候选拼音的**后缀**
     * （简称：「胖橘」⊂「希望胖橘」）。不做任意子串 —— 否则「胖」这种单字会命中一堆候选。
     */
    private fun pinyinAgentHits(agents: List<Agent>, input: String): List<Agent> {
        if (!Pinyin.available) return emptyList()
        val pn = Pinyin.of(input)
        // 单字拼音太短，容易乱命中（"胖" 会命中胖丫+希望胖橘）
        if (pn.length < 3) return emptyList()
        return agents.filter { a ->
            listOf(a.id, a.name, a.alias).filter { it.isNotBlank() }.any { c ->
                val cp = Pinyin.of(c)
                cp == pn || (cp.length > pn.length && cp.endsWith(pn))
            }
        }
    }

    /** 智能体名拼音容错的自检（配合 [LocalCmd.selfCheck]，失败只记 log）。 */
    fun selfCheckAgent(agents: List<Agent>): List<String> {
        val bad = mutableListOf<String>()
        fun want(ok: Boolean, msg: String) { if (!ok) bad.add(msg) }
        if (!Pinyin.available || agents.isEmpty()) return bad
        fun hits(input: String) = pinyinAgentHits(agents, input)
        // 同音字应唯一命中（断言「唯一」而不写死具体名字 —— 名字是运行时数据）
        want(hits("胖桔").size == 1, "胖桔 应唯一命中（实际 ${hits("胖桔").size}）")
        want(hits("老将").size == 1, "老将 应唯一命中（实际 ${hits("老将").size}）")
        want(hits("二皮连").size == 1, "二皮连 应唯一命中（实际 ${hits("二皮连").size}）")
        // 简称（输入是候选的后缀）也唯一命中
        want(hits("胖橘").size == 1, "简称 胖橘 应唯一命中（实际 ${hits("胖橘").size}）")
        // 单字 / 碎片不该命中
        want(hits("胖").isEmpty(), "单字 胖 不该命中")
        want(hits("不存在xyz").isEmpty(), "不存在 的名字不该命中")
        return bad
    }

    /**
     * 「新会话」：为当前激活的智能体**立刻建一个空 session**（不是"下一条消息才建"）。
     * 建好后通知眼镜清窗口并重拉历史（否则眼镜 chat 页还留着旧会话内容）。
     */
    private fun newSessionLocal() {
        val a = active
        if (a == null) {
            localCmdError(t("cmd.noAgent", lang), LocalCmd.MSG_NO_AGENT)
            return
        }
        val sid = newId()
        db.createSession(sid, a.id)
        sessionId = sid
        messages = emptyList()
        steps = emptyList()
        ctxTokens = 0
        newSessionPending = false
        refreshSessions()
        if (glassesConnected) link.sendSessionChanged()
        toast = t("cmd.newSession", lang)
    }

    /**
     * 「人脸识别」：用眼镜拍照 → 手机识别。
     * 手机发 T_TAKE_PHOTO 让眼镜静默拍照 → 回传 T_PHOTO → 手机识别（复用 requestGlassesPhoto 那条链路）。
     */
    private fun faceRecognitionLocal() {
        if (!glassesConnected) {
            localCmdError(t("cmd.glassesOff", lang), LocalCmd.MSG_GLASSES_OFF)
            return
        }
        requestGlassesPhoto()
    }

    /**
     * 眼镜要更早的一页历史：before = 眼镜手上最早那条消息的 id（0 = 从最新开始）。
     * 返回一页（20 条）+ 是否还有更早的。
     */
    fun historyPage(before: Long, count: Int = 20): Pair<List<Proto.HistItem>, Boolean> {
        val sid = sessionId ?: return emptyList<Proto.HistItem>() to false
        val (rows, hasMore) = if (before <= 0L) {
            // before=0：取最新 count 条
            val all = db.messages(sid)
            val take = all.takeLast(count)
            val older = all.dropLast(count)
            take to (older.isNotEmpty())
        } else {
            db.messagesBefore(sid, before, count)
        }
        // 审批/澄清卡片给眼镜的文案：请求「请在手机上审批/澄清」，已答则是结果
        val items = rows.map { m ->
            var img = ""
            if (m.imgPath.isNotBlank()) {
                val f = FaceRecognizer.thumbFile(ctx, m.id)
                if (f.exists()) {
                    img = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                }
            }
            val text = if (m.role == "approval" || m.role == "clarify") controlText(m) else m.content
            Proto.HistItem(m.id, text, m.role == "user", m.ts, img, m.faceResult, attachFilesFrom(m.attach))
        }
        return items to hasMore
    }

    /** 忘掉当前配对：清本地 token 与选中项，下次连接会重新配对。 */
    fun forgetGlasses(scope: CoroutineScope) {
        glassesAddress = null
        glassesVersion = ""
        glassesToken = ""
        glassesStatus = "glasses.forgot"
        link.close()
        scope.launch { Prefs.clearGlasses(ctx) }
    }

    var drawer by mutableStateOf(false)
    var scan by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var sending by mutableStateOf(false)
    /** 正在跑的 run：方案 A 要在收到新指令时把它 stop 掉 */
    var activeRunId by mutableStateOf<String?>(null)
    var activeRunBase by mutableStateOf<String?>(null)
    /** 每次 send() 自增；被后一条停掉的那条回来时不改状态、不落错误 */
    private var sendGen = 0
    var busyText by mutableStateOf<String?>(null)

    /* ---------- 识别模型（不再捆在 APK 里，首次启动下载） ---------- */
    /** 模型是否就绪；false = agent（语音）功能不可用 */
    var modelReady by mutableStateOf(false)
    /** 已下载字节 */
    var modelDownloaded by mutableStateOf(0L)
    /** 模型总字节 */
    var modelTotal by mutableStateOf(0L)
    /** 下载出错时的提示（空 = 没出错） */
    var modelError by mutableStateOf("")
    /** 正在下载中 */
    var modelDownloading by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)

    /* ---------- 标点模型（可选，用户点了才下载；不下载/禁用就不加标点） ---------- */
    var punctReady by mutableStateOf(false)
        private set
    /** 已下载但被用户禁用 */
    var punctDisabled by mutableStateOf(false)
        private set
    var punctDownloading by mutableStateOf(false)
        private set
    var punctDownloaded by mutableStateOf(0L)
        private set
    var punctTotal by mutableStateOf(0L)
        private set
    var punctError by mutableStateOf("")
        private set

    /* ---------- 人脸识别模型（GhostFaceNets fp32，16.2MB；用户点了才下） ---------- */
    var faceReady by mutableStateOf(false)
        private set
    var faceDownloading by mutableStateOf(false)
        private set
    var faceDownloaded by mutableStateOf(0L)
        private set
    var faceTotal by mutableStateOf(0L)
        private set
    var faceError by mutableStateOf("")
        private set
    @Volatile
    private var faceCancel = false
    private var photoReq = 100

    /* ---------- 人脸库（手机本地缓存；电脑端为真源，按需同步） ---------- */
    /** 本地库人数（按 person_id 去重） */
    var faceCount by mutableStateOf(0)
        private set
    /** 未标识人脸（face.unknown）消息条数（settings 卡片显示 + 清空按钮） */
    var unknownFaceCount by mutableStateOf(0)
        private set
    /** 上次同步成功时刻（ms）；0 = 还没同步过 */
    var faceSyncAt by mutableStateOf(0L)
        private set
    /** 正在同步（按钮 disable + 进度指示） */
    var faceSyncing by mutableStateOf(false)
        private set
    /** 上次同步拿到的电脑端 library_revision（增量同步的 since） */
    @Volatile
    private var faceSyncRev = 0

    /** 长按录音的手势方向：None=正常录音中，Up=已上滑（提示"进入确认模式"），Down=已下滑（提示"取消录音"）。 */
    var dragMode by mutableStateOf(VoiceDrag.None)
        private set

    /** 待确认对话框：ASR 文本（null = 还没出字）。 */
    var confirmText by mutableStateOf<String?>(null)
        private set
    /** 待确认模式已激活（对话框可见）。 */
    var confirming by mutableStateOf(false)
        private set

    /** 拖动方向变化时更新（用于实时反馈）。 */
    fun updateDragMode(mode: VoiceDrag) {
        dragMode = mode
    }

    /** 抬起且判定为上滑 → 打开确认框，文本稍后由 ASR 填进来。 */
    fun openConfirm() {
        dragMode = VoiceDrag.None
        confirming = true
        confirmText = null
    }

    /** ASR 出字 → 填进确认框。空文本 = 识别失败，直接关掉确认框。 */
    fun confirmReady(text: String?) {
        if (text.isNullOrBlank()) {
            confirming = false
            confirmText = null
            return
        }
        confirmText = text
    }

    /** 关掉确认框（叉 = 取消这次输入；勾 = 发送后也走这里）。 */
    fun closeConfirm() {
        confirming = false
        confirmText = null
    }

    /* ---------- chat 文字输入面板（chat 页单击大圆钮展开；长按仍是录音） ---------- */
    var composerOpen by mutableStateOf(false)
    var chatDraft by mutableStateOf("")
        private set
    private var draftJob: kotlinx.coroutines.Job? = null
    private val ioScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )

    /** 输入框每次变化：500ms 内没有新输入才写盘（debounce）；切页 / 收起 / 发送时立即 flush。 */
    fun setDraft(text: String) {
        chatDraft = text
        draftJob?.cancel()
        draftJob = ioScope.launch {
            delay(500)
            Prefs.setChatDraft(ctx, text)
        }
    }

    private fun flushDraft() {
        draftJob?.cancel()
        draftJob = null
        val text = chatDraft
        ioScope.launch { Prefs.setChatDraft(ctx, text) }
    }

    /** 展开文字输入面板（chat 页、有激活 agent、未在确认框）。不依赖 ASR 模型。 */
    fun openComposer() {
        if (composerOpen) return
        if (page != Page.Chat || active == null || confirming) return
        composerOpen = true
    }

    /** 收起面板：草稿立即落盘（不清空）。 */
    fun closeComposer() {
        if (!composerOpen) return
        composerOpen = false
        flushDraft()
    }

    /** 发送草稿（trim 后为空且没有附件不发）；附件与文字一起发给 agent；发送后清掉草稿缓存。 */
    fun sendDraft(scope: CoroutineScope) {
        val text0 = chatDraft.trim()
        val atts = attachments
        if (text0.isEmpty() && atts.isEmpty()) return
        chatDraft = ""
        draftJob?.cancel()
        draftJob = null
        ioScope.launch { Prefs.setChatDraft(ctx, "") }
        composerOpen = false
        scope.launch {
            var text = text0
            val imageParts = ArrayList<String>()
            var failed = false
            for (a in atts) {
                val f = java.io.File(a.path)
                if (!f.exists()) continue
                if (a.kind == "image") {
                    val b64 = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                    imageParts.add("data:image/jpeg;base64,$b64")
                } else {
                    val ext = a.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val isText = ext in setOf("txt", "md", "csv", "json", "log", "xml", "yaml", "yml", "ini", "conf", "kt", "java", "py", "js", "ts", "html", "css", "sql", "sh", "bat", "toml")
                    if (isText && f.length() <= 2_000_000) {
                        val body = f.readText()
                        text += "\n\n[附件] ${a.name}\n$body"
                    } else {
                        if (!netdiskReady) {
                            ui { toast = t("netdisk.need", lang) }
                            failed = true
                            break
                        }
                        val ft = withContext(kotlinx.coroutines.Dispatchers.IO) { uploadToNetdisk(a.name, f.readBytes()) }
                        if (ft == null) {
                            ui { toast = t("netdisk.uploadFail", lang) }
                            failed = true
                            break
                        }
                        text += "\n\n[附件] ${a.name}|feishu:$ft"
                    }
                }
            }
            if (failed) {
                // 发送失败：把附件和草稿还回去，别丢
                ui { attachments = atts; setDraft(text0); composerOpen = true }
                return@launch
            }
            val imageFiles = atts.filter { it.kind == "image" }.map { it.path }
            val display = if (text0.isEmpty() && imageFiles.isNotEmpty()) "[图片]" else text0
            send(
                text, imageParts = imageParts, displayText = display, imageFiles = imageFiles,
                attachFiles = atts.filter { it.kind != "image" }.map { it.name to it.path },
            )
            attachments = emptyList()
            atts.forEach { runCatching { java.io.File(it.path).delete() } }
        }
    }

    /* ---------- 网盘暂存（飞书云盘） ---------- */
    /** 已配对网盘的授权时刻（ms）；0 = 没配 */
    var netdiskAt by mutableStateOf(0L)
        private set
    /** 网盘授权码扫码层是否打开 */
    var netdiskScan by mutableStateOf(false)
    private var netdiskId by mutableStateOf("")
    private var netdiskSecret by mutableStateOf("")
    private var netdiskFolder by mutableStateOf("")
    @Volatile private var netdiskToken = ""
    val netdiskReady: Boolean get() = netdiskAt > 0L

    /** 扫到网盘授权码（LJD-NETDISK:1|feishu|<app_id>|<app_secret>）→ 验证 → 存本地。 */
    fun attachNetdisk(text: String) {
        val parts = text.trim().split("|", limit = 4)
        if (parts.size < 4 || parts[0] != "LJD-NETDISK:1" || parts[1] != "feishu" ||
            parts[2].isBlank() || parts[3].isBlank()) {
            netdiskScan = false
            toast = t("netdisk.badQr", lang)
            return
        }
        val id = parts[2].trim()
        val sec = parts[3].trim()
        ioScope.launch {
            try {
                val tok = Netdisk.verify(id, sec)
                val folder = Netdisk.ensureFolder(tok, "")
                val now = System.currentTimeMillis()
                Prefs.setNetdisk(ctx, id, sec, now)
                Prefs.setNetdiskFolder(ctx, folder)
                ui {
                    netdiskAt = now
                    netdiskId = id
                    netdiskSecret = sec
                    netdiskFolder = folder
                    netdiskToken = tok
                    netdiskScan = false
                    toast = t("netdisk.done", lang)
                }
            } catch (e: Throwable) {
                ui {
                    netdiskScan = false
                    toast = String.format(Locale.getDefault(), t("netdisk.fail", lang), e.message ?: "?")
                }
            }
        }
    }

    /** 移除已配对网盘（只删手机本地凭据）。 */
    fun removeNetdisk() {
        ioScope.launch { Prefs.clearNetdisk(ctx) }
        netdiskAt = 0L
        netdiskId = ""
        netdiskSecret = ""
        netdiskFolder = ""
        netdiskToken = ""
        toast = t("netdisk.removed", lang)
    }

    /** 上传一个附件到飞书云盘 cj-lingjindu-temp（后台线程调）；返回 file_token，失败 null。 */
    fun uploadToNetdisk(name: String, bytes: ByteArray): String? {
        if (!netdiskReady) return null
        return try {
            val tok = netdiskToken.ifBlank { Netdisk.token(netdiskId, netdiskSecret).also { netdiskToken = it } }
            val folder = Netdisk.ensureFolder(tok, netdiskFolder)
            if (folder.isNotBlank() && folder != netdiskFolder) {
                netdiskFolder = folder
                ioScope.launch { Prefs.setNetdiskFolder(ctx, folder) }
            }
            Netdisk.upload(tok, folder, name, bytes)
        } catch (e: Throwable) {
            android.util.Log.w("lingjindu", "netdisk upload failed: $e")
            null
        }
    }

    /* ---------- 附件（文字输入面板上方按钮排） ---------- */
    /** 待发送附件：image = 图片（path 指向缓存 jpeg），file = 文件（path 指向缓存副本） */
    class Attachment(val key: String, val kind: String, val name: String, val path: String, val size: Long)

    var attachments by mutableStateOf<List<Attachment>>(emptyList())
        private set
    private var attSeq = 0

    /** 选图/拍照：解码 → 最长边 1600 → JPEG q80 存到 cacheDir/att/，再入列。 */
    fun addAttachmentImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        ioScope.launch {
            val added = ArrayList<Attachment>()
            uris.forEach { uri ->
                try {
                    val bmp = android.graphics.BitmapFactory.decodeStream(ctx.contentResolver.openInputStream(uri))
                        ?: return@forEach
                    val scaled = faceScale(bmp, 1600)
                    if (scaled !== bmp) bmp.recycle()
                    val f = java.io.File(ctx.cacheDir, "att").also { it.mkdirs() }
                    val out = java.io.File(f, "att_${System.nanoTime()}.jpg")
                    out.outputStream().use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
                    scaled.recycle()
                    added.add(Attachment("a" + (attSeq++), "image", out.name, out.absolutePath, out.length()))
                } catch (_: Throwable) {}
            }
            ui { attachments = attachments + added }
        }
    }

    fun addAttachmentImageFile(file: java.io.File) {
        if (!file.exists() || file.length() == 0L) return
        ioScope.launch {
            try {
                val bmp = android.graphics.BitmapFactory.decodeFile(file.absolutePath) ?: return@launch
                val scaled = faceScale(bmp, 1600)
                if (scaled !== bmp) bmp.recycle()
                val f = java.io.File(ctx.cacheDir, "att").also { it.mkdirs() }
                val out = java.io.File(f, "att_${System.nanoTime()}.jpg")
                out.outputStream().use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
                scaled.recycle()
                ui { attachments = attachments + Attachment("a" + (attSeq++), "image", out.name, out.absolutePath, out.length()) }
            } catch (_: Throwable) {}
        }
    }

    /** 从文件浏览器选的附件（多个）：复制到 cacheDir/att/ 并入列。 */
    fun addAttachmentFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        ioScope.launch {
            val added = ArrayList<Attachment>()
            uris.forEach { uri ->
                try {
                    val name = queryDisplayName(uri) ?: "file_${System.nanoTime()}"
                    val f = java.io.File(ctx.cacheDir, "att").also { it.mkdirs() }
                    val out = java.io.File(f, "att_${System.nanoTime()}_${name.take(60)}")
                    ctx.contentResolver.openInputStream(uri)?.use { ins -> out.outputStream().use { ins.copyTo(it) } }
                        ?: return@forEach
                    added.add(Attachment("a" + (attSeq++), "file", name, out.absolutePath, out.length()))
                } catch (_: Throwable) {}
            }
            ui { attachments = attachments + added }
        }
    }

    fun removeAttachment(key: String) {
        attachments = attachments.filterNot { it.key == key }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i) else null
            } else null
        }
    } catch (_: Throwable) { null }

    private fun faceScale(src: android.graphics.Bitmap, maxSide: Int): android.graphics.Bitmap {
        val m = maxOf(src.width, src.height)
        if (m <= maxSide) return src
        val s = maxSide.toFloat() / m
        return android.graphics.Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true)
    }

    /**
     * 初始化（读本地配置 → 建库 → 起配对端口 → 自动重连上次选的眼镜）。
     *
     * 幂等：Activity 与保活服务都会调它，跑两遍会起两个配对端口 + 连两次。
     * 第二个调用方会**等**第一个跑完（而不是直接返回），否则调用方读到的还是默认值。
     */
    suspend fun init() {
        if (!inited.compareAndSet(false, true)) {
            initDone.await()
            return
        }
        try {
            doInit()
        } finally {
            initDone.complete(Unit)
        }
    }

    private suspend fun doInit() {
        // 本地指令的拼音容错自检（失败只记 log，不崩）
        LocalCmd.selfCheck().forEach { android.util.Log.e("LocalCmd", "selfCheck FAIL: $it") }
        selfCheckAgent(db.agents()).forEach { android.util.Log.e("LocalCmd", "selfCheck FAIL: $it") }
        val (mode, l, th) = Prefs.read(ctx)
        timeMode = mode
        lang = l
        theme = th
        netMode = Prefs.readNetMode(ctx)
        chatDraft = Prefs.readChatDraft(ctx)
        val (addr, ver, tok) = Prefs.readGlasses(ctx)
        glassesAddress = addr
        glassesVersion = ver
        glassesToken = tok
        watchNetwork()
        // 手机卡信号强度：每 15s 读一次推给眼镜（home 电量下方信号柱）
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            while (true) {
                if (glassesConnected) link.sendSignal(cellSignalLevel(ctx))
                kotlinx.coroutines.delay(15000)
            }
        }
        load()
        refreshBonded()
        // 内外网选路：不再轮询探活，改成每条消息发送前探一次（结果 10 分钟内复用），见 basesFor()
        // 识别模型：首次启动自动下载（不再捆在 APK 里）
        modelReady = ModelDownloader.ready(ctx)
        if (!modelReady) ensureModel(scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO))
        // 标点模型：不自动下载，只读当前状态
        punctReady = ModelDownloader.punctReady(ctx)
        punctDisabled = Prefs.punctDisabled(ctx)
        // 人脸识别模型：不自动下载，只读当前状态
        faceReady = ModelDownloader.faceReady(ctx)
        // 已配对网盘（飞书）
        Prefs.readNetdisk(ctx)?.let { (id, sec, at) ->
            netdiskAt = at
            netdiskId = id
            netdiskSecret = sec
            netdiskFolder = Prefs.readNetdiskFolder(ctx)
        }
        // 人脸库：人数 + 上次同步时间 / revision
        faceCount = db.faceCount()
        val (syncAt, syncRev) = Prefs.faceSync(ctx)
        faceSyncAt = syncAt
        faceSyncRev = syncRev
        // 眼镜端主动配对时连本机的配对端口（手机当 server）
        link.startPairServer { glassesAddr, token, gVersion ->
            // 回调在蓝牙线程 → 状态更新切回主线程
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            main.post {
                // 眼镜端带着它生成的 token 来的 → 存下来，之后走数据通道就用它
                glassesAddress = glassesAddr
                glassesVersion = gVersion
                glassesToken = token
                glassesStatus = "glasses.pairedByGlasses|$gVersion"
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    Prefs.setGlasses(ctx, glassesAddr, gVersion, token)
                }
                // 配对完成后自动接上数据通道
                val dev = try {
                    android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice(glassesAddr)
                } catch (t: Throwable) {
                    null
                }
                if (dev != null) {
                    pendingAddress = glassesAddr
                    link.connect(dev, token, active?.label ?: "", active?.model ?: "")
                }
            }
        }
        // 上次选过的眼镜端：自动重连（眼镜 App 需要在前台）
        if (!addr.isNullOrBlank()) {
            val dev = try {
                android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice(addr)
            } catch (t: Throwable) {
                null
            }
            if (dev != null) {
                pendingAddress = addr
                link.connect(dev, tok, active?.label ?: "", active?.model ?: "")
            }
        }
    }

    fun load() {
        agents = db.agents()
        active = agents.firstOrNull { it.active } ?: agents.firstOrNull()
        refreshSessions()
    }

    private fun refreshSessions() {
        // 重新读 agents 以刷新卡片上的总 ctx / 磁盘占用
        agents = db.agents()
        active = agents.firstOrNull { it.active } ?: agents.firstOrNull()
        cacheBytes = db.allBytes()
        unknownFaceCount = db.unknownFaceCount()
        val a = active
        if (a == null) {
            sessions = emptyList()
            sessionId = null
            messages = emptyList()
            steps = emptyList()
            ctxTokens = 0
            msgCount = 0
            msgBytes = 0L
            return
        }
        sessions = db.sessions(a.id)
        val cur = sessionId
        if (newSessionPending) {
            // 眼镜端要开新会话：保持"没有当前会话"，下一条消息才建新的
            sessionId = null
            messages = emptyList()
            steps = emptyList()
            ctxTokens = 0
        } else if (cur == null || sessions.none { it.id == cur }) {
            messageOf(sessions.firstOrNull()?.id)
        } else {
            messages = db.messages(cur)
            steps = db.steps(cur)
        }
        val (n, bytes) = db.stats(a.id)
        msgCount = n
        msgBytes = bytes
    }

    /** 清空当前活跃 agent 的全部本地历史消息（会话与消息一起删）。 */
    fun clearHistory() {
        val a = active ?: return
        val ids = db.imageIdsOfAgent(a.id)
        db.clearMessages(a.id)
        FaceRecognizer.deleteFiles(ctx, ids)
        sessionId = null
        messages = emptyList()
        steps = emptyList()
        refreshSessions()
    }

    /** 清除某个 agent 的会话缓存（删本地 SQLite 的 session + message）；删的是当前激活 agent 时 chat 页切到新会话。 */
    fun clearAgentSessions(id: String) {
        val ids = db.imageIdsOfAgent(id)
        db.clearMessages(id)
        FaceRecognizer.deleteFiles(ctx, ids)
        if (id == active?.id) {
            newSessionPending = true
            messageOf(null)
        }
        refreshSessions()
    }

    /** 删除一条会话；删的是 chat 页当前会话时自动切到新会话。 */
    fun deleteSession(id: String) {
        val cur = id == sessionId
        val ids = db.imageIdsOfSession(id)
        db.deleteSession(id)
        FaceRecognizer.deleteFiles(ctx, ids)
        if (cur) {
            newSessionPending = true
            messageOf(null)
            if (glassesConnected) link.sendSessionChanged()
        }
        refreshSessions()
    }

    /** 清空本地所有会话缓存（保留 agent），chat 页开始新会话。 */
    fun clearAllSessions() {
        val ids = db.allImageIds()
        db.clearAllSessions()
        FaceRecognizer.deleteFiles(ctx, ids)
        newSessionPending = true
        sessionId = null
        messages = emptyList()
        steps = emptyList()
        ctxTokens = 0
        refreshSessions()
    }

    private fun messageOf(id: String?) {
        sessionId = id
        messages = id?.let { db.messages(it) } ?: emptyList()
        steps = id?.let { db.steps(it) } ?: emptyList()
        ctxTokens = id?.let { db.sessionCtx(it) } ?: 0
    }

    fun pick(id: String) {
        newSessionPending = false
        messageOf(id)
        drawer = false
        if (glassesConnected) link.sendSessionChanged()
    }

    fun newSession() {
        newSessionPending = true       // 下一条消息建新 session
        messageOf(null)
        drawer = false
        if (glassesConnected) link.sendSessionChanged()
    }

    /**
     * 这个 agent 的候选 base 列表。
     * - 自动（默认）：**内网优先，外网兜底**，排序由发送前那一次探活决定（不轮询）；
     * - 仅局域网 / 仅外网：只给选定的那个地址（只有一种地址的 agent 自动回落原逻辑）。
     * 内网地址一直留在库里，换回同一网络时下一次发送就能用上。
     */
    private suspend fun basesFor(a: Agent): List<String> {
        val lan = a.baseLan.ifBlank { a.base }
        val wan = a.baseWan
        if (netMode == NetMode.Wan && wan.isNotBlank()) return listOf(wan)
        if (lan.isBlank() && wan.isNotBlank()) return listOf(wan)
        if (netMode == NetMode.Lan && lan.isNotBlank()) return listOf(ensureLan(a) ?: lan)
        if (wan.isBlank()) return listOf(ensureLan(a) ?: lan)
        // 当前不在 Wi-Fi / 以太网（蜂窝）→ 直接走外网，别花 8s 去试连不上的内网
        if (ownLanIpv4Prefix() == null) return listOf(wan)
        val ok = ensureLan(a)
        return if (ok != null) listOf(ok, wan) else listOf(wan, lan)
    }

    /** agent id → (上次探活时刻, 可达的内网 base；空串 = 不可达)。网络一变就清（ConcurrentHashMap：网络回调线程也会清） */
    private val lanProbe = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

    /**
     * 切网（Wi-Fi ↔ 蜂窝 / 换 Wi-Fi）后探活缓存必须失效：否则 TTL 内仍认为内网通，
     * 候选顺序把不可达的内网排第一 → 白等 connectTimeout 才落外网（P-LJ-26）。
     */
    private fun watchNetwork() {
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { lanProbe.clear() }
                override fun onLost(network: android.net.Network) { lanProbe.clear() }
            })
        } catch (_: Throwable) {}
    }

    /**
     * 可达的内网 base：10 分钟内探过的直接复用；旧地址不通时在同一 Wi-Fi / 以太网网段里
     * 按该 agent 的端口与 `/p/<profile>` 路径扫一遍 `/health`，命中就把新地址写回 base_lan
     * （换 Wi-Fi 后电脑局域网 IP 会变，端口固定）。null = 内网不可达。
     */
    private suspend fun ensureLan(a: Agent, force: Boolean = false): String? {
        val now = System.currentTimeMillis()
        if (ownLanIpv4Prefix() == null) {     // 蜂窝网：内网不可能通，别白等 2s 探活
            lanProbe[a.id] = now to ""
            return null
        }
        lanProbe[a.id]?.let { (at, base) ->
            val ttl = if (base.isBlank()) FAIL_TTL_MS else PROBE_TTL_MS
            if (!force && now - at < ttl) return base.ifBlank { null }
        }
        val lan = a.baseLan.ifBlank { a.base }
        if (lan.isNotBlank() && Net.health(lan)) {
            lanProbe[a.id] = now to lan
            return lan
        }
        val found = scanLanBase(a)
        android.util.Log.i("lingjindu", "ensureLan: lan=$lan fail, scan=$found")
        lanProbe[a.id] = now to (found ?: "")
        if (found != null) {
            db.updateAgent(a.id, a.alias, found, a.baseWan, a.note)
            ui {
                agents = db.agents()
                active = agents.firstOrNull { it.active }
                toast = String.format(Locale.getDefault(), t("agent.lanUpdated", lang), found)
            }
        }
        return found
    }

    /**
     * 在手机当前局域网网段里扫固定端口 + `/p/<profile>/health`，命中返回新 base。
     * shortcut: 只扫本机所在网段（前缀比 /22 还宽时按本机 /24 扫）；酒店 Wi-Fi 开 AP 隔离时扫不到，
     * 升级时机：需要跨网段 / 越过 AP 隔离时，改成让 agent 从外网回报自己的内网 IP。
     */
    private suspend fun scanLanBase(a: Agent): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val tmpl = listOf(a.baseLan, a.base, a.baseWan).firstOrNull { it.isNotBlank() } ?: return@withContext null
        val u = android.net.Uri.parse(tmpl)
        val port = if (u.port > 0) u.port else 80
        val path = (u.path ?: "").trimEnd('/')
        val (ownIp, prefix) = ownLanIpv4Prefix() ?: return@withContext null
        val eff = if (prefix < 22) 24 else prefix
        val mask = (0xFFFFFFFFL shl (32 - eff)) and 0xFFFFFFFFL
        val ipL = ipToLong(ownIp)
        val first = (ipL and mask) + 1
        val last = ((ipL and mask) or (mask.inv() and 0xFFFFFFFFL)) - 1
        val targets = ArrayList<Long>()
        var v = first
        while (v <= last) {
            if (v != ipL) targets.add(v)
            v++
        }
        if (targets.isEmpty()) return@withContext null
        val pool = java.util.concurrent.Executors.newFixedThreadPool(48)
        val ecs = java.util.concurrent.ExecutorCompletionService<String?>(pool)
        for (t in targets) ecs.submit(java.util.concurrent.Callable<String?> {
            val base = "http://${longToIp(t)}:$port$path"
            if (probeHealth(base)) base else null
        })
        try {
            var left = targets.size
            while (left-- > 0) {
                val r = try { ecs.take().get() } catch (e: Throwable) { null }
                if (r != null) return@withContext r
            }
            null
        } finally {
            pool.shutdownNow()
        }
    }

    /** 当前网络是 Wi-Fi / 以太网时返回（本机 IPv4, 前缀长度）；蜂窝网返回 null（不扫内网）。 */
    private fun ownLanIpv4Prefix(): Pair<String, Int>? = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val isLan = caps != null && (
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))
        if (isLan) {
            val la = cm.getLinkProperties(net)?.linkAddresses?.firstOrNull { it.address is java.net.Inet4Address }
            val ip = (la?.address as? java.net.Inet4Address)?.hostAddress
            if (ip != null) ip to la.prefixLength else null
        } else null
    } catch (t: Throwable) { null }

    private fun probeHealth(base: String): Boolean = try {
        val c = java.net.URL("$base/health").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 300
        c.readTimeout = 600
        try { c.responseCode == 200 } finally { c.disconnect() }
    } catch (t: Throwable) { false }

    private fun ipToLong(ip: String): Long =
        ip.split('.').fold(0L) { acc, p -> (acc shl 8) or (p.toLongOrNull() ?: 0L) }

    private fun longToIp(v: Long): String =
        "${(v shr 24) and 255}.${(v shr 16) and 255}.${(v shr 8) and 255}.${v and 255}"

    /** 编辑 agent：alias / 内网地址 / 外网地址 / 说明。 */
    fun editAgent(id: String, alias: String, baseLan: String, baseWan: String, note: String) {
        db.updateAgent(id, alias, baseLan, baseWan, note)
        agents = db.agents()
        active = agents.firstOrNull { it.active }
        // 改了显示名 → 眼镜端要重新握手才拿到新的 "别名 (id)"
        if (id == active?.id) syncAgentToGlasses()
    }

    /** 这个智能体的模型清单（内网优先、外网兜底，第一个成功的为准）。 */
    suspend fun modelOptionsOf(a: Agent): List<String> {
        var last: Throwable = java.io.IOException("err.net.noEndpoint")
        for (b in basesFor(a)) {
            if (b.isBlank()) continue
            try {
                return Net.modelOptions(b, a.key)
            } catch (e: Throwable) {
                last = e
            }
        }
        throw last
    }

    /** 把当前激活智能体的模型清单与当前所选推给眼镜（首页「当前使用模型」/ 设置页「当前模型」）。 */
    private fun pushModelList() {
        val a = active ?: return
        if (!glassesConnected) return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val list = try { modelOptionsOf(a) } catch (_: Throwable) { emptyList() }
            if (active?.id == a.id) link.sendModels(list, active?.model ?: "")
        }
    }

    /** 设置某个智能体的模型（空串 = 智能体默认）。在飞请求 → 直接放弃。 */
    fun setAgentModel(id: String, model: String) {
        // 在飞请求直接放弃（同 send() 的方案 A：停 run + 代次 +1，旧回调不再改状态/落库）
        val runId = activeRunId
        val base = activeRunBase
        if (runId != null && base != null) {
            activeRunId = null
            activeRunBase = null
            ++sendGen
            sending = false
            streamText = ""
            streamSid = null
            link.sendProgress("idle")
            active?.let { a ->
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    Net.runStop(base, a.key, runId)
                }
            }
            db.cancelRunSteps(runId)
            sessionId?.let { steps = db.steps(it) }
            toast = t("chat.stopped", lang)
        }
        db.setAgentModel(id, model)
        agents = db.agents()
        active = agents.firstOrNull { it.active }
        pushModelList()
    }

    /** 删除 agent（连同会话与消息）。 */
    fun deleteAgent(id: String) {
        val ids = db.imageIdsOfAgent(id)
        db.deleteAgent(id)
        FaceRecognizer.deleteFiles(ctx, ids)
        lanProbe.remove(id)
        agents = db.agents()
        active = agents.firstOrNull { it.active }
        if (active == null) {
            sessionId = null
            messages = emptyList()
            steps = emptyList()
        }
        refreshSessions()
    }

    fun activateAgent(id: String) {
        lanProbe.remove(id)       // 换 agent 就重新探一次内网（负缓存别带过来）
        db.activate(id)
        agents = db.agents()
        active = agents.firstOrNull { it.active }
        sessionId = null
        newSessionPending = false       // 换 agent = 直接落到这个 agent 最近的会话（没有就是新会话）
        refreshSessions()
        // 先通知眼镜（立即清窗重拉，不等重连），再重连握手对齐 agent 名 / 模型
        if (glassesConnected) link.sendAgentChanged(active?.label ?: "", active?.model ?: "")
        // 换 agent 后要重新握手，否则眼镜还以为旧 agent 在位（agent 名是握手时带过去的）
        syncAgentToGlasses()
    }

    /** 眼镜端显示的审批/澄清卡片文案：请求 = 「请在手机上审批/澄清」；结果 = 允许/拒绝/失效/已回答/已取消 */
    fun controlText(m: Msg): String {
        val o = try { org.json.JSONObject(m.content) } catch (_: Throwable) { return "" }
        val status = o.optString("status", "pending")
        if (m.role == "approval") {
            return when (status) {
                "pending", "sending" -> t("gl.approvalPending", lang)
                "allowed" -> t("approval.allowed", lang) + "：" +
                    t("approval." + o.optString("answer").ifBlank { "once" }, lang)
                "denied" -> t("approval.denied", lang)
                else -> t("approval.expired", lang)
            }
        }
        val ans = o.optString("answer")
        return when {
            status == "pending" || status == "sending" -> t("gl.clarifyPending", lang)
            ans.isBlank() -> t("clarify.cancelled", lang)
            else -> t("clarify.answered", lang) + "：" + ans
        }
    }

    /** 把某张卡片的最新文案推给眼镜（同 id 会更新眼镜 chat 里那一行） */
    private fun pushControlToGlasses(sid: String, id: Long) {
        val m = db.messages(sid).firstOrNull { it.id == id } ?: return
        link.sendText(controlText(m), 0, m.id, m.ts)
    }

    /**
     * 回答审批 / 澄清卡片（value = 审批的 choice 或澄清的 answer）。
     * 写库 → 调 /v1/runs/{id}/approval|clarify → 更新卡片状态（allowed/denied/answered）。
     */
    fun answerControl(m: Msg, value: String) {
        val sid = sessionId ?: return
        val o = try { org.json.JSONObject(m.content) } catch (_: Throwable) { return }
        if (o.optString("status") != "pending") return
        val a = active ?: return
        val kind = o.optString("kind")
        val base = o.optString("base").ifBlank { a.base }
        val pid = o.optString("pid")
        val runId = o.optString("run")
        val gen = o.optInt("gen", -1)
        if (pid.isBlank() || runId.isBlank()) return
        o.put("status", "sending")
        db.setMessageContent(m.id, o.toString())
        ui { if (sessionId == sid) messages = db.messages(sid) }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val err = if (kind == "approval") Net.runApproval(base, a.key, runId, pid, gen, value)
                      else Net.runClarify(base, a.key, runId, pid, gen, value)
            if (err == null) {
                o.put("status", when {
                    kind != "approval" -> "answered"
                    value == "deny" -> "denied"
                    else -> "allowed"
                })
                o.put("answer", value)
            } else {
                o.put("status", "pending")
                ui { toast = t("control.failed", lang) + err }
            }
            db.setMessageContent(m.id, o.toString())
            if (glassesConnected) pushControlToGlasses(sid, m.id)
            ui { if (sessionId == sid) messages = db.messages(sid) }
        }
    }

    /** 一轮结束（正常/取消/失败）时，把本轮还在挂的审批/澄清卡片标失效。 */
    private fun expireControlCards(sid: String, runId: String) {
        var changed = false
        db.messages(sid).forEach { m ->
            if (m.role != "approval" && m.role != "clarify") return@forEach
            val o = try { org.json.JSONObject(m.content) } catch (_: Throwable) { return@forEach }
            if (o.optString("run") == runId && o.optString("status") == "pending") {
                o.put("status", "expired")
                db.setMessageContent(m.id, o.toString())
                if (glassesConnected) pushControlToGlasses(sid, m.id)
                changed = true
            }
        }
        if (changed) ui { if (sessionId == sid) messages = db.messages(sid) }
    }

    /** 服务端 settled 事件（超时 / 其它客户端回答）：还挂着的卡片标失效。 */
    private fun settleControlCard(sid: String, pid: String) {
        var changed = false
        db.messages(sid).forEach { m ->
            if (m.role != "approval" && m.role != "clarify") return@forEach
            val o = try { org.json.JSONObject(m.content) } catch (_: Throwable) { return@forEach }
            if (o.optString("pid") == pid && o.optString("status") == "pending") {
                o.put("status", "expired")
                db.setMessageContent(m.id, o.toString())
                if (glassesConnected) pushControlToGlasses(sid, m.id)
                changed = true
            }
        }
        if (changed) ui { if (sessionId == sid) messages = db.messages(sid) }
    }

    /** 重新握手把当前 agent 的显示名带给眼镜（换 agent / 改别名后调）。 */
    private fun syncAgentToGlasses() {
        val addr = glassesAddress?.takeIf { it.isNotBlank() } ?: return
        try {
            link.connect(
                android.bluetooth.BluetoothAdapter.getDefaultAdapter().getRemoteDevice(addr),
                glassesToken, active?.label ?: "", active?.model ?: "",
            )
        } catch (_: Throwable) {}
    }

    fun setLang(l: Lang, scope: CoroutineScope) {
        lang = l
        scope.launch { Prefs.setLang(ctx, l) }
    }

    fun setTimeMode(m: TimeMode, scope: CoroutineScope) {
        timeMode = m
        scope.launch { Prefs.setTime(ctx, m) }
    }

    fun setTheme(m: ThemeMode, scope: CoroutineScope) {
        theme = m
        scope.launch { Prefs.setTheme(ctx, m) }
    }

    fun setNetMode(m: NetMode, scope: CoroutineScope) {
        netMode = m
        lanProbe.clear()      // 选路缓存作废：换了方式要按新规则重新探活
        scope.launch { Prefs.setNetMode(ctx, m) }
    }

    /**
     * 下载识别模型（幂等）：已下好直接置 modelReady。
     * 进度写进 modelDownloaded / modelTotal，home 页显示。
     */
    fun ensureModel(scope: CoroutineScope) {
        if (modelDownloading) return
        if (ModelDownloader.ready(ctx)) {
            modelReady = true
            return
        }
        modelDownloading = true
        modelError = ""
        scope.launch {
            ModelDownloader.download(
                ctx = ctx,
                onProgress = { done, total ->
                    modelDownloaded = done
                    modelTotal = total
                },
                onDone = {
                    modelReady = true
                    modelDownloading = false
                },
                onError = { msg ->
                    modelError = msg
                    modelDownloading = false
                },
            )
        }
    }

    /** 模型信息（settings 页显示）：名称 + 大小。 */
    suspend fun modelInfo(): Pair<String, Long> =
        ModelDownloader.DISPLAY_NAME to ModelDownloader.totalSize(ctx)

    /** 下载标点模型（只在设置页点了下载才调；幂等）。下完后默认启用。 */
    fun ensurePunctModel(scope: CoroutineScope) {
        if (punctDownloading) return
        if (ModelDownloader.punctReady(ctx)) {
            punctReady = true
            return
        }
        punctDownloading = true
        punctError = ""
        scope.launch {
            ModelDownloader.punctDownload(
                ctx = ctx,
                onProgress = { done, total ->
                    punctDownloaded = done
                    punctTotal = total
                },
                onDone = {
                    punctReady = true
                    punctDownloading = false
                    punctDisabled = false
                    scope.launch { Prefs.setPunctDisabled(ctx, false) }
                },
                onError = { msg ->
                    punctError = msg
                    punctDownloading = false
                },
            )
        }
    }

    /** 启用 / 禁用标点：禁用 → 立即从内存卸载引擎；启用 → 后台重新加载（模型不删）。 */
    fun setPunctEnabled(enabled: Boolean, scope: CoroutineScope) {
        punctDisabled = !enabled
        if (enabled) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) { Punctuator.load(ctx) }
        } else {
            Punctuator.release()
        }
        scope.launch { Prefs.setPunctDisabled(ctx, !enabled) }
    }

    /** 删除标点模型：卸载引擎 + 删文件，回到未下载状态（不再加标点）。 */
    fun deletePunctModel(scope: CoroutineScope) {
        Punctuator.release()
        ModelDownloader.punctDelete(ctx)
        punctReady = false
        punctDisabled = false
        punctDownloaded = 0L
        punctTotal = 0L
        punctError = ""
        scope.launch { Prefs.setPunctDisabled(ctx, false) }
    }

    /* ---------- 人脸识别：模型下载 / 图片消息 / 识别任务 ---------- */

    /** 下载人脸识别模型（可取消：cancelFaceModel()）。 */
    fun ensureFaceModel(scope: CoroutineScope) {
        if (faceDownloading) return
        if (ModelDownloader.faceReady(ctx)) { faceReady = true; return }
        faceDownloading = true
        faceError = ""
        faceCancel = false
        scope.launch {
            try {
                ModelDownloader.faceDownload(
                    ctx = ctx,
                    isCancelled = { faceCancel },
                    onProgress = { d, t -> faceDownloaded = d; faceTotal = t },
                    onDone = {
                        faceReady = true
                        faceDownloading = false
                        faceCancel = false
                    },
                    onError = { msg -> faceError = msg; faceDownloading = false },
                )
            } catch (_: java.util.concurrent.CancellationException) {
                faceDownloading = false
            }
        }
    }

    /** 取消下载（.part 保留，下次接着下）。 */
    fun cancelFaceModel() {
        faceCancel = true
        faceDownloading = false
    }

    /** 删除人脸识别模型（回到未下载；释放 native 会话）。 */
    fun deleteFaceModel() {
        faceCancel = true
        faceDownloading = false
        FaceRecognizer.release()
        ModelDownloader.faceDelete(ctx)
        faceReady = false
        faceDownloaded = 0L
        faceTotal = 0L
        faceError = ""
    }

    /** 让眼镜静默拍照（回传走 Link.onPhoto → handleGlassesPhoto）。 */
    fun requestGlassesPhoto() {
        if (!glassesConnected) { toast = t("face.glassesOff", lang); return }
        if (link.sendTakePhoto(++photoReq)) toast = t("face.taking", lang)
        else toast = t("face.photoFail", lang)
    }

    /** 相册选图入口。 */
    fun addFaceImageUri(uri: android.net.Uri) {
        if (active == null) { toast = t("voice.noAgent", lang); return }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val bmp = FaceRecognizer.decodeScaled(ctx, uri = uri, maxSide = 1600)
            if (bmp == null) { ui { toast = t("face.imgFail", lang) }; return@launch }
            insertFaceImage(bmp)
        }
    }

    /** 相机拍照入口（系统相机写到 app 缓存文件）。 */
    fun addFaceImageFile(file: java.io.File) {
        if (active == null) { toast = t("voice.noAgent", lang); return }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val bmp = FaceRecognizer.decodeScaled(ctx, file = file, maxSide = 1600)
            try { file.delete() } catch (_: Throwable) {}
            if (bmp == null) { ui { toast = t("face.imgFail", lang) }; return@launch }
            insertFaceImage(bmp)
        }
    }

    /** 眼镜回传的照片（JPEG 字节）。 */
    private fun handleGlassesPhoto(bytes: ByteArray) {
        if (bytes.isEmpty()) { ui { toast = t("face.photoFail", lang) }; return }
        if (active == null) { ui { toast = t("voice.noAgent", lang) }; return }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val tmp = java.io.File(ctx.cacheDir, "face_glasses.jpg")
            try { tmp.writeBytes(bytes) } catch (t: Throwable) { ui { toast = t("face.photoFail", lang) }; return@launch }
            val bmp = FaceRecognizer.decodeScaled(ctx, file = tmp, maxSide = 1600)
            try { tmp.delete() } catch (_: Throwable) {}
            if (bmp == null) { ui { toast = t("face.imgFail", lang) }; return@launch }
            insertFaceImage(bmp)
        }
    }

    /**
     * 图片消息主流程：插消息（task id）→ 存图与小图 → 推给眼镜 → 后台识别 → 按 task id 回填结果。
     * 不在 UI 线程阻塞；识别在 Dispatchers.Default。
     */
    private suspend fun insertFaceImage(bmp: android.graphics.Bitmap) {
        val a = active
        if (a == null) { bmp.recycle(); ui { toast = t("voice.noAgent", lang) }; return }
        var sid = sessionId
        if (sid == null) {
            sid = newId()
            db.createSession(sid, a.id)
        }
        val ts = System.currentTimeMillis()
        val taskId = FaceRecognizer.newTaskId()
        val msgId = db.addImageMessage(sid, taskId, IMAGE_PLACEHOLDER, ts)
        val finalSid = sid
        ui {
            sessionId = finalSid
            newSessionPending = false
            page = Page.Chat
            messages = db.messages(finalSid)
            steps = db.steps(finalSid)
            refreshSessions()
        }
        val imgFile = FaceRecognizer.imgFile(ctx, msgId)
        val n = FaceRecognizer.saveJpeg(bmp, imgFile)
        db.setMessageImage(msgId, imgFile.absolutePath, n)
        val thumbBytes = FaceRecognizer.makeGlassesThumb(bmp, FaceRecognizer.thumbFile(ctx, msgId))
        bmp.recycle()
        ui {
            if (sessionId == finalSid) messages = db.messages(finalSid)
            refreshSessions()
        }
        if (glassesConnected) {
            link.sendImage(
                msgId, ts,
                android.util.Base64.encodeToString(thumbBytes, android.util.Base64.NO_WRAP),
            )
        }
        val r = FaceRecognizer.analyze(ctx, imgFile)
        val out = if (r.key.isNotBlank()) r.key else {
            val nm = r.embedding?.let { db.faceMatch(it) }
            if (nm != null) "face.match|$nm" else "face.unknown"
        }
        val box = r.box?.joinToString(",") { String.format(java.util.Locale.US, "%.4f", it) }
        db.setFaceResult(taskId, out, box)
        if (glassesConnected) link.sendFaceResult(msgId, out)
        ui { if (sessionId == finalSid) messages = db.messages(finalSid) }
    }

    /** 长按识别结果改人名：改本条结果 + 把这张脸以新名字入库（同名加模板/没有就新建）+ 回推眼镜。 */
    fun renameFaceFromMessage(msg: Msg, newName: String) {
        val nm = newName.trim()
        if (nm.isEmpty() || nm == msg.faceResult.removePrefix("face.match|") || msg.imgPath.isBlank()) return
        val imgPath = msg.imgPath
        val task = msg.faceTask
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val r = FaceRecognizer.analyze(ctx, java.io.File(imgPath))
            val v = r.embedding
            if (r.key.isBlank() && v != null) db.faceEnroll(nm, "", v)
            db.setFaceResult(task, "face.match|$nm")
            if (glassesConnected) link.sendFaceResult(msg.id, "face.match|$nm")
            ui {
                faceCount = db.faceCount()
                sessionId?.let { messages = db.messages(it) }
                toast = String.format(Locale.getDefault(), t("face.rename.done", lang), nm)
            }
        }
    }

    /* ---------- 人脸库：入库（chat 图片下方「人脸入库」按钮触发） ---------- */

    /** 把图片消息里的脸入库到手机本地库（同名加模板，否则新建）；成功后面板上的结果改成姓名。 */
    fun enrollFaceFromMessage(msg: Msg, name: String, note: String) {
        val nm = name.trim()
        if (nm.isEmpty() || msg.imgPath.isBlank()) return
        val imgPath = msg.imgPath
        val task = msg.faceTask
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val r = FaceRecognizer.analyze(ctx, java.io.File(imgPath))
            val v = r.embedding
            if (r.key.isNotBlank() || v == null) {
                ui { toast = String.format(Locale.getDefault(), t("face.enroll.fail", lang), tf(r.key, lang)) }
                return@launch
            }
            when (db.faceEnroll(nm, note.trim(), v)) {
                "duplicate" -> ui { toast = t("face.enroll.dup", lang) }
                else -> {
                    db.setFaceResult(task, "face.match|$nm")
                    if (glassesConnected) link.sendFaceResult(msg.id, "face.match|$nm")
                    ui {
                        faceCount = db.faceCount()
                        sessionId?.let { messages = db.messages(it) }
                        toast = String.format(Locale.getDefault(), t("face.enroll.done", lang), nm)
                    }
                }
            }
        }
    }

    /** 放弃一条未入库的人脸消息：删消息、删图、同步删眼镜端那一行。 */
    fun discardFaceMessage(msg: Msg) {
        db.deleteMessage(msg.id)
        FaceRecognizer.deleteFiles(ctx, listOf(msg.id))
        if (glassesConnected) link.sendDelMsg(listOf(msg.id))
        sessionId?.let { messages = db.messages(it); steps = db.steps(it) }
        refreshSessions()
        unknownFaceCount = db.unknownFaceCount()
    }

    /** 清空全部未标识人脸消息（face.unknown）；同步删眼镜端行。 */
    fun clearUnknownFaces() {
        val ids = db.unknownFaceIds()
        if (ids.isEmpty()) {
            toast = t("face.unknownNone", lang)
            return
        }
        ids.forEach { db.deleteMessage(it) }
        FaceRecognizer.deleteFiles(ctx, ids)
        if (glassesConnected) link.sendDelMsg(ids)
        sessionId?.let { messages = db.messages(it); steps = db.steps(it) }
        refreshSessions()
        unknownFaceCount = db.unknownFaceCount()
        toast = String.format(Locale.getDefault(), t("face.unknownCleared", lang), ids.size)
    }

    /* ---------- 人脸库同步（手机 → 让 agent 起临时服务 → 局域网 HTTP 换库） ---------- */

    /**
     * 同步人脸库：给当前 agent 发「开始人脸库同步」→ 解析回复里的 host/port →
     * POST /sync 上传 dirty 并拉增量 → 写回本地库（电脑为真源，revision 定序）。
     * 只在同步成功后写「上次同步时间」。
     */
    fun syncFaces(scope: CoroutineScope) {
        if (faceSyncing) return
        val a = active ?: run { toast = t("voice.noAgent", lang); return }
        faceSyncing = true
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            var errKey = ""
            try {
                val base = ensureLan(a, force = true)
                if (base == null) {
                    errKey = "face.syncWifi"
                    throw IllegalStateException("lan unreachable")
                }
                // 指令文本是协议词（电脑端 lingjindu skill 认它），不随界面语言变
                val reply = Net.chat(base, a.key, a.model, java.util.UUID.randomUUID().toString(), "开始人脸库同步")
                android.util.Log.i("lingjindu", "sync reply: " + reply.text.take(200))
                val hp = parseSyncReady(reply.text)
                    ?: run {
                        errKey = "face.syncFail|" + reply.text.take(60).replace("\n", " ")
                        throw IllegalStateException("no sync info")
                    }
                val host = hp.first.ifBlank { android.net.Uri.parse(base).host ?: "" }
                if (host.isBlank()) {
                    errKey = "face.syncFail|host"
                    throw IllegalStateException("no host")
                }
                val resp = JSONObject(Net.syncPost(host, hp.second, a.key, buildSyncPayload()))
                if (!resp.optBoolean("ok")) {
                    errKey = "face.syncFail|" + resp.optString("error", "server")
                    throw IllegalStateException("server error")
                }
                val persons = ArrayList<FaceSyncPerson>()
                val arr = resp.optJSONArray("persons") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tpls = ArrayList<FloatArray>()
                    val ta = o.optJSONArray("templates") ?: JSONArray()
                    for (j in 0 until ta.length()) {
                        val ja = ta.optJSONArray(j) ?: continue
                        val v = FloatArray(ja.length())
                        for (k in 0 until ja.length()) v[k] = ja.optDouble(k, 0.0).toFloat()
                        if (v.isNotEmpty()) tpls.add(v)
                    }
                    persons.add(
                        FaceSyncPerson(
                            o.optString("person_id"), o.optString("name"), o.optString("note"),
                            o.optInt("revision"), o.optString("updated_at"),
                            o.optInt("deleted", 0) != 0, tpls,
                        )
                    )
                }
                val merged = HashMap<String, String>()
                resp.optJSONObject("merged")?.let { m ->
                    val keys = m.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        merged[k] = m.optString(k)
                    }
                }
                // since=0 全量拉 → 本地库以电脑端为准整体覆盖（多余残留清掉）
                db.faceApplySync(persons, merged, full = true)
                val rev = resp.optInt("library_revision", faceSyncRev)
                val now = System.currentTimeMillis()
                Prefs.setFaceSync(ctx, now, rev)
                faceSyncRev = rev
                ui {
                    faceCount = db.faceCount()
                    faceSyncAt = now
                    sessionId?.let { messages = db.messages(it) }
                    toast = t("face.syncDone", lang)
                }
            } catch (e: Throwable) {
                val key = errKey.ifBlank { "face.syncFail|" + (e.message ?: e.javaClass.simpleName) }
                android.util.Log.w("lingjindu", "sync fail: $key", e)
                ui { toast = if (key == "face.syncWifi") t(key, lang) else tf(key, lang) }
            } finally {
                ui { faceSyncing = false }
            }
        }
    }

    /** 从 agent 回复里抠出 {"sync":{"ready":true,"host":"...","port":N}} → (host, port)。 */
    private fun parseSyncReady(text: String): Pair<String, Int>? {
        val m = Regex("\\{\\s*\"sync\"\\s*:\\s*\\{[^{}]*\\}\\s*\\}").find(text) ?: return null
        return try {
            val o = JSONObject(m.value).optJSONObject("sync") ?: return null
            if (!o.optBoolean("ready")) return null
            val port = o.optInt("port", 0)
            if (port <= 0) return null
            o.optString("host").ifBlank { "" } to port
        } catch (_: Throwable) {
            null
        }
    }

    /** 同步请求体：since + dirty（本地入库但还没同步给电脑的人，带模板向量）。 */
    private fun buildSyncPayload(): String {
        val root = JSONObject()
        // since 恒 0 = 全量同步：library_revision 是每库自己的计数，跨主机不可比
        // （多主库下 since 域不同 → 漏拉/重复拉）→ 拉全库覆盖，数据量很小（4 人 15 模板）。
        root.put("since", 0)
        val dirty = JSONArray()
        for (p in db.faceDirty()) {
            val po = JSONObject().put("person_id", p.personId).put("name", p.name).put("note", p.note)
            val ta = JSONArray()
            for (v in p.templates) {
                val ja = JSONArray()
                for (f in v) ja.put(f.toDouble())
                ta.put(ja)
            }
            po.put("templates", ta)
            dirty.put(po)
        }
        root.put("dirty", dirty)
        return root.toString()
    }


    /** [媒体] 标记（agent → 手机，飞书云盘中转）：[媒体] video|name|feishu:<token>[|thumb|feishu:<t>] */
    private val mediaMarkers = Regex("""\[媒体\]\s*(video|image|audio)\|([^|\n]+)\|feishu:([A-Za-z0-9]+)(?:\|\s*thumb\|\s*feishu:([A-Za-z0-9]+))?""")

    /** 下载一条媒体（阻塞 IO）：落本地文件 + 落库 + 给眼镜推缩略图 + 删云盘中转文件。 */
    private fun downloadMedia(msgId: Long, kind: String, name: String, token: String, thumbToken: String) {
        val tok = netdiskToken.ifBlank { Netdisk.token(netdiskId, netdiskSecret).also { netdiskToken = it } }
        val dir = FaceRecognizer.imgDir(ctx)
        var total = 0L
        when (kind) {
            "image" -> {
                val bytes = Netdisk.download(tok, token)
                val f = FaceRecognizer.imgFile(ctx, msgId)
                f.writeBytes(bytes)
                total = bytes.size.toLong()
                db.setMessageImage(msgId, f.absolutePath, total)
                db.setMessageMedia(msgId, "image", "")
                sendMediaThumbToGlasses(msgId, f, "")
            }
            "video" -> {
                val ext = name.substringAfterLast('.', "mp4").lowercase(Locale.ROOT).take(6).ifBlank { "mp4" }
                val vf = java.io.File(dir, "v${msgId}.$ext")
                val vb = Netdisk.download(tok, token)
                vf.writeBytes(vb)
                total += vb.size
                if (thumbToken.isNotBlank()) {
                    val tb = Netdisk.download(tok, thumbToken)
                    val tf = FaceRecognizer.imgFile(ctx, msgId)
                    tf.writeBytes(tb)
                    total += tb.size
                    db.setMessageImage(msgId, tf.absolutePath, total)
                    sendMediaThumbToGlasses(msgId, tf, "video")
                } else {
                    db.setMessageImage(msgId, "", total)
                }
                db.setMessageMedia(msgId, "video", vf.absolutePath)
            }
            "audio" -> {
                val ext = name.substringAfterLast('.', "mp3").lowercase(Locale.ROOT).take(6).ifBlank { "mp3" }
                val af = java.io.File(dir, "v${msgId}.$ext")
                val ab = Netdisk.download(tok, token)
                af.writeBytes(ab)
                total += ab.size
                db.setMessageImage(msgId, "", total)
                db.setMessageMedia(msgId, "audio", af.absolutePath)
            }
        }
        try { Netdisk.deleteFile(tok, token) } catch (_: Throwable) {}
        if (thumbToken.isNotBlank()) try { Netdisk.deleteFile(tok, thumbToken) } catch (_: Throwable) {}
    }

    private fun sendMediaThumbToGlasses(msgId: Long, imgFile: java.io.File, kind: String) {
        val bmp = android.graphics.BitmapFactory.decodeFile(imgFile.absolutePath) ?: return
        val th = FaceRecognizer.makeGlassesThumb(bmp, FaceRecognizer.thumbFile(ctx, msgId))
        if (glassesConnected && th.isNotEmpty()) {
            link.sendImage(
                msgId, System.currentTimeMillis(),
                android.util.Base64.encodeToString(th, android.util.Base64.NO_WRAP), kind,
            )
        }
    }

    /** 给眼镜推用户发的图片消息缩略图（白底 alpha=亮度的 PNG base64） */
    private fun pushImageMsgToGlasses(msgId: Long, ts: Long, imgPath: String) {
        val bmp = android.graphics.BitmapFactory.decodeFile(imgPath) ?: return
        val th = FaceRecognizer.makeGlassesThumb(bmp, FaceRecognizer.thumbFile(ctx, msgId))
        bmp.recycle()
        if (glassesConnected && th.isNotEmpty()) {
            link.sendImage(msgId, ts, android.util.Base64.encodeToString(th, android.util.Base64.NO_WRAP), "image")
        }
    }

    /**
     * 发一条用户消息并取回复。
     * onUserMsg 在用户消息落库后立刻回调（带 id 与时间戳），眼镜端靠它把"我说的"先回屏。
     * 返回 agent 回复的消息 id；0 = 这条被丢弃（被后一条指令停掉了）。
     */
    suspend fun send(text: String, imageParts: List<String> = emptyList(), displayText: String = "", imageFiles: List<String> = emptyList(), attachFiles: List<Pair<String, String>> = emptyList(), onUserMsg: ((Long, Long) -> Unit)? = null): Long {
        val a = active ?: run { toast = t("voice.noAgent", lang); return 0L }
        var sid = sessionId
        if (sid == null) {
            sid = newId()
            db.createSession(sid, a.id)
            sessionId = sid
            newSessionPending = false      // 新会话已建成
        }
        val userTs = System.currentTimeMillis()
        // 有附件时 content 只存用户打的字（可空），附件清单进 attach 列（气泡预览用）
        val msgContent = if (displayText.isNotBlank()) displayText
            else if (attachFiles.isNotEmpty()) ""
            else text
        val userId = db.addMessage(sid, "user", msgContent, userTs)
        if (attachFiles.isNotEmpty()) {
            // 文件（含视频等非图片附件）留一份本地副本到 filesDir/face_img/a<msgId>_<i>_<原名>，供点开查看/删除会话时清理
            val arr = org.json.JSONArray()
            var total = 0L
            attachFiles.forEachIndexed { i, (name, srcPath) ->
                try {
                    val src = java.io.File(srcPath)
                    if (src.exists()) {
                        val dst = java.io.File(FaceRecognizer.imgDir(ctx), "a${userId}_${i}_$name")
                        src.copyTo(dst, overwrite = true)
                        total += dst.length()
                        arr.put(org.json.JSONObject().put("n", name).put("p", dst.absolutePath).put("b", dst.length()))
                    }
                } catch (_: Throwable) {}
            }
            if (arr.length() > 0) db.setMessageAttach(userId, arr.toString(), total)
        }
        var pushedImg = ""
        if (imageFiles.isNotEmpty()) {
            try {
                val src = java.io.File(imageFiles.first())
                if (src.exists()) {
                    val dst = FaceRecognizer.imgFile(ctx, userId)
                    src.copyTo(dst, overwrite = true)
                    db.setMessageImage(userId, dst.absolutePath, dst.length())
                    pushedImg = dst.absolutePath
                }
            } catch (_: Throwable) {}
        }
        onUserMsg?.invoke(userId, userTs)
        // 手机打字/选附件发的：实时推到眼镜 chat（图片推缩略图，非图片文件推图标+文件名行）
        if (glassesConnected && onUserMsg == null) {
            link.sendMine(msgContent, 0, userId, userTs, attachFiles.map { it.first })
            if (pushedImg.isNotBlank()) pushImageMsgToGlasses(userId, userTs, pushedImg)
        }
        messages = db.messages(sid)
        steps = db.steps(sid)
        streamText = ""
        streamSid = null
        liveStepId = 0L
        liveStepSince = 0L

        // 方案 A：上一条还在跑 → 停掉它，丢旧答案，这条重新开一轮
        activeRunId?.let { old ->
            activeRunBase?.let { Net.runStop(it, a.key, old) }
            db.cancelRunSteps(old)
            toast = t("chat.stopped", lang)
        }
        val gen = ++sendGen        // 被停掉的那条 send 回来时不许再改状态 / 落库

        sending = true
        var replyId = 0L
        try {
            // 新开一个 run（地址内网优先、外网兜底）
            var started: Pair<String, Net.Run>? = null
            for (b in basesFor(a)) {
                if (b.isBlank()) continue
                try {
                    // model = 该智能体指定的模型（空 = 智能体默认，不传字段）。传 agent 名会被上游判 403
                    started = b to Net.runStart(b, a.key, a.model, sid, text, imageParts)
                    break
                } catch (e: Throwable) {
                    // 这个地址不行 → 试下一个
                }
            }
            if (started == null) {
                // runs 走不通 → 退回老的 chat/completions，功能不丢
                if (gen == sendGen) ui { link.sendProgress("thinking") }
                val reply = Net.chatAny(basesFor(a), a.key, a.model, sid, text)
                replyId = db.addMessage(sid, "assistant", reply.text)
                if (gen == sendGen) updateCtx(sid, reply.promptTokens)
            } else {
                val (base, run) = started
                activeRunId = run.runId
                activeRunBase = base
                var seq = 0
                var thinkId = 0L
                var thinkSince = 0L
                val openTools = mutableMapOf<String, Pair<Long, Long>>()   // tool_call_id → (stepId, startElapsed)
                val streamBuf = StringBuilder()

                fun pushSteps() {
                    val list = db.steps(sid)
                    ui { if (sessionId == sid) steps = list }
                }
                fun startThinking() {
                    val id = db.addStep(sid, run.runId, userId, seq++, "reasoning")
                    thinkId = id
                    thinkSince = android.os.SystemClock.elapsedRealtime()
                    val since = thinkSince
                    val list = db.steps(sid)
                    ui {
                        liveStepId = id
                        liveStepSince = since
                        if (sessionId == sid) steps = list
                        if (gen == sendGen) link.sendProgress("thinking")
                    }
                }
                fun closeThinking() {
                    if (thinkId == 0L) return
                    val id = thinkId
                    val ms = android.os.SystemClock.elapsedRealtime() - thinkSince
                    thinkId = 0L
                    db.finishStep(id, ms)
                    val list = db.steps(sid)
                    ui {
                        if (liveStepId == id) { liveStepId = 0L; liveStepSince = 0L }
                        if (sessionId == sid) steps = list
                    }
                }
                fun closeTools() {
                    if (openTools.isEmpty()) return
                    val now = android.os.SystemClock.elapsedRealtime()
                    openTools.forEach { (_, p) -> db.finishStep(p.first, now - p.second) }
                    openTools.clear()
                    pushSteps()
                }

                startThinking()
                try {
                    val r = Net.runEvents(
                        base, a.key, run.runId,
                        onFirstDelta = {
                            closeThinking()
                            if (gen == sendGen) ui { link.sendProgress("replying") }
                        },
                        onDelta = { delta ->
                            streamBuf.append(delta)
                            val textNow = streamBuf.toString()
                            ui {
                                streamSid = sid
                                streamText = textNow
                            }
                        },
                        onToolStart = { callId, tool ->
                            closeThinking()
                            val id = db.addStep(
                                sid, run.runId, userId, seq++, "tool",
                                name = tool, toolCallId = callId,
                            )
                            openTools[callId] = id to android.os.SystemClock.elapsedRealtime()
                            val list = db.steps(sid)
                            ui {
                                if (sessionId == sid) steps = list
                                if (gen == sendGen) link.sendProgress("tool")
                            }
                        },
                        onToolComplete = { callId, _ ->
                            openTools.remove(callId)?.let { (id, since) ->
                                db.finishStep(id, android.os.SystemClock.elapsedRealtime() - since)
                            }
                            pushSteps()
                            if (openTools.isEmpty()) startThinking()
                        },
                        // 审批 / 澄清请求 → 在 chat 里插一张卡片消息（role = approval / clarify，content = JSON）
                        onApproval = { ev ->
                            val o = org.json.JSONObject()
                                .put("pid", ev.optString("prompt_id").ifBlank { ev.optString("request_id") })
                                .put("gen", ev.optInt("execution_generation", -1))
                                .put("run", run.runId)
                                .put("base", base)
                                .put("kind", "approval")
                                .put("command", ev.optString("command"))
                                .put("description", ev.optString("description"))
                                .put("choices", ev.optJSONArray("choices")
                                    ?: org.json.JSONArray().put("once").put("session").put("always").put("deny"))
                                .put("status", "pending")
                            val cid = db.addMessage(sid, "approval", o.toString())
                            if (glassesConnected) pushControlToGlasses(sid, cid)
                            ui { if (sessionId == sid) messages = db.messages(sid) }
                        },
                        onClarify = { ev ->
                            val o = org.json.JSONObject()
                                .put("pid", ev.optString("prompt_id").ifBlank { ev.optString("request_id") })
                                .put("gen", ev.optInt("execution_generation", -1))
                                .put("run", run.runId)
                                .put("base", base)
                                .put("kind", "clarify")
                                .put("question", ev.optString("question"))
                                .put("choices", ev.optJSONArray("choices") ?: org.json.JSONArray())
                                .put("multi", ev.optBoolean("multi_select", false))
                                .put("status", "pending")
                            val cid = db.addMessage(sid, "clarify", o.toString())
                            if (glassesConnected) pushControlToGlasses(sid, cid)
                            ui { if (sessionId == sid) messages = db.messages(sid) }
                        },
                        onSettled = { pid -> settleControlCard(sid, pid) },
                    )
                    if (r.error.isNotBlank()) {
                        // run.failed / run.interrupted：错误落库并推眼镜（不再静默吞掉）
                        val msg = listOf(t("chat.failed", lang) + tf(r.error, lang), r.text.trim())
                            .filter { it.isNotBlank() }
                            .joinToString("\n\n")
                        if (gen == sendGen) replyId = db.addMessage(sid, "error", msg)
                    } else if (r.cancelled) {
                        db.cancelRunSteps(run.runId)
                    } else {
                        val markers = mediaMarkers.findAll(r.text).toList()
                        val clean = if (markers.isNotEmpty() && netdiskReady)
                            mediaMarkers.replace(r.text, "").replace(Regex("\n{3,}"), "\n\n").trim()
                        else r.text
                        replyId = db.addMessage(sid, "assistant", clean)
                        db.linkSteps(run.runId, replyId)
                        if (gen == sendGen) updateCtx(sid, r.promptTokens)
                        if (markers.isNotEmpty() && netdiskReady) {
                            withContext(kotlinx.coroutines.Dispatchers.IO) {
                                markers.forEach { m ->
                                    try {
                                        downloadMedia(
                                            replyId, m.groupValues[1], m.groupValues[2].trim(),
                                            m.groupValues[3], m.groupValues[4],
                                        )
                                    } catch (e: Throwable) {
                                        android.util.Log.w("lingjindu", "media dl failed: $e")
                                    }
                                }
                            }
                            if (gen == sendGen) ui {
                                if (sessionId == sid) messages = db.messages(sid)
                                refreshSessions()
                            }
                        }
                    }
                } finally {
                    expireControlCards(sid, run.runId)
                    closeThinking()
                    closeTools()
                    if (activeRunId == run.runId) {      // 已被新一条接管就别清
                        activeRunId = null
                        activeRunBase = null
                    }
                    if (gen == sendGen) {
                        ui {
                            streamText = ""
                            streamSid = null
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            // 被后一条停掉时 runEvents 可能抛（连接被断）→ 不算错误，也不落库
            if (gen == sendGen) {
                // shortcut: 错误消息落库时已翻好，之后切语言不会跟着变（要跟就得存 key 而不是成品文案）
                replyId = db.addMessage(sid, "error", t("chat.failed", lang) + tf(e.message ?: "", lang))
            }
        } finally {
            if (gen == sendGen) {
                link.sendProgress("idle")
                sending = false
                if (sessionId == sid) {
                    messages = db.messages(sid)
                    steps = db.steps(sid)
                }
                refreshSessions()
                // 手机发起的那一轮：回复也实时推给眼镜，否则眼镜 chat 只多一条问题没有回答
                if (glassesConnected && onUserMsg == null && replyId > 0) {
                    val reply = (if (sessionId == sid) messages else db.messages(sid)).firstOrNull { it.id == replyId }
                    if (reply != null) link.sendText(reply.content, 0, reply.id, reply.ts, ctxTokens)
                }
            }
        }
        return replyId
    }

    /** 记下本轮上下文长度（= 最近一轮的 usage prompt tokens；手机端是真源） */
    private fun updateCtx(sid: String, n: Int) {
        if (n > 0) {
            ctxTokens = n
            db.setSessionCtx(sid, n)
        }
    }

    /**
     * 扫到的配对码是否指向已注册的 agent（同一个 Agent ID = 地址里的 /p/<id> 段）。
     * UI 拿它弹"是否覆盖"，null = 新 agent。
     */
    fun existingAgent(raw: String): Agent? {
        val profile = raw.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        return db.agents().firstOrNull { a ->
            listOf(a.baseLan, a.baseWan, a.base).any { it.substringAfter("/p/", "") == profile }
        }
    }

    /**
     * 配对码 → 探活 → 取名 → 自我介绍 → 落库并设为当前会话。返回 null 表示成功。
     *
     * 配对码是三行纯文本：
     *   1) Agent ID  = Hermes profile 名，也是路由段 /p/<Agent ID>
     *   2) 地址行    = `<内网地址>|<外网地址>`（**两个地址用 | 分隔**，外网可为空）
     *   3) Key       = 该 profile 的 API_SERVER_KEY
     *
     * 两个地址**至少有一个能用**即可完成配对：内网优先，连不到用外网。
     *
     * overwrite = true 且这个 Agent ID 已注册 → 只覆盖地址/密钥/名称/自我介绍，
     * 本地 id、别名、说明和历史会话都保留（UI 先弹"是否覆盖"再带这个参数过来）。
     */
    suspend fun pair(raw: String, overwrite: Boolean = false): String? {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size != 3) return t("scan.badQr", lang)
        val agentId = lines[0]
        val addrLine = lines[1]
        val key = lines[2]
        if (agentId.isEmpty() || addrLine.isEmpty() || key.isEmpty()) return t("scan.badSchema", lang)

        // 地址行 = "内网|外网"；兼容老码（只有一个地址）→ 当内网
        val parts = addrLine.split("|").map { it.trim() }
        val lanRaw = parts.getOrElse(0) { "" }
        val wanRaw = parts.getOrElse(1) { "" }
        if (lanRaw.isEmpty() && wanRaw.isEmpty()) return t("scan.badSchema", lang)

        // scheme 缺省补 http://；路由段用 Agent ID
        fun baseOf(addr: String) =
            (if (addr.contains("://")) addr else "http://$addr").trimEnd('/') + "/p/$agentId"

        val lanBase = lanRaw.takeIf { it.isNotBlank() }?.let { baseOf(it) } ?: ""
        val wanBase = wanRaw.takeIf { it.isNotBlank() }?.let { baseOf(it) } ?: ""

        // 这个 Agent ID 已经注册过 → 没经确认就不动（UI 会先弹"是否覆盖"）
        val old = existingAgent(raw)
        if (old != null && !overwrite) return t("scan.exists.title", lang)

        scan = false
        busyText = t("scan.probing", lang)
        return try {
            // 探活：内网优先，通就用内网；不通看外网。两个都不通才失败。
            val base = Net.pickBase(Net.Endpoints(lanBase, wanBase))
            if (base.isEmpty()) return t("scan.healthFail", lang)
            val models = try {
                Net.models(base, key)
            } catch (e: ApiException) {
                return t("scan.badKey", lang)
            }
            val model = models.firstOrNull() ?: return t("scan.badKey", lang)
            val intro = try {
                // 这个 agent 之前指定过模型就沿用它（空 = 智能体默认）；不传 agent 名当 model
                Net.chat(base, key, old?.model.orEmpty(), null, t("scan.prompt", lang)).text.trim()
            } catch (e: Throwable) {
                return t("scan.introFail", lang)
            }
            if (intro.isEmpty()) return t("scan.introEmpty", lang)

            // 两个地址都存下来：默认内网优先，外网兜底
            // 已注册过（old != null）→ 沿用本地 id：会话/消息/别名/说明都不丢，只刷新配对码带来的信息
            val agent = Agent(
                id = old?.id ?: newId(), name = model, base = base, key = key, intro = intro,
                baseLan = lanBase, baseWan = wanBase,
                alias = old?.alias ?: "", note = old?.note ?: "", model = old?.model ?: "",
            )
            db.saveAgent(agent)
            if (old == null) {
                val sid = newId()
                db.createSession(sid, agent.id)
                db.addMessage(sid, "user", t("scan.prompt", lang))
                db.addMessage(sid, "assistant", intro)
                load()
                messageOf(sid)
            } else {
                // 覆盖后这个 agent 又成了唯一激活项 → 重新握手，让眼镜拿到新的显示名
                load()
                syncAgentToGlasses()
            }
            page = Page.Chat
            null
        } catch (e: Throwable) {
            t("scan.netErr", lang) + " " + tf(e.message ?: "", lang)
        } finally {
            busyText = null
        }
    }

    private fun newId(): String {
        val now = System.currentTimeMillis()
        return "snd-" + now.toString(36) + "-" + (1000 + (now % 8999))
    }
}

@Composable
fun App(state: AppState) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    // 扫到已注册的 agent 时待确认覆盖的事项：(配对码原文, 显示名)；null = 没弹框
    var overwriteFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 切到其它页：文字输入面板收起（草稿已在 closeComposer 里落盘）
    LaunchedEffect(state.page) { if (state.page != Page.Chat) state.closeComposer() }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg)) {
        val uVal = maxWidth.value / 390f
        CompositionLocalProvider(LocalU provides uVal) {
            val statusPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val navPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    NavBar(state, statusPad)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (state.page) {
                            Page.Chat -> ChatPage(state, scope)
                            Page.Agent -> AgentPage(state)
                            Page.Settings -> SettingsPage(state, scope)
                        }
                    }
                }
                // 声明顺序 = 绘制顺序：遮罩在 nav 之上、tab 条之下
                if (state.listening) VoiceOverlay(state)
                // 文字输入面板外点任意处 → 收起（透明遮罩，画在 tab 条之下；tab 条自己会关面板）
                if (state.composerOpen) {
                    Box(
                        Modifier.fillMaxSize().clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { state.closeComposer() },
                    )
                }
                TabBar(state, scope, Modifier.align(Alignment.BottomCenter))
                // 待确认对话框画在 tab 条之上：遮罩盖住一切，只留对话框可点
                if (state.confirming) ConfirmDialog(state, scope)
                SessionDrawer(state, statusPad)
                if (state.scan) {
                    ScanOverlay(state) { text ->
                        // 已注册过同一个 Agent ID → 先问要不要覆盖配对码里的信息
                        val dup = state.existingAgent(text)
                        if (dup != null) overwriteFor = text to dup.label
                        else scope.launch { state.toast = state.pair(text) }
                    }
                }
                if (state.netdiskScan) {
                    ScanOverlay(state, onQr = { text -> state.attachNetdisk(text) }, onClose = { state.netdiskScan = false })
                }
                overwriteFor?.let { (raw, label) ->
                    ConfirmDialogBox(
                        title = t("scan.exists.title", state.lang),
                        body = String.format(t("scan.exists.body", state.lang), label),
                        confirmText = t("scan.exists.overwrite", state.lang),
                        lang = state.lang,
                        onDismiss = {
                            // 不放覆盖 = 放弃这次扫码（扫码页的 fired 已置位，留着也不会再识别）
                            overwriteFor = null
                            state.scan = false
                        },
                        onConfirm = {
                            overwriteFor = null
                            scope.launch { state.toast = state.pair(raw, overwrite = true) }
                        },
                    )
                }
                state.busyText?.let { BusyPanel(it) }
                state.toast?.let { Toast(it, state, navPad) }
            }
        }
    }
}

@Composable
private fun NavBar(state: AppState, statusPad: Dp) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var agentMenu by remember { mutableStateOf(false) }
    var modelPick by remember { mutableStateOf<Agent?>(null) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelLoading by remember { mutableStateOf(false) }
    var modelFailed by remember { mutableStateOf(false) }
    val title = when (state.page) {
        // chat 页左上角直接显示当前激活的智能体（别名优先）
        Page.Chat -> state.active?.displayName?.takeIf { it.isNotBlank() }
            ?: t("nav.chat", state.lang)
        Page.Agent -> t("nav.agent", state.lang)
        Page.Settings -> t("nav.setting", state.lang)
    }
    Column(
        Modifier.fillMaxWidth().height(statusPad + 70.u()).background(p.navBg).padding(top = statusPad),
    ) {
        Row(
            Modifier.fillMaxWidth().height(70.u()).padding(horizontal = 30.u()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (state.page == Page.Chat && state.active != null) {
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(6.u())).clickable { agentMenu = true },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Ic.swap, contentDescription = t("nav.switchAgent", state.lang),
                                tint = p.accent, modifier = Modifier.size(18.u()),
                            )
                            Spacer(Modifier.width(4.u()))
                            Text(
                                title, color = p.accent, fontSize = 17.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (agentMenu) {
                            Popup(
                                offset = with(density) { IntOffset(0, 26.u().roundToPx()) },
                                onDismissRequest = { agentMenu = false },
                                properties = PopupProperties(focusable = true),
                            ) {
                                Column(
                                    Modifier.width(210.u()).heightIn(max = 320.u())
                                        .verticalScroll(rememberScrollState())
                                        .shadow(6.u(), RoundedCornerShape(10.u()))
                                        .clip(RoundedCornerShape(10.u())).background(p.surface)
                                        .padding(vertical = 4.u()),
                                ) {
                                    state.agents.forEach { a ->
                                        Row(
                                            Modifier.fillMaxWidth().clickable {
                                                agentMenu = false
                                                if (a.id != state.active?.id) state.activateAgent(a.id)
                                            }.padding(horizontal = 14.u(), vertical = 11.u()),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                a.displayName,
                                                color = if (a.id == state.active?.id) p.accent else p.text,
                                                fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (a.id == state.active?.id) {
                                                Text(t("agent.active", state.lang), color = p.muted, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(title, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(10.u()))
                // 品牌短杠在标题「下方」（原型的 h1::after），放上面会像一条卡的假滚动条
                Box(Modifier.width(22.u()).height(3.u()).clip(RoundedCornerShape(2.u())).background(p.accent))
            }
            // 右侧：模型 / 上下文 token 两行（ctx 同款小图小字），都右对齐、相对 nav 栏上下居中
            if (state.page == Page.Chat && state.active != null) {
                val ac = state.active!!
                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        Modifier.clip(RoundedCornerShape(6.u())).clickable {
                            modelPick = ac
                            models = emptyList()
                            modelFailed = false
                            modelLoading = true
                            scope.launch {
                                try {
                                    val list = state.modelOptionsOf(ac)
                                    models = list
                                    modelFailed = list.isEmpty()
                                } catch (_: Throwable) {
                                    modelFailed = true
                                }
                                modelLoading = false
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Ic.model, contentDescription = t("chat.model", state.lang),
                            tint = p.accent, modifier = Modifier.size(13.u()),
                        )
                        Spacer(Modifier.width(3.u()))
                        Text(
                            ac.model.ifBlank { t("model.agentDefault", state.lang) },
                            color = p.accent, fontSize = 11.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.u()),
                        )
                        Spacer(Modifier.width(2.u()))
                        Icon(
                            Ic.arrowDown, contentDescription = null,
                            tint = p.accent, modifier = Modifier.size(12.u()),
                        )
                    }
                    Spacer(Modifier.height(2.u()))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.sending) {
                            SendingRing()
                            Spacer(Modifier.width(4.u()))
                            Text(t("chat.sending", state.lang), color = p.muted, fontSize = 11.sp, maxLines = 1)
                        }
                        // 当前会话上下文 token；空会话不显示
                        if (state.ctxTokens > 0) {
                            Spacer(Modifier.width(8.u()))
                            Stat(Ic.ctx, t("chat.ctx", state.lang), fmtCtx(state.ctxTokens), 11.sp)
                        }
                    }
                }
                Spacer(Modifier.width(12.u()))
            }
            when {
                state.page == Page.Chat && state.active != null -> NavButton(Ic.sessions, t("nav.sessions", state.lang)) {
                    state.drawer = true
                }
                state.page == Page.Agent -> NavButton(Ic.scan, t("nav.scan", state.lang)) {
                    state.scan = true
                }
            }
        }
    }
    modelPick?.let { a ->
        ModelPickerDialog(
            a = a, models = models, loading = modelLoading, failed = modelFailed, lang = state.lang,
            onDismiss = { modelPick = null },
            onPick = { m ->
                state.setAgentModel(a.id, m)
                modelPick = null
            },
        )
    }
}

/** 通讯中标识：转圈的短弧（眼镜端 WaitingSpinner 同款观感）。 */
@Composable
private fun SendingRing() {
    val p = LocalPalette.current
    val spin = rememberInfiniteTransition(label = "sending")
    val deg by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900)),
        label = "deg",
    )
    Canvas(Modifier.size(14.u()).rotate(deg)) {
        drawArc(
            color = p.muted,
            startAngle = 0f,
            sweepAngle = 110f,
            useCenter = false,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun NavButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.size(44.u()).clip(RoundedCornerShape(8.u())).background(p.accent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = p.onAccent, modifier = Modifier.size(20.u()))
    }
}

@Composable
private fun TabBar(state: AppState, scope: CoroutineScope, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val recorder = remember { WavRecorder() }
    val asr = remember { AsrRunner(ctx) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) state.toast = t("voice.noMic", state.lang)
    }
    fun hasMic() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    val ring = rememberInfiniteTransition(label = "ring")
    val scale by ring.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "scale",
    )
    val alpha by ring.animateFloat(
        initialValue = 0.6f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "alpha",
    )

    // 识别入口：模型下载 / 来源选择（眼镜 · 相机 · 相册）
    var faceMenu by remember { mutableStateOf(false) }
    // 弹出/收起动画：菜单关闭后要等退出动画播完才卸载 Popup，所以多一份“过渡状态”
    val faceMenuState = remember { MutableTransitionState(false) }
    faceMenuState.targetState = faceMenu
    var faceAsk by remember { mutableStateOf(false) }
    /** nav 识别按钮在窗口里的位置（弹出菜单的「眼镜」要正好盖住它） */
    var faceAt by remember { mutableStateOf(Rect.Zero) }
    /** nav 这一整条的窗口原点（Popup 的 offset 相对父布局，不是窗口） */
    var navAt by remember { mutableStateOf(Offset.Zero) }
    val camTmp = remember { java.io.File(ctx.cacheDir, "face_cam.jpg") }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok && camTmp.length() > 0) state.addFaceImageFile(camTmp)
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) state.addFaceImageUri(uri)
    }
    // 附件按钮排的 launcher：相册多选 / 拍照 / 文件多选
    val attPickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        state.addAttachmentImages(uris)
    }
    val attCamTmp = remember { java.io.File(ctx.cacheDir, "att_cam.jpg") }
    val attTakePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) state.addAttachmentImageFile(attCamTmp)
    }
    val attPickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        state.addAttachmentFiles(uris)
    }
    LaunchedEffect(state.faceReady) { if (state.faceReady && faceAsk) faceAsk = false }

    // 文字输入面板：激活时直接铺满底部（左右下不留边距、圆钮也在面板内），无开关动画
    val inputH = u(6 * 14 * 1.45f) + 24.u()   // 固定 6 行高 + 上下 12u 内边距
    val composerGap = 10.u()                   // 输入框底 → 圆钮顶
    val composerPad = 12.u()                   // 面板顶 → 输入框顶
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state.composerOpen) { if (!state.composerOpen) focusManager.clearFocus() }
    // 底部安全区：用 navigationBars ∪ ime 的并集 inset 统一处理（键盘弹起只按键盘高度抬，不再叠导航条 inset）
    Box(
        modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .then(
                if (state.composerOpen) Modifier
                else Modifier.padding(bottom = 30.u()).height(60.u()),
            ).onGloballyPositioned { navAt = it.positionInWindow() },
    ) {
        // 关闭态 = 悬浮条（左右留 30u / 高 40u）；激活态 = 全宽贴底面板（顶部圆角，底部留 40u + navPad）
        val barShape = if (state.composerOpen) RoundedCornerShape(topStart = 16.u(), topEnd = 16.u())
                       else RoundedCornerShape(10.u())
        Column(
            Modifier
                .align(if (state.composerOpen) Alignment.BottomCenter else Alignment.Center)
                .fillMaxWidth()
                .then(if (state.composerOpen) Modifier else Modifier.padding(horizontal = 30.u()).height(40.u()))
                .shadow(3.u(), barShape)
                .clip(barShape).background(p.surface)
                .then(if (state.composerOpen) Modifier.padding(bottom = 20.u()) else Modifier),
        ) {
            if (state.composerOpen) {
                Spacer(Modifier.height(composerPad))
                if (state.attachments.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.u())) {
                        state.attachments.forEach { a ->
                            AttachmentRow(a, state.lang) { state.removeAttachment(a.key) }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.u()).padding(bottom = 8.u())
                        .height(32.u()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AttachBtn(Ic.gallery, t("att.image", state.lang)) {
                        attPickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    Spacer(Modifier.width(8.u()))
                    AttachBtn(Ic.camera, t("att.camera", state.lang)) {
                        try {
                            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", attCamTmp)
                            attTakePhoto.launch(uri)
                        } catch (_: Throwable) {}
                    }
                    if (state.netdiskReady) {
                        Spacer(Modifier.width(8.u()))
                        AttachBtn(Ic.attach, t("att.file", state.lang)) {
                            attPickFiles.launch(arrayOf("*/*"))
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 14.u()).height(inputH)
                        .clip(RoundedCornerShape(12.u())).background(p.control),
                ) {
                    if (state.chatDraft.isEmpty()) {
                        Text(
                            t("chat.inputPlaceholder", state.lang), color = p.muted,
                            fontSize = 14.sp, lineHeight = 20.3.sp,
                            modifier = Modifier.padding(horizontal = 14.u(), vertical = 12.u()),
                        )
                    }
                    val fr = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
                    BasicTextField(
                        value = state.chatDraft,
                        onValueChange = { state.setDraft(it) },
                        textStyle = TextStyle(color = p.text, fontSize = 14.sp, lineHeight = 20.3.sp),
                        cursorBrush = SolidColor(p.accent),
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { state.sendDraft(scope) }),
                        modifier = Modifier.fillMaxSize()
                            .padding(horizontal = 14.u(), vertical = 12.u())
                            .focusRequester(fr),
                    )
                }
                Spacer(Modifier.height(composerGap))
            }
            Row(
                Modifier.fillMaxWidth().height(if (state.composerOpen) 60.u() else 40.u())
                    .padding(horizontal = 22.u()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TabIcon(Ic.agent, t("tab.agent", state.lang), state.page == Page.Agent) {
                    state.closeComposer()
                    state.page = Page.Agent
                }
                Spacer(Modifier.width(4.u()))
                // 占位图标（蒋老师要求：随便填一个，点击无功能；面板开着时只收起面板）
                TabIcon(Ic.placeholder, t("tab.placeholder", state.lang), false) { state.closeComposer() }
                Spacer(Modifier.weight(1f))
                // 包一层 Box：量出识别按钮的窗口坐标，供弹出菜单对齐（「眼镜」按钮盖住它）
                Box(Modifier.onGloballyPositioned { faceAt = it.boundsInWindow() }) {
                    TabIcon(Ic.face, t("tab.face", state.lang), false) {
                        if (state.composerOpen) state.closeComposer()
                        else if (!state.faceReady) faceAsk = true else faceMenu = true
                    }
                }
                Spacer(Modifier.width(4.u()))
                TabIcon(Ic.settings, t("tab.setting", state.lang), state.page == Page.Settings) {
                    state.closeComposer()
                    state.page = Page.Settings
                }
            }
        }

        Box(
            Modifier.align(Alignment.BottomCenter)
                .then(if (state.composerOpen) Modifier.padding(bottom = 20.u()) else Modifier)
                .size(60.u()),
            contentAlignment = Alignment.Center,
        ) {
            if (state.listening) {
                Box(
                    Modifier.size(52.u()).graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }.border(2.u(), p.accent, CircleShape),
                )
            }
            Box(
                Modifier.size(60.u()).clip(CircleShape)
                    // 按钮反馈：上滑变绿（确认）、下滑变红（取消）；输入面板展开时空文本=暗色禁用
                    .background(
                        when (state.dragMode) {
                            VoiceDrag.Up -> p.accent2
                            VoiceDrag.Down -> p.accent
                            VoiceDrag.None -> when {
                                state.composerOpen && state.chatDraft.isBlank() -> p.accentOff
                                state.composerOpen -> p.accentStrong
                                state.page == Page.Chat -> p.accentStrong
                                else -> p.accent
                            }
                        },
                    )
                    .graphicsLayer {
                        // 上滑时略微放大，给「已进入确认模式」一个触觉级的视觉确认
                        val s = if (state.dragMode == VoiceDrag.Up) 1.08f else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .pointerInput(state.page, state.active, state.lang, state.confirming, state.composerOpen) {
                        // 手势自己处理：detectTapGestures 拿不到拖动位移，分不出上滑/下滑。
                        // 必须用 awaitEachGesture 循环手势：pointerInput 的块一旦返回，
                        // Compose 就注销这个手势处理器 → 之后中心按钮永不再响应。
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var armed = false
                            var moved = 0f          // 累计纵向位移（正 = 下滑，负 = 上滑）
                            // 模型没下完 → 语音功能不可用（agent 功能门禁）；输入面板展开时不录
                            val canListen = state.page == Page.Chat &&
                                state.active != null &&
                                state.modelReady &&
                                !state.confirming &&   // 确认框打开时不接受新的录音
                                !state.composerOpen
                            val timer = scope.launch {
                                delay(260)
                                if (!canListen) return@launch
                                if (!hasMic()) {
                                    micPerm.launch(Manifest.permission.RECORD_AUDIO)
                                    return@launch
                                }
                                armed = true
                                state.listening = true
                                recorder.start()
                            }
                            var released = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                if (change.changedToUpIgnoreConsumed()) {
                                    released = true
                                    break
                                }
                                moved += change.positionChange().y
                                if (!armed) continue
                                // 实时反馈：上滑提示「进入确认模式」，下滑提示「取消录音」（都等抬起才生效）
                                val mode = when {
                                    moved <= -DRAG_PX -> VoiceDrag.Up
                                    moved >= DRAG_PX -> VoiceDrag.Down
                                    else -> VoiceDrag.None
                                }
                                if (mode != state.dragMode) state.updateDragMode(mode)
                            }
                            timer.cancel()

                            if (!armed) {
                                // 没到长按阈值：算点击（非 chat 页 → 回 chat；面板开 → 发送；否则展开输入面板）
                                state.updateDragMode(VoiceDrag.None)
                                if (released) {
                                    when {
                                        state.page != Page.Chat -> state.page = Page.Chat
                                        state.composerOpen -> state.sendDraft(scope)
                                        else -> state.openComposer()
                                    }
                                }
                                return@awaitEachGesture
                            }

                            val mode = state.dragMode
                            state.updateDragMode(VoiceDrag.None)
                            state.listening = false
                            val wav = recorder.stop()

                            when (mode) {
                                // 上滑抬起 → 打开确认框，ASR 在后台跑
                                VoiceDrag.Up -> {
                                    state.openConfirm()
                                    if (wav != null) {
                                        scope.launch {
                                            val text = try {
                                                asr.run(wav)
                                            } catch (e: Throwable) {
                                                null
                                            }
                                            state.confirmReady(text)
                                        }
                                    } else {
                                        state.confirmReady(null)
                                    }
                                }
                                // 下滑抬起 → 取消这次输入
                                VoiceDrag.Down -> {
                                    state.toast = t("voice.canceled", state.lang)
                                }
                                // 没拖动 → 照旧自动发送
                                VoiceDrag.None -> {
                                    if (wav != null) {
                                        scope.launch {
                                            state.busyText = t("voice.transcribing", state.lang)
                                            val text = try {
                                                asr.run(wav)
                                            } catch (e: Throwable) {
                                                null
                                            }
                                            state.busyText = null
                                            if (text.isNullOrBlank()) {
                                                state.toast = t("voice.asrFail", state.lang)
                                            } else {
                                                state.send(text)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val disabledSend = state.composerOpen && state.chatDraft.isBlank()
                Icon(
                    when {
                        state.composerOpen -> Ic.send
                        state.page == Page.Chat -> Ic.mic
                        else -> Ic.chat
                    },
                    contentDescription = t(if (state.composerOpen) "chat.send" else "tab.chat", state.lang),
                    tint = p.onAccent.copy(alpha = if (disabledSend) 0.6f else 1f),
                    modifier = Modifier.size(24.u()),
                )
            }
        }

        // 模型已下载：图片来源菜单（相机 / 相册 / 眼镜）——橘色圆角面板，只有图标。
        // 放在 nav 这个 Box 里，Popup 的 offset 才以它（navAt）为原点：
        // 最下面「眼镜」按钮正好盖住 nav 的识别按钮（手指不用动，再点一下就是眼镜拍照）。
        if (faceMenuState.currentState || faceMenuState.targetState) {
            val d = LocalDensity.current
            val w = 60.u()
            val pad = 6.u()
            val btn = 44.u()
            val gap = 4.u()
            val h = pad * 2 + btn * 3 + gap * 4 + 2.u()   // 两条 1u 分割线也算进总高
            val wp = with(d) { w.toPx() }
            val margin = with(d) { 8.u().toPx() }
            val screenW = with(d) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
            val left = (faceAt.center.x - wp / 2).coerceIn(margin, (screenW - wp - margin).coerceAtLeast(margin))
            // 最下面那个按钮的中心 = 面板底 - pad - btn/2 → 让它对准识别按钮的中心
            val top = faceAt.center.y - with(d) { (h - pad - btn / 2).toPx() }
            Popup(
                offset = IntOffset((left - navAt.x).roundToInt(), (top - navAt.y).roundToInt()),
                onDismissRequest = { faceMenu = false },
                properties = PopupProperties(focusable = true),
            ) {
                // 从最下面「眼镜」按钮那一端向上展开（原点在底部中心）
                val origin = TransformOrigin(0.5f, 1f)
                AnimatedVisibility(
                    visibleState = faceMenuState,
                    enter = fadeIn(tween(140)) + scaleIn(tween(160), initialScale = 0.85f, transformOrigin = origin),
                    exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.85f, transformOrigin = origin),
                ) {
                    Column(
                        Modifier.width(w).clip(RoundedCornerShape(14.u())).background(p.accent)
                            .padding(horizontal = 8.u(), vertical = pad),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        FaceMenuIcon(Ic.camera, t("face.pickCamera", state.lang), true) {
                            faceMenu = false
                            try {
                                if (camTmp.exists()) camTmp.delete()
                                camTmp.createNewFile()
                                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", camTmp)
                                camLauncher.launch(uri)
                            } catch (t: Throwable) {
                                state.toast = t("face.cameraFail", state.lang) + (t.message ?: "")
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.u()).background(p.onAccent.copy(alpha = 0.28f)))
                        FaceMenuIcon(Ic.album, t("face.pickGallery", state.lang), true) {
                            faceMenu = false
                            galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        Box(Modifier.fillMaxWidth().height(1.u()).background(p.onAccent.copy(alpha = 0.28f)))
                        FaceMenuIcon(Ic.glasses, t("face.pickGlasses", state.lang), state.glassesConnected) {
                            faceMenu = false
                            state.requestGlassesPhoto()
                        }
                    }
                }
            }
        }
    }

    // 模型未下载：提示下载 + 进度（可取消）
    if (faceAsk) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { if (!state.faceDownloading) faceAsk = false }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.u())).background(p.surface).padding(20.u()),
            ) {
                Text(t("face.downloadTitle", state.lang), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.u()))
                when {
                    state.faceDownloading -> {
                        val pct = if (state.faceTotal > 0)
                            (state.faceDownloaded * 100 / state.faceTotal).toInt().coerceIn(0, 100) else 0
                        Text(
                            t("face.downloading", state.lang) + (if (state.faceTotal > 0) "  $pct%" else ""),
                            color = p.muted, fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(8.u()))
                        ModelProgressTrack(state.faceDownloaded, state.faceTotal)
                        if (state.faceDownloaded > 0 && state.faceTotal > 0) {
                            Spacer(Modifier.height(4.u()))
                            Text(fmtSize(state.faceDownloaded) + " / " + fmtSize(state.faceTotal),
                                color = p.muted, fontSize = 10.sp)
                        }
                        Spacer(Modifier.height(16.u()))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            DialogBtn(t("common.cancel", state.lang), bg = p.control, fg = p.text) {
                                state.cancelFaceModel()
                            }
                        }
                    }
                    state.faceError.isNotBlank() -> {
                        Text(
                            t("face.failed", state.lang) + " " + tf(state.faceError, state.lang),
                            color = p.accentText, fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(16.u()))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.u())) {
                            DialogBtn(t("common.cancel", state.lang), bg = p.control, fg = p.text, modifier = Modifier.weight(1f)) {
                                faceAsk = false
                            }
                            DialogBtn(t("model.retry", state.lang), bg = p.accent, fg = p.onAccent, modifier = Modifier.weight(1f)) {
                                state.ensureFaceModel(scope)
                            }
                        }
                    }
                    else -> {
                        Text(t("face.downloadBody", state.lang), color = p.muted, fontSize = 13.sp)
                        Spacer(Modifier.height(16.u()))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.u())) {
                            DialogBtn(t("common.cancel", state.lang), bg = p.control, fg = p.text, modifier = Modifier.weight(1f)) {
                                faceAsk = false
                            }
                            DialogBtn(t("face.download", state.lang), bg = p.accent, fg = p.onAccent, modifier = Modifier.weight(1f)) {
                                state.ensureFaceModel(scope)
                            }
                        }
                    }
                }
            }
        }
    }

}

/** 纵向拖动超过这个距离（px）→ 上滑=待确认 / 下滑=取消。 */
private const val DRAG_PX = 60f

/** 图片消息的占位文本（存入 message.content，供会话预览等纯文本处显示） */
internal const val IMAGE_PLACEHOLDER = "[图片]"

/** 内网探活结果的复用时长：10 分钟内再发消息不重复探。 */
private const val PROBE_TTL_MS = 10 * 60_000L
private const val FAIL_TTL_MS = 30_000L      // 内网不可达的负缓存只留 30s：换网/开机后马上能再扫

@Composable
private fun TabIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Box(Modifier.size(40.u()).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = if (active) p.accentText else p.muted,
            modifier = Modifier.size(20.u()))
    }
}

/** 图片来源菜单里的图标按钮（只画图标；名字走 contentDescription 供无障碍读）。 */
@Composable
private fun FaceMenuIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    available: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Box(
        Modifier.size(44.u()).clip(RoundedCornerShape(10.u())).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = label,
            tint = p.onAccent.copy(alpha = if (available) 1f else 0.45f),
            modifier = Modifier.size(24.u()),
        )
    }
}

@Composable
private fun VoiceOverlay(state: AppState) {
    val p = LocalPalette.current
    val dark = LocalDark.current
    val wave = rememberInfiniteTransition(label = "wave")
    Box(
        Modifier.fillMaxSize()
            .background(if (dark) Color.Black.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // 顶部手势提示条
            GestureHint(state)
            Spacer(Modifier.height(28.u()))
            Row(
                Modifier.height(64.u()),
                horizontalArrangement = Arrangement.spacedBy(6.u()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(6) { i ->
                    val h by wave.animateFloat(
                        initialValue = 12f,
                        targetValue = 60f,
                        animationSpec = infiniteRepeatable(
                            tween(1000, delayMillis = (i % 3) * 120),
                            RepeatMode.Reverse,
                        ),
                        label = "h$i",
                    )
                    Box(
                        Modifier.width(5.u()).height((h * LocalU.current).dp)
                            .clip(RoundedCornerShape(3.u())).background(p.accent),
                    )
                }
            }
            Spacer(Modifier.height(22.u()))
            // 录音态文案：随拖动方向变（正常聆听 / 进入确认模式 / 取消录音）
            val label = when (state.dragMode) {
                VoiceDrag.Up -> t("voice.dragConfirm", state.lang)
                VoiceDrag.Down -> t("voice.dragCancel", state.lang)
                VoiceDrag.None -> t("voice.listening", state.lang)
            }
            Text(
                label,
                color = when (state.dragMode) {
                    VoiceDrag.Up -> p.accent2
                    VoiceDrag.Down -> p.accent
                    VoiceDrag.None -> p.text
                },
                fontSize = 15.sp,
                fontWeight = if (state.dragMode == VoiceDrag.None) FontWeight.Normal else FontWeight.Medium,
            )
        }
    }
}

/** 录音时顶部的「上滑确认 · 下滑取消」提示条。 */
@Composable
private fun GestureHint(state: AppState) {
    val p = LocalPalette.current
    Row(
        Modifier
            .clip(RoundedCornerShape(20.u()))
            .background(p.control.copy(alpha = 0.9f))
            .padding(horizontal = 16.u(), vertical = 8.u()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.u()),
    ) {
        Icon(
            if (state.dragMode == VoiceDrag.Down) Ic.arrowDown else Ic.arrowUp,
            contentDescription = null,
            tint = when (state.dragMode) {
                VoiceDrag.Up -> p.accent2
                VoiceDrag.Down -> p.accent
                VoiceDrag.None -> p.muted
            },
            modifier = Modifier.size(14.u()),
        )
        Text(t("voice.hint", state.lang), color = p.muted, fontSize = 12.sp)
    }
}

/**
 * 待确认对话框：屏幕居中显示 ASR 文本，下方两个 60px 直径按钮（叉=取消，勾=发送）。
 * 遮罩保留，呼吸动画与波形已关闭。
 */
@Composable
private fun ConfirmDialog(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    val dark = LocalDark.current
    val text = state.confirmText
    Box(
        Modifier.fillMaxSize()
            .background(if (dark) Color.Black.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.u()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                t("voice.confirmTitle", state.lang),
                color = p.muted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.u()))
            // 文本框
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.u()))
                    .background(p.surface)
                    .padding(20.u()),
                contentAlignment = Alignment.Center,
            ) {
                if (text == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = p.accent,
                            strokeWidth = 2.u(),
                            modifier = Modifier.size(16.u()),
                        )
                        Spacer(Modifier.width(10.u()))
                        Text(t("voice.parsing", state.lang), color = p.muted, fontSize = 14.sp)
                    }
                } else {
                    Text(text, color = p.text, fontSize = 16.sp, lineHeight = 24.sp)
                }
            }
            Spacer(Modifier.height(28.u()))
            // 叉 / 勾 两个 60px 直径按钮
            Row(
                horizontalArrangement = Arrangement.spacedBy(40.u()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleAction(
                    icon = Ic.close,
                    tint = p.muted,
                    bg = p.control,
                    enabled = text != null,
                ) {
                    state.closeConfirm()
                }
                CircleAction(
                    icon = Ic.check,
                    tint = p.onAccent,
                    bg = p.accent,
                    enabled = text != null,
                ) {
                    val content = state.confirmText
                    state.closeConfirm()
                    if (content != null) scope.launch { state.send(content) }
                }
            }
        }
    }
}

/** 确认框里的圆形按钮，直径 60px。 */
@Composable
private fun CircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    bg: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(60.u())
            .clip(CircleShape)
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(26.u()),
        )
    }
}

@Composable
private fun SessionDrawer(state: AppState, statusPad: Dp) {
    val p = LocalPalette.current
    val w: Dp = (LocalU.current * 332f).dp      // 85% × 390
    var deleting by remember { mutableStateOf<Session?>(null) }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.drawer,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(160)),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { state.drawer = false })
        }
        AnimatedVisibility(
            visible = state.drawer,
            enter = slideInHorizontally(tween(260), initialOffsetX = { it }),
            exit = slideOutHorizontally(tween(200), targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Column(
                Modifier.width(w).fillMaxHeight().background(p.bg)
                    .padding(top = statusPad + 24.u(), start = 20.u(), end = 20.u(), bottom = 24.u()),
            ) {
            Box(
                Modifier.fillMaxWidth().height(44.u()).clip(RoundedCornerShape(8.u()))
                    .background(p.accent).clickable { state.newSession() },
                contentAlignment = Alignment.Center,
            ) {
                Text(t("chat.newSession", state.lang), color = p.onAccent, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(12.u()))
            if (state.sessions.isEmpty()) {
                Text(t("chat.sessionsEmpty", state.lang), color = p.muted, fontSize = 13.sp)
            } else {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.u()),
                ) {
                    state.sessions.forEach { s ->
                        SessionCard(
                            s, s.id == state.sessionId, state.lang,
                            onClick = { state.pick(s.id) },
                            onDelete = { deleting = s },
                        )
                    }
                }
            }
            }
        }
    }
    deleting?.let { s ->
        ConfirmDialogBox(
            title = t("chat.deleteConfirmTitle", state.lang),
            body = t("chat.deleteConfirmBody", state.lang),
            confirmText = t("chat.delete", state.lang),
            lang = state.lang,
            onDismiss = { deleting = null },
            onConfirm = {
                state.deleteSession(s.id)
                state.toast = t("chat.sessionDeleted", state.lang)
                deleting = null
            },
        )
    }
}

@Composable
private fun SessionCard(
    s: Session,
    active: Boolean,
    lang: Lang,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth()
            .then(if (active) Modifier.border(1.u(), p.accent, RoundedCornerShape(12.u())) else Modifier)
            .clip(RoundedCornerShape(12.u())).background(p.control)
            .clickable(onClick = onClick).padding(12.u()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                s.id, color = p.muted, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Text(
                t("chat.delete", lang), color = p.accentText, fontSize = 11.sp,
                modifier = Modifier.clickable(onClick = onDelete)
                    .padding(start = 10.u(), top = 2.u(), bottom = 2.u()),
            )
        }
        Spacer(Modifier.height(4.u()))
        Text(s.preview.ifBlank { "—" }, color = p.text, fontSize = 13.sp, maxLines = 2)
        Spacer(Modifier.height(6.u()))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fmtFull(s.updatedAt), color = p.muted, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
            if (s.ctx > 0) {
                Stat(Ic.ctx, t("chat.ctx", lang), fmtCtx(s.ctx), 10.5.sp)
                Spacer(Modifier.width(6.u()))
            }
            Stat(Ic.disk, t("chat.disk", lang), fmtSize(s.bytes), 10.5.sp)
        }
    }
}

@Composable
private fun BusyPanel(text: String) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(RoundedCornerShape(12.u())).background(p.surface).padding(20.u()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(color = p.accent, strokeWidth = 2.u(), modifier = Modifier.size(18.u()))
            Spacer(Modifier.width(12.u()))
            Text(text, color = p.text, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Toast(text: String, state: AppState, navPad: Dp) {
    val p = LocalPalette.current
    LaunchedEffect(text) {
        delay(3200)
        if (state.toast == text) state.toast = null
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Text(
            text,
            color = p.text,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 120.u() + navPad)
                .clip(RoundedCornerShape(8.u())).background(p.control).padding(horizontal = 14.u(), vertical = 10.u()),
        )
    }
}

/**
 * 本地 Paraformer 只加载一次，模型加载放 IO 线程。
 *
 * 模型不再在 assets 里（首次启动下载到 filesDir/paraformer/）→ **模型没下完时
 * `run()` 抛 Asr.ModelNotReady**，上层据此提示"模型还在下载"。
 */
class AsrRunner(private val ctx: Context) {
    private var asr: Asr? = null

    suspend fun run(wav: ByteArray): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val a = asr ?: Asr(ctx.applicationContext).also { asr = it }
        val text = a.decode(wav)
        // 标点：模型已下载且没被禁用才用；不满足就释放引擎（不占内存），原样返回
        if (!ModelDownloader.punctReady(ctx) || Prefs.punctDisabled(ctx)) {
            Punctuator.release()
            text
        } else {
            Punctuator.add(ctx.applicationContext, text)
        }
    }
}

/**
 * 标点引擎（offlinePunctuation）的进程内单例：管加载 / 释放 / 推理。
 * 禁用或删除标点模型时调 [release] 把模型从内存卸载；启用时再 [load] 回来。
 * 出任何错都退回原文（宁可没标点，不能发不出去）。
 */
object Punctuator {
    private var engine: com.k2fsa.sherpa.onnx.OfflinePunctuation? = null

    /** 引擎当前是否在内存里 */
    @Volatile
    var loaded = false
        private set

    /** 确保引擎已加载（幂等）；模型没下载或加载失败返回 null。 */
    @Synchronized
    fun load(ctx: Context): com.k2fsa.sherpa.onnx.OfflinePunctuation? {
        engine?.let { return it }
        if (!ModelDownloader.punctReady(ctx)) return null
        return try {
            com.k2fsa.sherpa.onnx.OfflinePunctuation(
                null,
                com.k2fsa.sherpa.onnx.OfflinePunctuationConfig(
                    com.k2fsa.sherpa.onnx.OfflinePunctuationModelConfig(
                        ctTransformer = java.io.File(ModelDownloader.punctDir(ctx), "model.int8.onnx").absolutePath,
                        numThreads = 2,
                        debug = false,
                        provider = "cpu",
                    ),
                ),
            ).also {
                engine = it
                loaded = true
            }
        } catch (t: Throwable) {
            android.util.Log.w("Punctuator", "load failed: $t")
            null
        }
    }

    /** 从内存卸载（禁用 / 删除 / 模型不在时调）。没加载过是空操作。 */
    @Synchronized
    fun release() {
        try {
            engine?.release()
        } catch (_: Throwable) {
        }
        engine = null
        loaded = false
    }

    /** 给文本加标点；引擎不在就先加载，失败/异常原样返回。 */
    @Synchronized
    fun add(ctx: Context, text: String): String {
        if (text.isBlank()) return text
        val e = load(ctx) ?: return text
        return try {
            e.addPunctuation(text)
        } catch (t: Throwable) {
            android.util.Log.w("Punctuator", "add failed: $t")
            text
        }
    }
}

/** 附件缩略图一行：图片缩略图 / 文件图标 + 文件名 + 大小 + 删除 */
@Composable
private fun AttachmentRow(a: AppState.Attachment, lang: Lang, onRemove: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.u(), vertical = 3.u()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (a.kind == "image") {
            val bmp = remember(a.path) { android.graphics.BitmapFactory.decodeFile(a.path) }
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(), contentDescription = a.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.u()).clip(RoundedCornerShape(8.u())),
                )
            }
        } else {
            Text(
                FileGlyph.of(a.name).toString(), color = p.muted, fontSize = 20.sp,
                fontFamily = FileGlyph.family, maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.u()))
        Text(
            a.name, color = p.text, fontSize = 12.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Text(fmtSizeShort(a.size), color = p.muted, fontSize = 11.sp)
        Spacer(Modifier.width(8.u()))
        Box(
            Modifier.size(28.u()).clip(CircleShape).clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Ic.close, contentDescription = null, tint = p.muted, modifier = Modifier.size(14.u()))
        }
    }
}

private fun fmtSizeShort(n: Long): String = when {
    n >= 1024 * 1024 -> String.format(Locale.getDefault(), "%.1fMB", n / 1048576.0)
    n >= 1024 -> "${n / 1024}KB"
    else -> "${n}B"
}

/** 附件按钮（文字输入面板上方一排） */
@Composable
private fun AttachBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.height(32.u()).clip(RoundedCornerShape(8.u())).background(p.control)
            .clickable(onClick = onClick).padding(horizontal = 10.u()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(16.u()))
        Spacer(Modifier.width(4.u()))
        Text(label, color = p.accent, fontSize = 12.sp)
    }
}

/** 用户消息 attach 列（JSON 数组 [{"n":文件名,"p":本地副本路径,"b":字节}]）→ [(文件名, 本地副本路径)] */
internal fun attachItemsFrom(json: String): List<Pair<String, String>> = try {
    if (json.isBlank()) emptyList() else {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optString("n")
            if (n.isBlank()) null else n to o.optString("p")
        }
    }
} catch (_: Throwable) { emptyList() }

internal fun attachFilesFrom(json: String): List<String> = attachItemsFrom(json).map { it.first }

/**
 * 手机卡信号格数（0..4）：取当前激活的数据卡（默认数据订阅）；
 * 分辨不出当前数据卡时默认卡1（slot 0）。无权限 / 无卡 / 读失败 = 0。
 */
private fun cellSignalLevel(ctx: Context): Int = try {
    if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_PHONE_STATE)
        != PackageManager.PERMISSION_GRANTED
    ) 0 else {
        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
        val sm = ctx.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as android.telephony.SubscriptionManager
        var sub = android.telephony.SubscriptionManager.getDefaultDataSubscriptionId()
        if (!android.telephony.SubscriptionManager.isValidSubscriptionId(sub)) {
            val list = sm.activeSubscriptionInfoList.orEmpty()
            sub = (list.firstOrNull { it.simSlotIndex == 0 } ?: list.firstOrNull())?.subscriptionId
                ?: android.telephony.SubscriptionManager.getDefaultSubscriptionId()
        }
        val t = if (android.telephony.SubscriptionManager.isValidSubscriptionId(sub)) {
            tm.createForSubscriptionId(sub)
        } else tm
        t.signalStrength?.level?.coerceIn(0, 4) ?: 0
    }
} catch (_: Throwable) { 0 }
