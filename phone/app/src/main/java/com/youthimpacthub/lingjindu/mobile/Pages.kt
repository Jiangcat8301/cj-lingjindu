package com.youthimpacthub.lingjindu.mobile

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal fun fmtFull(ts: Long): String =
    SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.getDefault()).format(Date(ts))

internal fun fmtMsg(ts: Long): String {
    val a = Calendar.getInstance().apply { timeInMillis = ts }
    val b = Calendar.getInstance()
    val sameDay = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return SimpleDateFormat(if (sameDay) "HH:mm:ss" else "yyyy.MM.dd HH:mm:ss", Locale.getDefault())
        .format(Date(ts))
}

private const val BATCH_GAP_MS = 5 * 60 * 1000L
private const val PAGE = 30        // 首屏 30 条，滚到顶再往前加 30

/** 关于页的项目地址（右侧显示、点开走系统浏览器）。 */
private const val PROJECT_URL = "https://github.com/Jiangcat8301/cj-lingjindu"
private const val PROJECT_HOST = "github.com/Jiangcat8301/cj-lingjindu"

/** 用系统浏览器打开链接；机器上没有浏览器就静默失败。 */
private fun Context.openUrl(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Throwable) {
    }
}

private sealed class ChatRow {
    abstract val key: Any
    data class MsgRow(val msg: Msg, override val key: Any, val showTime: Boolean) : ChatRow()
    data class StepRow(val step: Step, override val key: Any) : ChatRow()
    data class StreamRow(val text: String, override val key: Any) : ChatRow()
    data class DoneRow(val msgId: Long, val secs: Long, val expanded: Boolean, override val key: Any) : ChatRow()
}

@Composable
fun ChatPage(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    val msgs = state.messages
    // 只渲染最近 window 条；换会话时重置
    var window by remember(state.sessionId) { mutableIntStateOf(PAGE) }
    val listState = rememberLazyListState()
    /** 点图片放大查看的图片路径（null = 没打开） */
    var zoomPath by remember { mutableStateOf<String?>(null) }
    /** 正在为哪条图片消息录入人脸（null = 没开弹窗） */
    var enrollMsg by remember { mutableStateOf<Msg?>(null) }
    /** 正在改哪条已识别消息的人名（长按结果行触发；null = 没开弹窗） */
    var renameMsg by remember { mutableStateOf<Msg?>(null) }
    /** 已展开过程行的消息 id 集合（折叠态默认收起） */
    var expandedSteps by remember(state.sessionId) { mutableStateOf(setOf<Long>()) }

    Box(Modifier.fillMaxSize()) {
        // 模型下载进度（首次启动下载中；下完就消失）
        if (!state.modelReady || state.modelDownloading) {
            ModelProgressBar(
                downloading = state.modelDownloading,
                downloaded = state.modelDownloaded,
                total = state.modelTotal,
                error = state.modelError,
                lang = state.lang,
                onRetry = { state.ensureModel(scope) },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.u()),
            )
        }
        when {
            state.active == null -> {
                // 首用态：没有 agent，正中「添加智能体」
                Box(
                    Modifier.align(Alignment.Center).height(44.u())
                        .clip(RoundedCornerShape(8.u())).background(p.accent)
                        .clickable { state.scan = true }
                        .padding(horizontal = 22.u()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("agent.add", state.lang), color = p.onAccent, fontSize = 15.sp,
                        fontWeight = FontWeight.Medium)
                }
            }

            msgs.isEmpty() -> {
                Text(
                    t("chat.emptyHint", state.lang),
                    color = p.muted,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            else -> {
                val start = (msgs.size - window).coerceAtLeast(0)
                // 文字输入面板展开时，列表底部多让出面板增高部分（gap 20 + 输入框 + 顶 12 ≈ 178u）
                val extraBottom = if (state.composerOpen) 178.u() else 0.u()
                val rows = remember(msgs, state.steps, start, state.timeMode, state.streamText,
                    state.streamSid, state.sessionId, expandedSteps) {
                    val stepsByMsg = state.steps.filter { it.messageId > 0 }.groupBy { it.messageId }
                    val stepsByUser = state.steps.filter { it.messageId == 0L }.groupBy { it.userMsgId }
                    val out = ArrayList<ChatRow>()
                    var lastUserTs = 0L
                    for (i in start until msgs.size) {
                        val m = msgs[i]
                        val prev = if (i > 0) msgs[i - 1] else null
                        val show = when (state.timeMode) {
                            TimeMode.PerMsg -> true
                            TimeMode.PerBatch -> prev == null || m.ts - prev.ts > BATCH_GAP_MS
                        }
                        if (m.role == "user") {
                            lastUserTs = m.ts
                            out += ChatRow.MsgRow(m, "m$i", show)
                            stepsByUser[m.id]?.forEach { out += ChatRow.StepRow(it, "s${it.id}") }
                        } else {
                            val st = stepsByMsg[m.id]
                            if (st.isNullOrEmpty()) {
                                out += ChatRow.MsgRow(m, "m$i", show)
                            } else {
                                // 有过程步骤的回合适并成一行「请求耗时 Ns」，点开才看过程
                                val open = m.id in expandedSteps
                                val secs = if (lastUserTs > 0 && m.ts >= lastUserTs) ((m.ts - lastUserTs) / 1000).coerceAtLeast(1) else 1L
                                out += ChatRow.DoneRow(m.id, secs, open, "d${m.id}")
                                if (open) st.forEach { out += ChatRow.StepRow(it, "s${it.id}") }
                                out += ChatRow.MsgRow(m, "m$i", show)
                            }
                        }
                    }
                    // 正在流式返回的回复草稿（还没落库的 assistant 消息）
                    if (state.streamSid != null && state.streamSid == state.sessionId &&
                        state.streamText.isNotBlank()) {
                        out += ChatRow.StreamRow(state.streamText, "stream")
                    }
                    out
                }
                // reverseLayout：item 0 就是最新那条，往上滚（末尾）是更早的
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 30.u(), end = 30.u(),
                        top = 20.u(), bottom = 140.u() + extraBottom),
                ) {
                    items(rows.asReversed(), key = { it.key }) { row ->
                        Column {
                            when (row) {
                                is ChatRow.MsgRow -> {
                                    if (row.showTime) {
                                        TimeStamp(fmtMsg(row.msg.ts),
                                            center = state.timeMode == TimeMode.PerBatch)
                                    }
                                    MessageBubble(row.msg, state, onEnroll = { enrollMsg = it },
                                        onDiscard = { state.discardFaceMessage(it) }, onRename = { renameMsg = it }) { zoomPath = it }
                                }
                                is ChatRow.StepRow -> StepLine(row.step, state.liveStepId,
                                    state.liveStepSince, state.lang)
                                is ChatRow.DoneRow -> DoneLine(row, state.lang) {
                                    expandedSteps = if (row.expanded) expandedSteps - row.msgId
                                                      else expandedSteps + row.msgId
                                }
                                is ChatRow.StreamRow -> StreamBubble(row.text)
                            }
                        }
                    }
                }
                // 快滚到顶（reverseLayout 的列表末尾）时补 30 条。
                // key 用「绝对下标」：更早的消息追加在列表尾部，已有行的 key 与像素位置都不动 → 视口不抖。
                LaunchedEffect(listState, rows.size, window, msgs.size) {
                    snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                        .collect { last ->
                            if (last >= rows.size - 3 && window < msgs.size) window += PAGE
                        }
                }
                // 是否贴着页底（reverseLayout：index 0 在底部）。
                // 不能直接读 !canScrollBackward 判断：新行插到 index 0 时 LazyColumn 会锚定旧首项
                // （firstVisibleItemIndex 0→1）→ canScrollBackward 变 true，会被误判成「不在页底」。
                // 只用「用户自己在滚」那一刻的底部状态更新 followBottom；新行插入不算。
                var followBottom by remember(state.sessionId) { mutableStateOf(true) }
                var autoScroll by remember { mutableStateOf(false) }
                LaunchedEffect(listState) {
                    // autoScroll 一起进 snapshotFlow：程序滚动期间的读数一律忽略（含复位后的重发）
                    snapshotFlow { Triple(listState.isScrollInProgress, !listState.canScrollBackward, autoScroll) }
                        .collect { (scrolling, bottom, auto) ->
                            if (scrolling && !auto) followBottom = bottom
                        }
                }
                LaunchedEffect(rows.size, msgs.size) {
                    if (followBottom && rows.isNotEmpty()) {
                        autoScroll = true
                        try { listState.animateScrollToItem(0) } finally { autoScroll = false }
                    }
                }
                // 右侧细滚动条（Compose 的 LazyColumn 默认没有滚动条）
                ChatScrollBar(
                    listState,
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        .padding(top = 20.u(), bottom = 140.u() + extraBottom)
                        .width(6.u())
                        .padding(end = 2.u()),
                )
            }
        }
        // 点图片放大查看（全屏对话框，点任意处关闭）
        zoomPath?.let { path ->
            Dialog(onDismissRequest = { zoomPath = null }) {
                val bmp = remember(path) { android.graphics.BitmapFactory.decodeFile(path) }
                Box(
                    Modifier.fillMaxWidth().clickable { zoomPath = null },
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = t("face.image", state.lang),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.u())),
                        )
                    }
                }
            }
        }
        // 人脸入库弹窗：人名（单行）+ 备注（多行，默认 5 行高，最多 10 行）
        enrollMsg?.let { m ->
            EnrollFaceDialog(
                lang = state.lang,
                onDismiss = { enrollMsg = null },
                onConfirm = { name, note ->
                    enrollMsg = null
                    state.enrollFaceFromMessage(m, name, note)
                },
            )
        }
        // 改人名弹窗（长按已识别的姓名结果行触发）
        renameMsg?.let { m ->
            RenameFaceDialog(
                lang = state.lang,
                initial = m.faceResult.removePrefix("face.match|"),
                onDismiss = { renameMsg = null },
                onConfirm = { name ->
                    renameMsg = null
                    state.renameFaceFromMessage(m, name)
                },
            )
        }
    }
}

