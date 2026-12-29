package com.todoforce.app.net

import android.content.Context
import android.os.Build
import com.todoforce.app.TodoForceApp
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

/**
 * V2.2：本机局域网服务宿主。
 *  - 只要 App 在前台，就保证 HTTP(8765) + UDP 发现应答(8766) 可用，供「一键同步」/MCP/浏览器访问
 *  - 不再自动创建 LocalOnlyHotspot（用户直接用系统热点或同一 Wi-Fi）
 */
object LanSyncHost {

    private var server: LocalHttpServer? = null
    private var discovery: SyncDiscovery? = null
    private var appContext: Context? = null

    @Synchronized
    fun ensureStarted(context: Context): Boolean {
        val app = context.applicationContext
        appContext = app
        if (server?.isRunning == true) {
            updateState()
            return true
        }
        val container = (app as TodoForceApp).container
        val id = deviceId(app)
        val name = deviceName()
        val api = TodoApi(
            repo = container.todoRepository,
            deviceId = id,
            deviceName = name,
            port = ShareService.PORT,
        )
        val http = LocalHttpServer(ShareService.PORT) { method, path, body -> api.handle(method, path, body) }
        val started = http.start()
        server = if (started) http else null
        if (started) {
            discovery?.stop()
            discovery = SyncDiscovery(app, SyncDiscovery.PORT) {
                SyncCodec.encodeDevice(id, name, ShareService.PORT)
            }.also { it.start() }
        }
        updateState(error = if (started) null else "端口 ${ShareService.PORT} 被占用，请关闭后重试")
        return started
    }

    @Synchronized
    fun stop() {
        discovery?.stop()
        discovery = null
        server?.stop()
        server = null
        ShareSession.state.value = ShareSession.state.value.copy(
            running = false,
            ip = null,
            background = false,
        )
    }

    fun isRunning(): Boolean = server?.isRunning == true

    fun updateState(background: Boolean? = null, error: String? = null) {
        val current = ShareSession.state.value
        val running = server?.isRunning == true
        ShareSession.state.value = current.copy(
            running = running,
            port = ShareService.PORT,
            ip = localIpv4(),
            background = background ?: current.background,
            error = error ?: if (running) null else current.error,
        )
    }

    fun deviceId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun deviceName(): String =
        listOf(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty())
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "TodoForce 设备" }

    data class LocalNetwork(val interfaceName: String, val ip: String, val prefixLength: Int)

    /**
     * 本机局域网信息（热点下手机通常是 192.168.x.1）。
     * 优先 Wi-Fi / 热点网卡，避免双开移动数据时误取蜂窝内网 10.x 地址。
     */
    fun localNetwork(): LocalNetwork? = runCatching {
        val candidates = NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { iface ->
                iface.interfaceAddresses.mapNotNull { addr ->
                    val inet = addr.address as? Inet4Address ?: return@mapNotNull null
                    if (!inet.isSiteLocalAddress) return@mapNotNull null
                    Triple(iface.name.lowercase(), iface.name, inet.hostAddress ?: return@mapNotNull null) to addr
                }
            }
        val preferredNames = listOf("wlan", "ap", "softap", "swlan", "wifi", "eth")
        val chosen = candidates.firstOrNull { (info, _) ->
            preferredNames.any { info.first.startsWith(it) }
        } ?: candidates.firstOrNull()
        chosen?.let { (info, addr) ->
            LocalNetwork(
                interfaceName = info.second,
                ip = info.third,
                prefixLength = addr.networkPrefixLength.toInt().takeIf { it in 0..32 } ?: 24,
            )
        }
    }.getOrNull()

    fun localIpv4(): String? = localNetwork()?.ip

    private const val PREFS = "todoforce_device"
    private const val KEY_DEVICE_ID = "device_id"
}
