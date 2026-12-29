package com.todoforce.app.net

import android.content.Context
import android.util.Log
import com.todoforce.app.TodoForceApp
import com.todoforce.app.widget.TodayWidgetProvider
import java.net.DatagramPacket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * V2.2：热点一键同步。
 * 1) UDP 广播发现（快）→ 2) 同网段 /24 HTTP 扫描兜底（稳）
 * 3) 把自己的全量快照 POST 给对端，对端合并后返回它的全量快照，本机再合并 → 两端并集一致
 */
object PeerSync {

    data class Peer(val ip: String, val port: Int, val name: String, val deviceId: String)

    data class Outcome(val peerName: String, val added: Int, val updated: Int, val total: Int)

    suspend fun sync(
        context: Context,
        timeoutMs: Long = 1500L,
        manualHost: String? = null,
    ): Result<Outcome> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext as TodoForceApp
            val container = app.container
            if (!LanSyncHost.ensureStarted(context)) {
                return@withContext Result.failure(
                    IllegalStateException("本机互传服务启动失败：端口 ${ShareService.PORT} 被占用")
                )
            }
            val selfId = LanSyncHost.deviceId(context)
            val peer = if (!manualHost.isNullOrBlank()) {
                parseManualPeer(manualHost)
                    ?: return@withContext Result.failure(IllegalStateException("对端地址格式不正确，请输入如 192.168.43.2"))
            } else {
                val peers = discover(context, selfId, timeoutMs)
                peers.firstOrNull()
                    ?: return@withContext Result.failure(
                        IllegalStateException(
                            "未发现另一端设备：请确认两端已连同一热点/Wi-Fi 且都打开了 TodoForce；" +
                                "部分校园/公共 Wi-Fi 禁止设备互访，可改开手机热点，或点「手动输入 IP」"
                        )
                    )
            }
            try {
                val local = container.todoRepository.exportAll()
                val payload = SyncCodec.encodeSnapshot(selfId, LanSyncHost.deviceName(), local)
                val url = URL("http://${peer.ip}:${peer.port}/api/sync")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 4000
                    readTimeout = 12000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                val body = try {
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (code !in 200..299) {
                        return@withContext Result.failure(IllegalStateException("同步失败：对端返回 HTTP $code"))
                    }
                    text
                } finally {
                    conn.disconnect()
                }
                val snapshot = SyncCodec.decodeSnapshot(body)
                    ?: return@withContext Result.failure(IllegalStateException("同步响应解析失败，请确认另一端版本一致"))
                val merged = container.todoRepository.mergeFromPeer(snapshot.todos)
                TodayWidgetProvider.requestRefresh(context)
                Result.success(
                    Outcome(
                        peerName = snapshot.deviceName.ifBlank { peer.name },
                        added = merged.added,
                        updated = merged.updated,
                        total = merged.total,
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "sync failed", e)
                Result.failure(IllegalStateException("同步失败：${e.message ?: "网络异常"}"))
            }
        }

    suspend fun discover(context: Context, selfId: String, timeoutMs: Long = 1500L): List<Peer> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, Peer>()
            runCatching { discoverUdp(selfId, timeoutMs, found) }
                .onFailure { Log.w(TAG, "udp discovery failed", it) }
            if (found.isEmpty()) {
                runCatching { discoverHttpScan(selfId, found) }
                    .onFailure { Log.w(TAG, "http scan failed", it) }
            }
            found.values.toList()
        }

    private fun discoverUdp(selfId: String, timeoutMs: Long, found: MutableMap<String, Peer>) {
        val socket = MulticastSocket().apply {
            broadcast = true
            timeToLive = 1
            soTimeout = 250
        }
        try {
            val payload = SyncDiscovery.DISCOVER_PREFIX.toByteArray(Charsets.UTF_8)
            val targets = broadcastTargets() + SyncDiscovery.MULTICAST_GROUP
            targets.forEach { host ->
                runCatching {
                    socket.send(
                        DatagramPacket(
                            payload,
                            payload.size,
                            InetAddress.getByName(host),
                            SyncDiscovery.PORT,
                        )
                    )
                }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            val buffer = ByteArray(1024)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val info = SyncCodec.decodeDevice(String(packet.data, 0, packet.length, Charsets.UTF_8)) ?: continue
                    if (info.deviceId == selfId) continue
                    val ip = packet.address?.hostAddress ?: continue
                    found[info.deviceId] = Peer(ip, info.port, info.name, info.deviceId)
                    break
                } catch (_: SocketTimeoutException) {
                    // keep waiting until deadline
                }
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun discoverHttpScan(selfId: String, found: MutableMap<String, Peer>) {
        val network = LanSyncHost.localNetwork() ?: return
        val localIp = network.ip
        val prefix = localIp.substringBeforeLast('.', missingDelimiterValue = "")
        if (prefix.isBlank()) return
        val pool = Executors.newFixedThreadPool(64)
        try {
            val futures = (1..254).mapNotNull { host ->
                val ip = "$prefix.$host"
                if (ip == localIp) return@mapNotNull null
                pool.submit(Callable {
                    val url = URL("http://$ip:${ShareService.PORT}/api/device")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 200
                        readTimeout = 200
                        requestMethod = "GET"
                    }
                    try {
                        if (conn.responseCode == 200) {
                            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val info = SyncCodec.decodeDevice(text)
                            if (info != null && info.deviceId != selfId) {
                                Peer(ip, info.port, info.name, info.deviceId)
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                    } catch (_: Exception) {
                        null
                    } finally {
                        conn.disconnect()
                    }
                })
            }
            val deadline = System.currentTimeMillis() + 2500
            futures.forEach { future ->
                if (found.isNotEmpty()) return@forEach
                val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(50L)
                val peer = runCatching { future.get(remaining, TimeUnit.MILLISECONDS) }.getOrNull() ?: return@forEach
                found[peer.deviceId] = peer
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun broadcastTargets(): List<String> {
        val targets = linkedSetOf("255.255.255.255")
        runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }
                .mapNotNull { it.broadcast?.hostAddress }
                .forEach { targets += it }
        }
        LanSyncHost.localIpv4()?.substringBeforeLast('.', missingDelimiterValue = "")?.takeIf { it.isNotBlank() }?.let {
            targets += "$it.255"
        }
        return targets.toList()
    }

    /** 手动输入：支持 192.168.1.5、192.168.1.5:8765、http://ip:port。 */
    internal fun parseManualPeer(input: String): Peer? {
        val cleaned = input.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .trimEnd('/')
        if (cleaned.isBlank()) return null
        val hostPort = cleaned.substringBefore('/')
        val host = hostPort.substringBefore(':').trim()
        if (host.isBlank()) return null
        val port = hostPort.substringAfter(':', "").toIntOrNull()
            ?.takeIf { it in 1..65535 } ?: ShareService.PORT
        return Peer(ip = host, port = port, name = host, deviceId = "manual:$host:$port")
    }

    private const val TAG = "PeerSync"
}
