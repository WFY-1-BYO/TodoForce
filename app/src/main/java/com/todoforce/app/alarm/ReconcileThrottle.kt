package com.todoforce.app.alarm

/** V2.5 F4a：对账节流——同一时间窗内只触发一次（默认 60s）。 */
class ReconcileThrottle(private val windowMillis: Long = 60_000L) {

    private var lastRunAt: Long? = null

    @Synchronized
    fun shouldRun(nowMs: Long): Boolean {
        val last = lastRunAt
        if (last != null && nowMs - last in 0 until windowMillis) return false
        lastRunAt = nowMs
        return true
    }
}
