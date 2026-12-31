package com.todoforce.app.alarm

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V2.5 F4a：进程内存活时的自愈事件（退出省电 / 解锁）与 1 分钟节流。
 */
class SelfHealGateTest {

    @Test
    fun `leaving power save mode triggers one reconcile`() = runTest {
        var runs = 0
        val gate = SelfHealGate(
            throttle = ReconcileThrottle(60_000L),
            scope = this,
            onReconcile = { runs++ },
        )

        gate.onPowerSaveModeChanged(isPowerSaveMode = false, nowMs = 10_000L)
        advanceUntilIdle()

        assertEquals(1, runs)
    }

    @Test
    fun `entering power save mode does not trigger reconcile`() = runTest {
        var runs = 0
        val gate = SelfHealGate(ReconcileThrottle(60_000L), this) { runs++ }

        gate.onPowerSaveModeChanged(isPowerSaveMode = true, nowMs = 10_000L)
        advanceUntilIdle()

        assertEquals(0, runs)
    }

    @Test
    fun `events within one minute are throttled`() = runTest {
        var runs = 0
        val gate = SelfHealGate(ReconcileThrottle(60_000L), this) { runs++ }

        gate.onPowerSaveModeChanged(false, 10_000L)
        gate.onPowerSaveModeChanged(false, 30_000L)
        gate.onUserPresent(40_000L)
        gate.onPeriodicTick(69_999L)
        advanceUntilIdle()

        assertEquals(1, runs)

        gate.onUserPresent(70_000L)
        advanceUntilIdle()
        assertEquals(2, runs)
    }

    @Test
    fun `throttle window boundary is inclusive of one minute`() {
        val throttle = ReconcileThrottle(60_000L)
        assertTrue(throttle.shouldRun(1_000L))
        assertFalse(throttle.shouldRun(60_999L))
        assertTrue(throttle.shouldRun(61_000L))
    }

    @Test
    fun `reconcile failure does not break subsequent events`() = runTest {
        var runs = 0
        val gate = SelfHealGate(
            throttle = ReconcileThrottle(60_000L),
            scope = this,
            onReconcile = {
                runs++
                if (runs == 1) error("boom")
            },
        )

        gate.onPowerSaveModeChanged(false, 1_000L)
        advanceUntilIdle()
        gate.onPeriodicTick(120_000L)
        advanceUntilIdle()

        assertEquals(2, runs)
    }
}
