package com.youthimpacthub.lingjindu.rokid

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat

/**
 * 镜腿手势 → onTap() / onDoubleTap() / onSwipe(forward)，同时拦掉 Rokid 默认的 AI 助手。
 *
 * 真机实测（2026-12-12）：一次单击 = KeyEvent code=83(scan=204) 一对 + 系统随后发 ACTION_AI_START（有序）。
 *  - **KeyEvent（code=83 ACTION_UP）才是脉冲的唯一来源**：每次物理点击必有一个，双击就是两个。
 *    广播那条路只用来 abortBroadcast()（拦 AI 助手），不参与点击计数 —— 否则同一次点击的
 *    广播和 KeyEvent 会互相去重，把双击的下界（实测 150ms）吃掉。
 *  - 不消费 KeyEvent：消费会让系统不再发后续广播，那就拦不住 AI 助手
 *  - 单击延迟 500ms 定论（等第二下，否则双击的第一下会被误判成单击）
 *  - 双击 = 两次脉冲间隔 < 400ms（实测 150~250ms）
 *  - BACK(4) 只吞掉保活：它会 finish Activity 让接收器失效，且是双击的副产物、不是手势
 *  - 滑动 = 一对同向 DPAD（触控板单轴）：前滑 = DPAD_DOWN 连发两次，后滑 = DPAD_UP 连发两次
 */
class Temple(
    private val activity: Activity,
    private val onTap: () -> Unit,
    private val onDoubleTap: () -> Unit,
    private val onSwipe: (forward: Boolean) -> Unit,
) {

    private val main = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var handled = false
    private var lastTapAt = 0L       // 上一"下"的时刻，用来数双击
    private var lastSwipeDir = 0     // 滑动配对：上一个 DPAD 方向
    private var lastSwipeAt = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_AI_START) return
            abortBroadcast()          // 只对有序广播生效；实测 AI_START 是 ordered=true
        }
    }

    fun register() {
        ContextCompat.registerReceiver(
            activity,
            receiver,
            IntentFilter(ACTION_AI_START).apply { priority = IntentFilter.SYSTEM_HIGH_PRIORITY },
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    /** Activity 销毁时调：注销广播、清掉待定的单击判定。 */
    fun unregister() {
        try { activity.unregisterReceiver(receiver) } catch (_: Throwable) {}
        clearPending()
        main.removeCallbacksAndMessages(null)
    }

    /** 返回 true = 已消费，Activity 不再往下分发。 */
    fun dispatch(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KEYCODE_TEMPLE -> if (e.action == KeyEvent.ACTION_UP) pulse()
            KeyEvent.KEYCODE_BACK -> return true
            // 四个 DPAD 都要收：真机一次滑动吐的是**对角线一对**（前滑 RIGHT→DOWN，后滑 LEFT→UP），
            // 单看 DOWN/UP 会漏掉第一个键，配不成对 → 滑动手势永不触发（这正是"前滑没反应"的根因）
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            -> if (e.action == KeyEvent.ACTION_DOWN) swipeKey(e.keyCode)
            else -> return false
        }
        return false
    }

    /**
     * 滑动判定：一次滑动 = 两个方向键配对（触控板单轴，一次滑动吐两个 DPAD）。
     *
     * 真机实测的方向对是**对角线**的：前滑 = RIGHT→DOWN，后滑 = LEFT→UP；
     * 注入测试常用 DOWN→DOWN / UP→UP。所以判定不按"两个同 keycode"，
     * 而是按**方向归类**：DOWN/RIGHT = 前，UP/LEFT = 后；配对里两个方向一致才成立。
     * 这样四种真机/注入组合都能识别，且方向相反的两次（如 DOWN→UP）不算滑动。
     */
    private fun swipeKey(code: Int) {
        markOtherGesture()                       // 滑动否决待定的单击
        val now = SystemClock.uptimeMillis()
        val dir = if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_RIGHT) FORWARD else BACKWARD
        if (dir == lastSwipeDir && now - lastSwipeAt < SWIPE_PAIR_MS) {
            lastSwipeDir = 0
            handled = true
            onSwipe(dir == FORWARD)
        } else {
            lastSwipeDir = dir
            lastSwipeAt = now
        }
    }

    /** 一次物理点击（来自 code=83 的 KeyEvent）。 */
    private fun pulse() {
        val now = SystemClock.uptimeMillis()
        val gap = if (lastTapAt == 0L) -1L else now - lastTapAt
        Log.i(TAG, "pulse, 距上次 ${gap}ms")
        if (lastTapAt != 0L && now - lastTapAt < DOUBLE_WINDOW_MS) {
            lastTapAt = 0L
            clearPending()
            handled = true
            onDoubleTap()
            return
        }
        lastTapAt = now
        clearPending()
        val r = Runnable { fire() }
        pending = r
        main.postDelayed(r, TAP_WINDOW_MS)
    }

    /** 任何非镜腿手势/按键都作废双击判定。 */
    private fun markOtherGesture() {
        clearPending()
        lastTapAt = 0L
    }

    private fun clearPending() {
        pending?.let { main.removeCallbacks(it) }
        pending = null
        handled = false
    }

    private fun fire() {
        if (handled) return
        handled = true
        pending = null
        lastTapAt = 0L
        onTap()
    }

    companion object {
        private const val TAG = "Temple"
        private const val KEYCODE_TEMPLE = 83          // scanCode 204 = KEYCODE_NOTIFICATION
        private const val ACTION_AI_START = "com.android.action.ACTION_AI_START"
        private const val TAP_WINDOW_MS = 500L         // 单击定论延迟
        private const val DOUBLE_WINDOW_MS = 400L      // 双击两下间隔实测 150~250ms
        private const val SWIPE_PAIR_MS = 400L         // 两个同向 DPAD 的配对窗口
        private const val FORWARD = 1                  // 前滑 = DPAD_DOWN
        private const val BACKWARD = 2                 // 后滑 = DPAD_UP
    }
}