/**
 * 模型下载进度条（home 页顶部）。
 * 下载中显示百分比；失败显示错误 + "重新下载"；下完自动消失。
 */
@Composable
private fun ModelProgressBar(
    downloading: Boolean,
    downloaded: Long,
    total: Long,
    error: String,
    lang: Lang,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.u()))
            .background(p.surface)
            .padding(horizontal = 14.u(), vertical = 10.u()),
    ) {
        if (error.isNotBlank()) {
            Text(t("model.failed", lang), color = p.accentText, fontSize = 12.sp)
            Text(tf(error, lang), color = p.muted, fontSize = 11.sp, maxLines = 2)
            Spacer(Modifier.height(6.u()))
            Text(
                t("model.retry", lang),
                color = p.accent,
                fontSize = 12.sp,
                modifier = Modifier.clickable { onRetry() }.padding(vertical = 4.u()),
            )
            return@Column
        }
        val pct = if (total > 0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else 0
        Text(
            t("model.downloading", lang) + (if (total > 0) "  $pct%" else ""),
            color = p.text,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(6.u()))
        // 进度条：与 settings 页共用同一个组件
        ModelProgressTrack(downloaded, total)
        if (downloaded > 0 && total > 0) {
            Spacer(Modifier.height(4.u()))
            Text(
                fmtSize(downloaded) + " / " + fmtSize(total),
                color = p.muted,
                fontSize = 10.sp,
            )
        }
    }
}

/**
 * 细滚动条：Compose 的 LazyColumn 没有内置滚动条。
 * 列表是 reverseLayout（index 0 在底部），所以进度 = 离底部像素 / 可滚动总长，0 = 底部、1 = 顶部。
 * 拇指长度 = 可见高 / 内容高；内容不超过一屏时整条不画。
 */
@Composable
private fun ChatScrollBar(listState: LazyListState, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val info = listState.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo
    if (total == 0 || visible.isEmpty()) return
    val span = (total - visible.size).coerceAtLeast(1)     // 可滚动的 item 跨度
    if (total <= visible.size + 1) return                  // 没溢出就不画

    // 全部按 item 序号算，不依赖内容高度估算：reverseLayout 下 index 0 在底部
    val avgH = (visible.sumOf { it.size }.toFloat() / visible.size).coerceAtLeast(1f)
    val pos = listState.firstVisibleItemIndex + listState.firstVisibleItemScrollOffset / avgH
    val progress = (pos / span).coerceIn(0f, 1f)
    val frac = (visible.size.toFloat() / total).coerceIn(0.06f, 1f)

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val h = constraints.maxHeight.toFloat()
        val thumb = (h * frac).coerceAtLeast(with(density) { 24.dp.toPx() })
        val top = (1f - progress) * (h - thumb)
        Box(
            Modifier.offset { IntOffset(0, top.roundToInt()) }
                .fillMaxWidth()
                .height(with(density) { thumb.toDp() })
                .clip(RoundedCornerShape(2.u()))
                .background(p.muted.copy(alpha = 0.45f)),
        )
    }
}

@Composable
private fun TimeStamp(text: String, center: Boolean) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().padding(vertical = 8.u()), contentAlignment = if (center) Alignment.Center else Alignment.CenterStart) {
        Text(text, color = p.accent3, fontSize = 11.sp)
    }
}

