package com.todoforce.app.net

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.todoforce.app.R
import com.todoforce.app.alarm.ReminderNotifier
import kotlinx.coroutines.flow.MutableStateFlow

/** N2/V2.2：局域网互传 + MCP 运行状态（设置页展示）。 */
data class ShareState(
    /** 本机 HTTP 服务是否已就绪（App 前台会自动启动）。 */
    val running: Boolean = false,
    /** 是否开启了「后台常驻互传」前台服务。 */
    val background: Boolean = false,
    val port: Int = ShareService.PORT,
    val ip: String? = null,
    val error: String? = null,
) {
    val baseUrl: String? get() = ip?.let { "http://$it:$port" }
    val mcpUrl: String? get() = baseUrl?.let { "$it/mcp" }
}

object ShareSession {
    val state = MutableStateFlow(ShareState())
}

/**
 * V2.2：后台常驻互传 + MCP 前台服务。
 *  - 实际 HTTP(8765) 与 UDP 发现(8766) 由 [LanSyncHost] 统一托管；App 前台即就绪
 *  - 本服务只负责在切后台/锁屏后保活，并展示常驻通知
 *  - 不再自动创建 LocalOnlyHotspot：直接使用系统热点或同一 Wi-Fi
 */
class ShareService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                shutdown()
                stopSelf()
                START_NOT_STICKY
            }
            else -> {
                startShare()
                START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun startShare() {
        ReminderNotifier.ensureChannels(this)
        startForegroundInternal()
        val started = LanSyncHost.ensureStarted(this)
        LanSyncHost.updateState(background = true, error = if (started) null else "端口 $PORT 被占用，请关闭后重试")
        if (started) updateNotification()
    }

    private fun startForegroundInternal() {
        val notification: Notification = NotificationCompat.Builder(this, ReminderNotifier.CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("热点互传后台运行中")
            .setContentText(ShareSession.state.value.baseUrl ?: "http://${LanSyncHost.localIpv4() ?: "本机 IP"}:$PORT")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            },
        )
    }

    private fun updateNotification() {
        val manager = getSystemService<android.app.NotificationManager>() ?: return
        val current = ShareSession.state.value
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(this, ReminderNotifier.CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("热点互传后台运行中")
                .setContentText(current.baseUrl ?: "等待网络地址")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .build(),
        )
    }

    private fun shutdown() {
        ShareSession.state.value = ShareSession.state.value.copy(background = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    companion object {
        const val ACTION_START = "com.todoforce.app.action.SHARE_START"
        const val ACTION_STOP = "com.todoforce.app.action.SHARE_STOP"
        const val PORT = 8765
        private const val NOTIFICATION_ID = 9002

        fun start(context: Context) {
            val intent = Intent(context, ShareService::class.java).apply { action = ACTION_START }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ShareService::class.java).apply { action = ACTION_STOP })
        }
    }
}
