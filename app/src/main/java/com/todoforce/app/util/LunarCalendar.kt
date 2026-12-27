package com.todoforce.app.util

import android.icu.util.ChineseCalendar
import java.time.LocalDate
import java.time.ZoneId

/** 农历小字与常见节日（ICU 内置中国农历，无需外部数据表）。 */
object LunarCalendar {

    private val LUNAR_DAYS = listOf(
        "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
    )
    private val LUNAR_MONTHS = listOf(
        "正月", "二月", "三月", "四月", "五月", "六月",
        "七月", "八月", "九月", "十月", "冬月", "腊月",
    )
    private val SOLAR_FESTIVALS = mapOf(
        1 to 1 to "元旦",
        2 to 14 to "情人节",
        5 to 1 to "劳动节",
        6 to 1 to "儿童节",
        10 to 1 to "国庆",
        12 to 25 to "圣诞",
    )
    private val LUNAR_FESTIVALS = mapOf(
        1 to 1 to "春节",
        1 to 15 to "元宵",
        5 to 5 to "端午",
        7 to 7 to "七夕",
        8 to 15 to "中秋",
        9 to 9 to "重阳",
    )

    data class Lunar(val month: Int, val day: Int, val isLeap: Boolean) {
        val monthLabel: String get() = (if (isLeap) "闰" else "") + LUNAR_MONTHS[(month - 1).coerceIn(0, 11)]
        val dayLabel: String get() = LUNAR_DAYS[(day - 1).coerceIn(0, 29)]
    }

    fun of(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Lunar? {
        return try {
            val calendar = ChineseCalendar()
            calendar.timeInMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val month = calendar.get(ChineseCalendar.MONTH) + 1
            val day = calendar.get(ChineseCalendar.DAY_OF_MONTH)
            val leap = calendar.get(ChineseCalendar.IS_LEAP_MONTH) == 1
            Lunar(month, day, leap)
        } catch (e: Throwable) {
            null
        }
    }

    /** 月历小字：节日优先，其次“初一→月名”，其余为农历日。 */
    fun label(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        val solar = SOLAR_FESTIVALS[date.monthValue to date.dayOfMonth]
        val lunar = of(date, zone)
        val lunarFestival = lunar?.let { LUNAR_FESTIVALS[it.month to it.day] }
        return when {
            lunarFestival != null -> lunarFestival
            solar != null -> solar
            lunar == null -> ""
            lunar.day == 1 -> lunar.monthLabel
            else -> lunar.dayLabel
        }
    }

    fun isFestival(date: LocalDate): Boolean {
        val lunar = of(date) ?: return SOLAR_FESTIVALS.containsKey(date.monthValue to date.dayOfMonth)
        return SOLAR_FESTIVALS.containsKey(date.monthValue to date.dayOfMonth) ||
            LUNAR_FESTIVALS.containsKey(lunar.month to lunar.day)
    }
}
