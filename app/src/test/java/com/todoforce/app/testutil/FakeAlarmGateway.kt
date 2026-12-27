package com.todoforce.app.testutil

import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.domain.alarm.AlarmGateway

/** 测试用的闹钟网关：记录 set/cancel 调用，不触碰系统 AlarmManager。 */
class FakeAlarmGateway : AlarmGateway {
    val scheduled = mutableMapOf<String, ReminderAlarm>()
    val cancelled = mutableListOf<String>()

    override fun set(alarm: ReminderAlarm, title: String) {
        scheduled[alarm.id] = alarm
    }

    override fun cancel(alarm: ReminderAlarm) {
        cancelled += alarm.id
        scheduled.remove(alarm.id)
    }
}
