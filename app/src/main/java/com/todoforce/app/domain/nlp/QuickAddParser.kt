package com.todoforce.app.domain.nlp

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatRule
import com.todoforce.app.data.model.RepeatRuleCodec
import com.todoforce.app.data.model.RepeatType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/**
 * N4：中文自然语言快速添加（纯规则、完全离线、可单测）。
 *
 * 支持的句式（可任意组合）：
 *  - 日期：今天/明天/后天/大后天、周三/本周五/下周二、12月31日、3天后、下周
 *  - 时间：下午3点 / 3点半 / 15:30 / 晚上8点 / 中午12点 / 明晚
 *  - 重复：每天、每周、每周一三五、每月、每年、每隔2天/3周/2个月
 *  - 提醒提前量：提前10分钟 / 提前半小时 / 提前1小时
 *  - 优先级：重要 / 紧急 / 不急
 *
 * 解析后剩余文本作为标题；未识别日期默认今天，仅给了时间且已过则顺延到明天。
 */
object QuickAddParser {

    data class Result(
        val title: String,
        val date: String?,
        val time: String?,
        val repeatType: RepeatType,
        val repeatDetail: String?,
        val priority: Priority,
        val offsetMinutes: Int,
        val hits: List<String>,
    )

    private val WEEK_MAP = mapOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '日' to 7, '天' to 7,
    )

    private val REPEAT_CUSTOM = Regex("每\\s*隔?\\s*([0-9一二三四五六七八九十两]+)\\s*(天|日|周|星期|月|年)")
    private val REPEAT_WEEK_DAYS = Regex(
        "每\\s*(?:周|星期|礼拜)\\s*([一二三四五六日天](?:[、,，和及]?\\s*[一二三四五六日天])*)"
    )
    private val REPEAT_SIMPLE = Regex("每天|每日|天天|每周|每星期|每个星期|每月|每个月|每年")
    private val OFFSET_HALF = Regex("提前\\s*半\\s*个?\\s*小时")
    private val OFFSET = Regex("提前\\s*([0-9一二三四五六七八九十两]+)\\s*(分钟|分|个?小时)")
    /** V2.2：「两分钟后」「半小时后」「1小时后」等相对时间。 */
    private val TIME_AFTER_HALF_HOUR = Regex("半\\s*个?\\s*小时\\s*(?:后|之后|以后)")
    private val TIME_AFTER_HOURS = Regex("([0-9一二三四五六七八九十两]+)\\s*个?\\s*(?:小时|钟头)\\s*(?:后|之后|以后)")
    private val TIME_AFTER_MINUTES = Regex("([0-9一二三四五六七八九十两]+)\\s*分钟\\s*(?:后|之后|以后)")
    private val PRIORITY_HIGH = Regex("非常重要|重要|紧急|加急|高优先")
    private val PRIORITY_LOW = Regex("不急|有空|随时")
    private val RELATIVE_NIGHT = Regex("(今|明|后)晚")
    private val DATE_RELATIVE = Regex("大后天|后天|明天|明日|今天|今日")
    private val DATE_AFTER_DAYS = Regex("([0-9一二三四五六七八九十两]+)\\s*天\\s*[后之]\\s*后?")
    private val DATE_AFTER_WEEKS = Regex("([0-9一二三四五六七八九十两]+)\\s*个?\\s*周\\s*[后之]\\s*后?")
    private val DATE_MONTH_DAY = Regex("([0-9]{1,2})\\s*月\\s*([0-9]{1,2})\\s*[日号]")
    private val DATE_NEXT_MONTH_DAY = Regex("下个?月\\s*([0-9]{1,2})\\s*[日号]")
    private val DATE_NEXT_WEEKDAY = Regex("下\\s*(?:个)?\\s*(?:周|星期|礼拜)\\s*([一二三四五六日天])")
    private val DATE_THIS_WEEKDAY = Regex("(本|这)?\\s*(?:周|星期|礼拜)\\s*([一二三四五六日天])")
    private val TIME = Regex(
        "(凌晨|早上|早晨|上午|中午|下午|傍晚|晚上|夜里|半夜)?\\s*" +
            "([0-9]{1,2}|[一二三四五六七八九十两]{1,3})\\s*[点時时:：]\\s*" +
            "([0-9]{1,2}|半|一刻|三刻|[一二三四五六七八九十]{1,3})?\\s*分?"
    )

    fun parse(raw: String, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): Result {
        val cutter = Cutter(raw)
        var repeatType = RepeatType.NONE
        var repeatDetail: String? = null
        var date: LocalDate? = null
        var time: LocalTime? = null
        var priority = Priority.MEDIUM
        var offset = 0
        val hits = mutableListOf<String>()

        // 1) 重复（先处理，避免「每周一」被当成日期「周一」）
        cutter.find(REPEAT_WEEK_DAYS)?.let { m ->
            val days = m.groupValues[1].filter { it in WEEK_MAP }.map { WEEK_MAP.getValue(it) }.distinct().sorted()
            repeatType = RepeatType.WEEKLY
            repeatDetail = RepeatRuleCodec.encode(RepeatRule(RepeatType.WEEKLY, 1, days))
            hits += "重复：每周" + days.joinToString("、") { weekdayName(it) }
        } ?: cutter.find(REPEAT_CUSTOM)?.let { m ->
            val step = cnNumber(m.groupValues[1])?.coerceAtLeast(1) ?: 1
            when (m.groupValues[2]) {
                "天", "日" -> {
                    repeatType = RepeatType.CUSTOM
                    repeatDetail = RepeatRuleCodec.encode(RepeatRule(RepeatType.CUSTOM, step, unit = "day"))
                    hits += "重复：每 $step 天"
                }
                "周", "星期" -> {
                    repeatType = RepeatType.CUSTOM
                    repeatDetail = RepeatRuleCodec.encode(RepeatRule(RepeatType.CUSTOM, step, unit = "week"))
                    hits += "重复：每 $step 周"
                }
                "月" -> {
                    repeatType = RepeatType.CUSTOM
                    repeatDetail = RepeatRuleCodec.encode(RepeatRule(RepeatType.CUSTOM, step, unit = "month"))
                    hits += "重复：每 $step 个月"
                }
                else -> {
                    repeatType = RepeatType.CUSTOM
                    repeatDetail = RepeatRuleCodec.encode(RepeatRule(RepeatType.CUSTOM, step * 12, unit = "month"))
                    hits += "重复：每 $step 年"
                }
            }
        } ?: cutter.find(REPEAT_SIMPLE)?.let { m ->
            when (m.value) {
                "每天", "每日", "天天" -> RepeatType.DAILY
                "每月", "每个月" -> RepeatType.MONTHLY
                "每年" -> RepeatType.CUSTOM
                else -> RepeatType.WEEKLY
            }.let { type ->
                repeatType = type
                repeatDetail = if (type == RepeatType.CUSTOM) {
                    RepeatRuleCodec.encode(RepeatRule(RepeatType.CUSTOM, 12, unit = "month"))
                } else {
                    null
                }
                hits += "重复：${m.value}"
            }
        }

        // 2) 提前量（先于时间，避免「提前2小时」里的 2 被当成 2 点）
        cutter.find(OFFSET_HALF)?.let {
            offset = 30
            hits += "提前 30 分钟"
        } ?: cutter.find(OFFSET)?.let { m ->
            val value = cnNumber(m.groupValues[1]) ?: 0
            offset = if (m.groupValues[2].endsWith("小时")) value * 60 else value
            hits += "提前 $offset 分钟"
        }

        // 3) 相对时间（「两分钟后」等，优先级高于普通日期/时间解析）
        var relativeMinutes: Int? = null
        cutter.find(TIME_AFTER_HALF_HOUR)?.let {
            relativeMinutes = 30
            hits += "时间：30 分钟后"
        } ?: cutter.find(TIME_AFTER_HOURS)?.let { m ->
            val hours = cnNumber(m.groupValues[1]) ?: 0
            relativeMinutes = hours * 60
            hits += "时间：$hours 小时后"
        } ?: cutter.find(TIME_AFTER_MINUTES)?.let { m ->
            val minutes = cnNumber(m.groupValues[1]) ?: 0
            relativeMinutes = minutes
            hits += "时间：$minutes 分钟后"
        }

        // 4) 日期
        var nightDefault = false
        cutter.find(RELATIVE_NIGHT)?.let { m ->
            date = when (m.groupValues[1]) {
                "明" -> today.plusDays(1)
                "后" -> today.plusDays(2)
                else -> today
            }
            nightDefault = true
            hits += "日期：${m.value}"
        } ?: cutter.find(DATE_RELATIVE)?.let { m ->
            date = when (m.value) {
                "今天", "今日" -> today
                "明天", "明日" -> today.plusDays(1)
                "后天" -> today.plusDays(2)
                else -> today.plusDays(3)
            }
            hits += "日期：${m.value}"
        } ?: cutter.find(DATE_AFTER_DAYS)?.let { m ->
            val days = cnNumber(m.groupValues[1]) ?: 0
            date = today.plusDays(days.toLong())
            hits += "日期：$days 天后"
        } ?: cutter.find(DATE_AFTER_WEEKS)?.let { m ->
            val weeks = cnNumber(m.groupValues[1]) ?: 0
            date = today.plusWeeks(weeks.toLong())
            hits += "日期：$weeks 周后"
        } ?: cutter.find(DATE_NEXT_WEEKDAY)?.let { m ->
            val target = WEEK_MAP[m.groupValues[1].firstOrNull()] ?: 1
            val base = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            date = base.plusDays((target - 1).toLong())
            hits += "日期：下周${weekdayName(target)}"
        } ?: cutter.find(DATE_THIS_WEEKDAY)?.let { m ->
            val target = WEEK_MAP[m.groupValues[2].firstOrNull()] ?: 1
            val explicitThisWeek = m.groupValues[1].isNotEmpty()
            val candidate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusDays((target - 1).toLong())
            date = if (!explicitThisWeek && candidate.isBefore(today)) candidate.plusWeeks(1) else candidate
            hits += "日期：${if (date == candidate) "本周" else "下周"}${weekdayName(target)}"
        } ?: cutter.find(DATE_NEXT_MONTH_DAY)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = today.plusMonths(1)
            date = LocalDate.of(month.year, month.monthValue, day.coerceIn(1, month.lengthOfMonth()))
            hits += "日期：${date!!.monthValue}月${date.dayOfMonth}日"
        } ?: cutter.find(DATE_MONTH_DAY)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return@let
            val day = m.groupValues[2].toIntOrNull() ?: return@let
            if (month !in 1..12 || day !in 1..31) return@let
            var candidate = LocalDate.of(today.year, month, day.coerceAtMost(31).coerceAtLeast(1))
            if (candidate.isBefore(today)) candidate = candidate.plusYears(1)
            date = candidate
            hits += "日期：${candidate.monthValue}月${candidate.dayOfMonth}日"
        }

        // 5) 时间
        if (time == null && relativeMinutes == null) {
            cutter.find(TIME)?.let { m ->
                val period = m.groupValues[1]
                val hour = cnNumber(m.groupValues[2]) ?: return@let
                val minuteText = m.groupValues[3]
                val minute = when {
                    minuteText.isBlank() -> 0
                    minuteText == "半" -> 30
                    minuteText == "一刻" -> 15
                    minuteText == "三刻" -> 45
                    else -> cnNumber(minuteText) ?: 0
                }
                if (hour in 0..23 && minute in 0..59) {
                    time = LocalTime.of(adjustHour(hour, period), minute)
                    hits += "时间：${time.format(DateTimeFormatter.ofPattern("HH:mm"))}"
                }
            }
        }
        val parsedTime = time
        if (parsedTime == null) {
            if (nightDefault) {
                time = LocalTime.of(20, 0)
                hits += "时间：20:00（晚上）"
            }
        } else if (nightDefault && parsedTime.hour in 0..11) {
            // 「明晚8点」= 20:00，而不是早上 8 点
            val shifted = parsedTime.plusHours(12)
            time = shifted
            hits += "时间：${shifted.format(DateTimeFormatter.ofPattern("HH:mm"))}（晚上）"
        }

        // 6) 优先级
        cutter.find(PRIORITY_HIGH)?.let {
            priority = Priority.HIGH
            hits += "优先级：高"
        } ?: cutter.find(PRIORITY_LOW)?.let {
            priority = Priority.LOW
            hits += "优先级：低"
        }

        val title = cleanTitle(cutter.remaining())
        val finalDate: LocalDate
        val relative = relativeMinutes
        if (relative != null) {
            // 相对分钟数：按当前时分加，跨天自动顺延到明天
            val target = java.time.LocalDateTime.of(today, now).plusMinutes(relative.toLong())
            date = target.toLocalDate()
            time = target.toLocalTime().withSecond(0).withNano(0)
            finalDate = target.toLocalDate()
        } else {
            // 只说了时间没说日期：今天的这个点已过就顺延到明天
            finalDate = when {
                date == null && time != null -> {
                    val instant = java.time.LocalDateTime.of(today, time)
                    if (instant.isBefore(java.time.LocalDateTime.of(today, now))) today.plusDays(1) else today
                }
                date == null -> today
                else -> date!!
            }
        }
        return Result(
            title = title,
            date = finalDate.toString(),
            time = time?.format(DateTimeFormatter.ofPattern("HH:mm")),
            repeatType = repeatType,
            repeatDetail = repeatDetail,
            priority = priority,
            offsetMinutes = offset,
            hits = hits,
        )
    }

    private fun adjustHour(hour: Int, period: String): Int = when (period) {
        "下午", "傍晚", "晚上", "夜里" -> if (hour < 12) hour + 12 else hour
        "中午" -> if (hour in 1..2) hour + 12 else hour
        "凌晨" -> if (hour == 12) 0 else hour
        "半夜" -> if (hour < 6) hour else if (hour == 12) 0 else hour + 12
        else -> hour
    }

    private fun weekdayName(value: Int): String = when (value) {
        1 -> "一"
        2 -> "二"
        3 -> "三"
        4 -> "四"
        5 -> "五"
        6 -> "六"
        else -> "日"
    }

    /** 去掉命中的时间/日期片段后剩余文本，清理口语前缀与标点。 */
    fun cleanTitle(raw: String): String {
        var title = raw.replace("\u0000", "").trim()
        title = title.replace(Regex("^(记得|提醒我|提醒|帮我|麻烦|要|需要|安排)\\s*"), "")
        title = title.replace(Regex("\\s*(的时候|这件事|一下)\\s*$"), "")
        title = title.replace(Regex("^[\\s,，。、;；:：\\-—]+"), "")
        title = title.replace(Regex("[\\s,，。、;；:：\\-—]+$"), "")
        title = title.replace(Regex("\\s{2,}"), " ").trim()
        return title.ifBlank { "待办" }
    }

    private fun cnNumber(text: String): Int? {
        if (text.isBlank()) return null
        text.forEach { if (it.isDigit()) return text.toIntOrNull() }
        val digits = mapOf(
            '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
            '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9,
        )
        if (text == "十") return 10
        if (text.startsWith("十")) return 10 + (digits[text.last()] ?: 0)
        if (text.endsWith("十")) return (digits[text.first()] ?: 1) * 10
        if (text.length == 3 && text[1] == '十') {
            val tens = digits[text[0]] ?: 1
            val ones = digits[text[2]] ?: 0
            return tens * 10 + ones
        }
        return digits[text.first()]
    }

    /** 记录已消费的字符位置，避免同片段被重复识别（如「每周一」再被当成「周一」）。 */
    private class Cutter(private val text: String) {
        private val used = BooleanArray(text.length)

        fun find(regex: Regex): MatchResult? = regex.findAll(text).firstOrNull { match ->
            (match.range.first..match.range.last).none { index -> used.getOrElse(index) { true } }
        }?.also { match ->
            for (i in match.range) if (i in used.indices) used[i] = true
        }

        fun remaining(): String = buildString {
            text.forEachIndexed { index, ch -> if (!used.getOrElse(index) { true }) append(ch) else append('\u0000') }
        }
    }
}
