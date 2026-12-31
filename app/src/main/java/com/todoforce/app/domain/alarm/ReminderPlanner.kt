package com.todoforce.app.domain.alarm

import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.RepeatRule
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoItem
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class PlannedTrigger(val kind: AlarmKind, val atMillis: Long)

/**
 * 纯函数式提醒时间计算：不依赖 Android 框架，便于单元测试。
 * 规则（PRD P0）：
 *  - 有日期 + 有时间为可提醒项；时间空 = 全天，不注册闹钟。
 *  - 提前 N 分钟（0 表示不注册提前闹钟）+ 到点，均使用精确闹钟。
 *  - 已过期的时间点不再注册，交由“错过补响”扫描处理。
 */
object ReminderPlanner {

    val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    /** V2.2：支持可选的秒（HH:mm:ss），让「N 分钟后」测试提醒可以精确到秒。 */
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm[:ss]")

    fun parseDate(date: String?): LocalDate? {
        if (date.isNullOrBlank()) return null
        return try {
            LocalDate.parse(date.trim(), DATE_FMT)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    fun parseTime(time: String?): LocalTime? {
        if (time.isNullOrBlank()) return null
        return try {
            LocalTime.parse(time.trim(), TIME_FMT)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    /** 把待办的日期+时间解析成绝对时刻；全天或无日期返回 null。 */
    fun exactInstant(item: TodoItem, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        val date = parseDate(item.date) ?: return null
        val time = parseTime(item.time) ?: return null
        return LocalDateTime.of(date, time).atZone(zone).toInstant()
    }

    /** 生成未来的提醒点（过期的不返回）。 */
    fun triggersFor(item: TodoItem, now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<PlannedTrigger> {
        val exact = exactInstant(item, zone) ?: return emptyList()
        val result = mutableListOf<PlannedTrigger>()
        val offset = item.reminderOffsetMinutes.coerceAtLeast(0)
        if (offset > 0) {
            val leadAt = exact.minusSeconds(offset * 60L)
            if (leadAt.isAfter(now)) result += PlannedTrigger(AlarmKind.LEAD, leadAt.toEpochMilli())
        }
        if (exact.isAfter(now)) result += PlannedTrigger(AlarmKind.EXACT, exact.toEpochMilli())
        return result
    }

    /** 提前提醒时刻（offset=0 返回 null）。 */
    fun leadInstant(item: TodoItem, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        val exact = exactInstant(item, zone) ?: return null
        val offset = item.reminderOffsetMinutes
        return if (offset > 0) exact.minusSeconds(offset * 60L) else null
    }

    /** 是否已过期（有日期时间且严格早于 now；V2.5 F3：now == exact 不算过期）。 */
    fun isOverdue(item: TodoItem, now: Instant, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val exact = exactInstant(item, zone) ?: return false
        return exact.isBefore(now)
    }

    fun snoozeUntil(now: Instant, minutes: Int): Instant = now.plusSeconds(minutes * 60L)

    /**
     * 重复任务的下一次触发时刻（用于“完成自动生成下周期实例”）。
     * 无法计算（不重复 / 超过结束日期）返回 null。
     */
    fun nextOccurrence(item: TodoItem, after: Instant, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        if (item.repeatType == RepeatType.NONE) return null
        val date = parseDate(item.date) ?: return null
        val time = parseTime(item.time) ?: LocalTime.MIDNIGHT
        val rule = item.repeatRule
        val endDate = parseDate(rule.endDate)

        var candidate: LocalDate = date
        var guard = 0
        while (guard++ < 500) {
            candidate = when (item.repeatType) {
                RepeatType.DAILY -> candidate.plusDays(rule.interval.coerceAtLeast(1).toLong())
                RepeatType.WEEKLY -> nextByDaysOfWeek(candidate, rule.daysOfWeek, rule.interval.coerceAtLeast(1))
                RepeatType.MONTHLY -> candidate.plusMonths(rule.interval.coerceAtLeast(1).toLong())
                RepeatType.CUSTOM -> nextCustom(candidate, rule)
                else -> return null
            }
            val candidateInstant = LocalDateTime.of(candidate, time).atZone(zone).toInstant()
            if (endDate != null && candidate.isAfter(endDate)) return null
            if (candidateInstant.isAfter(after)) return candidateInstant
        }
        return null
    }

    /** H3：自定义重复 —— 每隔 N 天/周/月（周可指定星期几），未指定单位时按字段推断。 */
    private fun nextCustom(base: LocalDate, rule: RepeatRule): LocalDate {
        val step = rule.interval.coerceAtLeast(1)
        return when (rule.unit) {
            "week" -> nextByDaysOfWeek(base, rule.daysOfWeek, step)
            "month" -> base.plusMonths(step.toLong())
            "day" -> base.plusDays(step.toLong())
            else -> when {
                !rule.daysOfWeek.isNullOrEmpty() -> nextByDaysOfWeek(base, rule.daysOfWeek, step)
                rule.dayOfMonth != null -> base.plusMonths(step.toLong())
                else -> base.plusDays(step.toLong())
            }
        }
    }

    /** H3：把重复规则翻译成中文短描述（新建页实时预览用）。 */
    fun describeRepeat(type: RepeatType, rule: RepeatRule): String {
        val base = when (type) {
            RepeatType.NONE -> return "不重复"
            RepeatType.DAILY -> if (rule.interval <= 1) "每天" else "每 ${rule.interval} 天"
            RepeatType.WEEKLY -> if (rule.interval <= 1) "每周" else "每 ${rule.interval} 周"
            RepeatType.MONTHLY -> if (rule.interval <= 1) "每月" else "每 ${rule.interval} 个月"
            RepeatType.CUSTOM -> {
                val step = rule.interval.coerceAtLeast(1)
                when (rule.unit) {
                    "week" -> if (step <= 1) "每周" else "每 $step 周"
                    "month" -> if (step <= 1) "每月" else "每 $step 个月"
                    "day" -> if (step <= 1) "每天" else "每 $step 天"
                    else -> when {
                        !rule.daysOfWeek.isNullOrEmpty() -> if (step <= 1) "每周" else "每 $step 周"
                        rule.dayOfMonth != null -> if (step <= 1) "每月" else "每 $step 个月"
                        else -> if (step <= 1) "每天" else "每 $step 天"
                    }
                }
            }
        }
        val days = rule.daysOfWeek
            ?.mapNotNull { runCatching { DayOfWeek.of(it) }.getOrNull() }
            ?.let { list -> list.joinToString("、") { weekdayLabel(it.value) } }
        val withDays = if (days.isNullOrBlank()) base else "$base · $days"
        val end = parseDate(rule.endDate)
        return if (end == null) withDays else "$withDays · 直到 ${formatDate(end)}"
    }

    private fun weekdayLabel(value: Int): String =
        when (value) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            else -> "周日"
        }

    /** weekly：优先按 daysOfWeek（1=周一）找下一个命中日，否则按 interval 周推进。 */
    private fun nextByDaysOfWeek(base: LocalDate, daysOfWeek: List<Int>?, interval: Int): LocalDate {
        if (daysOfWeek.isNullOrEmpty()) return base.plusWeeks(interval.toLong())
        val allowed = daysOfWeek.mapNotNull { runCatching { DayOfWeek.of(it) }.getOrNull() }.toSet()
        if (allowed.isEmpty()) return base.plusWeeks(interval.toLong())
        var next = base.plusDays(1)
        var guard = 0
        while (guard++ < 14) {
            if (next.dayOfWeek in allowed) return next
            next = next.plusDays(1)
        }
        return base.plusWeeks(interval.toLong())
    }

    /** 倒数日剩余天数（今天为 0，未来为正，过去为负）。 */
    fun daysUntil(date: String?, today: LocalDate): Long? {
        val target = parseDate(date) ?: return null
        return java.time.temporal.ChronoUnit.DAYS.between(today, target)
    }

    fun formatDate(date: LocalDate): String = date.format(DATE_FMT)
    fun formatTime(time: LocalTime): String = time.format(DateTimeFormatter.ofPattern("HH:mm"))
}
