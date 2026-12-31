package com.todoforce.app.alarm

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * V2.5 F1：到点触发处理顺序——**先响铃，后落库**。
 *
 * 原实现先做 onFired（DB get + upsert + cancel）再读库、才拉起响铃，
 * 若 DB 慢/被锁，铃就跟着晚。现在：
 *  1) 同步阶段直接用 Intent 里已有的 title / timeText 启动前台响铃服务与全屏页（不读库）；
 *  2) 异步协程再写库（失败只记日志，不影响响铃）。
 */
class AlarmFireHandler(
    private val ring: (todoId: String, title: String, timeText: String, triggerAt: Long?) -> Unit,
    private val showFullScreen: (todoId: String, title: String, timeText: String) -> Unit,
    private val persist: suspend (alarmId: String) -> Unit,
    private val scope: CoroutineScope,
    private val onFinished: () -> Unit = {},
) {

    fun dispatch(
        todoId: String,
        alarmId: String,
        title: String,
        timeText: String,
        triggerAt: Long?,
    ) {
        val finalTitle = title.ifBlank { "待办提醒" }
        val finalTimeText = timeText.ifBlank { "现在" }

        // 1) 先响铃：启动前台服务
        runCatching { ring(todoId, finalTitle, timeText, triggerAt) }
            .onFailure { Log.e(TAG, "start ringing failed", it) }
        // 2) 再拉全屏关铃页（广播里首发，服务随后重试与兜底）
        runCatching { showFullScreen(todoId, finalTitle, finalTimeText) }
            .onFailure { Log.e(TAG, "launch full screen failed", it) }
        // 3) 最后异步落库（FIRED + firedAt + cancel 该 PendingIntent），失败不影响响铃
        scope.launch {
            try {
                if (alarmId.isNotBlank()) persist(alarmId)
            } catch (e: Exception) {
                Log.e(TAG, "persist onFired failed, ringing already started", e)
            } finally {
                onFinished()
            }
        }
    }

    companion object {
        private const val TAG = "AlarmFireHandler"
    }
}
