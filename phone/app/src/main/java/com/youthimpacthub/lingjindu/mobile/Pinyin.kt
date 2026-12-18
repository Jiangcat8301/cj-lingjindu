package com.youthimpacthub.lingjindu.mobile

import android.icu.text.Transliterator

/**
 * 汉字 → 无声调拼音（"希望胖橘" → "xiwangpangju"）。
 *
 * 用途：ASR 常把名字/命令转成同音错字（胖橘 → 胖桔、老蒋 → 老将、指令 → 指灵），
 * 拼音相同就能照样命中。
 *
 * 用 Android 自带 ICU（API 24+，本工程 minSdk 30），**不引新依赖**。
 * Transliterator 不是线程安全的 → 加锁。
 * 设备缺 Han-Latin 规则时 [available] = false，调用方退回严格匹配（功能不坏）。
 */
object Pinyin {

    private val han: Transliterator? =
        try { Transliterator.getInstance("Han-Latin") } catch (t: Throwable) { null }
    private val ascii: Transliterator? =
        try { Transliterator.getInstance("Latin-ASCII") } catch (t: Throwable) { null }
    private val lock = Any()

    /** 拼音匹配是否可用（ICU 有 Han-Latin 规则）。不可用时别用拼音做判据。 */
    val available: Boolean get() = han != null

    /**
     * 整串转拼音，只保留小写字母与数字（去空格、标点、声调）。
     * 纯 ASCII 原样小写（"hopecharity" → "hopecharity"）。
     */
    fun of(s: String): String {
        if (s.isEmpty()) return ""
        val h = han ?: return s.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        val a = ascii
        return synchronized(lock) {
            val t = h.transliterate(s)
            val t2 = if (a != null) a.transliterate(t) else t
            t2.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        }
    }
}
