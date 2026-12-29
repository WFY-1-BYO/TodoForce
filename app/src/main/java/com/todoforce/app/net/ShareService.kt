package com.todoforce.app.net

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.todoforce.app.R
import com.todoforce.app.TodoForceApp
import com.todoforce.app.alarm.ReminderNotifier
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.flow.MutableStateFlow

/** N2：局域网互传运行状态（设置页展示）。 */
data class ShareState(
    val running: Boolean = false,
    val port: Int = 8765,
    val ip: String? = null,
    val ssid: String? = null,
    val password: String? = null,
    val error: String? = null,
) {
    val baseUrl: String? get() = ip?.let { "http://$it:$port" }
}

object ShareSession {
    val state = MutableStateFlow(ShareState())
}

/**
 * N2/N5：局域网互传 + MCP 前台服务。
 *  - 启动本地 HTTP（默认 8765）：网页版待办、/api/todos、/mcp
 *  - 尝试用 startLocalOnlyHotspot 自建热点；无定位权限时降级为「共用当前 Wi-Fi」
 */
class ShareService : Service() {

    private var server: LocalHttpServer? = null
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private lateinit var wifiManager: WifiManager

    override fun onCreate() {
        super.onCreate()
        wifiManager = applicationContext.getSystemService(WifiManager::class.java)
    }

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
        if (server?.isRunning == true) return

        val repo = (applicationContext as TodoForceApp).container.todoRepository
        val api = TodoApi(repo)
        val http = LocalHttpServer(PORT) { method, path, body -> api.handle(method, path, body) }
        val started = http.start()
        server = if (started) http else null
        ShareSession.state.value = ShareState(
            running = started,
            port = PORT,
            ip = localIpv4(),
            error = if (started) null else "端口 $PORT 被占用，请关闭后重试",
        )
        if (started) {
            requestHotspot()
            updateNotification()
        }
    }

    private fun startForegroundInternal() {
        val notification: Notification = NotificationCompat.Builder(this, ReminderNotifier.CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("局域网互传运行中")
            .setContentText("http://${localIpv4() ?: "本机 IP"}:$PORT")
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
                .setContentTitle("局域网互传运行中")
                .setContentText(current.baseUrl ?: "等待网络地址")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .build(),
        )
    }

    private fun requestHotspot() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine) {
            ShareSession.state.value = ShareSession.state.value.copy(
                error = "未授予定位权限，无法自动开热点；可手动开启系统热点/连同一个 Wi-Fi 后使用上方地址",
            )
            return
        }
        val callback = object : WifiManager.LocalOnlyHotspotCallback() {
            override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                reservation = res
                @Suppress("DEPRECATION")
                val config = res.wifiConfiguration
                ShareSession.state.value = ShareSession.state.value.copy(
                    ssid = config?.SSID?.trim('"'),
                    password = config?.preSharedKey?.trim('"'),
                    ip = localIpv4(),
                    error = null,
                )
                updateNotification()
            }

            override fun onStopped() {
                reservation = null
                ShareSession.state.value = ShareSession.state.value.copy(ssid = null, password = null)
            }

            override fun onFailed(reason: Int) {
                Log.w(TAG, "hotspot failed: $reason")
                ShareSession.state.value = ShareSession.state.value.copy(
                    error = "热点开启失败（$reason），可手动开启系统热点或连同一个 Wi-Fi",
                )
            }
        }
        try {
            @Suppress("DEPRECATION")
            wifiManager.startLocalOnlyHotspot(callback, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            ShareSession.state.value = ShareSession.state.value.copy(error = "系统拒绝了热点请求：${e.message}")
        } catch (e: Exception) {
            ShareSession.state.value = ShareSession.state.value.copy(error = "热点开启失败：${e.message}")
        }
    }

    private fun shutdown() {
        server?.stop()
        server = null
        runCatching { reservation?.close() }
        reservation = null
        ShareSession.state.value = ShareState()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    /** 取本机局域网 IPv4（热点下通常是 192.168.x.1 所在网段）。 */
    private fun localIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    companion object {
        private const val TAG = "ShareService"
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
