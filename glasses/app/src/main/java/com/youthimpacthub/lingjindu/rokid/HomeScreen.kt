package com.youthimpacthub.lingjindu.rokid

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * 眼镜端 home 页（默认页）。
 *
 * 显示规格：480×640 单绿 Micro LED，密度 240dpi → 1dp = 1.5px。
 * 下面的尺寸都按「真机 px」写，括注里给出 dp（= px × 2/3）。
 * 安全区：上下各 50px（33dp）不放任何内容。
 * 设计真源：glasses/project-ai-md/Design.md
 */
private val Green = Color(0xFF8CFFB0)      // 亮绿：主文字
private val GreenDim = Color(0xFF3E6B4C)   // 次级文字
private val GreenLabel = Color(0xFF3F6B52) // 小标签
private val GreenLine = Color(0xFF2C4A37)  // 分割线
private val GreenBorder = Color(0xFF4A7A5E) // 用户消息框描边（2026-12-14：原为白框，蒋老师要求调暗）

/** 目前是占位数据；接上手机通讯后由 Link/会话层填充 */
data class HomeUiState(
    val phoneConnected: Boolean = true,
    val glassesVersion: String = "0.2.0",
    val phoneVersion: String = "0.1.0",
    val agentName: String = "xiaokuku",
    val lastAnswer: String = "明天多云转小雨，12~19℃，傍晚开始降雨，记得带伞。",
    val lastQuestion: String = "北京明天天气怎么样？",
    val lastAt: String = "3 分钟前",
    /** 录制状态 / 报错提示（"需连接手机并激活智能体" 等），空 = 不显示 */
    val notice: String = "",
)

