package com.todoforce.app.domain.alarm

import com.todoforce.app.data.model.ReminderAlarm

/** 系统闹钟能力抽象（Android 实现用 AlarmManager.setAlarmClock）。 */
interface AlarmGateway {
    fun set(alarm: ReminderAlarm, title: String)
    fun cancel(alarm: ReminderAlarm)

    /**
     * V2.5：带调度来源的 set（仅用于诊断记录 source）。
     * 默认实现忽略来源并转调两参版本，兼容 FakeAlarmGateway 等旧实现。
     */
    fun set(alarm: ReminderAlarm, title: String, source: String) = set(alarm, title)

    /**
     * V2.5 F1：带待办时间文案的 set。
     * 时间文案随触发 Intent 一起下发，响铃时无需先读库；默认实现兼容旧实现。
     */
    fun set(alarm: ReminderAlarm, title: String, source: String, timeText: String) = set(alarm, title, source)
}
