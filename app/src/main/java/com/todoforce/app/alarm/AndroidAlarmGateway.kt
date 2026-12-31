package com.todoforce.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.todoforce.app.MainActivity
import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.domain.alarm.AlarmGateway

/**
 * AlarmManager.setAlarmClock() 实现：系统级精确闹钟，Doze 下仍能准时（vivo/Android10 保活第一层）。
 * 若精确闹钟权限被收回，则退化为 setAndAllowWhileIdle，保证仍有提醒。
 */
class AndroidAlarmGateway(private val context: Context) : AlarmGateway {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun set(alarm: ReminderAlarm, title: String) {
        set(alarm, title, AlarmTraceStore.SOURCE_SCHEDULE)
    }

    override fun set(alarm: ReminderAlarm, title: String, source: String) {
        set(alarm, title, source, "")
    }

    override fun set(alarm: ReminderAlarm, title: String, source: String, timeText: String) {
        val showIntent = PendingIntent.getActivity(
            context,
            showRequestCode(alarm),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_TODO_ID, alarm.todoId)
            },
            pendingFlags(),
        )
        val clockInfo = AlarmManager.AlarmClockInfo(alarm.triggerAt, showIntent)
        val fireIntent = firePendingIntent(alarm, title, timeText)
        val api = try {
            if (canScheduleExact()) {
                alarmManager.setAlarmClock(clockInfo, fireIntent)
                AlarmTraceStore.API_ALARM_CLOCK
            } else {
                // V2.3：精确闹钟权限被收回时，先用 setExactAndAllowWhileIdle 兜底，仍失败才退化
                try {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAt, fireIntent)
                    AlarmTraceStore.API_EXACT_ALLOW_WHILE_IDLE
                } catch (e: SecurityException) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAt, fireIntent)
                    AlarmTraceStore.API_ALLOW_WHILE_IDLE
                }
            }
        } catch (e: SecurityException) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAt, fireIntent)
                AlarmTraceStore.API_EXACT_ALLOW_WHILE_IDLE
            } catch (e2: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAt, fireIntent)
                AlarmTraceStore.API_ALLOW_WHILE_IDLE
            }
        }
        // V2.5：可观测性埋点——异步落诊断记录，不阻塞闹钟注册
        AlarmTraceStore.get(context).recordScheduledAsync(
            todoId = alarm.todoId,
            title = title,
            triggerAt = alarm.triggerAt,
            scheduledAt = System.currentTimeMillis(),
            api = api,
            source = source,
        )
    }

    override fun cancel(alarm: ReminderAlarm) {
        alarmManager.cancel(firePendingIntent(alarm, "", ""))
    }

    fun canScheduleExact(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) alarmManager.canScheduleExactAlarms() else true

    private fun firePendingIntent(alarm: ReminderAlarm, title: String, timeText: String): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_FIRE
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmReceiver.EXTRA_TODO_ID, alarm.todoId)
            putExtra(AlarmReceiver.EXTRA_TITLE, title)
            putExtra(AlarmReceiver.EXTRA_KIND, alarm.kind.name)
            // V2.5：携带计划触发时刻，用于到达埋点与偏差计算
            putExtra(AlarmReceiver.EXTRA_TRIGGER_AT, alarm.triggerAt)
            // V2.5 F1：携带待办时间文案，到点响铃无需先读库
            putExtra(AlarmReceiver.EXTRA_TIME_TEXT, timeText)
        }
        return PendingIntent.getBroadcast(context, fireRequestCode(alarm), intent, pendingFlags())
    }

    private fun fireRequestCode(alarm: ReminderAlarm): Int =
        (alarm.id.hashCode() and 0x7FFFFFFF)

    private fun showRequestCode(alarm: ReminderAlarm): Int =
        (alarm.id.hashCode() xor 0x5F5F5F) and 0x7FFFFFFF

    private fun pendingFlags(): Int =
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    companion object {
        const val EXTRA_TODO_ID = "extra_todo_id"
    }
}
