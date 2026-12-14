package com.youthimpacthub.lingjindu.rokid

import android.content.Context

/**
 * 眼镜端本地设置（目前只有一项：自动停录）。
 *
 * 用 SharedPreferences 而不是 DataStore：眼镜端已有一套 SharedPreferences 用法
 * （Pairing / History），不为了一个布尔值再引一个依赖。
 */
object Prefs {
    private const val PREF = "settings"
    private const val KEY_AUTO_STOP = "autoStop"

    /** 自动停录：默认开（2 秒无语音就停录）。 */
    fun autoStop(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_STOP, true)

    fun setAutoStop(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AUTO_STOP, on).apply()
    }
}
