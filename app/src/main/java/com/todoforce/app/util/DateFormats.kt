package com.todoforce.app.util

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 中文日期/时间展示工具（PRD 方案B 文案）。 */
object DateFormats {

    private val WEEK_CN = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    private val WEEK_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun weekdayCn(date: LocalDate): String = WEEK_CN[date.dayOfWeek.value - 1]

    fun weekdayShort(date: LocalDate): String = WEEK_SHORT[date.dayOfWeek.value - 1]

    fun isWeekend(date: LocalDate): Boolean = date.dayOfWeek.value >= 6

    /** “12月12日” */
    fun monthDayCn(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

    /** “今天 12月12日 周六” */
    fun todayHeader(date: LocalDate, today: LocalDate = LocalDate.now()): String =
        "${if (date == today) "今天 " else ""}${monthDayCn(date)} ${weekdayCn(date)}"

    fun formatTime(time: LocalTime): String = time.format(timeFmt)

    fun formatDate(date: LocalDate): String = date.format(dateFmt)

    /** 倒数日文案：今天 / 还有 N 天 / 已过 N 天。 */
    fun countdownLabel(days: Long?): String = when {
        days == null -> "—"
        days == 0L -> "今天"
        days > 0 -> "还有 $days 天"
        else -> "已过 ${-days} 天"
    }

    fun monthTitle(date: LocalDate): String = "${date.year}年${date.monthValue}月"

    fun monthTitle(month: java.time.YearMonth): String = "${month.year}年${month.monthValue}月"
}
