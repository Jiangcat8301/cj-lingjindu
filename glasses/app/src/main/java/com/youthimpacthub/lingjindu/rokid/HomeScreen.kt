package com.youthimpacthub.lingjindu.rokid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * 眼镜端 home 页（默认页）。
 *
 * 显示规格：480×640 单绿 Micro LED，密度 240dpi → 1dp = 1.5px。
 * 下面的尺寸都按「真机 px」写，括注里给出 dp（= px × 2/3）。
 * 安全区：上 30px（20dp）、下 80px（53dp）不放任何内容。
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
    /** 当前激活智能体指定的模型（空 = 智能体默认） */
    val model: String = "",
    /** 手机卡信号格数（0..4，手机推送；0 = 无信号/未获得） */
    val signalLevel: Int = 0,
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
            // 安全区：顶 30px（20dp）、底 80px（53dp）
            .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 53.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "灵津渡",
                color = Green,
                fontSize = 26.sp,          // 40px
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,     // 0.16em
                lineHeight = 27.sp,
            )
            Spacer(Modifier.weight(1f))
            // 日期/时间两行的高度 = 右侧图标列的高度：电池顶对齐日期顶、信号柱底对齐时间底
            Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
                HomeClock()
                Spacer(Modifier.width(6.dp))
                Column(Modifier.fillMaxHeight().padding(top = 2.dp, bottom = 4.5.dp)) {
                    BatteryIcon()
                    Spacer(Modifier.height(2.dp))
                    SignalBars(state.signalLevel, Modifier.weight(1f))
                }
            }
        }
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
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {     // 当前使用模型（纯文字）
            Text("当前使用模型", color = GreenLabel, fontSize = 10.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                state.model.ifBlank { "智能体默认" },
                color = if (state.model.isBlank()) GreenDim else Green,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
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
        Spacer(Modifier.height(10.dp))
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
                opsLine("单击", "进入对话", "双击", "退出灵津渡"),
                color = GreenDim, fontSize = 12.sp, lineHeight = 19.sp,
            )
            Text(
                opsLine("前滑", "进入设置", "后滑", "打开小工具"),
                color = GreenDim, fontSize = 12.sp, lineHeight = 19.sp,
            )
        }
    }
}

/** home 标题右侧时钟：上=日期 yyyy.mm.dd (星期几) 小字，下=时间 HH:mm 稍大，右对齐；每秒刷新 */
@Composable
private fun HomeClock() {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L - System.currentTimeMillis() % 1000L)
            now = LocalDateTime.now()
        }
    }
    val date = remember(now.toLocalDate()) {
        now.format(DateTimeFormatter.ofPattern("yyyy.MM.dd (EEEE)", Locale.SIMPLIFIED_CHINESE))
    }
    Column(horizontalAlignment = Alignment.End) {
        Text(date, color = GreenDim, fontSize = 10.sp, lineHeight = 10.sp, maxLines = 1)
        Spacer(Modifier.height(1.dp))
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            color = Green,
            fontSize = 16.sp,
            lineHeight = 16.sp,
        )
    }
}

