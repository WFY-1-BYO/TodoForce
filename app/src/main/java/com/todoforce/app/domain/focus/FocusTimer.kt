package com.todoforce.app.domain.focus

import com.todoforce.app.data.model.FocusState

/**
 * 沉浸倒计时的纯逻辑状态机（T6）：
 * 计时只在 RUNNING 下推进；归零进入 FINISHED 且只触发一次；退出需显式 abort。
 */
class FocusTimer(
    totalSeconds: Int,
    val taskName: String = "专注",
) {
    var totalSeconds: Int = totalSeconds.coerceAtLeast(1)
        private set
    var remainingSeconds: Int = this.totalSeconds
        private set
    var state: FocusState = FocusState.PAUSED
        private set

    /** 归零事件计数（UI 据此复用强提醒）。 */
    var finishCount: Int = 0
        private set

    val isRunning: Boolean get() = state == FocusState.RUNNING
    val isFinished: Boolean get() = state == FocusState.FINISHED

    fun startOrResume(): Boolean {
        if (state == FocusState.RUNNING || state == FocusState.FINISHED || state == FocusState.ABORTED) return false
        if (remainingSeconds <= 0) return false
        state = FocusState.RUNNING
        return true
    }

    fun pause(): Boolean {
        if (state != FocusState.RUNNING) return false
        state = FocusState.PAUSED
        return true
    }

    fun toggle(): Boolean = if (isRunning) pause() else startOrResume()

    /** 每秒推进一次；归零时返回 true（表示本次 tick 触发了完成）。 */
    fun tick(): Boolean {
        if (state != FocusState.RUNNING) return false
        if (remainingSeconds > 0) remainingSeconds--
        if (remainingSeconds == 0) {
            state = FocusState.FINISHED
            finishCount++
            return true
        }
        return false
    }

    /** 切换预设/自定义时长（重置为未开始）。 */
    fun resetTo(minutes: Int) {
        totalSeconds = (minutes * 60).coerceAtLeast(1)
        remainingSeconds = totalSeconds
        state = FocusState.PAUSED
    }

    fun abort() {
        if (state == FocusState.FINISHED) return
        state = FocusState.ABORTED
    }

    fun progress(): Float {
        if (totalSeconds <= 0) return 0f
        return ((totalSeconds - remainingSeconds).toFloat() / totalSeconds).coerceIn(0f, 1f)
    }

    /** 显示用 mm:ss。 */
    fun display(): String {
        val m = remainingSeconds / 60
        val s = remainingSeconds % 60
        return "%02d:%02d".format(m, s)
    }

    companion object {
        val PRESET_MINUTES = listOf(5, 10, 15, 25, 30, 60)
        const val DEFAULT_PRESET = 25
    }
}
