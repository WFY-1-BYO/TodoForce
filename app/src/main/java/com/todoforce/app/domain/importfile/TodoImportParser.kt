package com.todoforce.app.domain.importfile

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 解析出的一行草稿。valid=false 的行标红但不阻塞其它行入库。 */
data class ParsedTodo(
    val lineNumber: Int,
    val rawLine: String,
    val title: String,
    val date: String?,
    val time: String?,
    val priority: Priority,
    val repeatType: RepeatType,
    val note: String?,
    val valid: Boolean = true,
    val errors: List<String> = emptyList(),
    val selected: Boolean = true,
)

data class ParseResult(
    val items: List<ParsedTodo>,
    val headerDetected: Boolean,
    val looseMode: Boolean,
    val warnings: List<String> = emptyList(),
) {
    val validItems: List<ParsedTodo> get() = items.filter { it.valid }
    val invalidCount: Int get() = items.count { !it.valid }
}

/**
 * TodoForce 导入格式 v1 解析器（PRD 第6节）。
 *
 * 严格模式：
 *  ```
 *  # TodoForce 导入文件 v1
 *  # 生成日期: 2026-12-26
 *  任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
 *  -----|------|------|--------|------|------
 *  背单词 | 2026-12-27 | 07:00 | 高 | 每天 | Unit5
 *  ```
 * 宽松模式：整行作为任务名，正则提取日期/时间，失败置全天。
 * 无表头时自动使用宽松模式。
 */
object TodoImportParser {

    const val HEADER_SPEC = "任务名 | 日期 | 时间 | 优先级 | 重复 | 备注"

    private val TIME_REGEX = Regex("""(\d{1,2})\s*[:：]\s*(\d{2})""")
    private val DATE_REGEX = Regex("""(\d{4})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})\s*日?""")
    private val SEPARATOR_REGEX = Regex("""^[\s\-|:]+$""")
    private val DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-M-d")

    fun parse(raw: String, looseMode: Boolean = false): ParseResult {
        val text = raw.removePrefix("\uFEFF")
        val lines = text.split("\n", "\r\n", "\r")
        val warnings = mutableListOf<String>()
        val body = lines.mapIndexed { index, line -> index + 1 to line }
            .filter { it.second.isNotBlank() }
            .filterNot { (_, line) -> line.trimStart().startsWith("#") }

        val headerDetected = body.any { (_, line) -> isHeaderLine(line) }
        val effectiveLoose = looseMode || !headerDetected
        val items = mutableListOf<ParsedTodo>()

        if (effectiveLoose) {
            // G2：扫描件/OCR 文本先清洗（合行、去页码/项目符号/乱码），再逐条解析
            val cleaned = LooseTextCleaner.clean(
                body.map { (lineNo, line) -> LooseTextCleaner.CleanLine(lineNo, normalizePipes(line)) }
            ).filterNot { isHeaderLine(it.text) }
            cleaned.forEach { items += parseLoose(it.lineNumber, it.text, warnings) }
        } else {
            body.forEach { (lineNo, rawLine) ->
                val line = normalizePipes(rawLine.trim())
                if (isHeaderLine(line) || SEPARATOR_REGEX.matches(line)) return@forEach
                items += parseStrict(lineNo, line, warnings)
            }
        }

        if (!headerDetected && !looseMode) {
            warnings += "未检测到表头，已按宽松模式逐行解析"
        }
        return ParseResult(items, headerDetected, effectiveLoose, warnings)
    }

    private fun isHeaderLine(line: String): Boolean {
        val normalized = normalizePipes(line).replace(" ", "").replace("\t", "")
        return normalized.startsWith("任务名") && normalized.contains("日期") && normalized.contains("备注")
    }

    private fun normalizePipes(line: String): String =
        line.replace('｜', '|').replace('　', ' ')

