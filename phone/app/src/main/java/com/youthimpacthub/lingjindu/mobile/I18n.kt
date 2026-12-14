package com.youthimpacthub.lingjindu.mobile

enum class Lang(val code: String) {
    Zh("zh"),
    En("en");

    companion object {
        fun of(code: String?) = if (code == En.code) En else Zh
    }
}

enum class TimeMode {
    PerMsg,
    PerBatch;

    companion object {
        fun of(code: String?) = if (code == "perBatch") PerBatch else PerMsg
        fun code(m: TimeMode) = if (m == PerBatch) "perBatch" else "perMsg"
    }
}

enum class ThemeMode {
    System,
    Light,
    Dark;

    companion object {
        fun of(code: String?) = when (code) {
            "light" -> Light
            "dark" -> Dark
            else -> System
        }

        fun code(m: ThemeMode) = when (m) {
            Light -> "light"
            Dark -> "dark"
            System -> "system"
        }
    }
}

private val zh = mapOf(
    "common.cancel" to "取消",
    "common.confirm" to "确定",
    "nav.chat" to "对话",
    "nav.agent" to "智能体",
    "nav.setting" to "设置",
    "tab.chat" to "对话",
    "tab.agent" to "智能体",
    "tab.setting" to "设置",
    "nav.sessions" to "选择会话",
    "nav.scan" to "扫描配对二维码",
    "set.display" to "显示",
    "set.timeMode" to "会话时间显示方式",
    "set.perMsg" to "每条",
    "set.perBatch" to "每批",
    "set.perBatchHint" to "相邻消息间隔超过 5 分钟才显示一次时间",
    "set.lang" to "语言",
    "set.theme" to "风格",
    "set.themeSystem" to "跟随系统",
    "set.themeLight" to "浅色",
    "set.themeDark" to "深色",
    "set.about" to "关于",
    "set.glasses" to "眼镜设备",
    "set.glassesNone" to "未选择（先在系统蓝牙里配对）",
    "set.glassesProbing" to "正在握手探活…",
    "set.glassesVersion" to "眼镜端版本",
    "set.glassesHint" to "选择后自动握手，成功才生效",
    "set.glassesForget" to "取消配对（清除本机保存的配对凭证）",
    // 眼镜连接状态：中间层只存 key，渲染时才翻 → 切语言跟着变
    "glasses.paired" to "已配对 %1\$s · 眼镜端 v%2\$s",
    "glasses.connected" to "已连接 %1\$s · 眼镜端 v%2\$s",
    "glasses.connecting" to "正在连接…",
    "glasses.pairing" to "正在配对…",
    "glasses.unpaired" to "已取消配对",
    "glasses.forgot" to "已取消配对，重新选择设备即可再次配对",
    "glasses.pairedByGlasses" to "眼镜端已发起配对 · v%1\$s",
    "set.dataFormat" to "对话数据：%1\$d 条 / %2\$s",
    "set.clearHistory" to "清空历史消息",
    "set.clearConfirm" to "是否清除手机暂存的所有消息",
    "set.clearDone" to "已清空本地历史消息",
    "set.version" to "版本",
    "agent.empty" to "还没有智能体，扫描配对码添加",
    "agent.active" to "使用中",
    "agent.key" to "API Key",
    "agent.lan" to "内网",
    "agent.wan" to "外网",
    "agent.add" to "添加智能体",
    "agent.menu.activate" to "激活",
    "agent.menu.edit" to "设置",
    "agent.menu.delete" to "删除",
    "agent.edit.title" to "编辑智能体",
    "agent.edit.alias" to "名称",
    "agent.edit.lan" to "内网地址",
    "agent.edit.wan" to "外网地址",
    "agent.edit.note" to "说明（可选）",
    "agent.delete.title" to "删除这个智能体？",
    "agent.delete.body" to "它的会话与消息也会一起删除。",
    "agent.deleted" to "已删除",
    "model.downloading" to "正在下载识别模型",
    "model.downloaded" to "模型下载完成",
    "model.failed" to "模型下载失败",
    "model.retry" to "重新下载",
    "model.notReady" to "识别模型还在下载，语音功能暂不可用",
    "model.info" to "识别模型",
    "model.name" to "名称",
    "model.size" to "大小",
    "model.source" to "模型默认按优先顺序从魔搭社区 (ModelScope) 或HuggingFace下载，感谢开源社区的贡献！",
    "chat.selectSession" to "选择会话",
    "chat.newSession" to "新建会话",
    "chat.emptyHint" to "可通过眼镜输入新指令",
    "chat.sessionsEmpty" to "还没有会话",
    "chat.sending" to "发送中…",
    "chat.failed" to "发送失败：",
    "scan.title" to "扫描配对码",
    "scan.hint" to "把智能体的配对二维码放进取景框",
    "scan.close" to "关闭",
    "scan.torch" to "手电筒",
    "scan.gallery" to "从相册选图",
    "scan.probing" to "正在连接…",
    "scan.badQr" to "这不是灵津渡的配对码（应为三行）",
    "scan.badSchema" to "配对码缺少 Agent ID / Server / Key",
    "scan.netErr" to "连不上这个地址",
    "scan.healthFail" to "探活失败（/health 没响应）",
    "scan.badKey" to "密钥被拒（/v1/models 返回 401/403）",
    "scan.introFail" to "取自我介绍失败",
    "scan.introEmpty" to "智能体没有返回内容",
    "scan.prompt" to "请用一段话做自我介绍：你是谁、能做什么、需要用户配合什么。",
    "scan.exists.title" to "智能体已存在",
    "scan.exists.body" to "「%1\$s」已经注册过，是否用配对码里的地址和密钥覆盖？",
    "scan.exists.overwrite" to "覆盖",
    "voice.listening" to "正在聆听指令",
    "voice.transcribing" to "正在识别…",
    "voice.noMic" to "没有麦克风权限",
    "voice.noAgent" to "先添加智能体",
    "voice.asrFail" to "识别失败：",
    "voice.hint" to "上滑确认 · 下滑取消",
    "voice.dragConfirm" to "进入确认模式",
    "voice.dragCancel" to "取消录音",
    "voice.parsing" to "解析中…",
    "voice.confirmTitle" to "确认发送",
    "voice.canceled" to "已取消",
    "voice.notHeard" to "没听清，再说一次",
    // 底层错误（Link / Net / ModelDownloader 抛 key，不认识语言）
    "err.glasses.deviceMissing" to "找不到这个设备",
    "err.camera.failed" to "相机启动失败：%1\$s",
    "err.link.disconnected" to "连接失败：%1\$s",
    "err.link.timeoutUnpaired" to "连接失败：握手超时（眼镜没回应，可能不是灵津渡眼镜）",
    "err.link.timeoutToken" to "连接失败：握手超时（配对凭证可能已失效，重选设备重新配对）",
    "err.link.proto" to "连接失败：协议版本不一致",
    "err.link.closed" to "连接失败：连接已断开",
    "err.link.unknown" to "连接失败：%1\$s",
    "err.net.noEndpoint" to "没有可用地址",
    "err.model.allSources" to "所有下载源都失败",
    "err.model.redirectNoLocation" to "重定向缺 Location",
    "err.model.tooManyRedirects" to "重定向次数过多",
    "err.model.incomplete" to "下载不完整 %1\$s/%2\$s",
    // 前台服务通知（保活）
    "notif.keepalive" to "正在保持与眼镜的连接",
)