/** 审批卡片：pending 时呼吸动画强调；底部 4 个按钮（once/session/always/deny）；处理完卡片有视觉区分 */
@Composable
private fun ApprovalCard(m: Msg, state: AppState) {
    val p = LocalPalette.current
    val o = remember(m.content) { try { org.json.JSONObject(m.content) } catch (_: Throwable) { org.json.JSONObject() } }
    val status = o.optString("status", "pending")
    val answer = o.optString("answer")
    val pending = status == "pending"
    val allowed = status == "allowed"
    val denied = status == "denied"
    val trans = rememberInfiniteTransition(label = "approval-pulse")
    val pulse by trans.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "pulse",
    )
    val border = when {
        allowed -> p.accent2
        denied -> p.accentText
        pending -> p.accent
        else -> p.line
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.u())
            .graphicsLayer {
                if (pending) {
                    scaleX = 1f + 0.012f * pulse
                    scaleY = 1f + 0.012f * pulse
                }
            }
            .clip(RoundedCornerShape(14.u())).background(p.surface)
            .border(
                width = if (pending) 2.u() else 1.u(),
                color = border.copy(alpha = if (pending) 0.45f + 0.55f * pulse else 1f),
                shape = RoundedCornerShape(14.u()),
            )
            .padding(12.u()),
    ) {
        Text(
            t("approval.title", state.lang),
            color = if (allowed) p.accent2 else if (denied) p.accentText else p.accent,
            fontSize = 13.sp, fontWeight = FontWeight.Medium,
        )
        val desc = o.optString("description")
        if (desc.isNotBlank()) {
            Spacer(Modifier.height(6.u()))
            Text(desc, color = p.text, fontSize = 13.sp)
        }
        val cmd = o.optString("command")
        if (cmd.isNotBlank()) {
            Spacer(Modifier.height(6.u()))
            Text(
                cmd, color = p.text, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.u()))
                    .background(p.control).padding(horizontal = 8.u(), vertical = 6.u()),
            )
        }
        Spacer(Modifier.height(10.u()))
        if (pending || status == "sending") {
            val avail = o.optJSONArray("choices")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { c -> c.isNotBlank() } }
            } ?: listOf("once", "session", "always", "deny")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.u())) {
                listOf("once", "session", "always", "deny").filter { it in avail }.forEach { c ->
                    val isDeny = c == "deny"
                    Box(
                        Modifier.weight(1f).height(34.u())
                            .clip(RoundedCornerShape(8.u()))
                            .background(if (isDeny) p.control else p.accent.copy(alpha = 0.22f))
                            .clickable(enabled = pending) { state.answerControl(m, c) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            t("approval.$c", state.lang),
                            color = if (isDeny) p.accentText else p.accent,
                            fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            if (status == "sending") {
                Spacer(Modifier.height(6.u()))
                Text(t("approval.sending", state.lang), color = p.muted, fontSize = 11.sp)
            }
        } else {
            val label = when {
                allowed -> t("approval.allowed", state.lang) +
                    (if (answer.isNotBlank()) "：" + t("approval.$answer", state.lang) else "")
                denied -> t("approval.denied", state.lang)
                else -> t("approval.expired", state.lang)
            }
            Text(label, color = if (allowed) p.accent2 else p.muted, fontSize = 12.sp)
        }
    }
}

/** 澄清卡片：问题 + 每个选项独占一行（不缩字）+ 单行其它回复 + 取消/发送 */
@Composable
private fun ClarifyCard(m: Msg, state: AppState) {
    val p = LocalPalette.current
    val o = remember(m.content) { try { org.json.JSONObject(m.content) } catch (_: Throwable) { org.json.JSONObject() } }
    val status = o.optString("status", "pending")
    val pending = status == "pending"
    val answer = o.optString("answer")
    var sel by remember(m.id) { mutableStateOf("") }
    var text by remember(m.id) { mutableStateOf("") }
    // shortcut: multi_select 按单选处理，需要时再支持多选
    val choices = remember(m.content) {
        val arr = o.optJSONArray("choices") ?: org.json.JSONArray()
        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }
    val trans = rememberInfiniteTransition(label = "clarify-pulse")
    val pulse by trans.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "pulse",
    )
    val done = !pending && status != "sending"
    val border = when {
        done && answer.isBlank() -> p.line
        pending || status == "sending" -> p.accent3
        else -> p.accent2
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.u())
            .graphicsLayer { if (pending) { scaleX = 1f + 0.012f * pulse; scaleY = 1f + 0.012f * pulse } }
            .clip(RoundedCornerShape(14.u())).background(p.surface)
            .border(
                width = if (pending) 2.u() else 1.u(),
                color = border.copy(alpha = if (pending) 0.45f + 0.55f * pulse else 1f),
                shape = RoundedCornerShape(14.u()),
            )
            .padding(12.u()),
    ) {
        Text(t("clarify.title", state.lang), color = p.accent3, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        val q = o.optString("question")
        if (q.isNotBlank()) {
            Spacer(Modifier.height(6.u()))
            Text(q, color = p.text, fontSize = 13.sp)
        }
        if (pending || status == "sending") {
            Spacer(Modifier.height(8.u()))
            choices.forEach { c ->
                val on = sel == c
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 3.u())
                        .clip(RoundedCornerShape(8.u()))
                        .background(if (on) p.accent3 else p.control)
                        .clickable(enabled = pending) { sel = if (on) "" else c }
                        .padding(horizontal = 10.u(), vertical = 9.u()),
                ) {
                    Text(c, color = if (on) p.onAccent else p.text, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.u()))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.u())).background(p.control)
                    .padding(horizontal = 12.u(), vertical = 10.u()),
            ) {
                if (text.isEmpty()) {
                    Text(t("clarify.placeholder", state.lang), color = p.muted, fontSize = 13.sp)
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 13.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(10.u()))
            val sendVal = text.trim().ifBlank { sel }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.u())) {
                Box(
                    Modifier.weight(1f).height(36.u()).clip(RoundedCornerShape(8.u())).background(p.control)
                        .clickable(enabled = pending) { state.answerControl(m, "") },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("common.cancel", state.lang), color = p.text, fontSize = 13.sp)
                }
                Box(
                    Modifier.weight(1f).height(36.u()).clip(RoundedCornerShape(8.u()))
                        .background(if (sendVal.isNotBlank()) p.accent else p.accentOff)
                        .clickable(enabled = pending && sendVal.isNotBlank()) { state.answerControl(m, sendVal) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("chat.send", state.lang), color = p.onAccent, fontSize = 13.sp)
                }
            }
        } else {
            // 答完的历史卡片：保留完整问题（上面）+ 完整回答
            Spacer(Modifier.height(8.u()))
            if (answer.isBlank()) {
                Text(t("clarify.cancelled", state.lang), color = p.muted, fontSize = 12.sp)
            } else {
                Text(t("clarify.answerLabel", state.lang), color = p.muted, fontSize = 11.sp)
                Spacer(Modifier.height(3.u()))
                Text(answer, color = p.accent2, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun MessageBubble(m: Msg, state: AppState, onEnroll: (Msg) -> Unit, onDiscard: (Msg) -> Unit, onRename: (Msg) -> Unit, onZoom: (String) -> Unit) {
    if (m.role == "approval") { ApprovalCard(m, state); return }
    if (m.role == "clarify") { ClarifyCard(m, state); return }
    if (m.mediaKind == "audio") {
        AudioBubble(m, state.lang)
        return
    }
    if (m.attach.isBlank()) {
        if (m.imgPath.isNotBlank()) ImageBubble(m, state.lang, onEnroll, onDiscard, onRename, onZoom)
        else Bubble(m.content, mine = m.role == "user", error = m.role == "error")
        return
    }
    // 带附件的用户消息：图片预览 + 「图标 文件名」行 + 文字（有才显示）
    val files = attachItemsFrom(m.attach)
    Column {
        if (m.imgPath.isNotBlank()) ImageBubble(m, state.lang, onEnroll, onDiscard, onRename, onZoom)
        if (files.isNotEmpty()) FileAttachRows(files)
        if (m.content.isNotBlank()) Bubble(m.content, mine = true, error = false)
    }
}

/** 用户消息附件里的非图片文件：一行一个「格式图标 文件名」，文件名超长省略 */
@Composable
private fun FileAttachRows(files: List<Pair<String, String>>) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.u()), horizontalAlignment = Alignment.End) {
        files.forEach { (name, path) ->
            Row(
                Modifier.padding(vertical = 2.u())
                    .widthIn(max = 300.u())
                    .clip(RoundedCornerShape(12.u()))
                    .background(p.surface)
                    .clickable(enabled = path.isNotBlank()) {
                        // 点开用系统默认对应格式的 App 查看本地副本
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                        openLocalMedia(ctx, path, mime)
                    }
                    .padding(horizontal = 10.u(), vertical = 8.u()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    FileGlyph.of(name).toString(), color = p.accent, fontSize = 18.sp,
                    fontFamily = FileGlyph.family, maxLines = 1,
                )
                Spacer(Modifier.width(8.u()))
                Text(
                    name, color = p.text, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 226.u()),
                )
            }
        }
    }
}

/** 打开系统播放器播放本地媒体（视频 / 音频） */
private fun openLocalMedia(ctx: Context, path: String, mime: String) {
    try {
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", java.io.File(path))
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(i)
    } catch (_: Throwable) {}
}

/** 音频消息：一个「播放音频」按钮，点了交给系统播放器 */
@Composable
private fun AudioBubble(m: Msg, lang: Lang) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.u()),
        horizontalArrangement = Arrangement.Start,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(8.u())).background(p.accent3)
                .clickable { openLocalMedia(ctx, m.mediaPath, "audio/*") }
                .padding(horizontal = 12.u(), vertical = 8.u()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("▶", color = p.onAccent, fontSize = 13.sp)
            Spacer(Modifier.width(6.u()))
            Text(t("chat.playAudio", lang), color = p.onAccent, fontSize = 13.sp)
        }
    }
}

