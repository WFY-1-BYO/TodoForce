package com.todoforce.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.todoforce.app.MainActivity
import com.todoforce.app.R
import com.todoforce.app.data.model.AckAction

/** 强提醒通知：常驻、高优先级、全屏 Intent（锁屏直弹）。 */
object ReminderNotifier {

    const val CHANNEL_ALARM = "strong_reminder_v1"
    const val CHANNEL_STATUS = "status_v1"
    const val NOTIFICATION_ID = 9001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService<NotificationManager>() ?: return
        val alarm = NotificationChannel(
            CHANNEL_ALARM,
            "强提醒闹钟",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "到点全屏弹窗 + 循环响铃 + 持续震动"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        val status = NotificationChannel(
            CHANNEL_STATUS,
            "运行状态",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = "前台服务与可靠性状态" }
        manager.createNotificationChannel(alarm)
        manager.createNotificationChannel(status)
    }

    fun buildRingingNotification(
        context: Context,
        todoId: String,
        title: String,
        timeText: String,
        missed: Boolean = false,
    ): Notification {
        ensureChannels(context)
        val fullScreen = PendingIntent.getActivity(
            context,
            1001,
            ReminderActivity.intent(context, todoId, title, timeText, missed),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val content = PendingIntent.getActivity(
            context,
            1002,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (missed) "错过补响：$title" else "提醒：$title")
            .setContentText("$timeText · 响铃中，请点击完成或稍后")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(content)
            .addAction(0, "完成", actionIntent(context, todoId, AckAction.COMPLETE, 2001))
            .addAction(0, "稍后5分钟", actionIntent(context, todoId, AckAction.SNOOZE_5M, 2002))
            .addAction(0, "稍后10分钟", actionIntent(context, todoId, AckAction.SNOOZE_10M, 2004))
            .addAction(0, "稍后30分钟", actionIntent(context, todoId, AckAction.SNOOZE_30M, 2005))
            .addAction(0, "稍后1小时", actionIntent(context, todoId, AckAction.SNOOZE_1H, 2003))
            .build()
    }

    private fun actionIntent(context: Context, todoId: String, action: AckAction, requestCode: Int): PendingIntent {
        val intent = Intent(context, ReminderActionReceiver::class.java).apply {
            this.action = ReminderActionReceiver.ACTION_ACK
            putExtra(ReminderActionReceiver.EXTRA_TODO_ID, todoId)
            putExtra(ReminderActionReceiver.EXTRA_ACTION, action.name)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun cancel(context: Context) {
        context.getSystemService<NotificationManager>()?.cancel(NOTIFICATION_ID)
    }
}