    private fun parseStrict(lineNo: Int, line: String, warnings: MutableList<String>): ParsedTodo {
        val cells = normalizePipes(line).split("|").map { it.trim() }
        val title = cells.getOrElse(0) { "" }
        val dateRaw = cells.getOrElse(1) { "" }
        val timeRaw = cells.getOrElse(2) { "" }
        val priorityRaw = cells.getOrElse(3) { "" }
        val repeatRaw = cells.getOrElse(4) { "" }
        val noteExtra = if (cells.size > 6) cells.drop(6).filter { it.isNotEmpty() } else emptyList()
        val noteMain = cells.getOrElse(5) { "" }
        val note = (listOf(noteMain) + noteExtra).filter { it.isNotEmpty() }
            .joinToString(" | ")
            .ifEmpty { null }

        val errors = mutableListOf<String>()
        if (title.isBlank()) errors += "任务名不能为空"

        val date = parseDateOrNull(dateRaw)
        if (dateRaw.isNotEmpty() && date == null) errors += "日期格式应为 YYYY-MM-DD（已置空）"
        val time = parseTimeOrNull(timeRaw)
        if (timeRaw.isNotEmpty() && time == null) errors += "时间格式应为 HH:MM（已置全天）"

        val priority = parsePriority(priorityRaw)
        if (priorityRaw.isNotEmpty() && priority == null) errors += "优先级应为 高/中/低（已置中）"
        val repeat = parseRepeat(repeatRaw)
        if (repeatRaw.isNotEmpty() && repeat == null) errors += "重复应为 不重复/每天/每周/每月（已置不重复）"

        if (errors.isNotEmpty()) warnings += "第${lineNo}行：${errors.joinToString("；")}"

        return ParsedTodo(
            lineNumber = lineNo,
            rawLine = line,
            title = title,
            date = date,
            time = time,
            priority = priority ?: Priority.MEDIUM,
            repeatType = repeat ?: RepeatType.NONE,
            note = note,
            valid = title.isNotBlank(),
            errors = errors,
            selected = title.isNotBlank(),
        )
    }

    private fun parseLoose(lineNo: Int, line: String, warnings: MutableList<String>): ParsedTodo {
        val dateMatch = DATE_REGEX.find(line)
        val date = dateMatch?.let { m ->
            runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()
        }?.format(DateTimeFormatter.ISO_LOCAL_DATE)

        val timeMatch = TIME_REGEX.find(line)
        val time = timeMatch?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) "%02d:%02d".format(h, min) else null
        }

        val priority = when {
            line.contains("高优先") || line.contains("【高】") -> Priority.HIGH
            line.contains("低优先") || line.contains("【低】") -> Priority.LOW
            else -> Priority.MEDIUM
        }
        val repeat = when {
            line.contains("每天") -> RepeatType.DAILY
            line.contains("每周") -> RepeatType.WEEKLY
            line.contains("每月") -> RepeatType.MONTHLY
            else -> RepeatType.NONE
        }
        // G2：任务名只保留可读文字（去掉日期/时间/优先级/重复等已提取的词）
        val title = LooseTextCleaner.titleOf(line).ifBlank { line.trim() }
        if (title.isBlank()) warnings += "第${lineNo}行：任务名为空，已跳过"
        return ParsedTodo(
            lineNumber = lineNo,
            rawLine = line,
            title = title,
            date = date,
            time = time,
            priority = priority,
            repeatType = repeat,
            note = null,
            valid = title.isNotBlank(),
            errors = if (title.isBlank()) listOf("任务名不能为空") else emptyList(),
            selected = title.isNotBlank(),
        )
    }

    fun parseDateOrNull(value: String): String? {
        if (value.isBlank()) return null
        return try {
            LocalDate.parse(value.trim(), DATE_FORMATTER)
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    fun parseTimeOrNull(value: String): String? {
        if (value.isBlank()) return null
        return try {
            val t = LocalTime.parse(value.trim(), DateTimeFormatter.ofPattern("H:mm"))
            "%02d:%02d".format(t.hour, t.minute)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    private fun parsePriority(value: String): Priority? = when (value.trim().uppercase()) {
        "", "中", "MEDIUM" -> Priority.MEDIUM
        "高", "HIGH" -> Priority.HIGH
        "低", "LOW" -> Priority.LOW
        else -> null
    }

    private fun parseRepeat(value: String): RepeatType? = when (value.trim()) {
        "" -> RepeatType.NONE
        "不重复" -> RepeatType.NONE
        "每天" -> RepeatType.DAILY
        "每周" -> RepeatType.WEEKLY
        "每月" -> RepeatType.MONTHLY
        else -> null
    }
}
