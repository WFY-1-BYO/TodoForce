package com.todoforce.app.domain.alarm

import com.todoforce.app.data.model.ReminderAlarm

/** 系统闹钟能力抽象（Android 实现用 AlarmManager.setAlarmClock）。 */
interface AlarmGateway {
    fun set(alarm: ReminderAlarm, title: String)
    fun cancel(alarm: ReminderAlarm)
}
