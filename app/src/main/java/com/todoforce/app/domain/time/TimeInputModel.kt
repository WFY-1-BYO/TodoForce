package com.todoforce.app.domain.time

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * G1：显式「时 : 分」时间输入模型。
 *
 * 纯逻辑，不依赖 Android 框架，供新建/编辑事件模态与单元测试共用：
 *  - 用户直接输入小时、分钟（分钟可精确到 1 分钟，如 18:30）；
 *  - 分钟步进（±5 分钟，自动进位/借位并按 24 小时回绕）；
 *  - 常用时刻快捷项；
 *  - 「将在 明天 18:30 提醒」预览文案。
 */
object TimeInputModel {

    /** 分钟步进粒度。 */
    const val MINUTE_STEP = 5

    /** 常用时刻快捷项（覆盖早上/中午/下班/睡前等常见提醒点）。 */
    val QUICK_TIMES: List<String> = listOf("08:00", "09:00", "12:00", "18:00", "18:30", "20:00", "22:00")

    private val WEEK_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /** 把小时/分钟文本规范化为 "HH:mm"；越界或非数字返回 null。 */
    fun normalize(hourText: String, minuteText: String): String? {
        val hour = hourText.trim().toIntOrNull() ?: return null
        val minute = minuteText.trim().toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return "%02d:%02d".format(hour, minute)
    }

    /** 解析 "HH:mm" / "H:mm"（兼容 HH:mm:ss，秒被忽略）；非法返回 null。 */
    fun parseTime(time: String?): LocalTime? {
        if (time.isNullOrBlank()) return null
        val parts = time.trim().split(":")
        if (parts.size != 2 && parts.size != 3) return null
        val normalized = normalize(parts[0], parts[1]) ?: return null
        if (parts.size == 3) {
            val second = parts[2].toIntOrNull() ?: return null
            if (second !in 0..59) return null
        }
        return try {
            LocalTime.parse(normalized)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    /** 拆成「时」「分」两段文本（编辑回显用）；未设置时间时返回空串。 */
    fun split(time: String?): Pair<String, String> {
        val parsed = parseTime(time) ?: return "" to ""
        return "%02d".format(parsed.hour) to "%02d".format(parsed.minute)
    }

    /** 打开选择器时的默认时间：当前整点后 30 分钟（如 14:12 → 14:30）。 */
    fun defaultTime(now: LocalTime = LocalTime.now()): String {
        val base = now.truncatedTo(ChronoUnit.HOURS).plusMinutes(30)
        return "%02d:%02d".format(base.hour, base.minute)
    }

    /** 分钟步进：自动跨小时/跨天回绕；time 为空时先取默认时间。 */
    fun step(time: String?, deltaMinutes: Int, now: LocalTime = LocalTime.now()): String {
        val current = parseTime(time) ?: parseTime(defaultTime(now)) ?: LocalTime.MIDNIGHT
        val total = Math.floorMod(current.hour * 60 + current.minute + deltaMinutes, 24 * 60)
        return "%02d:%02d".format(total / 60, total % 60)
    }

    /**
     * 提醒预览文案，例如：
     *  - 「将在 明天 18:30 提醒」
     *  - 「将在 12月29日（周二）18:30 提醒（提前 5 分钟，18:25 先响一次）」
     */
    fun preview(
        date: String?,
        time: String?,
        offsetMinutes: Int = 0,
        today: LocalDate = LocalDate.now(),
    ): String {
        val parsedTime = parseTime(time)
            ?: return "全天事件 · 不会响铃提醒"
        val parsedDate = parseDate(date)
            ?: return "未设置日期 · 不会响铃提醒"
        val label = dateLabel(parsedDate, today)
        val base = "将在 $label ${"%02d:%02d".format(parsedTime.hour, parsedTime.minute)} 提醒"
        val offset = offsetMinutes.coerceAtLeast(0)
        if (offset == 0) return base
        val lead = parsedTime.minusMinutes(offset.toLong())
        return "$base（提前 $offset 分钟，${"%02d:%02d".format(lead.hour, lead.minute)} 先响一次）"
    }

    /** 日期标签：今天/明天/后天，其余用「M月d日（周X）」。 */
    fun dateLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String {
        return when (date) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            today.plusDays(2) -> "后天"
            else -> "${date.monthValue}月${date.dayOfMonth}日（${weekLabel(date.dayOfWeek)}）"
        }
    }

    fun parseDate(date: String?): LocalDate? {
        if (date.isNullOrBlank()) return null
        return try {
            LocalDate.parse(date.trim())
        } catch (e: DateTimeParseException) {
            null
        }
    }

    private fun weekLabel(dayOfWeek: DayOfWeek): String = WEEK_LABELS[dayOfWeek.value - 1]
}
