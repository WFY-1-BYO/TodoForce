package com.todoforce.app.alarm

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * H1：统一的「拉起全屏提醒页」入口。
 * 广播与服务都走这里，便于集中处理 Android 10+ 后台启动 Activity 被拦截的异常，
 * 由调用方结合 [ReminderSession.visible] 判断是否需要重试 / 悬浮窗兜底。
 */
object ReminderLauncher {

    /** @return true 表示 startActivity 调用成功（不代表页面已经可见）。 */
    fun launch(
        context: Context,
        todoId: String,
        title: String,
        timeText: String,
        missed: Boolean = false,
    ): Boolean = try {
        val intent = ReminderActivity.intent(context, todoId, title, timeText, missed)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ContextCompat.startActivity(context, intent, null)
        true
    } catch (e: Exception) {
        Log.w("ReminderLauncher", "startActivity blocked, will retry / overlay fallback", e)
        false
    }
}