@Composable
fun HomeScreen(state: HomeUiState = HomeUiState()) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)   // 黑 = 不发光 = 透明
            // 安全区：顶 50px（33dp）、底 100px（67dp）
            .padding(start = 18.dp, end = 18.dp, top = 33.dp, bottom = 67.dp),
    ) {
        Text(
            "灵津渡",
            color = Green,
            fontSize = 26.sp,          // 40px
            fontWeight = FontWeight.Bold,
            letterSpacing = 4.sp,     // 0.16em
        )
        Spacer(Modifier.height(6.dp)) // 10px
        Row(verticalAlignment = Alignment.Bottom) {
            Text("手机 ", color = GreenDim, fontSize = 13.sp)      // 20px
            Text(
                if (state.phoneConnected) "已连接" else "未连接",
                color = if (state.phoneConnected) Green else GreenDim,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            Text(                                   // 同行右侧：双端版本号
                "眼镜 ${state.glassesVersion} · 手机 ${state.phoneVersion}",
                color = GreenLabel,
                fontSize = 10.sp,                  // 16px
            )
        }
        HorizontalDivider(color = GreenLine, thickness = 1.dp) // 1px
        Spacer(Modifier.height(10.dp))              // 14px

        Text("当前 AGENT", color = GreenLabel, fontSize = 10.sp) // 16px
        Text(
            state.agentName.ifBlank { "未激活智能体" },
            color = if (state.agentName.isBlank()) GreenDim else Green,
            fontSize = 17.sp,                                    // 25px
        )
        Spacer(Modifier.height(10.dp))
        Text("最后对话", color = GreenLabel, fontSize = 10.sp)
        Text(
            state.lastAnswer,
            color = Green,
            fontSize = 15.sp,                      // 23px
            lineHeight = 21.sp,                   // 31px
            maxLines = 2,                         // 最多 2 行
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (state.lastQuestion.isBlank()) "${state.lastAt} · 还没有提问"
            else "${state.lastAt} · 问：${state.lastQuestion}",
            color = GreenDim,
            fontSize = 11.sp,                      // 17px
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.weight(1f))
        if (state.notice.isNotBlank()) {                       // 录制状态 / "需连接手机并激活智能体"
            Text(
                state.notice,
                color = Green,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        HorizontalDivider(color = GreenLine, thickness = 1.dp)
        Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
            Text(
                opsLine("单击", "开始说话", "双击", "退出灵津渡"),
                color = GreenDim, fontSize = 12.sp, lineHeight = 19.sp,
            )
            Text(
                opsLine("前滑", "进入设置", "后滑", "打开对话"),
                color = GreenDim, fontSize = 12.sp, lineHeight = 19.sp,
            )
        }
    }
}

/** 一行操作说明：动作名亮绿，说明文字次级 */
private fun opsLine(k1: String, v1: String, k2: String, v2: String): AnnotatedString =
    buildAnnotatedString {
        withStyle(SpanStyle(color = Green, fontWeight = FontWeight.Bold)) { append(k1) }
        append(" $v1　　")
        withStyle(SpanStyle(color = Green, fontWeight = FontWeight.Bold)) { append(k2) }
        append(" $v2")
    }

/**
 * chat 页：手机回来的文本逐条往下堆（我说 = 右对齐，agent 说 = 左对齐）。
 *
 * 2026-12-14 视觉修订（对齐 HTML 模拟器 + Design.md）：
 *  - 顶部行 = 🤖 + agent 名（最左）+ loading 转圈（最右）；**不再显示最后通讯时间**。
 *  - 用户语音转写的指令：10dp 圆角描边框（白框、字稍暗）+ 框上方右对齐时间戳。
 *  - agent 回复：不加框，左对齐绿字。
 *  - 消息宽度上限 = 100%（100vw），左右各内缩一点防撞边。
 *  - 底部常驻说明栏：单击输入语音 · 双击回底部/返回首页 · 滑动镜腿翻页。
 *
 * 分页（2026-12-13）：一次拿 20 条。向前滑 = 往更早翻，翻到头再要一页；
 * 向后滑 = 往更新翻，翻到底停。
 */
@Composable
fun ChatScreen(
    lines: List<ChatMsg>,
    agentName: String,
    /** 当前会话上下文 token（手机端带过来）；0 = 不显示 */
    ctxTokens: Int = 0,
    notice: String = "",
    waiting: Boolean = false,
    /** 运行进度阶段（thinking / tool / replying / 空=无）与起点 elapsedRealtime */
    progressPhase: String = "",
    progressSince: Long = 0L,
    /** 滚动命令序号（每次 +1 触发一次滚动） */
    scrollCmd: Int = 0,
    /** true = 往更早翻，false = 往更新翻 */
    scrollEarlier: Boolean = true,
    /** 滚完了；atTop=true 表示已经到最顶（没有更早的了） */
    onScrollDone: (Boolean) -> Unit = {},
    /** 最近一次往前面插入了多少条（保持滚动位置用） */
    prependCount: Int = 0,
    /** 双击：已上滚 → 回到底部（true）；已在底部 → 回首页（false） */
    onAtBottomChange: (Boolean) -> Unit = {},
    /** 回到底部的命令序号（每次 +1 触发一次滚到底） */
    scrollToBottomCmd: Int = 0,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 是否停在底部（双击的语义靠它区分：回底部 vs 回首页）
    // 用 canScrollForward：为 false 就是已到内容末端，比算 lastVisibleIndex 可靠
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }

    // 把"在不在底部"告诉外面（外面双击时据此决定回底部还是回首页）。
    // 必须用 snapshotFlow：LaunchedEffect(atBottom) 在滚动动画结束后不一定被重新触发
    LaunchedEffect(Unit) {
        snapshotFlow { atBottom }.collect { onAtBottomChange(it) }
    }

    // 外面说"回到底部" → 滚到最后一条，再顶到内容末端
    LaunchedEffect(scrollToBottomCmd) {
        if (scrollToBottomCmd == 0 || lines.isEmpty()) return@LaunchedEffect
        listState.animateScrollToItem(lines.lastIndex)
        // scrollToItem 只把最后一条的**顶部**对上视口顶 ≠ 到底（长消息时会停在这条的开头）
        listState.animateScrollBy(END_NUDGE_PX)
    }

    // 每次滚动命令：往上/往下滚半屏
    LaunchedEffect(scrollCmd) {
        if (scrollCmd == 0) return@LaunchedEffect
        val half = listState.layoutInfo.viewportSize.height / 2
        if (half <= 0) return@LaunchedEffect
        if (scrollEarlier) {
            val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 0
            if (atTop) {
                onScrollDone(true)            // 到底了 → 让外面去要更早的一页
            } else {
                listState.scrollBy(-half.toFloat())
            }
        } else {
            listState.scrollBy(half.toFloat())
            onScrollDone(false)
        }
    }

    // 新消息到了 → 滚到底（最新那条在下面）。
    // 但"加载更早一页"是在前面插入，size 也变了 —— 那时不能跳到底，
    // 要保持在原来的位置（用户正在看老消息）。
    LaunchedEffect(lines.size) {
        if (lines.isEmpty()) return@LaunchedEffect
        if (prependCount > 0) {
            // 前面插了 prependCount 条 → 把视口挪回去，保持在看的那条不动
            val target = (listState.firstVisibleItemIndex + prependCount)
                .coerceIn(0, lines.size - 1)
            listState.scrollToItem(target, listState.firstVisibleItemScrollOffset)
        } else {
            listState.scrollToItem(lines.size - 1)
            listState.scrollBy(END_NUDGE_PX)      // 同上：顶到内容末端才算"在底部"
        }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black)
            // 安全区：顶 50px（33dp）、底 100px（67dp）
            // 左右不留外边距 → 消息区可以占满整屏宽（100vw）
            .padding(top = 33.dp, bottom = 67.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 🤖 智能体图标（单绿屏上 emoji 可能渲染成方框 → 见下方 AGENT_ICON 常量）
            Text(AGENT_ICON, color = Green, fontSize = 18.sp, lineHeight = 22.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                agentName.ifBlank { "灵津渡" },
                color = Green, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // 上下文 token（agent 名右侧），空会话不显示
            if (ctxTokens > 0) {
                Spacer(Modifier.width(8.dp))
                Text(
                    if (ctxTokens >= 1000) "${ctxTokens / 1000}k ctx" else "$ctxTokens ctx",
                    color = GreenDim, fontSize = 12.sp, maxLines = 1,
                )
            }
            // loading 固定在行末最右
            if (waiting) {
                Spacer(Modifier.width(8.dp))
                WaitingSpinner()
            }
        }
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = GreenLine, thickness = 1.dp)
        Spacer(Modifier.height(10.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            items(lines) { m ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp, horizontal = 4.dp),
                    horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start,
                ) {
                    if (m.mine) {
                        // 用户指令：框上方右对齐时间戳 + 圆角白框
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.End,
                        ) {
                            if (m.ts > 0) {
                                Text(
                                    fmtStamp(m.ts),
                                    color = GreenLabel,
                                    fontSize = 9.sp,
                                    modifier = Modifier.padding(end = 6.dp, bottom = 2.dp),
                                )
                            }
                            Text(
                                m.text,
                                color = GreenDim,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier
                                    // 2026-12-14 蒋老师要求：用户消息的框暗一些 → 白框改暗绿描边
                                    .border(1.dp, GreenBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else {
                        Text(
                            m.text,
                            color = Green,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            if (progressPhase.isNotBlank()) {
                item(key = "progress") {
                    var tick by remember(progressPhase, progressSince) {
                        mutableStateOf(android.os.SystemClock.elapsedRealtime())
                    }
                    if (progressPhase == "thinking") {
                        LaunchedEffect(progressPhase, progressSince) {
                            while (true) {
                                tick = android.os.SystemClock.elapsedRealtime()
                                delay(250)
                            }
                        }
                    }
                    val text = when (progressPhase) {
                        "thinking" -> "思考中…… ${((tick - progressSince).coerceAtLeast(0) / 1000)}s"
                        "tool" -> "调用工具"
                        "replying" -> "正在回复…"
                        else -> ""
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Text(
                            text, color = GreenDim, fontSize = 15.sp, lineHeight = 21.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (notice.isNotBlank()) {
            Text(notice, color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp))
        }
        HorizontalDivider(color = GreenLine, thickness = 1.dp)
        Text(
            "单击输入语音 · 双击回底部/返回首页 · 滑动镜腿翻页",
            color = GreenDim, fontSize = 12.sp,
            modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 4.dp),
        )
    }
}

/**
 * 智能体图标。
 *
 * 单绿 Micro LED 上 emoji 可能渲染成方框（跟中文字形缺字是同一类问题）。
 * 真机确认能显示就用 🤖；出现方框就把它换成 "AI"（纯 ASCII 一定有字形）。
 */
private const val AGENT_ICON = "🤖"

/** 滚到"到底"的补推像素：scrollToItem 只把最后一条顶部对上视口顶，LazyList 会自行夹在内容末端。 */
private const val END_NUDGE_PX = 20000f

/** 时间戳格式 yyyy.mm.dd hh:mm:ss */
private fun fmtStamp(ts: Long): String {
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = ts
    fun p(n: Int) = n.toString().padStart(2, '0')
    return "%04d.%02d.%02d %02d:%02d:%02d".format(
        cal.get(java.util.Calendar.YEAR),
        cal.get(java.util.Calendar.MONTH) + 1,
        cal.get(java.util.Calendar.DAY_OF_MONTH),
        cal.get(java.util.Calendar.HOUR_OF_DAY),
        cal.get(java.util.Calendar.MINUTE),
        cal.get(java.util.Calendar.SECOND),
    )
}

/**
 * 设置页：5 个选项 + 底部手机端 App 版本号。
 *
 * 交互（照 HTML 模拟器的手势词汇）：
 *  - 主列表：滑动移动选中项；单击进入该项；双击回 home。
 *  - 子页（当前智能体 / 自动停录 / 清除配对 / 选择会话）：滑动选择；单击确认并返回上层；双击取消返回上层。
 *  - 清除配对的子页是确认框："是否取消与当前灵津渡手机端的配对？"单击确认，双击取消。
 *  - "开始新会话"单击即执行：清空 chat 页，发送的消息进新会话。
 */
data class SettingsUiState(
    val phoneVersion: String = "",
    val agentName: String = "",
    /** 手机上已注册的智能体：id → 名字 */
    val agents: List<Pair<String, String>> = emptyList(),
    val autoStop: Boolean = true,
    /** App 在前台时保持眼镜长亮（默认关 = 跟随系统息屏） */
    val keepOn: Boolean = false,
    /** "" = 主列表；"agent" / "autoStop" / "keepOn" / "unpair" / "sessions" / "pair" = 子页 */
    val sub: String = "",
    val sel: Int = 0,
    val notice: String = "",
    /** 手机端的会话摘要（设置页"选择会话"用） */
    val sessions: List<Proto.SessionBrief> = emptyList(),
    /** 当前会话 id（空 = 新会话） */
    val curSession: String = "",
    /** 已配对手机 = true：显示"清除配对"；false：显示"选择蓝牙设备配对" */
    val paired: Boolean = false,
    /** 眼镜端已配对的蓝牙设备（名字 → MAC），"选择蓝牙设备配对"子页用 */
    val btDevices: List<Pair<String, String>> = emptyList(),
)

@Composable
fun SettingsScreen(state: SettingsUiState = SettingsUiState()) {
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .padding(start = 18.dp, end = 18.dp, top = 33.dp, bottom = 67.dp),
    ) {
        Text(
            if (state.sub.isEmpty()) "设置" else when (state.sub) {
                "agent" -> "当前智能体"
                "autoStop" -> "自动停录"
                "keepOn" -> "保持长亮"
                "sessions" -> "选择会话"
                "pair" -> "选择蓝牙设备"
                else -> "清除配对"
            },
            color = Green, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp,
        )
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = GreenLine, thickness = 1.dp)
        Spacer(Modifier.height(12.dp))

        when (state.sub) {
            "" -> {
                settingsItem(0, state.sel, "开始新会话", "")
                settingsItem(1, state.sel, "选择会话", "")
                settingsItem(2, state.sel, "当前智能体", state.agentName.ifBlank { "未激活" })
                settingsItem(3, state.sel, "自动停录", if (state.autoStop) "开" else "关")
                settingsItem(4, state.sel, "保持长亮", if (state.keepOn) "开" else "关")
                // 已配对 → 清除配对；未配对 → 选蓝牙设备主动配对
                if (state.paired) {
                    settingsItem(5, state.sel, "清除配对", "")
                } else {
                    settingsItem(5, state.sel, "选择蓝牙设备配对", "")
                }
            }
            "pair" -> {
                if (state.btDevices.isEmpty()) {
                    Text("没有已配对的蓝牙设备", color = GreenDim, fontSize = 14.sp)
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(state.btDevices.size) { i ->
                            val (name, addr) = state.btDevices[i]
                            settingsItem(i, state.sel, name, addr.takeLast(5))
                        }
                    }
                }
            }
            "agent" -> {
                if (state.agents.isEmpty()) {
                    Text("手机上没有已注册的智能体", color = GreenDim, fontSize = 14.sp)
                }
                state.agents.forEachIndexed { i, (_, name) ->
                    settingsItem(i, state.sel, name, if (name == state.agentName) "当前" else "")
                }
            }
            "autoStop" -> {
                settingsItem(0, state.sel, "开", "2 秒无语音自动停")
                settingsItem(1, state.sel, "关", "一直录音，手动停")
            }
            "keepOn" -> {
                settingsItem(0, state.sel, "开", "App 在前台时常亮")
                settingsItem(1, state.sel, "关", "跟随系统息屏时间")
            }
            "sessions" -> {
                if (state.sessions.isEmpty()) {
                    Text("手机上还没有会话记录", color = GreenDim, fontSize = 14.sp)
                } else {
                    // 会话多于一屏 → 可滚动（列表项不能挤出屏幕）
                    LazyColumn(Modifier.weight(1f)) {
                        items(state.sessions.size) { i ->
                            val s = state.sessions[i]
                            sessionItem(i, state.sel, s, s.id == state.curSession)
                        }
                    }
                }
            }
            else -> {
                Text(
                    "是否取消与当前灵津渡的配对？",
                    color = Green, fontSize = 16.sp, lineHeight = 24.sp,
                )
            }
        }

        // 会话列表 / 蓝牙设备列表自己占满剩余空间 → 这里不再抢一份 weight
        if (state.sub != "sessions" && state.sub != "pair") Spacer(Modifier.weight(1f))
        if (state.notice.isNotBlank()) {
            Text(state.notice, color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp))
        }
        HorizontalDivider(color = GreenLine, thickness = 1.dp)
        Text(
            "手机端 v${state.phoneVersion.ifBlank { "—" }}",
            color = GreenLabel, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            when (state.sub) {
                "" -> "滑动选择 · 单击进入 · 双击返回首页"
                "unpair" -> "单击确认 · 双击取消"
                "sessions" -> "滑动选择 · 单击切换会话 · 双击返回"
                "pair" -> "滑动选择 · 单击发起配对 · 双击返回"
                else -> "滑动选择 · 单击确认 · 双击返回"
            },
            color = GreenDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * 会话列表的一行（两行）：
 *  上行 = 最后一条发给 agent 的指令；下行左 = 最后发送时间，右 = 共 x 条对话。
 *  选中项反白（亮绿底 + 黑字）。
 */
@Composable
private fun sessionItem(index: Int, sel: Int, s: Proto.SessionBrief, current: Boolean) {
    val on = index == sel
    val fg = if (on) Color.Black else Green
    val dim = if (on) Color.Black else GreenDim
    val label = if (on) Color.Black else GreenLabel
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (on) Green else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Text(
            s.last.ifBlank { "（空会话）" },
            color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (s.ts > 0) fmtStamp(s.ts) else "",
                color = label, fontSize = 9.sp,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                fmtCtxVol(s.ctx) + " · 共${s.count}条对话",
                color = dim, fontSize = 10.sp, maxLines = 1,
            )
        }
    }
}

/** 上下文 token 紧凑显示（会话列表用）：0 显示 0 ctx。 */
private fun fmtCtxVol(n: Int): String = if (n >= 1000) "${n / 1000}k ctx" else "$n ctx"

/** 设置页的一行：标签 + 值；选中项反白（亮绿底 + 黑字，单绿屏上唯一的高对比强调）。 */
@Composable
private fun settingsItem(index: Int, sel: Int, label: String, value: String) {
    val on = index == sel
    val fg = if (on) Color.Black else Green
    val dim = if (on) Color.Black else GreenDim
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (on) Green else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        if (value.isNotBlank()) {
            Text(value, color = dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 等待手机/LLM 的转圈（绿屏只有描边，用旋转的弧线表示） */
@Composable
private fun WaitingSpinner() {
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "angle",
    )
    Canvas(Modifier.size(16.dp)) {
        drawArc(
            color = Green,
            startAngle = angle,
            sweepAngle = 100f,
            useCenter = false,
            style = Stroke(width = 2.dp.toPx()),
        )
    }
}
