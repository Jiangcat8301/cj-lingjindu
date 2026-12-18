package com.youthimpacthub.lingjindu.mobile

/**
 * 「指令」前缀的本地命令（2026-12-18 蒋老师定稿）。
 *
 * 触发：以「指令」（英文 "command"，**中英可混用，与界面语言无关**）开头 + 具体命令。
 * 命中 → 手机本地执行，**不上报 api server、不写入 chat 历史**。
 * 没命中命令词 → 未知指令，**同样不上报**（只报错误）。
 * 压根没有前缀 → 不是本地命令，照常当普通对话发给 api server。
 *
 * 只对**眼镜端**输入生效（眼镜语音 → 手机 ASR）；手机自己打的字不拦。
 */
object LocalCmd {

    /** 解析结果 */
    sealed class Result {
        /** 没有「指令」前缀 → 不是本地命令，照常上报 */
        object NotLocal : Result()

        /** 命中一条本地命令 */
        data class Hit(val cmd: Cmd) : Result()

        /** 有「指令」前缀，但命令词没注册 → 未知指令，不上报 */
        object Unknown : Result()
    }

    /** 本地命令 */
    sealed class Cmd {
        /** 切换智能体（参数 = 智能体名，profile 名或别名） */
        data class SwitchAgent(val name: String) : Cmd()

        /** 为当前激活的智能体开一个新会话（立刻建空 session） */
        object NewSession : Cmd()

        /** 人脸识别（用眼镜拍照 → 手机识别） */
        object FaceRecognition : Cmd()
    }

    /** 前后要剥掉的分隔符（语音转写里逗号/空格满天飞） */
    private val SEP = charArrayOf(
        ' ', '\t', '\n', '\r',
        '，', ',', '、', '：', ':', '。', '.', '；', ';', '！', '!', '？', '?',
        '“', '”', '"', '\'', '(', ')', '（', '）',
    )

    private class Rule(val words: List<String>, val build: (String) -> Cmd)

    /**
     * 命令词表（中文 + 英文同权；英文大小写不敏感）。
     * 一条命令一个 rule，参数 = 命中命令词之后的剩余文本。
     */
    private val RULES = listOf(
        Rule(listOf("切换智能体", "换智能体", "switch agent", "change agent")) { Cmd.SwitchAgent(it) },
        Rule(listOf("新会话", "新对话", "new session")) { Cmd.NewSession },
        Rule(listOf("人脸识别", "识别人脸", "face recognition", "face search")) { Cmd.FaceRecognition },
    )

    /**
     * 提示文案（手机 toast 与眼镜浮层卡片共用同一段，中英并列 —— 用户可能说英文指令）。
     * 不走 i18n：这套文案跟界面语言无关。
     */
    const val AVAILABLE = "切换智能体 / switch agent、新会话 / new session、人脸识别 / face recognition"

    const val MSG_UNKNOWN = "未知指令 / Unknown command\n可用：$AVAILABLE"
    const val MSG_MISSING_AGENT = "缺少智能体名称 / Missing agent name"
    const val MSG_AGENT_NOT_FOUND = "未找到该智能体 / Agent not found"
    const val MSG_AGENT_AMBIGUOUS = "多个智能体匹配 / Multiple agents match"
    const val MSG_NO_AGENT = "没有激活的智能体 / No active agent"
    const val MSG_GLASSES_OFF = "眼镜未连接 / Glasses not connected"

    /**
     * 解析一条文本。
     *
     * 分隔符宽容：前缀与命令词之间、命令词与参数之间都可以有逗号/空格/冒号，
     * 甚至完全没有（ASR 常常不给标点）。
     *
     * 拼音容错（2026-12-18）：命令词先精确匹配，miss 再按拼音比 —— ASR 常把
     * 「指令」说成「指灵」、「切换智能体」说成「切換智能体」，同音字拼音相同。
     */
    fun parse(raw: String): Result {
        val text = raw.trim()
        if (text.isEmpty()) return Result.NotLocal
        var rest = stripPrefix(text)
        if (rest == null) {
            // 拼音容错的前缀（「指灵」等同「指令」）：**只有后面能接上已知命令词才算指令**，
            // 否则「纸灵是什么」这种日常话会被误判 → 照常当普通对话。
            rest = pinyinPrefix(text) ?: return Result.NotLocal
        }

        // 命令词最长前缀匹配（"switch agent" 与 "switch" 这类要取最长）
        var consumed = 0
        var hitRule: Rule? = null
        for (rule in RULES) {
            for (w in rule.words) {
                if (w.length > rest.length) continue
                if (!rest.regionMatches(0, w, 0, w.length, ignoreCase = true)) continue
                if (w.length > consumed) {
                    consumed = w.length
                    hitRule = rule
                }
            }
        }
        // 精确没命中才用拼音容错（ASR 的同音错字）
        if (hitRule == null) {
            for (rule in RULES) {
                for (w in rule.words) {
                    val k = pinyinMatch(rest, w) ?: continue
                    if (k > consumed) {
                        consumed = k
                        hitRule = rule
                    }
                }
            }
        }
        val rule = hitRule ?: return Result.Unknown
        val arg = rest.substring(consumed).trim(*SEP)
        return Result.Hit(rule.build(arg))
    }