/** 右上角横放电池图标：按电量百分比填充（本机 BatteryManager，事件驱动 + 30s 兜底）；正极小凸点在左 */
@Composable
private fun BatteryIcon() {
    val ctx = LocalContext.current
    var pct by remember { mutableIntStateOf(readBattery(ctx).first) }
    var charging by remember { mutableStateOf(readBattery(ctx).second) }
    // 插拔电源 / 电量变化即时刷新（Rokid 上 EXTRA_PLUGGED 可能恒为 0，靠 status 判定）
    DisposableEffect(ctx) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val (p, ch) = readBattery(c)
                pct = p
                charging = ch
            }
        }
        ContextCompat.registerReceiver(ctx, r, IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { try { ctx.unregisterReceiver(r) } catch (_: Throwable) {} }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val (p, ch) = readBattery(ctx)
            pct = p
            charging = ch
            delay(30000L)      // 兜底轮询
        }
    }
    Canvas(Modifier.width(24.dp).height(12.dp)) {
        val stroke = 1.2.dp.toPx()
        val capW = size.width * 0.08f
        val bodyX = capW + 1.5.dp.toPx()
        val bodyW = size.width - bodyX
        val capH = size.height * 0.44f
        // 正极小凸点（在左边）
        drawRect(
            color = Green,
            topLeft = Offset(0f, (size.height - capH) / 2),
            size = Size(capW, capH),
        )
        drawRoundRect(
            color = Green, topLeft = Offset(bodyX, 0f), size = Size(bodyW, size.height),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()), style = Stroke(stroke),
        )
        val pad = stroke + 1.2.dp.toPx()
        val innerW = (bodyW - pad * 2) * (pct.coerceIn(0, 100) / 100f)
        if (innerW > 0f) {
            drawRect(
                color = Green.copy(alpha = if (charging) 0.35f else 1f),
                topLeft = Offset(bodyX + pad, pad),
                size = Size(innerW, size.height - pad * 2),
            )
        }
        if (charging) {
            // 接上电源：电池里画一个闪电（亮绿，压在变暗的电量条上）
            val ih = size.height - pad * 2
            val cx = bodyX + bodyW / 2f
            val cy = size.height / 2f
            val bh = ih * 0.95f
            val bw = bh * 0.55f
            val pts = floatArrayOf(
                0.12f, -0.5f, -0.46f, 0.06f, -0.04f, 0.06f,
                -0.14f, 0.5f, 0.46f, -0.06f, 0.04f, -0.06f,
            )
            val path = Path().apply {
                moveTo(cx + pts[0] * bw, cy + pts[1] * bh)
                lineTo(cx + pts[2] * bw, cy + pts[3] * bh)
                lineTo(cx + pts[4] * bw, cy + pts[5] * bh)
                lineTo(cx + pts[6] * bw, cy + pts[7] * bh)
                lineTo(cx + pts[8] * bw, cy + pts[9] * bh)
                lineTo(cx + pts[10] * bw, cy + pts[11] * bh)
                close()
            }
            drawPath(path, Green)
        }
    }
}

/** 电池下方信号柱：4 根竖柱从左到右由矮到高，总宽 24dp 与电池一致；点亮格数 = 手机推送的手机卡信号（0..4） */
@Composable
private fun SignalBars(level: Int, modifier: Modifier = Modifier) {
    val bars = level.coerceIn(0, 4)
    Canvas(modifier.width(24.dp)) {
        val gap = 2.dp.toPx()
        val barW = (size.width - gap * 3) / 4
        val hUnit = size.height / 4
        for (i in 0 until 4) {
            val h = hUnit * (i + 1)
            drawRect(
                color = if (i < bars) Green else GreenDim,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
            )
        }
    }
}

