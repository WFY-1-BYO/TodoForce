package com.todoforce.app.domain.focus

import com.todoforce.app.data.model.FocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T6 倒计时状态机单测。 */
class FocusTimerTest {

    @Test
    fun `initial state paused with full duration`() {
        val timer = FocusTimer(25 * 60, "专注写作")
        assertEquals(FocusState.PAUSED, timer.state)
        assertEquals(25 * 60, timer.remainingSeconds)
        assertEquals("25:00", timer.display())
        assertEquals(0f, timer.progress(), 0.001f)
    }

    @Test
    fun `tick only counts down while running`() {
        val timer = FocusTimer(60, "写作")
        assertFalse(timer.tick())
        assertEquals(60, timer.remainingSeconds)

        assertTrue(timer.startOrResume())
        timer.tick()
        assertEquals(59, timer.remainingSeconds)
        assertTrue(timer.pause())
        timer.tick()
        assertEquals(59, timer.remainingSeconds)

        assertTrue(timer.startOrResume())
        repeat(59) { timer.tick() }
        assertEquals(0, timer.remainingSeconds)
        assertTrue(timer.isFinished)
        assertEquals(1, timer.finishCount)
    }

    @Test
    fun `finish fires exactly once`() {
        val timer = FocusTimer(2, "写字")
        timer.startOrResume()
        assertFalse(timer.tick())
        assertTrue(timer.tick())
        assertEquals(1, timer.finishCount)
        assertFalse(timer.tick())
        assertEquals(1, timer.finishCount)
        assertFalse(timer.startOrResume())
    }

    @Test
    fun `reset to new preset restarts paused`() {
        val timer = FocusTimer(25 * 60, "写作")
        timer.startOrResume()
        repeat(10) { timer.tick() }
        timer.resetTo(5)
        assertEquals(FocusState.PAUSED, timer.state)
        assertEquals(300, timer.totalSeconds)
        assertEquals("05:00", timer.display())
        assertEquals(0f, timer.progress(), 0.001f)
    }

    @Test
    fun `abort stops progression`() {
        val timer = FocusTimer(60, "写作")
        timer.startOrResume()
        timer.tick()
        timer.abort()
        assertEquals(FocusState.ABORTED, timer.state)
        assertFalse(timer.tick())
        assertFalse(timer.startOrResume())
        assertEquals(59, timer.remainingSeconds)
    }

    @Test
    fun `toggle switches running and paused`() {
        val timer = FocusTimer(30, "x")
        assertTrue(timer.toggle())
        assertTrue(timer.isRunning)
        assertTrue(timer.toggle())
        assertEquals(FocusState.PAUSED, timer.state)
    }

    @Test
    fun `progress reflects elapsed portion`() {
        val timer = FocusTimer(10, "x")
        timer.startOrResume()
        repeat(5) { timer.tick() }
        assertEquals(0.5f, timer.progress(), 0.001f)
    }

    @Test
    fun `presets match spec`() {
        assertEquals(listOf(5, 10, 15, 25, 30, 60), FocusTimer.PRESET_MINUTES)
        assertEquals(25, FocusTimer.DEFAULT_PRESET)
    }

    @Test
    fun `seconds preset supports half minute and label`() {
        val timer = FocusTimer(30, "x")
        assertEquals("00:30", timer.display())
        timer.resetToSeconds(90)
        assertEquals(90, timer.totalSeconds)
        assertEquals("01:30", timer.display())
        assertTrue(FocusTimer.PRESET_SECONDS.contains(30))
        assertTrue(FocusTimer.PRESET_SECONDS.contains(60))
        assertEquals("0:30", FocusTimer.presetLabel(30))
        assertEquals("1:00", FocusTimer.presetLabel(60))
        assertEquals("25", FocusTimer.presetLabel(25 * 60))
    }

    @Test
    fun `sync remaining corrects drift and fires once`() {
        val timer = FocusTimer(60, "x")
        timer.startOrResume()
        // 模拟 3 秒后才校准：直接跳到剩余 57 秒
        assertFalse(timer.syncRemaining(57))
        assertEquals(57, timer.remainingSeconds)
        assertTrue(timer.syncRemaining(0))
        assertEquals(1, timer.finishCount)
        assertTrue(timer.isFinished)
        // 结束后再校准不重复触发
        assertFalse(timer.syncRemaining(0))
        assertEquals(1, timer.finishCount)
    }

    @Test
    fun `sync remaining never increases or runs while paused`() {
        val timer = FocusTimer(60, "x")
        assertFalse(timer.syncRemaining(10))
        assertEquals(60, timer.remainingSeconds)

        timer.startOrResume()
        timer.syncRemaining(40)
        assertFalse(timer.syncRemaining(55))
        assertEquals(40, timer.remainingSeconds)
    }
}
