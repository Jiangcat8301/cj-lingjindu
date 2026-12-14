package com.youthimpacthub.lingjindu.rokid

import android.content.Context
import java.security.SecureRandom

/**
 * 配对凭证（token）：首次连接时由**眼镜端**生成随机值，随 HELLO_ACK 发给手机，
 * 两端各存一份；之后每次 HELLO 必须对上，否则断开。
 *
 * 为什么眼镜生成而不是手机生成：眼镜是 server，谁先来都能连；token 由眼镜持有，
 * 才能表达"这台眼镜只认这一个凭证"。手机丢了 token 就在眼镜端重置（见 README）。
 *
 * 明文存 SharedPreferences：这是防误连/第三方 App 乱连的共享密钥，不是加密密钥，
 * 眼镜本地没有安全存储可用（无 Keystore 保证）。真要防物理接触者得另做。
 */
object Pairing {
    private const val PREF = "pairing"
    private const val KEY_TOKEN = "token"
    private const val KEY_PHONE = "phoneName"
    private const val KEY_PHONE_ADDR = "phoneAddress"
    private const val KEY_OK = "handshaked"

    fun token(ctx: Context): String? =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_TOKEN, null)

    fun phoneName(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_PHONE, "") ?: ""

    /** 已配对 = 本地有凭证。设置页据此显示"清除配对"还是"选择蓝牙设备配对"。 */
    fun paired(ctx: Context): Boolean = token(ctx) != null

    /**
     * 这份 token 已经被手机确认过（握过手）。
     *
     * 死锁场景：眼镜端有 token，但两端 token 不一致 → 每次握手被拒 → 从没握手成功过。
     * 这时设置页要露"选择蓝牙设备配对"让用户自救，而不是只给"清除配对"。
     */
    fun handshaked(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_OK, false)

    /** 握手成功 → 记一笔（配对被手机认了）。 */
    fun markHandshaked(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_OK, true).apply()
    }

    /** 已配对手机的蓝牙地址（眼镜端主动配对时记下来）。 */
    fun phoneAddress(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_PHONE_ADDR, "") ?: ""

    /** 生成一个随机 token（不落库）。眼镜端主动配对时：先发出去，收到 ACK 才落库。 */
    fun generateToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** 落库配对凭证（眼镜端主动配对收到 ACK 后调用）。 */
    fun setToken(ctx: Context, token: String, phoneName: String, phoneAddress: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_PHONE, phoneName)
            .putString(KEY_PHONE_ADDR, phoneAddress)
            .putBoolean(KEY_OK, true)      // 主动配对成功 = 手机认了这份凭证
            .apply()
    }

    /** 生成并落库一个新 token（旧的直接覆盖 = 重新配对）。 */
    fun newToken(ctx: Context, phoneName: String): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_PHONE, phoneName)
            .remove(KEY_OK)                 // 新 token 还没被手机认过
            .apply()
        return token
    }

    /** 忘掉配对（设置页「清除配对」）：下次手机连上来 = 首次配对，重新发 token。 */
    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .remove(KEY_TOKEN)
            .remove(KEY_PHONE)
            .remove(KEY_PHONE_ADDR)
            .remove(KEY_OK)
            .apply()
    }
}
