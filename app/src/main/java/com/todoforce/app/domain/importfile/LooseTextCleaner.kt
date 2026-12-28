package com.todoforce.app.domain.importfile

/**
 * G2：宽松模式（扫描件 / OCR 文本）清洗。
 *
 * OCR 出来的文本常见问题：一句话被硬断成多行、每行都带项目符号或序号、
 * 页眉页脚与页码混进正文、全角空格与零宽字符、纯符号乱码行。
 * 这里做「合行 + 去噪 + 压缩空白」，让草稿区只留下可读的任务名。
 */
object LooseTextCleaner {

    data class CleanLine(val lineNumber: Int, val text: String)

    /** 短行不做合行，避免把相邻的独立条目粘在一起。 */
    private const val MIN_MERGE_LENGTH = 12

    private val ZERO_WIDTH = Regex("[\\u200B-\\u200F\\uFEFF]")
    private val WIDE_SPACES = Regex("[\\u00A0\\u2007\\u202F\\u3000\\t]")
    private val MULTI_SPACE = Regex(" {2,}")

    /** 页码 / 页脚：第 3 页、3/12、- 3 -、共 12 页 等 */
    private val PAGE_MARKERS = listOf(
        Regex("""^第\s*\d+\s*页(\s*[/／,，]?\s*(共\s*)?\d+\s*页)?$"""),
        Regex("""^\d{1,3}\s*[/／]\s*\d{1,3}$"""),
        Regex("""^[-—–\s]*\d{1,3}[-—–\s]*$"""),
        Regex("""^共\s*\d+\s*页$"""),
        Regex("""^page\s*\d+(\s*of\s*\d+)?$""", RegexOption.IGNORE_CASE),
    )

    /** 行首项目符号 / 序号 */
    private val BULLET_PREFIX = Regex(
        """^\s*(?:[•·●○◦▪▫■□◆◇★☆※*>]+|[-–—]\s+|\d{1,2}\s*[.、)）]\s*|[（(]\s*\d{1,2}\s*[)）]\s*|[一二三四五六七八九十]{1,3}\s*[、.]\s*)\s*"""
    )

    /** 冒号型字段行（时间：/地点：/日期：）不参与合行 */
    private val LABEL_PREFIX = Regex("""^(时间|日期|地点|负责人|备注|事项|内容|任务)\s*[:：]""")

    private val TIME_REGEX = Regex("""(\d{1,2})\s*:\s*(\d{2})""")
    private val DATE_REGEX = Regex("""(\d{4})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})\s*日?""")
    private val PRIORITY_WORDS = Regex("""[【\[(（]\s*(高|中|低)\s*[】\])）]|(高|中|低)\s*优先(级)?""")
    private val REPEAT_WORDS = Regex("""(每天|每周|每月|不重复)""")
    private val EDGE_PUNCT = Regex("""^[\s|、,，;；:：\-–—.。·]+|[\s|、,，;；:：\-–—·]+$""")
    private val EDGE_SYMBOL = Regex("""^[\s\-–—=*_~#<>|·•●○■□※]+|[\s\-–—=*_~#<>|·•●○■□※]+$""")

    /** 合行 + 去噪；返回值保留每段起始行号，便于报错定位。 */
    fun clean(lines: List<CleanLine>): List<CleanLine> {
        val result = mutableListOf<CleanLine>()
        lines.forEach { line ->
            val text = sanitize(line.text)
            if (text.isBlank()) return@forEach
            if (isPageMarker(text)) return@forEach
            if (text.none { it.isLetterOrDigit() }) return@forEach
            val stripped = stripBullet(text)
            if (stripped.isBlank()) return@forEach

            val last = result.lastOrNull()
            if (last != null && canMerge(last.text, stripped)) {
                result[result.lastIndex] = last.copy(text = join(last.text, stripped))
            } else {
                result += CleanLine(line.lineNumber, stripped)
            }
        }
        return result
    }

    /** 从整行里剥掉日期/时间/优先级/重复关键词，只留可读任务名。 */
    fun titleOf(line: String): String {
        var text = line
        text = DATE_REGEX.replace(text, " ")
        text = TIME_REGEX.replace(text, " ")
        text = PRIORITY_WORDS.replace(text, " ")
        text = REPEAT_WORDS.replace(text, " ")
        text = text.replace(MULTI_SPACE, " ").trim()
        text = EDGE_PUNCT.replace(text, "")
        return text.replace(MULTI_SPACE, " ").trim()
    }

    fun isPageMarker(text: String): Boolean {
        val t = text.trim()
        return PAGE_MARKERS.any { it.matches(t) }
    }

    private fun sanitize(text: String): String {
        var t = ZERO_WIDTH.replace(text, "")
        t = WIDE_SPACES.replace(t, " ")
        t = t.replace(Regex(" {2,}"), " ")
        return t.trim()
    }

    private fun stripBullet(text: String): String =
        EDGE_SYMBOL.replace(BULLET_PREFIX.replaceFirst(text, "").trim(), "").trim()

    private fun canMerge(previous: String, next: String): Boolean {
        if (previous.length < MIN_MERGE_LENGTH) return false
        if (previous.last() in "。！？!?；;：:") return false
        if (LABEL_PREFIX.containsMatchIn(next)) return false
        // 下一行自带开头的日期/时间，通常是新的条目，不合并
        if (startsWithDateTime(next)) return false
        // OCR 合行只针对中文软换行：带空格的短行更像独立条目（如「跑步 30 分钟」）
        if (next.any { it.isWhitespace() }) return false
        return true
    }

    private fun startsWithDateTime(text: String): Boolean {
        val date = DATE_REGEX.find(text)
        if (date != null && date.range.first == 0) return true
        val time = TIME_REGEX.find(text)
        return time != null && time.range.first == 0
    }

    private fun join(previous: String, next: String): String {
        val needSpace = previous.last().isLetterOrDigit() && previous.last().code < 128 &&
            next.first().isLetterOrDigit() && next.first().code < 128
        return if (needSpace) "$previous $next" else previous + next
    }
}