private val en = mapOf(
    "common.cancel" to "Cancel",
    "common.confirm" to "Confirm",
    "nav.chat" to "Chat",
    "nav.agent" to "Agents",
    "nav.setting" to "Settings",
    "tab.chat" to "Chat",
    "tab.agent" to "Agents",
    "tab.setting" to "Settings",
    "nav.sessions" to "Sessions",
    "nav.scan" to "Scan pairing code",
    "set.display" to "Display",
    "set.timeMode" to "Timestamp display",
    "set.perMsg" to "Per message",
    "set.perBatch" to "Per batch",
    "set.perBatchHint" to "Show one timestamp only when the gap exceeds 5 minutes",
    "set.lang" to "Language",
    "set.theme" to "Theme",
    "set.themeSystem" to "System",
    "set.themeLight" to "Light",
    "set.themeDark" to "Dark",
    "set.about" to "About",
    "set.glasses" to "Glasses device",
    "set.glassesNone" to "Not selected (pair in system Bluetooth first)",
    "set.glassesProbing" to "Handshaking…",
    "set.glassesVersion" to "Glasses app version",
    "set.glassesHint" to "Selecting runs a handshake; it only takes effect on success",
    "set.glassesForget" to "Unpair (clears the pairing token on this phone)",
    "glasses.paired" to "Paired %1\$s · glasses v%2\$s",
    "glasses.connected" to "Connected %1\$s · glasses v%2\$s",
    "glasses.connecting" to "Connecting…",
    "glasses.pairing" to "Pairing…",
    "glasses.unpaired" to "Unpaired",
    "glasses.forgot" to "Unpaired — pick the device again to re-pair",
    "glasses.pairedByGlasses" to "Paired from the glasses · v%1\$s",
    "set.dataFormat" to "Conversation data: %1\$d msgs / %2\$s",
    "set.clearHistory" to "Clear history",
    "set.clearConfirm" to "Clear all messages stored on this phone?",
    "set.clearDone" to "Local history cleared",
    "set.version" to "Version",
    "agent.empty" to "No agents yet — scan a pairing code to add one",
    "agent.active" to "In use",
    "agent.key" to "API Key",
    "agent.lan" to "LAN",
    "agent.wan" to "WAN",
    "agent.add" to "Add agent",
    "agent.menu.activate" to "Activate",
    "agent.menu.edit" to "Edit",
    "agent.menu.delete" to "Delete",
    "agent.edit.title" to "Edit agent",
    "agent.edit.alias" to "Name",
    "agent.edit.lan" to "LAN address",
    "agent.edit.wan" to "WAN address",
    "agent.edit.note" to "Note (optional)",
    "agent.delete.title" to "Delete this agent?",
    "agent.delete.body" to "Its sessions and messages will be deleted too.",
    "agent.deleted" to "Deleted",
    "model.downloading" to "Downloading ASR model",
    "model.downloaded" to "Model downloaded",
    "model.failed" to "Model download failed",
    "model.retry" to "Download again",
    "model.notReady" to "ASR model is still downloading — voice is unavailable",
    "model.info" to "ASR model",
    "model.name" to "Name",
    "model.size" to "Size",
    "model.source" to "Downloaded from ModelScope first, then HuggingFace — thanks to the open-source community!",
    "chat.selectSession" to "Sessions",
    "chat.newSession" to "New session",
    "chat.emptyHint" to "Speak a new command through the glasses",
    "chat.sessionsEmpty" to "No sessions yet",
    "chat.sending" to "Sending…",
    "chat.failed" to "Failed to send: ",
    "scan.title" to "Scan pairing code",
    "scan.hint" to "Put the agent's pairing QR code in the frame",
    "scan.close" to "Close",
    "scan.torch" to "Torch",
    "scan.gallery" to "From gallery",
    "scan.probing" to "Connecting…",
    "scan.badQr" to "Not a Lingjindu pairing code (expected 3 lines)",
    "scan.badSchema" to "The code is missing Agent ID / Server / Key",
    "scan.netErr" to "Cannot reach that address",
    "scan.healthFail" to "Health check failed (/health)",
    "scan.badKey" to "Key rejected (/v1/models returned 401/403)",
    "scan.introFail" to "Failed to fetch the introduction",
    "scan.introEmpty" to "The agent returned nothing",
    "scan.prompt" to "Please introduce yourself in one paragraph: who you are, what you can do, what the user must set up.",
    "scan.exists.title" to "Agent already added",
    "scan.exists.body" to "\"%1\$s\" is already added. Overwrite its address and key with this pairing code?",
    "scan.exists.overwrite" to "Overwrite",
    "voice.listening" to "Listening…",
    "voice.transcribing" to "Transcribing…",
    "voice.noMic" to "Microphone permission denied",
    "voice.noAgent" to "Add an agent first",
    "voice.asrFail" to "Transcription failed: ",
    "voice.hint" to "Swipe up to confirm · down to cancel",
    "voice.dragConfirm" to "Confirm mode",
    "voice.dragCancel" to "Cancel recording",
    "voice.parsing" to "Parsing…",
    "voice.confirmTitle" to "Confirm send",
    "voice.canceled" to "Cancelled",
    "voice.notHeard" to "Didn't catch that — say it again",
    "err.glasses.deviceMissing" to "Device not found",
    "err.camera.failed" to "Camera failed: %1\$s",
    "err.link.disconnected" to "Connection failed: %1\$s",
    "err.link.timeoutUnpaired" to "Connection failed: handshake timed out (no reply — is it a Lingjindu glasses?)",
    "err.link.timeoutToken" to "Connection failed: handshake timed out (the pairing token may be stale — pick the device again)",
    "err.link.proto" to "Connection failed: protocol version mismatch",
    "err.link.closed" to "Connection failed: connection closed",
    "err.link.unknown" to "Connection failed: %1\$s",
    "err.net.noEndpoint" to "No reachable address",
    "err.model.allSources" to "All download sources failed",
    "err.model.redirectNoLocation" to "Redirect without Location",
    "err.model.tooManyRedirects" to "Too many redirects",
    "err.model.incomplete" to "Download incomplete %1\$s/%2\$s",
    "notif.keepalive" to "Keeping the glasses connection alive",
)

fun t(key: String, lang: Lang): String = (if (lang == Lang.Zh) zh else en)[key] ?: key

/**
 * 延迟文案：`<key>` 或 `<key>|参数…` → 当前语言；不在表里的原文（底层异常、HTTP 状态）原样返回。
 *
 * 给「产生时还不知道语言」或「切语言要跟着变」的文案用（眼镜状态、模型下载错误、错误明细）：
 * Link / Net / ModelDownloader 只抛 key，不认识语言。
 */
fun tf(raw: String, lang: Lang): String {
    val parts = raw.split("|")
    val fmt = (if (lang == Lang.Zh) zh else en)[parts[0]] ?: return raw
    return if (parts.size == 1) fmt else String.format(fmt, *parts.drop(1).toTypedArray())
}

fun langLabel(l: Lang) = if (l == Lang.Zh) "简体中文" else "English"
