package com.youthimpacthub.lingjindu.mobile

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 保活前台服务（`connectedDevice` 类型）。
 *
 * 为什么需要：AppState 持有 RFCOMM Link —— 眼镜↔手机的数据通道（眼镜把录音推过来）
 * ＋ 手机侧的配对端口（眼镜反向发起配对）。Activity 一旦被回收（息屏、切后台、内存紧），
 * Link 跟着死 → 眼镜连不上 / 推来的录音没人接。
 *
 * 这里做三件事：
 *  1. 前台服务 = 进程保持前台优先级，系统不回收；
 *  2. 有前台服务的 uid 是 ACTIVE 状态 → Doze 里也不断网，ASR 之后的 HTTP 回包发得出去；
 *  3. 持有 PARTIAL_WAKE_LOCK → 息屏时 CPU 仍能跑完本地识别。
 *
 * 服务本身不碰协议，它只是让 AppState 这个进程级单例活着。
 */
class LinkService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        // connectedDevice 类型要求 BLUETOOTH_CONNECT 已授权，否则 startForeground 抛 SecurityException
        try {
            ServiceCompat.startForeground(
                this, NOTIF_ID, notification(t("notif.keepalive", Lang.Zh)),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground 失败：$t")
            stopSelf()
            return
        }
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lingjindu:link")
            .apply { setReferenceCounted(false); acquire() }

        // 进程被系统重启时（START_STICKY）也要把链路拉起来
        scope.launch {
            val state = AppState.of(applicationContext)
            state.init()
            // 语言是异步读出来的，首条通知先给默认语言，读到后刷新
            refreshNotification(state.lang)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        runCatching { wakeLock?.release() }
        wakeLock = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            .build()

    private fun refreshNotification(lang: Lang) {
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, notification(t("notif.keepalive", lang)))
        }
    }

    companion object {
        private const val TAG = "LinkService"
        private const val CHANNEL_ID = "lingjindu_link"
        private const val NOTIF_ID = 1001

        /** 启动保活服务。缺蓝牙权限就不启（connectedDevice 类型硬要求）。 */
        fun start(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 31 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
            ) {
                Log.w(TAG, "缺 BLUETOOTH_CONNECT，不启动保活服务")
                return
            }
            runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, LinkService::class.java))
            }.onFailure { Log.w(TAG, "启动保活服务失败：$it") }
        }
    }
}
