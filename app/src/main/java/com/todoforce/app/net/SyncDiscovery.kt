package com.todoforce.app.net

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import kotlin.concurrent.thread

/**
 * V2.3：局域网发现应答器。
 * 同时监听：
 *  - UDP 广播（255.255.255.255 / 子网广播）
 *  - UDP 多播（224.0.0.167:8766，LocalSend 同类做法，跨 /24 的校园 Wi-Fi 也能找到）
 * 任意一端点「一键同步」时发探测包，另一端（App 前台）回复自己的 HTTP 端口。
 */
class SyncDiscovery(
    context: Context,
    private val port: Int,
    private val replyProvider: () -> String,
) {
    private val appContext = context.applicationContext
    private var socket: MulticastSocket? = null
    private var worker: Thread? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start() {
        if (socket != null) return
        try {
            val lock = runCatching {
                (appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                    ?.createMulticastLock("todoforce-sync")
                    ?.apply {
                        setReferenceCounted(false)
                        acquire()
                    }
            }.getOrNull()
            multicastLock = lock
            val s = MulticastSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(port))
            }
            // 加入多播组（失败不影响广播接收）
            val iface = LanSyncHost.localNetwork()?.interfaceName
                ?.let { runCatching { NetworkInterface.getByName(it) }.getOrNull() }
            runCatching {
                if (iface != null) {
                    s.joinGroup(
                        InetSocketAddress(InetAddress.getByName(MULTICAST_GROUP), port),
                        iface,
                    )
                } else {
                    s.joinGroup(InetAddress.getByName(MULTICAST_GROUP))
                }
            }.onFailure { Log.w(TAG, "join multicast failed", it) }
            socket = s
            worker = thread(isDaemon = true, name = "todoforce-discovery") {
                val buffer = ByteArray(1024)
                while (!s.isClosed) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        s.receive(packet)
                        val message = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        if (message.startsWith(DISCOVER_PREFIX)) {
                            val reply = replyProvider().toByteArray(Charsets.UTF_8)
                            s.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                        }
                    } catch (e: Exception) {
                        if (s.isClosed) break
                        Log.w(TAG, "discovery receive failed", e)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "discovery start failed", e)
            runCatching { socket?.close() }
            socket = null
        }
    }

    fun stop() {
        runCatching { socket?.close() }
        socket = null
        worker = null
        runCatching { multicastLock?.release() }
        multicastLock = null
    }

    companion object {
        private const val TAG = "SyncDiscovery"
        const val PORT = 8766
        const val MULTICAST_GROUP = "224.0.0.167"
        const val DISCOVER_PREFIX = "TODOFORCE_DISCOVER_V1"
    }
}