/**
 * 图片消息气泡：最大 50vw、2px 内边距、图片圆角；点图片放大。
 * 识别中：0.5 opacity 遮罩（浅色白 / 深色黑）+ 转圈 + 「识别中」；结束后图下显示结果：
 * 命中本地库 → 姓名；未录入（face.unknown）→ 「人脸入库」按钮（点了弹人名/备注窗口）。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ImageBubble(m: Msg, lang: Lang, onEnroll: (Msg) -> Unit, onDiscard: (Msg) -> Unit, onRename: (Msg) -> Unit, onZoom: (String) -> Unit) {
    val p = LocalPalette.current
    val dark = LocalDark.current
    val ctx = LocalContext.current
    val mine = m.role == "user"
    val isVideo = m.mediaKind == "video"
    val maxW = (LocalConfiguration.current.screenWidthDp * 0.5f).dp
    val bmp = remember(m.imgPath) { android.graphics.BitmapFactory.decodeFile(m.imgPath) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.u()),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(16.u())).background(p.accent).padding(2.u()),
        ) {
            Box(Modifier.widthIn(max = maxW).clip(RoundedCornerShape(14.u()))) {
                if (bmp != null) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = t("face.image", lang),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.widthIn(max = maxW - 4.u())
                                .clip(RoundedCornerShape(14.u()))
                                .clickable {
                                    if (isVideo && m.mediaPath.isNotBlank()) openLocalMedia(ctx, m.mediaPath, "video/*")
                                    else onZoom(m.imgPath)
                                },
                        )
                        if (isVideo) {
                            Box(
                                Modifier.size(40.u()).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("▶", color = Color.White, fontSize = 18.sp)
                            }
                        }
                        // 人脸框：归一化 l,t,r,b 叠在图上（Image 无固定高 → 它的 bounds 就是画的图）
                        val fb = remember(m.faceBox) {
                            m.faceBox.split(',').mapNotNull { it.trim().toFloatOrNull() }.takeIf { it.size == 4 }
                        }
                        if (fb != null) {
                            val stroke = with(LocalDensity.current) { 2.u().toPx() }
                            val radius = with(LocalDensity.current) { 4.u().toPx() }
                            Canvas(Modifier.matchParentSize()) {
                                val l = fb[0] * size.width
                                val t = fb[1] * size.height
                                val r = fb[2] * size.width
                                val b = fb[3] * size.height
                                drawRoundRect(
                                    color = p.accent3,
                                    topLeft = Offset(l, t),
                                    size = Size((r - l).coerceAtLeast(0f), (b - t).coerceAtLeast(0f)),
                                    cornerRadius = CornerRadius(radius, radius),
                                    style = Stroke(width = stroke),
                                )
                            }
                        }
                    }
                }
                if (mine && m.faceTask.isNotBlank() && m.faceResult.isBlank()) {
                    Box(
                        Modifier.matchParentSize()
                            .background((if (dark) Color.Black else Color.White).copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(
                                color = p.accent, strokeWidth = 2.u(),
                                modifier = Modifier.size(16.u()),
                            )
                            Spacer(Modifier.width(6.u()))
                            Text(t("face.recognizing", lang), color = p.text, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        if (m.faceResult.isNotBlank()) {
            Spacer(Modifier.height(5.u()))
            val unknown = m.faceResult == "face.unknown"
            // 结果行：紫色主色圆角底 + 白字（细字太不显眼）；未录入 = 「人脸入库」+「放弃」两个按钮
            if (unknown) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(RoundedCornerShape(8.u())).background(p.accent3)
                            .clickable { onEnroll(m) }.padding(horizontal = 10.u(), vertical = 5.u()),
                    ) {
                        Text(
                            t("face.enroll", lang), color = p.onAccent,
                            fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.width(8.u()))
                    Box(
                        Modifier.clip(RoundedCornerShape(8.u())).background(p.control)
                            .clickable { onDiscard(m) }.padding(horizontal = 10.u(), vertical = 5.u()),
                    ) {
                        Text(
                            t("face.discard", lang), color = p.text,
                            fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        )
                    }
                }
            } else {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.u()))
                        .background(p.accent3)
                        // 命中姓名（face.match）的长按改人名；noface / error 不可改
                        .then(
                            if (m.faceResult.startsWith("face.match|"))
                                Modifier.combinedClickable(onClick = {}, onLongClick = { onRename(m) })
                            else Modifier,
                        )
                        .padding(horizontal = 10.u(), vertical = 5.u()),
                ) {
                    Text(
                        tf(m.faceResult, lang),
                        color = p.onAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** 过程步骤行：不加框、稍暗、单行（思考中…… 3s / 调用工具：xxx） */
/** 折叠后的过程行：请求耗时 Ns，点一下展开/收起 */
@Composable
private fun DoneLine(row: ChatRow.DoneRow, lang: Lang, onToggle: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 3.u()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            String.format(t("progress.cost", lang), row.secs),
            color = p.muted, fontSize = 12.5.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Text(
            t(if (row.expanded) "chat.collapse" else "chat.expand", lang),
            color = p.muted, fontSize = 11.sp,
        )
    }
}

@Composable
private fun StepLine(step: Step, liveStepId: Long, liveStepSince: Long, lang: Lang) {
    val p = LocalPalette.current
    val live = step.kind == "reasoning" && step.id == liveStepId && liveStepSince > 0
    var now by remember(step.id, live) {
        mutableLongStateOf(android.os.SystemClock.elapsedRealtime())
    }
    if (live) {
        LaunchedEffect(step.id) {
            while (true) {
                now = android.os.SystemClock.elapsedRealtime()
                delay(250)
            }
        }
    }
    val text = when (step.kind) {
        "cancelled" -> t("progress.cancelled", lang)
        "reasoning" -> {
            val secs = if (live) ((now - liveStepSince).coerceAtLeast(0) / 1000)
                       else (step.durationMs / 1000)
            String.format(t("progress.thinking", lang), secs)
        }
        else -> String.format(t("progress.tool", lang), step.name.ifBlank { "?" })
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.u()),
        horizontalArrangement = Arrangement.Start,
    ) {
        Text(
            text, color = p.muted, fontSize = 12.5.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 流式回复草稿气泡（还没落库，结束时由正式消息替换） */
@Composable
private fun StreamBubble(text: String) {
    Bubble(text, mine = false, error = false)
}

@Composable
private fun Bubble(content: String, mine: Boolean, error: Boolean) {
    val p = LocalPalette.current
    val bg = when {
        mine -> p.accent
        error -> p.surface
        else -> p.surface
    }
    val fg = when {
        mine -> p.onAccent
        error -> p.accentText
        else -> p.text
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.u()),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        SelectionContainer {
        Text(
            content,
            color = fg,
            fontSize = 14.sp,
            modifier = Modifier.widthIn(max = 312.u())
                .clip(
                    RoundedCornerShape(
                        topStart = 16.u(),
                        topEnd = 16.u(),
                        bottomStart = if (mine) 16.u() else 4.u(),
                        bottomEnd = if (mine) 4.u() else 16.u(),
                    ),
                )
                .background(bg)
                .padding(horizontal = 14.u(), vertical = 10.u()),
        )
        }
    }
}

@Composable
fun AgentPage(state: AppState) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    // 长按弹出的菜单：哪张卡 + 手指位置（窗口坐标）
    var menuFor by remember { mutableStateOf<Agent?>(null) }
    var menuAt by remember { mutableStateOf(Offset.Zero) }
    var pageAt by remember { mutableStateOf(Offset.Zero) }   // 本页左上角（窗口坐标）
    var editing by remember { mutableStateOf<Agent?>(null) }
    var deleting by remember { mutableStateOf<Agent?>(null) }
    var clearing by remember { mutableStateOf<Agent?>(null) }
    // 模型选择弹窗：给哪个 agent 选 / 拉到的清单 / 加载中 / 拉失败
    var modelFor by remember { mutableStateOf<Agent?>(null) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelLoading by remember { mutableStateOf(false) }
    var modelFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun openModelPicker(a: Agent) {
        modelFor = a
        models = emptyList()
        modelFailed = false
        modelLoading = true
        scope.launch {
            try {
                val list = state.modelOptionsOf(a)
                models = list
                modelFailed = list.isEmpty()
            } catch (_: Throwable) {
                modelFailed = true
            }
            modelLoading = false
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { pageAt = it.positionInWindow() },
    ) {
        val maxW = maxWidth
        val maxH = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 30.u(), end = 30.u(), top = 10.u(), bottom = 140.u()),
            verticalArrangement = Arrangement.spacedBy(12.u()),
        ) {
            if (state.agents.isEmpty()) {
                Spacer(Modifier.height(60.u()))
                Text(t("agent.empty", state.lang), color = p.muted, fontSize = 13.sp)
            }
            state.agents.forEach { a ->
                AgentCard(
                    a = a,
                    lang = state.lang,
                    onClick = { state.activateAgent(a.id) },
                    onLongClick = { at -> menuAt = at; menuFor = a },
                )
            }
        }

        // 长按菜单：Popup 按窗口坐标贴在手指上（DropdownMenu 只会挂在卡片锚点下方 = 卡片左下角）
        menuFor?.let { a ->
            val w = 168.u()
            val h = 244.u()          // 5 项菜单的估算高，只用来把菜单夹在屏内
            // Popup 的 offset 是相对**父布局**的，不是窗口 → 先减掉本页原点
            val rel = menuAt - pageAt
            val dx = with(density) { rel.x.toDp() }
            val dy = with(density) { rel.y.toDp() }
            val x = dx.coerceIn(8.u(), (maxW - w - 8.u()).coerceAtLeast(8.u()))
            val y = dy.coerceIn(8.u(), (maxH - h - 8.u()).coerceAtLeast(8.u()))
            Popup(
                offset = with(density) { IntOffset(x.roundToPx(), y.roundToPx()) },
                onDismissRequest = { menuFor = null },
            ) {
                Column(
                    Modifier.width(w)
                        .shadow(6.u(), RoundedCornerShape(10.u()))
                        .clip(RoundedCornerShape(10.u())).background(p.surface)
                        .padding(vertical = 4.u()),
                ) {
                    MenuRow(t("agent.menu.activate", state.lang), p.text) {
                        menuFor = null
                        state.activateAgent(a.id)
                    }
                    MenuRow(t("agent.menu.model", state.lang), p.text) {
                        menuFor = null
                        openModelPicker(a)
                    }
                    MenuRow(t("agent.menu.edit", state.lang), p.text) {
                        menuFor = null
                        editing = a
                    }
                    MenuRow(t("agent.menu.clearSessions", state.lang), p.text) {
                        menuFor = null
                        clearing = a
                    }
                    MenuRow(t("agent.menu.delete", state.lang), p.accentText) {
                        menuFor = null
                        deleting = a
                    }
                }
            }
        }
    }

    editing?.let { a ->
        AgentEditDialog(
            a = a,
            lang = state.lang,
            onDismiss = { editing = null },
            onSave = { alias, lan, wan, note ->
                state.editAgent(a.id, alias, lan, wan, note)
                editing = null
            },
        )
    }
    deleting?.let { a ->
        ConfirmDialogBox(
            title = t("agent.delete.title", state.lang),
            body = t("agent.delete.body", state.lang),
            confirmText = t("agent.menu.delete", state.lang),
            lang = state.lang,
            onDismiss = { deleting = null },
            onConfirm = {
                state.deleteAgent(a.id)
                deleting = null
                state.toast = t("agent.deleted", state.lang)
            },
        )
    }
    modelFor?.let { a ->
        ModelPickerDialog(
            a = a, models = models, loading = modelLoading, failed = modelFailed, lang = state.lang,
            onDismiss = { modelFor = null },
            onPick = { m ->
                state.setAgentModel(a.id, m)
                modelFor = null
            },
        )
    }
    clearing?.let { a ->
        ConfirmDialogBox(
            title = String.format(t("agent.clearConfirmTitle", state.lang), a.displayName),
            body = t("agent.clearConfirmBody", state.lang),
            confirmText = t("agent.menu.clearSessions", state.lang),
            lang = state.lang,
            onDismiss = { clearing = null },
            onConfirm = {
                state.clearAgentSessions(a.id)
                clearing = null
                state.toast = t("agent.sessionsCleared", state.lang)
            },
        )
    }
}

