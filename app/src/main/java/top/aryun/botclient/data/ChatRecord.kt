package top.aryun.botclient.data

/** 聊天记录里夹带的附件（图片/文件），记录文本里只有元信息 + 一个 URL。 */
data class ChatRecordAttachment(
    val url: String,
    val fileName: String,
    val isImage: Boolean,
)

/**
 * 聊天记录里夹带的**卡片消息**。
 *
 * 平台把它摊成了纯文本：`[卡片消息] 图文H5` 后面跟一串 `title:` / `desc:` / `jump_url:` 行。
 * 不抽出来的话，记录里显示的就是「[卡片消息] 图文H5 / title:… / desc:…」这一坨原文。
 */
data class ChatRecordCard(
    val title: String,
    val desc: String,
    val url: String,
    val avatar: String,
    val source: String,
)

/** 合并转发里的一条消息。 */
data class ChatRecordEntry(
    val sender: String,
    val content: String,
    val attachments: List<ChatRecordAttachment> = emptyList(),
    /**
     * 这条本身是「引用消息」时，被引用的正文。
     *
     * 记录文本里它是被摊平的：
     * ```
     * 引用！
     * [关联消息]
     * --- 第1条 ---
     * 被引用的内容
     * [消息类型] 引用消息
     * ```
     * 不拆出来的话，用户看到的就是一坨标记混在正文里（真机反馈的问题）。
     */
    val quoted: String? = null,
    /** 这条是卡片消息时，解析出来的卡片字段。 */
    val card: ChatRecordCard? = null,
) {
    /** 卡片预览用的一行摘要。 */
    fun summary(): String {
        val text = content.replace('\n', ' ').trim()
        if (attachments.isEmpty()) return text.ifBlank { "[消息]" }
        val label = when {
            attachments.all { it.isImage } -> "[图片]"
            else -> "[附件]"
        }
        val name = attachments.first().fileName.ifBlank { "${attachments.size} 个" }
        return if (text.isBlank()) "$label $name" else "$text $label $name"
    }
}

/** 别人转发过来的「聊天记录」。 */
data class ChatRecord(
    val title: String,
    val entries: List<ChatRecordEntry>,
    /** 原始文本，便于「复制原文」排查解析问题。 */
    val raw: String = "",
)

/**
 * 把 QQ 的「合并转发聊天记录」纯文本拆成结构化条目。
 *
 * 平台不提供任何结构化字段（没有 forward 类型），对方转发过来的东西在事件里就是一坨文本。
 * 实测有两种形态，都要吃得下：
 *
 * 1) 纯文字 + 文字在前、发送者在后
 * ```
 * [群聊的聊天记录]
 * === 消息 1 ===
 * [消息内容] 聊天记录测试1
 * [发送者] 张三
 * ```
 * 2) 图片消息——**没有 `[消息内容]` 这一行**，换成附件元信息
 * ```
 * === 消息 1 ===
 * [发送者] 张三
 * [附件1] 类型:图片 文件
 * 名:xxx.jpeg 尺寸:1254x1254 大小:474.1KB
 * URL:https://multimedia.nt.qq.com/download?...
 * ```
 *
 * 三个已经踩过的坑：
 *  1. 「消息内容」与「发送者」的先后顺序不固定，**不能一见子字段就收尾**，
 *     只能在遇到下一段 `=== 消息 N ===` 时收；否则一条消息被拆成两条。
 *  2. 图片消息没有 `[消息内容]`，只按它判断存在性会把整条记录判成普通文本。
 *  3. 记录里的附件 URL 是可用地址，能直接当图片显示，不该只显示成一段乱码。
 *
 * 拆不出来就返回 null，UI 照常当普通文本显示——宁可退化，也不能把用户打的字吞掉。
 */
object ChatRecordParser {

    private const val ENTRY_MARK = "=== 消息"
    private const val QUOTE_MARK = "[关联消息]"
    private const val TYPE_MARK = "[消息类型]"
    private const val CARD_MARK = "[卡片消息]"

    /** 卡片字段行：`title: …` / `desc: …` / `jump_url: …` / `avatar: …` 等。 */
    private val CARD_FIELD = Regex("""^(title|desc|jump_url|avatar|tag|nickname|contact|preview|source|摘要)\s*:.*""")

    /** `--- 第1条 ---` 这种引用区里的分条线，不是正文。 */
    private val QUOTE_SEP = Regex("""^-{2,}.*-{2,}$""")
    private const val SENDER_MARK = "[发送者]"
    private const val CONTENT_MARK = "[消息内容]"
    private const val ATTACH_PREFIX = "[附件"

    private val ATTACH_HEAD = Regex("""^\[附件\s*\d+\]""")
    private val HEADER = Regex("""\[(?:群聊的聊天记录|聊天记录|群聊记录|合并转发)\]""")

