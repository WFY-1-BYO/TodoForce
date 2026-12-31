package com.todoforce.app.alarm

/**
 * V2.5 F4b：纯函数对账决策。
 * 只有「还有 PENDING 待办、但库中一条 SCHEDULED 闹钟都没有」时才需要重排 + 扫描；
 * 有 SCHEDULED 就不动（正常在途闹钟不动，避免打断刚触发的提醒）。
 */
object ReconcileDecision {
    fun shouldReconcile(pendingScheduledCount: Int, scheduledAlarmCount: Int): Boolean =
        pendingScheduledCount > 0 && scheduledAlarmCount == 0
}
