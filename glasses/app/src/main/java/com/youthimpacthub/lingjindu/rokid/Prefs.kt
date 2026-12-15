package com.youthimpacthub.lingjindu.rokid

import android.content.Context

/**
 * 眼镜端本地设置（自动停录 / App 内保持长亮）。
 *
 * 用 SharedPreferences 而不是 DataStore：眼镜端已有一套 SharedPreferences 用法
 * （Pairing / History），不为了布尔值再引一个依赖。
 */
object Prefs {
    private const val PREF = "settings"
    private const val KEY_AUTO_STOP = "autoStop"
    private const val KEY_KEEP_SCREEN_ON = "keepScreenOn"

    /** 自动停录：默认开（2 秒无语音就停录）。 */
    fun autoStop(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_STOP, true)

    fun setAutoStop(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_STOP, on).apply()
    }

    /**
     * App 在前台时是否保持眼镜长亮。
     *
     * **默认关**：跟着系统息屏时间走（不 override；chat 页仍强制常亮）。开了才加 FLAG_KEEP_SCREEN_ON。
     */
    fun keepScreenOn(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_KEEP_SCREEN_ON, false)

    fun setKeepScreenOn(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_KEEP_SCREEN_ON, on).apply()
    }
}
