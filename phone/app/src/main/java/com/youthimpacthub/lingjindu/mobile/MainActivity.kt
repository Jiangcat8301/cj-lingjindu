package com.youthimpacthub.lingjindu.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat

/**
 * v0.1.0 的唯一 Activity：对话 / 智能体 / 设置三页 + 扫码 + 长按语音。
 * 旧的 ASR 调试界面已并入「长按圆钮录音」（直接复用 Asr.kt）；
 * RFCOMM 的 Link.kt 原样保留，等和眼镜端联调时再挂到设置页。
 */
class MainActivity : ComponentActivity() {

    private val state by lazy { AppState(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            AppTheme(state.theme) {
                LaunchedEffect(Unit) { state.init() }
                App(state)
            }
        }
    }
}