/**
 * 编辑智能体：名称 alias / 内网地址 / 外网地址 / 说明。
 * 地址留空 = 该地址不用（只有外网时内网留空，只有内网时外网留空）。
 */
@Composable
private fun AgentEditDialog(
    a: Agent,
    lang: Lang,
    onDismiss: () -> Unit,
    onSave: (alias: String, lan: String, wan: String, note: String) -> Unit,
) {
    val p = LocalPalette.current
    var alias by remember { mutableStateOf(a.alias) }
    var lan by remember { mutableStateOf(a.baseLan) }
    var wan by remember { mutableStateOf(a.baseWan) }
    var note by remember { mutableStateOf(a.note) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.u())).background(p.surface)
                .padding(20.u()),
        ) {
            Text(t("agent.edit.title", lang), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(14.u()))
            EditField(t("agent.edit.alias", lang), alias, p) { alias = it }
            EditField(t("agent.edit.lan", lang), lan, p) { lan = it }
            EditField(t("agent.edit.wan", lang), wan, p) { wan = it }
            EditField(t("agent.edit.note", lang), note, p) { note = it }
            Spacer(Modifier.height(16.u()))
            Row(horizontalArrangement = Arrangement.spacedBy(12.u()), modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.weight(1f).height(40.u()).clip(RoundedCornerShape(8.u())).background(p.control)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("common.cancel", lang), color = p.text, fontSize = 14.sp)
                }
                Box(
                    Modifier.weight(1f).height(40.u()).clip(RoundedCornerShape(8.u())).background(p.accent)
                        .clickable { onSave(alias.trim(), lan.trim(), wan.trim(), note.trim()) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("common.confirm", lang), color = p.onAccent, fontSize = 14.sp)
                }
            }
        }
    }
}

/**
 * 指定大语言模型：列出该智能体所在 api server 的可用模型。
 * 首项 = 智能体默认（不传 model，走 profile 默认）；当前选中的那项标「当前」。
 */
@Composable
internal fun ModelPickerDialog(
    a: Agent, models: List<String>, loading: Boolean, failed: Boolean, lang: Lang,
    onDismiss: () -> Unit, onPick: (String) -> Unit,
) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.u())).background(p.surface)
                .padding(20.u()),
        ) {
            Text(
                t("agent.menu.model", lang) + " · " + a.displayName,
                color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.u()))
            when {
                loading -> Text(t("model.loading", lang), color = p.muted, fontSize = 13.sp)
                failed -> Text(t("model.loadFail", lang), color = p.accentText, fontSize = 13.sp)
                else -> Column(Modifier.heightIn(max = 380.u()).verticalScroll(rememberScrollState())) {
                    ModelRow(t("model.agentDefault", lang), a.model.isBlank(), lang, p) { onPick("") }
                    models.forEach { m -> ModelRow(m, m == a.model, lang, p) { onPick(m) } }
                }
            }
            Spacer(Modifier.height(14.u()))
            Box(
                Modifier.fillMaxWidth().height(40.u()).clip(RoundedCornerShape(8.u())).background(p.control)
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text(t("common.cancel", lang), color = p.text, fontSize = 14.sp)
            }
        }
    }
}

/** 模型列表的一行；当前选中的标「当前」。 */
@Composable
private fun ModelRow(name: String, current: Boolean, lang: Lang, p: Palette, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(vertical = 10.u(), horizontal = 2.u()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name, color = if (current) p.accentText else p.text, fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (current) {
            Spacer(Modifier.width(8.u()))
            Text(t("model.current", lang), color = p.muted, fontSize = 11.sp)
        }
    }
}

/** 一个单行输入框。 */
@Composable
private fun EditField(label: String, value: String, p: Palette, onChange: (String) -> Unit) {
    Column(Modifier.padding(bottom = 10.u())) {
        Text(label, color = p.muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.u()))
        BasicTextFieldCompat(value, p, onChange)
    }
}

/** 长按菜单里的一行。 */
@Composable
private fun MenuRow(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        color = color,
        fontSize = 14.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.u(), vertical = 12.u()),
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AgentCard(a: Agent, lang: Lang, onClick: () -> Unit, onLongClick: (Offset) -> Unit = {}) {
    val p = LocalPalette.current
    var origin by remember { mutableStateOf(Offset.Zero) }    // 卡片左上角（窗口坐标）
    var downAt by remember { mutableStateOf(Offset.Zero) }    // 最近一次按下点（卡片内坐标）
    Column(
        Modifier.fillMaxWidth()
            .then(if (a.active) Modifier.border(1.u(), p.accent, RoundedCornerShape(12.u())) else Modifier)
            .clip(RoundedCornerShape(12.u())).background(p.surface)
            .onGloballyPositioned { origin = it.positionInWindow() }
            // 只记按下点、不消费事件：点击/长按仍由 combinedClickable 处理
            .pointerInput(a.id) {
                awaitPointerEventScope {
                    while (true) downAt = awaitFirstDown(requireUnconsumed = false).position
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = { onLongClick(origin + downAt) })
            .padding(16.u()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(a.displayName, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f), maxLines = 1)
            if (a.active) {
                Text(
                    t("agent.active", lang),
                    color = p.onAccent2,
                    fontSize = 11.sp,
                    modifier = Modifier.clip(RoundedCornerShape(6.u())).background(p.accent2)
                        .padding(horizontal = 8.u(), vertical = 3.u()),
                )
            }
        }
        // 双地址都列出来（内网 + 外网），有哪个显示哪个
        if (a.baseLan.isNotBlank() || a.baseWan.isNotBlank()) {
            Spacer(Modifier.height(6.u()))
            if (a.baseLan.isNotBlank()) {
                Text(t("agent.lan", lang) + " " + a.baseLan, color = p.muted, fontSize = 12.sp, maxLines = 1)
            }
            if (a.baseWan.isNotBlank()) {
                Text(t("agent.wan", lang) + " " + a.baseWan, color = p.muted, fontSize = 12.sp, maxLines = 1)
            }
        } else {
            Spacer(Modifier.height(6.u()))
            Text(a.base, color = p.muted, fontSize = 12.sp)
        }
        // 模型行（内网/外网下面）：该智能体指定的模型，空 = 智能体默认
        Spacer(Modifier.height(2.u()))
        Text(
            t("agent.model", lang) + " " + a.model.ifBlank { t("model.agentDefault", lang) },
            color = p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (a.note.isNotBlank()) {
            Spacer(Modifier.height(8.u()))
            Text(a.note, color = p.text, fontSize = 13.sp, maxLines = 3)
        }
        if (a.intro.isNotBlank()) {
            Spacer(Modifier.height(8.u()))
            Text(a.intro, color = p.text, fontSize = 13.sp, maxLines = 3)
        }
        Spacer(Modifier.height(8.u()))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                t("agent.key", lang) + " " + a.key.take(4) + "••••" + a.key.takeLast(4),
                color = p.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Stat(Ic.ctx, t("chat.ctx", lang), fmtCtx(a.ctxTotal), 11.sp)
                Spacer(Modifier.width(6.u()))
                Stat(Ic.disk, t("chat.disk", lang), fmtSize(a.diskBytes), 11.sp)
            }
        }
    }
}