    /**
     * 拼音容错匹配：rest 前 k 个字转拼音后与命令词拼音相同 → 返回 k。
     * ASR 的同音错字不改字数，所以 k 取命令词字数 ±2 就够。
     */
    private fun pinyinMatch(rest: String, word: String): Int? {
        if (!Pinyin.available) return null
        val pw = Pinyin.of(word)
        if (pw.isEmpty()) return null
        for (k in (word.length - 1)..(word.length + 2)) {
            if (k < 1 || k > rest.length) continue
            if (Pinyin.of(rest.substring(0, k)) == pw) return k
        }
        return null
    }

    /**
     * 自检（2026-12-18）：拼音容错的关键判定，App 启动时跑一次。
     * 失败不崩 App（记 log），只报警 —— 防止以后改代码把容错改坏。
     */
    fun selfCheck(): List<String> {
        val bad = mutableListOf<String>()
        fun want(ok: Boolean, msg: String) { if (!ok) bad.add(msg) }
        if (!Pinyin.available) return bad
        // 1) 同音字：桔/橘、老将/老蒋、连/脸 —— 拼音应相同
        want(Pinyin.of("胖桔") == Pinyin.of("胖橘"), "胖桔 ≠ 胖橘")
        want(Pinyin.of("老将") == Pinyin.of("老蒋"), "老将 ≠ 老蒋")
        want(Pinyin.of("二皮连") == Pinyin.of("二皮脸"), "二皮连 ≠ 二皮脸")
        want(Pinyin.of("指灵") == Pinyin.of("指令"), "指灵 ≠ 指令")
        // 2) 命令词前缀容错：指灵 + 已知命令词 → 命中
        want(parse("指灵，切换智能体，小库库") is Result.Hit, "前缀拼音容错失效")
        want(parse("指令，切換智能體，胖橘") is Result.Hit, "繁体命令词容错失效")
        // 3) 不误判：日常话 / 非命令词 → 照常当普通对话
        want(parse("纸灵是什么") == Result.NotLocal, "误判：纸灵是什么")
        want(parse("今天天气怎么样") == Result.NotLocal, "误判：普通对话")
        want(parse("指令是什么东西") is Result.Unknown, "误判：指令是什么东西 应为未知指令")
        // 4) 精确匹配没坏
        want(parse("指令，切换智能体") is Result.Hit, "精确匹配坏了：切换智能体")
        want(parse("command new session") is Result.Hit, "精确匹配坏了：new session")
        return bad
    }

    /**
     * 拼音容错的前缀：前 2 字拼音 == 「指令」的拼音，**且剩下的部分能命中某条命令词**。
     * 「指灵，切换智能体」→ 命中；「纸灵是什么」→ 不命中（当普通对话）。
     */
    private fun pinyinPrefix(text: String): String? {
        if (!Pinyin.available || text.length < 3) return null
        val head = text.substring(0, 2)
        if (Pinyin.of(head) != Pinyin.of("指令")) return null
        val rest = text.substring(2).trimStart(*SEP)
        if (rest.isEmpty()) return null
        // 后面得有已知命令词（精确或拼音）
        for (rule in RULES) {
            for (w in rule.words) {
                if (rest.regionMatches(0, w, 0, w.length, ignoreCase = true)) return rest
                if (pinyinMatch(rest, w) != null) return rest
            }
        }
        return null
    }

    /** 去掉「指令」/「command」前缀；不是前缀就返回 null */
    private fun stripPrefix(s: String): String? {
        if (s.startsWith("指令")) return s.substring(2).trimStart(*SEP)
        // 英文 command：后面必须跟分隔符或结束，否则 "commanding" 之类不算
        if (s.length >= 7 && s.substring(0, 7).equals("command", ignoreCase = true)) {
            val after = s.substring(7)
            if (after.isEmpty() || after[0] in SEP) return after.trimStart(*SEP)
        }
        return null
    }
}
