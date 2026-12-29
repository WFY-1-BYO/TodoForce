package com.todoforce.app.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** V2.3：同 Wi-Fi 发现失败时的手动 IP 兜底解析。 */
class PeerSyncTest {

    @Test
    fun `plain ip uses default share port`() {
        val peer = PeerSync.parseManualPeer("192.168.43.2")
        assertEquals("192.168.43.2", peer?.ip)
        assertEquals(ShareService.PORT, peer?.port)
    }

    @Test
    fun `ip with port and scheme is parsed`() {
        val peer = PeerSync.parseManualPeer(" http://172.20.13.102:9000/ ")
        assertEquals("172.20.13.102", peer?.ip)
        assertEquals(9000, peer?.port)
    }

    @Test
    fun `invalid port falls back to default`() {
        val peer = PeerSync.parseManualPeer("10.0.0.5:99999")
        assertEquals("10.0.0.5", peer?.ip)
        assertEquals(ShareService.PORT, peer?.port)
    }

    @Test
    fun `blank input returns null`() {
        assertNull(PeerSync.parseManualPeer("   "))
    }
}