@Composable
fun SettingsPage(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    var confirmClear by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 30.u(), end = 30.u(), top = 10.u(), bottom = 140.u()),
        verticalArrangement = Arrangement.spacedBy(12.u()),
    ) {
        // 连接智能体方式（默认「自动」= 原来的内网优先、外网兜底）
        SettingCard(t("set.netMode", state.lang)) {
            Segmented(
                options = listOf(
                    NetMode.Auto to t("set.netAuto", state.lang),
                    NetMode.Lan to t("set.netLan", state.lang),
                    NetMode.Wan to t("set.netWan", state.lang),
                ),
                selected = state.netMode,
            ) { state.setNetMode(it, scope) }
            Spacer(Modifier.height(8.u()))
            Text(t("set.netHint", state.lang), color = p.muted, fontSize = 11.sp)
        }

        SettingCard(t("set.display", state.lang)) {
            Text(t("set.theme", state.lang), color = p.text, fontSize = 14.sp)
            Spacer(Modifier.height(8.u()))
            Segmented(
                options = listOf(
                    ThemeMode.System to t("set.themeSystem", state.lang),
                    ThemeMode.Light to t("set.themeLight", state.lang),
                    ThemeMode.Dark to t("set.themeDark", state.lang),
                ),
                selected = state.theme,
            ) { state.setTheme(it, scope) }

            Spacer(Modifier.height(18.u()))
            Text(t("set.lang", state.lang), color = p.text, fontSize = 14.sp)
            Spacer(Modifier.height(8.u()))
            Segmented(
                options = listOf(Lang.Zh to langLabel(Lang.Zh), Lang.En to langLabel(Lang.En)),
                selected = state.lang,
            ) { state.setLang(it, scope) }

            Spacer(Modifier.height(18.u()))
            Text(t("set.timeMode", state.lang), color = p.text, fontSize = 14.sp)
            Spacer(Modifier.height(8.u()))
            Segmented(
                options = listOf(
                    TimeMode.PerMsg to t("set.perMsg", state.lang),
                    TimeMode.PerBatch to t("set.perBatch", state.lang),
                ),
                selected = state.timeMode,
            ) { state.setTimeMode(it, scope) }
            if (state.timeMode == TimeMode.PerBatch) {
                Spacer(Modifier.height(8.u()))
                Text(t("set.perBatchHint", state.lang), color = p.muted, fontSize = 11.sp)
            }
        }

        SettingCard(t("set.glasses", state.lang)) {
            GlassesDevicePicker(state, scope)
            Spacer(Modifier.height(18.u()))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    String.format(
                        Locale.getDefault(), t("set.dataFormat", state.lang),
                        state.msgCount, fmtSize(state.msgBytes),
                    ),
                    color = p.text,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    t("set.clearHistory", state.lang),
                    color = p.accentText,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { confirmClear = true }
                        .padding(vertical = 6.u(), horizontal = 4.u()),
                )
            }
        }

        SettingCard(t("model.info", state.lang)) { ModelInfoSection(state, scope) }

        SettingCard(t("punct.title", state.lang)) { PunctSection(state, scope) }

        SettingCard(t("face.title", state.lang)) { FaceSection(state, scope) }
        SettingCard(t("netdisk.title", state.lang)) { NetdiskSection(state) }

        SettingCard(t("set.sessions", state.lang)) {
            Text(
                String.format(t("set.cacheUsage", state.lang), fmtSize(state.cacheBytes)),
                color = p.muted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.u()))
            Text(
                t("set.clearAllSessions", state.lang),
                color = p.accentText,
                fontSize = 13.sp,
                modifier = Modifier.clickable { confirmClearAll = true }
                    .padding(vertical = 6.u(), horizontal = 4.u()),
            )
        }

        SettingCard(t("set.about", state.lang)) {
            val ctx = LocalContext.current
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t("set.version", state.lang) + " " + BuildConfig.VERSION_NAME,
                    color = p.muted,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                // 项目页：点开走系统浏览器
                Text(
                    PROJECT_HOST,
                    color = p.accent,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { ctx.openUrl(PROJECT_URL) }
                        .padding(start = 8.u(), top = 4.u(), bottom = 4.u()),
                )
            }
        }
    }

    if (confirmClearAll) {
        ConfirmDialogBox(
            title = t("set.clearAllConfirmTitle", state.lang),
            body = t("set.clearAllConfirmBody", state.lang),
            confirmText = t("set.clearAllSessions", state.lang),
            lang = state.lang,
            onDismiss = { confirmClearAll = false },
            onConfirm = {
                confirmClearAll = false
                state.clearAllSessions()
                state.toast = t("set.clearAllDone", state.lang)
            },
        )
    }

    if (confirmClear) {
        Dialog(onDismissRequest = { confirmClear = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.u()))
                    .background(p.surface)
                    .padding(20.u()),
            ) {
                Text(t("set.clearConfirm", state.lang), color = p.text, fontSize = 15.sp)
                Spacer(Modifier.height(18.u()))
                Row(horizontalArrangement = Arrangement.spacedBy(12.u()), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.weight(1f).height(40.u())
                            .clip(RoundedCornerShape(8.u())).background(p.control)
                            .clickable { confirmClear = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t("common.cancel", state.lang), color = p.text, fontSize = 14.sp)
                    }
                    Box(
                        Modifier.weight(1f).height(40.u())
                            .clip(RoundedCornerShape(8.u())).background(p.accent)
                            .clickable {
                                confirmClear = false
                                state.clearHistory()
                                state.toast = t("set.clearDone", state.lang)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t("common.confirm", state.lang), color = p.onAccent, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

/**
 * 单行文本输入（Material3 TextField 主题跟设计稿差太多，这里用 BasicTextField 自己画）。
 */
@Composable
private fun BasicTextFieldCompat(value: String, p: Palette, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.u()))
            .background(p.control)
            .then(if (focused) Modifier.border(1.u(), p.accent, RoundedCornerShape(8.u())) else Modifier)
            .padding(horizontal = 12.u(), vertical = 10.u()),
    ) {
        if (value.isEmpty()) {
            Text(" ", color = p.muted, fontSize = 14.sp)
        }
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 14.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
        )
    }
}

/** 通用确认框（标题 + 正文 + 取消/确认）。 */
@Composable
fun ConfirmDialogBox(
    title: String,
    body: String,
    confirmText: String,
    lang: Lang,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.u())).background(p.surface)
                .padding(20.u()),
        ) {
            Text(title, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.u()))
            Text(body, color = p.muted, fontSize = 13.sp)
            Spacer(Modifier.height(18.u()))
            Row(horizontalArrangement = Arrangement.spacedBy(12.u()), modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier.weight(1f).height(40.u()).clip(RoundedCornerShape(8.u())).background(p.control)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t("common.cancel", lang), color = p.text, fontSize = 14.sp)
                }
                Box(
                    Modifier.weight(1f).height(40.u()).clip(RoundedCornerShape(8.u())).background(p.accent)
                        .clickable { onConfirm() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(confirmText, color = p.onAccent, fontSize = 14.sp)
                }
            }
        }
    }
}

/**
 * 人脸入库弹窗：人名（单行）+ 备注（多行输入框，默认 5 行高、最多 10 行，选填，可留空）。
 * 按钮「放弃」「确认」；人名为空时确认无效。
 */
