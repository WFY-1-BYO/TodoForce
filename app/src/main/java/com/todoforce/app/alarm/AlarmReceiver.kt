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

/** 闹钟到点广播：先拉起响铃，再异步记录 FIRED。 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val todoId = intent.getStringExtra(EXTRA_TODO_ID).orEmpty()
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "待办提醒" }
        val timeText = intent.getStringExtra(EXTRA_TIME_TEXT).orEmpty()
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
        val appContext = context.applicationContext
        // V2.5 F1：先响铃（用 Intent 自带 title/timeText，不读库），再异步写库
        AlarmFireHandler(
            ring = { id, finalTitle, rawTimeText, plannedAt ->
                ReminderService.start(
                    context = appContext,
                    todoId = id,
                    title = finalTitle,
                    timeText = rawTimeText,
                    triggerAt = plannedAt,
                )
            },
            showFullScreen = { id, finalTitle, displayTime ->
                ReminderLauncher.launch(appContext, id, finalTitle, displayTime)
            },
            persist = { id -> app.container.coordinator.onFired(id) },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            onFinished = { pending.finish() },
        ).dispatch(
            todoId = todoId,
            alarmId = alarmId,
            title = title,
            timeText = timeText,
            triggerAt = triggerAt.takeIf { it > 0L },
        )
    }

    companion object {
        const val ACTION_FIRE = "com.todoforce.app.action.ALARM_FIRE"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_TODO_ID = "extra_todo_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_KIND = "extra_kind"
        /** V2.5：计划触发时刻（毫秒），用于到达/响铃埋点匹配与偏差计算。 */
        const val EXTRA_TRIGGER_AT = "extra_trigger_at"
        /** V2.5 F1：待办时间文案，随触发 Intent 传入，避免响铃前先读库。 */
        const val EXTRA_TIME_TEXT = "extra_time_text"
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
