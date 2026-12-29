package com.todoforce.app.net

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import kotlin.concurrent.thread

/**
 * V2.2：UDP 广播发现应答器。
 * 任意一端点「一键同步」时先发广播，另一端（App 在前台时）用这个监听回复自己的 HTTP 端口。
 */
class SyncDiscovery(
    context: Context,
    private val port: Int,
    private val replyProvider: () -> String,
) {
    private val appContext = context.applicationContext
    private var socket: DatagramSocket? = null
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
            val s = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(port))
            }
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
        const val DISCOVER_PREFIX = "TODOFORCE_DISCOVER_V1"
    }
}