@Composable
private fun EnrollFaceDialog(
    lang: Lang,
    onDismiss: () -> Unit,
    onConfirm: (name: String, note: String) -> Unit,
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.u())).background(p.surface)
                .padding(20.u()),
        ) {
            Text(t("face.enroll.title", lang), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(14.u()))
            Text(t("face.enroll.name", lang), color = p.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.u()))
            BasicTextFieldCompat(name, p) { name = it }
            Spacer(Modifier.height(10.u()))
            Text(t("face.enroll.note", lang), color = p.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.u()))
            BasicTextFieldMulti(note, p, Modifier.fillMaxWidth().height(110.u())) { note = it }
            Spacer(Modifier.height(16.u()))
            Row(horizontalArrangement = Arrangement.spacedBy(12.u()), modifier = Modifier.fillMaxWidth()) {
                DialogBtn(t("face.enroll.discard", lang), p.control, p.text, Modifier.weight(1f)) { onDismiss() }
                DialogBtn(
                    t("face.enroll.ok", lang),
                    if (name.isBlank()) p.muted else p.accent,
                    p.onAccent,
                    Modifier.weight(1f),
                ) {
                    if (name.isNotBlank()) onConfirm(name.trim(), note.trim())
                }
            }
        }
    }
}

/** 改人名弹窗：人名（预填当前姓名）；按钮「放弃」「确认」。 */
@Composable
private fun RenameFaceDialog(
    lang: Lang,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String) -> Unit,
) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.u())).background(p.surface)
                .padding(20.u()),
        ) {
            Text(t("face.rename.title", lang), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(14.u()))
            Text(t("face.enroll.name", lang), color = p.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.u()))
            BasicTextFieldCompat(name, p) { name = it }
            Spacer(Modifier.height(16.u()))
            Row(horizontalArrangement = Arrangement.spacedBy(12.u()), modifier = Modifier.fillMaxWidth()) {
                DialogBtn(t("face.enroll.discard", lang), p.control, p.text, Modifier.weight(1f)) { onDismiss() }
                DialogBtn(
                    t("face.enroll.ok", lang),
                    if (name.isBlank()) p.muted else p.accent,
                    p.onAccent,
                    Modifier.weight(1f),
                ) {
                    if (name.isNotBlank()) onConfirm(name.trim())
                }
            }
        }
    }
}

/** 多行输入框（备注用）：默认高度由调用方给（≈5 行），最多 10 行。 */
@Composable
private fun BasicTextFieldMulti(value: String, p: Palette, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.clip(RoundedCornerShape(8.u())).background(p.control)
            .then(if (focused) Modifier.border(1.u(), p.accent, RoundedCornerShape(8.u())) else Modifier)
            .padding(horizontal = 12.u(), vertical = 10.u()),
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 14.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
            singleLine = false,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
    }
}

/** token 数 → 紧凑显示：17.1k / 850。 */
internal fun fmtCtx(n: Int): String =
    if (n >= 1000) String.format(Locale.US, "%.1fk", n / 1000.0) else n.toString()

/** 字节数 → 人类可读（KB / MB）。 */
internal fun fmtSize(bytes: Long): String =
    if (bytes >= 1024 * 1024) String.format(Locale.getDefault(), "%.1fMB", bytes / 1024.0 / 1024.0)
    else String.format(Locale.getDefault(), "%dKB", bytes / 1024)

/** 「图标 + 数值」小字元信息（上下文 / 磁盘占用）：文字改成图标，label 留给无障碍读屏。 */
@Composable
internal fun Stat(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, fontSize: TextUnit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = label, tint = p.muted, modifier = Modifier.size((fontSize.value.toInt() + 2).u()))
        Spacer(Modifier.width(3.u()))
        Text(value, color = p.muted, fontSize = fontSize, maxLines = 1)
    }
}

/**
 * 识别模型信息（settings 页）：名称 + 大小 + 下载状态。
 * 模型不在 APK 里（首次启动下载），这里显示下载进度与体积。
 */
@Composable
private fun ModelInfoSection(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    var info by remember { mutableStateOf<Pair<String, Long>?>(null) }
    LaunchedEffect(Unit) { info = state.modelInfo() }

    val (name, size) = info ?: (ModelDownloader.DISPLAY_NAME to state.modelTotal)
    Column {
        Text(t("model.name", state.lang), color = p.muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.u()))
        Text(name, color = p.text, fontSize = 13.sp)
        Spacer(Modifier.height(8.u()))
        Text(t("model.size", state.lang), color = p.muted, fontSize = 11.sp)
        Spacer(Modifier.height(4.u()))
        Text(fmtSize(size), color = p.text, fontSize = 13.sp)
        Spacer(Modifier.height(8.u()))
        when {
            state.modelReady -> Text(t("model.downloaded", state.lang), color = p.accent2, fontSize = 12.sp)
            state.modelDownloading -> {
                // 下载中：文字 + 进度条（与 home 页同一个组件）
                val pct = if (state.modelTotal > 0)
                    (state.modelDownloaded * 100 / state.modelTotal).toInt().coerceIn(0, 100) else 0
                Text(
                    t("model.downloading", state.lang) + (if (state.modelTotal > 0) "  $pct%" else ""),
                    color = p.muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.u()))
                ModelProgressTrack(state.modelDownloaded, state.modelTotal)
                if (state.modelDownloaded > 0 && state.modelTotal > 0) {
                    Spacer(Modifier.height(4.u()))
                    Text(
                        fmtSize(state.modelDownloaded) + " / " + fmtSize(state.modelTotal),
                        color = p.muted, fontSize = 10.sp,
                    )
                }
            }
            else -> {
                Text(
                    t("model.failed", state.lang) +
                        (if (state.modelError.isNotBlank()) " " + tf(state.modelError, state.lang) else ""),
                    color = p.accentText, fontSize = 12.sp,
                )
                Spacer(Modifier.height(4.u()))
                Text(
                    t("model.retry", state.lang),
                    color = p.accent,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable { state.ensureModel(scope) }.padding(vertical = 4.u()),
                )
            }
        }
        // 下载源说明（致谢）
        Spacer(Modifier.height(10.u()))
        Text(t("model.source", state.lang), color = p.muted, fontSize = 11.sp)
    }
}

/** 进度条本体（底槽 + 已下载段）。home 页与 settings 页共用。 */
@Composable
fun ModelProgressTrack(downloaded: Long, total: Long) {
    val p = LocalPalette.current
    val pct = if (total > 0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else 0
    Box(
        Modifier.fillMaxWidth().height(4.u())
            .clip(RoundedCornerShape(2.u())).background(p.control),
    ) {
        if (pct > 0) {
            Box(
                Modifier.fillMaxWidth(pct / 100f).height(4.u())
                    .clip(RoundedCornerShape(2.u())).background(p.accent),
            )
        }
    }
}

/**
 * 标点模型（可选，offlinePunctuation）：说明用途 + 用户点了才下载；
 * 下载后默认启用，可「禁用」（保留模型）或「删除」（删文件、回到未下载）。
 */
@Composable
private fun PunctSection(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    Column {
        Text(t("punct.desc", state.lang), color = p.muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.u()))
        when {
            state.punctDownloading -> {
                val pct = if (state.punctTotal > 0)
                    (state.punctDownloaded * 100 / state.punctTotal).toInt().coerceIn(0, 100) else 0
                Text(
                    t("punct.downloading", state.lang) + (if (state.punctTotal > 0) "  $pct%" else ""),
                    color = p.muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.u()))
                ModelProgressTrack(state.punctDownloaded, state.punctTotal)
                if (state.punctDownloaded > 0 && state.punctTotal > 0) {
                    Spacer(Modifier.height(4.u()))
                    Text(
                        fmtSize(state.punctDownloaded) + " / " + fmtSize(state.punctTotal),
                        color = p.muted, fontSize = 10.sp,
                    )
                }
            }
            state.punctReady -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Segmented(
                            options = listOf(
                                true to t("punct.enable", state.lang),
                                false to t("punct.disable", state.lang),
                            ),
                            selected = !state.punctDisabled,
                        ) { state.setPunctEnabled(it, scope) }
                    }
                    Spacer(Modifier.width(16.u()))
                    Text(
                        t("punct.delete", state.lang),
                        color = p.accentText,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { state.deletePunctModel(scope) }
                            .padding(vertical = 4.u()),
                    )
                }
                Spacer(Modifier.height(8.u()))
                Text(
                    t(if (state.punctDisabled) "punct.disabled" else "punct.enabled", state.lang),
                    color = if (state.punctDisabled) p.muted else p.accent2,
                    fontSize = 11.sp,
                )
            }
            else -> {
                if (state.punctError.isNotBlank()) {
                    Text(
                        t("punct.failed", state.lang) + tf(state.punctError, state.lang),
                        color = p.accentText, fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(4.u()))
                }
                Text(
                    t(if (state.punctError.isNotBlank()) "model.retry" else "punct.download", state.lang),
                    color = p.accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { state.ensurePunctModel(scope) }
                        .padding(vertical = 4.u()),
                )
            }
        }
    }
}

