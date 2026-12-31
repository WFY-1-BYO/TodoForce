package com.todoforce.app.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V2.5 F4b：周期对账决策纯函数。
 * 只有「有 PENDING 待办且一条 SCHEDULED 闹钟都没有」时才重排；有 SCHEDULED 就不动。
 */
class ReconcileDecisionTest {

    @Test
    fun `pending without any scheduled alarm needs reconcile`() {
        assertTrue(ReconcileDecision.shouldReconcile(pendingScheduledCount = 2, scheduledAlarmCount = 0))
    }

    @Test
    fun `pending with scheduled alarms does nothing`() {
        assertFalse(ReconcileDecision.shouldReconcile(pendingScheduledCount = 2, scheduledAlarmCount = 1))
    }

    @Test
    fun `no pending todos does nothing`() {
        assertFalse(ReconcileDecision.shouldReconcile(pendingScheduledCount = 0, scheduledAlarmCount = 0))
    }
}
