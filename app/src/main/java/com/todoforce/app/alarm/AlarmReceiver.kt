package com.todoforce.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.todoforce.app.TodoForceApp
import com.todoforce.app.data.model.AckAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 闹钟到点广播：记录 FIRED 并拉起前台响铃服务。 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val todoId = intent.getStringExtra(EXTRA_TODO_ID).orEmpty()
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "待办提醒" }
        val triggerAt = intent.getLongExtra(EXTRA_TRIGGER_AT, 0L)
        // V2.5：到达埋点——onReceive 第一行记录到达时刻，异步写 DataStore，不阻塞响铃
        AlarmTraceStore.get(context).recordArrivedAsync(
            todoId = todoId,
            title = title,
            triggerAt = triggerAt,
            arrivedAt = System.currentTimeMillis(),
        )
        val pending = goAsync()
        val app = context.applicationContext as TodoForceApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (alarmId.isNotBlank()) {
                    app.container.coordinator.onFired(alarmId)
                }
                val todo = app.container.todoRepository.getById(todoId)
                val timeText = todo?.time.orEmpty()
                val finalTitle = todo?.title ?: title
                // H1：广播里直接拉起全屏页（首发），服务随后接手重试与兜底，
                // 这样即使服务启动稍慢，用户也能第一时间看到关铃界面。
                ReminderLauncher.launch(
                    context.applicationContext,
                    todoId,
                    finalTitle,
                    timeText.ifBlank { "现在" },
                )
                ReminderService.start(
                    context = context,
                    todoId = todoId,
                    title = finalTitle,
                    timeText = timeText,
                    triggerAt = triggerAt.takeIf { it > 0L },
                )
            } catch (e: Exception) {
                Log.e("AlarmReceiver", "handle fire failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.todoforce.app.action.ALARM_FIRE"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_TODO_ID = "extra_todo_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_KIND = "extra_kind"
        /** V2.5：计划触发时刻（毫秒），用于到达/响铃埋点匹配与偏差计算。 */
        const val EXTRA_TRIGGER_AT = "extra_trigger_at"
    }
}

/** 通知按钮/全屏页按钮的“完成 / 稍后”广播。 */
class ReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_ACK) return
        val todoId = intent.getStringExtra(EXTRA_TODO_ID).orEmpty()
        val actionName = intent.getStringExtra(EXTRA_ACTION).orEmpty()
        val action = runCatching { AckAction.valueOf(actionName) }.getOrNull() ?: return
        val pending = goAsync()
        val app = context.applicationContext as TodoForceApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (todoId.isNotBlank()) {
                    app.container.coordinator.acknowledge(todoId, action)
                }
            } catch (e: Exception) {
                Log.e("ReminderAction", "ack failed", e)
            } finally {
                ReminderService.stop(context)
                ReminderNotifier.cancel(context)
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ACK = "com.todoforce.app.action.ACK"
        const val EXTRA_TODO_ID = "extra_todo_id"
        const val EXTRA_ACTION = "extra_action"
    }
}