/**
 * 人脸识别模型（GhostFaceNets）：只做「下载 / 删除」，不做启用禁用。
 * 卡片里显示已下载/未下载、进度条与下载/删除按钮。
 */
@Composable
private fun NetdiskSection(state: AppState) {
    val p = LocalPalette.current
    Column {
        Text(t("netdisk.desc", state.lang), color = p.muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.u()))
        if (state.netdiskReady) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    String.format(
                        Locale.getDefault(), t("netdisk.paired", state.lang),
                        SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(Date(state.netdiskAt)),
                    ),
                    color = p.text, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                Text(
                    t("netdisk.remove", state.lang),
                    color = p.accentText, fontSize = 13.sp,
                    modifier = Modifier.clickable { state.removeNetdisk() }.padding(vertical = 4.u()),
                )
            }
            Spacer(Modifier.height(10.u()))
        } else {
            Text(t("netdisk.empty", state.lang), color = p.muted, fontSize = 12.sp)
            Spacer(Modifier.height(10.u()))
        }
        Box(
            Modifier.clip(RoundedCornerShape(8.u())).background(p.accent)
                .clickable { state.netdiskScan = true }.padding(horizontal = 14.u(), vertical = 8.u()),
        ) {
            Text(t("netdisk.scan", state.lang), color = p.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun FaceSection(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    Column {
        Text(t("face.desc", state.lang), color = p.muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.u()))
        when {
            state.faceDownloading -> {
                val pct = if (state.faceTotal > 0)
                    (state.faceDownloaded * 100 / state.faceTotal).toInt().coerceIn(0, 100) else 0
                Text(
                    t("face.downloading", state.lang) + (if (state.faceTotal > 0) "  $pct%" else ""),
                    color = p.muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(6.u()))
                ModelProgressTrack(state.faceDownloaded, state.faceTotal)
                if (state.faceDownloaded > 0 && state.faceTotal > 0) {
                    Spacer(Modifier.height(4.u()))
                    Text(
                        fmtSize(state.faceDownloaded) + " / " + fmtSize(state.faceTotal),
                        color = p.muted, fontSize = 10.sp,
                    )
                }
                Spacer(Modifier.height(6.u()))
                Text(
                    t("common.cancel", state.lang),
                    color = p.accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { state.cancelFaceModel() }.padding(vertical = 4.u()),
                )
            }
            state.faceReady -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t("face.statusReady", state.lang),
                        color = p.accent2, fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        t("face.delete", state.lang),
                        color = p.accentText,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            state.deleteFaceModel()
                            state.toast = t("face.deleted", state.lang)
                        }.padding(vertical = 4.u()),
                    )
                }
            }
            state.faceError.isNotBlank() -> {
                Text(
                    t("face.failed", state.lang) + " " + tf(state.faceError, state.lang),
                    color = p.accentText, fontSize = 12.sp,
                )
                Spacer(Modifier.height(4.u()))
                Text(
                    t("model.retry", state.lang),
                    color = p.accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { state.ensureFaceModel(scope) }.padding(vertical = 4.u()),
                )
            }
            else -> {
                Text(t("face.statusPending", state.lang), color = p.muted, fontSize = 12.sp)
                Spacer(Modifier.height(8.u()))
                Text(
                    t("face.download", state.lang),
                    color = p.accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { state.ensureFaceModel(scope) }.padding(vertical = 4.u()),
                )
            }
        }
        Spacer(Modifier.height(16.u()))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    String.format(
                        Locale.getDefault(), t("face.syncAt", state.lang),
                        if (state.faceSyncAt > 0) fmtFull(state.faceSyncAt) else t("face.syncNever", state.lang),
                    ),
                    color = p.muted, fontSize = 12.sp,
                )
                Spacer(Modifier.height(2.u()))
                Text(
                    String.format(Locale.getDefault(), t("face.syncCount", state.lang), state.faceCount.toString()),
                    color = p.muted, fontSize = 12.sp,
                )
            }
            if (state.faceSyncing) {
                // 进度条只做不确定进度（同步协议是整包 POST）：转圈 + 文案，按钮 disable
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = p.accent, strokeWidth = 2.u(), modifier = Modifier.size(14.u()))
                    Spacer(Modifier.width(6.u()))
                    Text(t("face.syncing", state.lang), color = p.muted, fontSize = 12.sp)
                }
            } else {
                Text(
                    t("face.sync", state.lang),
                    color = p.accent,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { state.syncFaces(scope) }.padding(vertical = 4.u()),
                )
            }
        }
        Spacer(Modifier.height(14.u()))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                String.format(Locale.getDefault(), t("face.unknownCount", state.lang), state.unknownFaceCount.toString()),
                color = p.muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            Text(
                t("face.clearUnknown", state.lang),
                color = p.accent, fontSize = 13.sp,
                modifier = Modifier.clickable { state.clearUnknownFaces() }.padding(vertical = 4.u()),
            )
        }
        Spacer(Modifier.height(10.u()))
        Text(t("face.source", state.lang), color = p.muted, fontSize = 11.sp)
    }
}

/** 对话框里的小按钮（横幅式，weight 可传）。 */
@Composable
internal fun DialogBtn(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(40.u()).clip(RoundedCornerShape(8.u())).background(bg).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.u()))
    }
}

/**
 * "眼镜设备"选择器：下拉列出**已配对**的蓝牙设备，选中后做 HELLO 握手探活，
 * 交换版本号；握手成功才算选中（失败只显示错误，不改 glassesAddress）。
 */
@Composable
private fun GlassesDevicePicker(state: AppState, scope: CoroutineScope) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { state.refreshBonded() }

    val current = state.bondedDevices.firstOrNull { it.second == state.glassesAddress }
    val label = current?.first ?: state.glassesAddress ?: t("set.glassesNone", state.lang)

    Column {
        Box {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.u())).background(p.control)
                    .clickable { open = true }
                    .padding(horizontal = 14.u(), vertical = 12.u()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    color = if (current != null) p.text else p.muted,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Text("▾", color = p.muted, fontSize = 13.sp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (state.bondedDevices.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(t("set.glassesNone", state.lang), color = p.muted, fontSize = 13.sp) },
                        onClick = { open = false },
                    )
                }
                state.bondedDevices.forEach { (name, addr) ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(name, color = p.text, fontSize = 14.sp)
                                Text(addr, color = p.muted, fontSize = 11.sp)
                            }
                        },
                        onClick = {
                            open = false
                            state.selectGlasses(addr, scope)
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.u()))
        Text(
            when {
                state.glassesProbing -> t("set.glassesProbing", state.lang)
                state.glassesStatus.isNotBlank() -> tf(state.glassesStatus, state.lang)
                state.glassesVersion.isNotBlank() ->
                    t("set.glassesVersion", state.lang) + " " + state.glassesVersion
                else -> t("set.glassesHint", state.lang)
            },
            color = if (state.glassesStatus.startsWith("err.")) p.accentText else p.muted,
            fontSize = 11.sp,
        )
        if (state.glassesAddress != null && !state.glassesProbing) {
            Spacer(Modifier.height(10.u()))
            Text(
                t("set.glassesForget", state.lang),
                color = p.accentText,
                fontSize = 12.sp,
                modifier = Modifier.clickable { state.forgetGlasses(scope) }
                    .padding(vertical = 6.u()),
            )
        }
    }
}

/** 设置页卡片：一组选项（卡片标题 + 内容）。 */
@Composable
private fun SettingCard(title: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.u())).background(p.surface).padding(16.u()),
    ) {
        Text(title, color = p.muted, fontSize = 11.sp)
        Spacer(Modifier.height(12.u()))
        content()
    }
}

@Composable
private fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.u())).background(p.control)
            .padding(4.u()),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).height(36.u())
                    .then(if (on) Modifier.clip(RoundedCornerShape(6.u())).background(p.accent) else Modifier)
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) p.onAccent else p.muted, fontSize = 13.sp)
            }
        }
    }
}