/** 电量 + 充电态（sticky ACTION_BATTERY_CHANGED 一手数据）：plugged != 0 或 status == CHARGING(2)/FULL(5) */
private fun readBattery(ctx: Context): Pair<Int, Boolean> = try {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    if (i == null) {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100) to false
    } else {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        }
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        pct to (plugged || status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL)
    }
} catch (_: Throwable) { 0 to false }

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
    /** 删除消息的序号：行数变少时不能当成"新消息"把视口拽到底 */
    delTick: Int = 0,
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
    var lastDel by remember { mutableStateOf(delTick) }
    LaunchedEffect(lines.size, delTick) {
        // 删除导致的条数变化：不滚（保持视口锚定，items 用 id 作 key 会自动校正）
        if (delTick != lastDel) { lastDel = delTick; return@LaunchedEffect }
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
            // 安全区：顶 30px（20dp）、底 80px（53dp）
            // 左右不留外边距 → 消息区可以占满整屏宽（100vw）
            .padding(top = 20.dp, bottom = 53.dp),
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
            items(lines, key = { "${it.id}_${it.ts}" }) { m ->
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
                            if (m.img.isNotBlank()) {
                                val ctx = LocalContext.current
                                val bmp = remember(m.img) {
                                    android.graphics.BitmapFactory.decodeFile(History.imgFile(ctx, m.img).absolutePath)
                                }
                                if (bmp != null) {
                                    // 手机生成的白底 + alpha=亮度 PNG → tint 绿色后 alpha 当亮度 = 单绿灰度图（高 ≤100px）
                                    Box(contentAlignment = Alignment.Center) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = null,
                                            colorFilter = ColorFilter.tint(Green),
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .border(1.dp, GreenBorder, RoundedCornerShape(10.dp))
                                                .padding(2.dp)
                                                .heightIn(max = 66.dp)
                                                .widthIn(max = 120.dp),
                                        )
                                        if (m.kind == "video") {
                                            // 视频：缩略图上叠一个「播放」图标
                                            Canvas(Modifier.size(30.dp)) {
                                                drawCircle(Color.Black.copy(alpha = 0.6f), radius = size.minDimension / 2f)
                                                drawCircle(Green, radius = size.minDimension / 2f, style = Stroke(1.5.dp.toPx()))
                                                val path = Path().apply {
                                                    moveTo(size.width * 0.40f, size.height * 0.30f)
                                                    lineTo(size.width * 0.40f, size.height * 0.70f)
                                                    lineTo(size.width * 0.72f, size.height * 0.50f)
                                                    close()
                                                }
                                                drawPath(path, Green)
                                            }
                                        }
                                    }
                                }
                                val ft = faceText(m.face)
                                if (ft.isNotBlank()) {
                                    val hit = m.face.startsWith("face.match|")
                                    Text(
                                        ft,
                                        color = if (hit) Green else GreenDim,
                                        fontSize = if (hit) 13.sp else 11.sp,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.padding(top = 3.dp, end = 4.dp),
                                    )
                                }
                            }
                            if (m.files.isNotEmpty()) {
                                // 非图片附件：一行一个「格式图标 文件名」，文件名超长省略
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.padding(top = 3.dp),
                                ) {
                                    m.files.forEach { name ->
                                        Row(
                                            Modifier.padding(vertical = 2.dp)
                                                .widthIn(max = 180.dp)
                                                .border(1.dp, GreenBorder, RoundedCornerShape(10.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                FileGlyph.of(name).toString(),
                                                color = Green, fontSize = 15.sp,
                                                fontFamily = FileGlyph.family, maxLines = 1,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                name, color = GreenDim, fontSize = 13.sp, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                        }
                                    }
                                }
                            }
                            if (m.text.isNotBlank() && !(m.img.isNotBlank() && m.text == "[图片]")) {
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
                        }
                    } else {
                        Column {
                            if (m.dur > 0) {
                                Text(
                                    "请求耗时 ${(m.dur / 1000).coerceAtLeast(1)}s",
                                    color = GreenDim, fontSize = 11.sp,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                )
                            }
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
    /** 当前激活智能体指定的模型（空 = 智能体默认） */
    val model: String = "",
    /** 当前激活智能体的模型清单（手机同步） */
    val models: List<String> = emptyList(),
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
            .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 53.dp),
    ) {
        Text(
            if (state.sub.isEmpty()) "设置" else when (state.sub) {
                "agent" -> "当前智能体"
                "model" -> "当前模型"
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
                settingsItem(3, state.sel, "当前模型", state.model.ifBlank { "智能体默认" })
                settingsItem(4, state.sel, "自动停录", if (state.autoStop) "开" else "关")
                settingsItem(5, state.sel, "保持长亮", if (state.keepOn) "开" else "关")
                // 已配对 → 清除配对；未配对 → 选蓝牙设备主动配对
                if (state.paired) {
                    settingsItem(6, state.sel, "清除配对", "")
                } else {
                    settingsItem(6, state.sel, "选择蓝牙设备配对", "")
                }
            }
            "model" -> {
                if (state.models.isEmpty()) {
                    Text("正在获取模型列表…", color = GreenDim, fontSize = 14.sp)
                } else {
                    val listState = rememberLazyListState()
                    // 镜腿一项项滑：选中项移到屏外就跟着滚（让它落在第 4 行附近）
                    LaunchedEffect(state.sel) {
                        if (state.sel >= 0) listState.animateScrollToItem((state.sel - 3).coerceAtLeast(0))
                    }
                    LazyColumn(Modifier.weight(1f), state = listState) {
                        items(state.models.size + 1) { i ->
                            if (i == 0) {
                                modelItem(0, state.sel, "智能体默认", state.model.isBlank())
                            } else {
                                val name = state.models[i - 1]
                                modelItem(i, state.sel, name, name == state.model)
                            }
                        }
                    }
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

        // 会话列表 / 蓝牙设备列表 / 模型列表自己占满剩余空间 → 这里不再抢一份 weight
        if (state.sub != "sessions" && state.sub != "pair" && state.sub != "model") Spacer(Modifier.weight(1f))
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

/**
 * 模型列表的一行：选中反白，当前用着的标「当前」。
 * 选中项名字太长时横向滚动看全名（未确认前）：滚到末尾 → 停 2s → 回起点重滚。
 */
@Composable
private fun modelItem(index: Int, sel: Int, name: String, current: Boolean) {
    val on = index == sel
    val fg = if (on) Color.Black else Green
    val dim = if (on) Color.Black else GreenLabel
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (on) Green else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MarqueeText(name, fg, 15.sp, on, Modifier.weight(1f))
        if (current) {
            Spacer(Modifier.width(6.dp))
            Text("当前", color = dim, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** 单行文字：active 且文字超出容器时横向滚（约 40px/s）→ 到末尾停 2s → 回起点重滚；否则静止。 */
@Composable
private fun MarqueeText(text: String, color: Color, fontSize: TextUnit, active: Boolean, modifier: Modifier = Modifier) {
    var boxW by remember { mutableStateOf(0) }
    var textW by remember(text) { mutableStateOf(0) }
    val x = remember { Animatable(0f) }
    LaunchedEffect(active, textW, boxW, text) {
        x.snapTo(0f)
        if (!active || textW <= boxW) return@LaunchedEffect
        val overflow = (textW - boxW).toFloat()
        val dur = ((overflow / 40f) * 1000f).toInt().coerceIn(400, 8000)
        while (true) {
            delay(800)
            x.animateTo(-overflow, tween(dur, easing = LinearEasing))
            delay(2000)
            x.snapTo(0f)
        }
    }
    Box(modifier.clipToBounds().onSizeChanged { boxW = it.width }) {
        Text(
            text, color = color, fontSize = fontSize, maxLines = 1, softWrap = false,
            // Text 的布局宽度被容器夹住，it.size.width 永远是容器宽 → 取文本的完整固有宽度
            onTextLayout = { textW = it.multiParagraph.intrinsics.maxIntrinsicWidth.toInt() },
            modifier = Modifier.graphicsLayer { translationX = x.value },
        )
    }
}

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

/** 小工具列表：名称 + 图标（下标与 MainActivity.toolsTap 的分支对应）。 */
val TOOLS: List<Pair<String, ImageVector>> = listOf("人脸识别或录入" to Ic.face)

/**
 * tools 页（小工具）：竖排列表，选中项固定在安全区正中，其余项按离中心的距离逐级缩小变暗（伪 3D）。
 * 前滑 = 选中项上移一行；后滑 = 下移一行；单击 = 进入；双击 = 回 home。
 */
@Composable
fun ToolsScreen(sel: Int = 0) {
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            // 安全区：顶 30px（20dp）、底 80px（53dp）
            .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 53.dp),
        contentAlignment = Alignment.Center,
    ) {
        TOOLS.forEachIndexed { i, (name, icon) ->
            val d = (i - sel).toFloat()
            val off by animateDpAsState(targetValue = 68.dp * d, label = "toolOff")
            val scale by animateFloatAsState(
                targetValue = (1f - 0.18f * abs(d)).coerceAtLeast(0.5f), label = "toolScale",
            )
            val alpha by animateFloatAsState(
                targetValue = (1f - 0.32f * abs(d)).coerceAtLeast(0.2f), label = "toolAlpha",
            )
            Row(
                Modifier
                    .offset(y = off)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon, contentDescription = null,
                    tint = if (i == sel) Green else GreenDim,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    name,
                    color = if (i == sel) Green else GreenDim,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * 提示浮层（2026-12-18 本地指令用）：覆盖在整体 UI 之上，圆角矩形卡片、居中、最宽 80vw、
 * 文字居中。3 秒自动消失；双击镜腿可提前关闭（由调用方处理双击）。
 *
 * 卡片要能装下较长文字（可用指令列表），所以高度不设上限，宽度封顶 80vw。
 */
@Composable
fun NoticeOverlay(text: String, modifier: Modifier = Modifier) {
    Box(
        // 居中区域避开安全区（顶 20dp / 底 53dp）
        modifier.fillMaxSize().padding(top = 20.dp, bottom = 53.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 256.dp)          // 屏幕 320dp 宽的 80%
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.92f))
                .border(1.dp, GreenBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                color = Green,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}


/**
 * 人脸识别拍照页：静态对焦框居中（镜片本身透明 + 不做相机预览），底部两行操作说明。
 * 单击 = 拍照并发给手机（拍完自动跳 chat 页）；双击 = 回 tools 页。
 */
@Composable
fun FaceCaptureScreen(notice: String = "") {
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .padding(top = 20.dp, bottom = 53.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 对焦框：四角括号（单绿屏只描边不填充）
        Canvas(Modifier.size(150.dp)) {
            val arm = 26.dp.toPx()
            val w = 2.dp.toPx()
            val m = w / 2
            val r = size.width - m
            val b = size.height - m
            drawLine(Green, Offset(m, arm), Offset(m, m), w)
            drawLine(Green, Offset(m, m), Offset(arm, m), w)
            drawLine(Green, Offset(r - arm, m), Offset(r, m), w)
            drawLine(Green, Offset(r, m), Offset(r, arm), w)
            drawLine(Green, Offset(m, b - arm), Offset(m, b), w)
            drawLine(Green, Offset(m, b), Offset(arm, b), w)
            drawLine(Green, Offset(r - arm, b), Offset(r, b), w)
            drawLine(Green, Offset(r, b), Offset(r, b - arm), w)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (notice.isNotBlank()) {
                Text(
                    notice, color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Text("单击拍照识别", color = GreenDim, fontSize = 12.sp, lineHeight = 18.sp)
            Text("双击返回", color = GreenDim, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

/** 手机端回传的人脸识别结果 → 眼镜 chat 缩略图下的一行文字（空串 = 不显示）。 */
private fun faceText(r: String): String = when {
    r.startsWith("face.match|") -> r.substringAfter("|")
    r == "face.unknown" -> "可在手机端录入"
    r == "face.noface" -> "未检测到人脸"
    r.startsWith("face.error") -> "识别失败"
    else -> ""
}

/** home「最后对话」用的人脸结果文案（比 chat 行短）：空结果 = 还在识别。 */
fun faceResultLine(r: String): String = when {
    r.startsWith("face.match|") -> r.substringAfter("|")
    r == "face.unknown" -> "未录入"
    r == "face.noface" -> "未检测到人脸"
    r.startsWith("face.error") -> "识别失败"
    else -> "识别中…"
}
