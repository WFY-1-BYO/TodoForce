package com.todoforce.app.alarm

import android.content.Context
import android.util.Log
import com.todoforce.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 应用启动时（含被系统回收后冷启）的补响检查（T4）。
 * V2.3：被超级省电/后台清理/强杀后，闹钟可能已被系统清除；
 * 启动时先从 Room 重建全部未来提醒，再检查过期 PENDING →
 * 标记 MISSED（missedRecall=true）并立刻全屏循环响铃。
 */
object MissedRecallGate {

    fun scanOnAppStart(
        container: AppContainer,
        context: Context,
        onMissed: (() -> Unit)? = null,
    ) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val missed = container.coordinator.scanMissed()
                // 兜底重建：任何方式被清后台后，打开 App 即恢复全部待触发闹钟
                val rescheduled = runCatching { container.coordinator.rescheduleAll() }
                    .onFailure { Log.e("MissedRecallGate", "reschedule failed", it) }
                    .getOrDefault(0)
                Log.i("MissedRecallGate", "startup scan missed=${missed.size} rescheduled=$rescheduled")
                if (missed.isNotEmpty()) {
                    // V2.3：被超级省电/后台清理杀掉后再次打开 App，补发错过的提醒
                    val first = missed.first()
                    runCatching {
                        ReminderService.start(
                            context = context,
                            todoId = first.id,
                            title = first.title,
                            timeText = first.time ?: "",
                            missed = true,
                        )
                    }.onFailure { Log.e("MissedRecallGate", "start missed reminder failed", it) }
                    onMissed?.invoke()
                }
            } catch (e: Exception) {
                Log.e("MissedRecallGate", "scan failed", e)
            }
        }
    }
}
