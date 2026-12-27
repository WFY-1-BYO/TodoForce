package com.todoforce.app.domain.alarm

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F8：耳机 / 外放输出路由选择。 */
class RingRouteTest {

    @Test
    fun `wired usb and bluetooth devices are treated as headphones`() {
        assertTrue(RingRoute.hasHeadphones(listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET)))
        assertTrue(RingRoute.hasHeadphones(listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)))
        assertTrue(RingRoute.hasHeadphones(listOf(AudioDeviceInfo.TYPE_USB_HEADSET)))
        assertTrue(RingRoute.hasHeadphones(listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
    }

    @Test
    fun `speaker and earpiece are not headphones`() {
        assertFalse(RingRoute.hasHeadphones(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertFalse(RingRoute.hasHeadphones(listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)))
        assertFalse(RingRoute.hasHeadphones(emptyList()))
    }

    @Test
    fun `usage and stream follow route`() {
        assertEquals(AudioAttributes.USAGE_MEDIA, RingRoute.usage(true))
        assertEquals(AudioAttributes.USAGE_ALARM, RingRoute.usage(false))
        assertEquals(AudioManager.STREAM_MUSIC, RingRoute.stream(true))
        assertEquals(AudioManager.STREAM_ALARM, RingRoute.stream(false))
    }
}
