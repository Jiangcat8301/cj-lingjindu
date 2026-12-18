package com.youthimpacthub.lingjindu.mobile

import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * 眼镜 ↔ 手机 帧协议（与眼镜端 Proto.kt 逐字同构，改一处必须改两处）。
 *
 * 帧 = [4B len][1B type][4B requestId][payload]
 *  - len 是 payload 字节数，4 字节大端（WAV 可能几百 KB，1 字节长度会溢出）
 *  - requestId 必带：长回答还在流式输出时用户又发一条，没 id 两路响应会串台
 *  - 粘包/半包由 read() 吸收
 *
 * 配对与握手（2026-12-13 定，v2）：
 *  1. 手机（client）连上后发 HELLO：{proto, phoneVersion, phoneName, token?}
 *     - token 只有**已配对过**才带
 *  2. 眼镜（server）：
 *     - 本地没有 token（首次配对）→ 生成随机 token 落库，回 HELLO_ACK 带 token
 *     - 本地有 token → 比对 HELLO 里的 token，不符就断开（不给 ACK）
 *  3. 手机收到 HELLO_ACK：若带 token 就存下来（首次配对完成），否则说明用的是旧 token
 */
object Proto {
    /** 自建 RFCOMM 服务 UUID（不能用标准 SPP，会跟 CXR 通道抢） */
    const val UUID_SPP = "4b1f3a8e-2f6d-4c1e-9a57-6d0c2b7e5a91"

    /**
     * 配对邀请通道 UUID（与数据通道分开，避免两个角色抢同一个 SDP 记录）。
     *
     * 眼镜端主动配对时作 **client** 连手机端的这个端口，手机端作 **server** 监听它。
     * 数据通道仍是"手机 client → 眼镜 server"，这个端口只用来交换一次配对凭证。
     */
    const val UUID_PAIR = "b7c1e9d4-3a58-4f62-8d10-5e4c9b2a7f63"

    /** 协议版本：v3 起文本帧带消息 id（去重/分页要靠它）；v2 是随机配对凭证 */
    const val VERSION = 3

    const val T_HELLO = 1        // 手机 → 眼镜
    const val T_HELLO_ACK = 2    // 眼镜 → 手机
    const val T_WAV = 3          // 眼镜 → 手机（录音）
    const val T_TEXT = 4         // 手机 → 眼镜（agent 回复）
    const val T_TEXT_ME = 5      // 手机 → 眼镜（用户指令本身，用来区分左右）
    const val T_HISTORY_REQ = 6  // 眼镜 → 手机（要更早的一页历史）
    const val T_HISTORY = 7      // 手机 → 眼镜（一页历史）

    // 设置页用（2026-12-13 加，向后兼容：老端不认识的 type 直接忽略）
    const val T_AGENT_LIST_REQ = 8   // 眼镜 → 手机：问"手机上已注册的智能体"列表
    const val T_AGENT_LIST = 9       // 手机 → 眼镜：列表 {agents:[{id,name}]}
    const val T_SET_AGENT = 10       // 眼镜 → 手机：切换当前智能体 {id}
    const val T_UNPAIR = 11          // 眼镜 → 手机：取消与手机端的配对

    // 会话管理（2026-12-14 加，眼镜端设置页用）
    const val T_SESSION_LIST_REQ = 12 // 眼镜 → 手机：要最近 N 条会话
    const val T_SESSION_LIST = 13     // 手机 → 眼镜：{sessions:[{id,last,ts,count}], current}
    const val T_SET_SESSION = 14      // 眼镜 → 手机：切换当前会话 {id}（id 为空 = 开始新会话）

    // 配对邀请通道（2026-12-14 加）：眼镜端主动向手机发起配对时用，走独立的 UUID_PAIR 端口
    const val T_PAIR_REQ = 15         // 眼镜 → 手机：{proto, glassesVersion, phoneName, token}
    const val T_PAIR_ACK = 16         // 手机 → 眼镜：{proto, phoneVersion, deviceName, token}

