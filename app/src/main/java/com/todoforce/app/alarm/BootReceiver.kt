package com.todoforce.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.todoforce.app.TodoForceApp
import com.todoforce.app.domain.alarm.ReminderPlanner
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 开机/时间变更/覆盖安装后：重排未来闹钟 + 扫描过期 PENDING 补响（T4）。
 * 同时提供 adb 模拟入口：`adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -n com.todoforce.app/.alarm.BootReceiver`
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in HANDLED_ACTIONS) return
        val pending = goAsync()
        val app = context.applicationContext as TodoForceApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val rescheduled = app.container.coordinator.rescheduleAll(AlarmTraceStore.SOURCE_BOOT)
                val missed = app.container.coordinator.scanMissed()
                Log.i("BootReceiver", "action=$action rescheduled=$rescheduled missed=${missed.size}")
                missed.firstOrNull()?.let { item ->
                    val triggerAt = ReminderPlanner.exactInstant(item, ZoneId.systemDefault())
                        ?.toEpochMilli() ?: 0L
                    // V2.5：补发埋点——source=BOOT
                    AlarmTraceStore.get(context).recordFallbackAsync(
                        todoId = item.id,
                        title = item.title,
                        triggerAt = triggerAt,
                        at = System.currentTimeMillis(),
                        source = AlarmTraceStore.SOURCE_BOOT,
                    )
                    ReminderService.start(
                        context = context,
                        todoId = item.id,
                        title = item.title,
                        timeText = item.time ?: "",
                        missed = true,
                        triggerAt = triggerAt.takeIf { it > 0L },
                    )
                }
            } catch (e: Exception) {
                Log.e("BootReceiver", "boot handling failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
        )
    }
}
