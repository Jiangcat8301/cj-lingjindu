package com.youthimpacthub.lingjindu.rokid

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * 眼镜端常驻前台服务（foregroundServiceType=camera），随 App 前台启动后一直活到进程结束。
 *
 * 为什么要它：眼镜 Android 12 在屏幕熄灭/App 退后台时（cached UID）会以
 * "Access Denial: can't use the camera from an idle UID ... from background" 拒绝相机；
 * Android 12 又禁止从后台临时启动前台服务（ForegroundServiceStartNotAllowedException）。
 * 所以必须在 App 前台时先把它拉起来，之后「手机让眼镜静默拍照」才能随时 open 相机。
 * 注意：设备重启后若没再打开过 App，静默拍照会失败（会回空帧提示拍照失败）。
 */
class CaptureService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "运行状态", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notif = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("灵津渡运行中")
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "startForeground", t)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    companion object {
        private const val TAG = "CaptureService"
        private const val CHANNEL = "capture"
        private const val NOTIF_ID = 7301
    }
}