    // 运行进度（2026-12-15 加）：手机 → 眼镜，只发阶段不带内容 {phase:"thinking"|"tool"|"replying"|"idle"}
    const val T_PROGRESS = 17

    // 拍照识人（2026-12-15 加）
    const val T_TAKE_PHOTO = 18     // 手机 → 眼镜：静默拍照（requestId 由手机分配，回传给 T_PHOTO）
    const val T_PHOTO = 19          // 眼镜 → 手机：JPEG 字节（requestId 同上）
    const val T_IMAGE = 20          // 手机 → 眼镜：{id, ts, img} 小图（白底 alpha=亮度 PNG 的 base64），眼镜 chat 显示
    const val T_FACE = 21           // 手机 → 眼镜：{id, result} 人脸识别结果（face.match|姓名 / face.unknown / face.noface / face.error|原因），挂在该图片消息下

    // 模型选择（2026-12-16 加，per-agent：每个智能体自己一份模型设置）
    const val T_MODEL_LIST_REQ = 22  // 眼镜 → 手机：要当前激活智能体的模型列表
    const val T_MODEL_LIST = 23      // 手机 → 眼镜：{models:[...], current:"..."}（current 空 = 智能体默认）
    const val T_SET_MODEL = 24       // 眼镜 → 手机：设置当前激活智能体的模型 {model}（空 = 智能体默认）
    // 删除消息（2026-12-17 加）：手机 → 眼镜，{ids:[messageId,...]}，眼镜按 id 移除行并删小图
    const val T_DEL_MSG = 25

    // 手机卡信号强度（2026-12-17 加）：手机 → 眼镜，{level:0..4}（0 = 无信号/未获得）
    const val T_SIGNAL = 26

    // 本地指令（2026-12-18 加）：手机 → 眼镜
    const val T_NOTICE = 27          // 错误提示卡片文字（眼镜端居中浮层，3 秒自动消失或双击关闭）
    const val T_SESSION_CHANGED = 28 // 当前会话变了（眼镜清窗口并重拉历史）
    const val T_AGENT_CHANGED = 29   // 当前智能体变了：{agent, model}（眼镜清窗重拉 + 更新名字/模型）

    // 5 分钟录音（双声道 16k）= 19.2MB + 44B 头，留余量到 24MB
    const val MAX_PAYLOAD = 24 * 1024 * 1024

    /** 历史消息一项（两端同构）：id / 文本 / 是不是我说的 / 时间戳（毫秒）/ 眼镜小图(base64，可空) / 人脸识别结果（可空） */
    data class HistItem(
        val id: Long, val text: String, val mine: Boolean, val ts: Long,
        val img: String = "", val face: String = "",
        /** 用户消息附件文件名清单（图片缩略图走 img，这里只放非图片文件，眼镜端显示「图标 文件名」行） */
        val files: List<String> = emptyList(),
    )

    /** 会话摘要（两端同构）：id / 最后一条发给 agent 的指令 / 最后发送时间 / 消息条数 / 当前总 ctx */
    data class SessionBrief(
        val id: String,
        val last: String,
        val ts: Long,
        val count: Int,
        val ctx: Int = 0,
    )

    class Frame(val type: Int, val requestId: Int, val payload: ByteArray)

    fun write(out: DataOutputStream, type: Int, requestId: Int, payload: ByteArray) {
        out.writeInt(payload.size)
        out.writeByte(type)
        out.writeInt(requestId)
        out.write(payload)
        out.flush()
    }

    fun read(inp: DataInputStream): Frame {
        val len = inp.readInt()
        if (len < 0 || len > MAX_PAYLOAD) throw IllegalStateException("bad frame length $len")
        val type = inp.readUnsignedByte()
        val requestId = inp.readInt()
        val payload = ByteArray(len)
        inp.readFully(payload)
        return Frame(type, requestId, payload)
    }
}
