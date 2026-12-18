package com.youthimpacthub.lingjindu.mobile

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * v0.1.0 的唯一 Activity：对话 / 智能体 / 设置三页 + 扫码 + 长按语音。
 * 旧的 ASR 调试界面已并入「长按圆钮录音」（直接复用 Asr.kt）；
 * RFCOMM 的 Link.kt 原样保留，等和眼镜端联调时再挂到设置页。
 *
 * 竖屏锁定写在 manifest 的 android:screenOrientation="portrait"（见 AndroidManifest.xml）。
 *
 * 状态用 AppState.of() 取**进程级单例**：Link 在里面，Activity 销毁不影响蓝牙链路；
 * 保活由 LinkService（前台服务）负责，它与本 Activity 共用同一个 AppState。
 */
class MainActivity : ComponentActivity() {

    private val state by lazy { AppState.of(applicationContext) }

    /**
     * BLUETOOTH_CONNECT 是运行时权限（API 31+），两个用途：
     *  1) 列系统已配对设备、连 RFCOMM；
     *  2) 起 connectedDevice 类型前台服务（硬要求，否则 startForeground 抛 SecurityException）。
     */
    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.BLUETOOTH_CONNECT] == true) LinkService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            AppTheme(state.theme) {
                LaunchedEffect(Unit) { state.init() }
                App(state)
            }
        }
        requestPermsAndStart()
    }

    private fun requestPermsAndStart() {
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            need += Manifest.permission.BLUETOOTH_CONNECT
        }
        // 通知权限只影响前台服务通知是否可见（API 33+），不影响服务本身
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            need += Manifest.permission.POST_NOTIFICATIONS
        }
        // 手机卡信号强度（推给眼镜 home 显示）：未授权时按 0 格显示
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            need += Manifest.permission.READ_PHONE_STATE
        }
        if (need.isEmpty()) LinkService.start(this)
        else permLauncher.launch(need.toTypedArray())
    }
}