    /** URL 被换行后的续行：只有 URL 合法字符，没有空格和中文。 */
    private val URL_FRAGMENT = Regex("""^[A-Za-z0-9%&=/_?+\-.:]+$""")

    /** 一行里可能同时出现这些字段，所以用「找」而不是「以…开头」。 */
    private val URL_FIELD = Regex("""URL\s*:\s*(\S+)""")
    private val NAME_FIELD = Regex("""(?:文件名|文件名称|名)\s*:\s*(\S+)""")
    private val TYPE_IMAGE = Regex("""类型\s*:\s*图片""")
    private val META_FIELD = Regex("""(?:尺寸|大小|类型)\s*:""")

    /** 会话列表/气泡摘要用：`[聊天记录] 3 条`。不是记录就返回 null。 */
    fun previewOf(text: String): String? {
        val record = parse(text) ?: return null
        return "[聊天记录] ${record.entries.size} 条"
    }

    fun parse(text: String): ChatRecord? {
        if (text.length < 6) return null
        val hasEntryMark = text.contains(ENTRY_MARK)
        val hasHeader = HEADER.containsMatchIn(text)
        val hasMeta = text.contains(SENDER_MARK) || text.contains(CONTENT_MARK) || text.contains(ATTACH_PREFIX)
        if (!hasEntryMark && !(hasHeader && hasMeta)) return null

        // 先按「=== 消息 N ===」切块；没有分块标记就把整段当一块。
        val blocks = mutableListOf<MutableList<String>>()
        var block: MutableList<String>? = null
        text.lines().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith(ENTRY_MARK) -> {
                    block = mutableListOf()
                    blocks += block!!
                }

                line.isEmpty() || line == "---" || HEADER.matches(line) -> Unit

                block == null -> {
                    block = mutableListOf()
                    blocks += block!!
                    block!!.add(line)
                }

                else -> block!!.add(line)
            }
        }

        val parsed = blocks.mapNotNull { parseBlock(it) }
        if (parsed.isEmpty()) return null
        // 平台生成这段文本时会把整份记录重复一遍（真机样本：123123），
        // 而 QQ 自己只显示 3 条。只有刚好「整份重复一次」时才合并，避免误伤真的连发同样内容。
        val entries = collapseExactDouble(parsed)
        // 平台会把整份记录重复写两遍（3 条变 6 条）。entries 已经去重，
        // 但「查看原文」看的是 raw —— 那里还是双份，所以要连 raw 一起去掉后半段。
        val deduped = entries.size < parsed.size
        val rawText = if (deduped) {
            blocks.take(blocks.size / 2).joinToString("\n") { it.joinToString("\n") }
        } else {
            text
        }
        return ChatRecord(
            title = HEADER.find(text)?.value ?: "[聊天记录]",
            entries = entries,
            raw = rawText,
        )
    }

    /** 若条目正好是「前半段 + 完全一样的前半段」，只保留一份。 */
    private fun collapseExactDouble(entries: List<ChatRecordEntry>): List<ChatRecordEntry> {
        if (entries.isEmpty() || entries.size % 2 != 0) return entries
        // 只有 2 条时容易误伤「同一句话连发两遍」，所以额外要求是卡片或图片；
        // 4 条以上（如 3+3、4+4）只要求两半指纹一致。
        if (entries.size == 2) {
            val looksDuplicated = entries.all {
                it.attachments.isNotEmpty() || it.content.contains("卡片消息")
            }
            if (!looksDuplicated) return entries
        }
        val half = entries.size / 2
        val first = entries.subList(0, half).map { canonical(it) }
        val second = entries.subList(half, entries.size).map { canonical(it) }
        return if (first == second) entries.subList(0, half).toList() else entries
    }

    /** 把 `[卡片消息] 图文H5` 与后续的 `title:` / `desc:` / `jump_url:` 行拼成结构化卡片。 */
    private fun parseCardLines(lines: List<String>): ChatRecordCard {
        fun field(vararg keys: String): String {
            for (line in lines) {
                for (k in keys) {
                    val sep = when {
                        line.startsWith("$k:") -> ':'
                        line.startsWith("$k：") -> '：'
                        else -> null
                    }
                    if (sep != null) return line.substringAfter(sep).trim()
                }
            }
            return ""
        }
        return ChatRecordCard(
            title = field("title"),
            desc = field("desc"),
            url = field("jump_url"),
            avatar = field("avatar"),
            source = field("tag", "source"),
        )
    }

    /**
     * 比较用的指纹。
     *
     * 真机里重复的两份记录有两个麻烦：
     *  1. URL 的 `rkey` 每次都不同 —— 不能比 URL；
     *  2. 卡片消息里同一张卡的字段**换行顺序不一样**（一份是「摘要…desc…jump_url」，另一份是「摘要…title…desc…jump_url」），
     *     逐字比较会判成不相等。
     * 所以去掉所有空白、把字符排序后比较——同一段内容无论怎么换行都是同一个指纹。
     */
    private fun canonical(entry: ChatRecordEntry): String {
        val body = entry.content.filterNot { it.isWhitespace() }.toList().sorted().joinToString("")
        val files = entry.attachments.map { it.fileName + it.isImage }.sorted().joinToString(",")
        // 引用内容也要进指纹：同一个人引用不同内容发的两条，不能被判成重复。
        val quoted = entry.quoted.orEmpty().filterNot { it.isWhitespace() }.toList().sorted().joinToString("")
        return entry.sender + "|" + body + "|" + files + "|" + quoted
    }

    private fun parseBlock(lines: List<String>): ChatRecordEntry? {
        var sender = ""
        var fileName = ""
        var url = ""
        var isImage = false
        // 只有出现过「[附件N]」之后的行才当附件元信息看，避免把正文里恰好含「名:」的字吃掉。
        var inAttachment = false
        // 进了 [关联消息] 之后的行都属于「被引用内容」，直到 [消息类型] 收尾。
        var inQuote = false
        val quoteTexts = mutableListOf<String>()
        val texts = mutableListOf<String>()
        // 卡片字段散落在整块里（有的在 [消息内容] 行内、有的在后续行），
        // 所以不靠顺序收集，最后统一从整个 block 里扫。
        val attachments = mutableListOf<ChatRecordAttachment>()

        fun flushAttachment() {
            if (url.isNotBlank()) {
                attachments += ChatRecordAttachment(url = url, fileName = fileName, isImage = isImage)
            } else if (fileName.isNotBlank()) {
                // 有文件名却没 URL：至少留个可读的占位，别整条消息凭空消失。
                texts += if (isImage) "[图片] $fileName" else "[文件] $fileName"
            }
            fileName = ""
            url = ""
            isImage = false
            inAttachment = false
        }

        /**
         * 从一行里抠附件字段。
         *
         * 真机是**全部挤在一行**：`[附件1] 类型:图片 文件名:xxx.jpg 尺寸:1254x1254 大小:282.9KB URL:https://…`；
         * 老样本又是拆成多行的 `名:` / `尺寸:` / `URL:`。两种都得吃。
         */
        fun harvest(line: String): Boolean {
            var consumed = false
            URL_FIELD.find(line)?.let {
                url = it.groupValues[1]
                consumed = true
            }
            NAME_FIELD.find(line)?.let {
                fileName = it.groupValues[1]
                consumed = true
            }
            if (TYPE_IMAGE.containsMatchIn(line)) {
                isImage = true
                consumed = true
            }
            if (META_FIELD.containsMatchIn(line)) consumed = true
            return consumed
        }

        lines.forEach { line ->
            when {
                line.startsWith(SENDER_MARK) -> sender = line.removePrefix(SENDER_MARK).trim()

                line.startsWith(CONTENT_MARK) -> texts += line.removePrefix(CONTENT_MARK).trim()

                line.startsWith(QUOTE_MARK) -> inQuote = true

                line.startsWith(TYPE_MARK) -> inQuote = false

                line.startsWith(CARD_MARK) -> Unit

                QUOTE_SEP.matches(line) -> Unit

                // 引用区优先于附件/正文：被引用的内容里也可能带「名:」「URL:」字样。
                inQuote -> quoteTexts += line

                ATTACH_HEAD.containsMatchIn(line) -> {
                    flushAttachment()
                    inAttachment = true
                    harvest(line)
                }

                inAttachment && harvest(line) -> Unit

                // URL 被硬换行时把后续片段拼回去（片段里不会有空格和中文）
                inAttachment && url.isNotBlank() && URL_FRAGMENT.matches(line) -> url += line

                else -> texts += line
            }
        }
        flushAttachment()

        val content = texts.joinToString("\n").trim()
        val quoted = quoteTexts.joinToString("\n").trim().ifBlank { null }
        // 只有引用、没有正文也算一条（QQ 里确实能只引用不说话）。
        // 判定只需「块里出现过 [卡片消息]」；字段从整块所有行里扫，不依赖行序。
        val card = if (lines.any { it.contains(CARD_MARK) }) parseCardLines(lines) else null
        // 只有引用、没有正文也算一条（QQ 里确实能只引用不说话）；只有卡片也算。
        if (content.isEmpty() && attachments.isEmpty() && quoted == null && card == null) return null
        return ChatRecordEntry(
            sender = sender,
            content = content,
            attachments = attachments,
            quoted = quoted,
            card = card,
        )
    }
}
