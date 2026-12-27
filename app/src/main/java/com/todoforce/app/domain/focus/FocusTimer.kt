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

    /**
     * 按“截止时间戳”换算出的剩余秒数校准（F7）：
     * 只减少不增加，避免 delay(1000) 累积漂移与时钟回拨导致的时间变多。
     * @return 本次校准是否刚好归零（仅触发一次）
     */
    fun syncRemaining(seconds: Int): Boolean {
        if (state != FocusState.RUNNING) return false
        val target = seconds.coerceAtLeast(0)
        if (target >= remainingSeconds) return false
        remainingSeconds = target
        if (remainingSeconds == 0) {
            state = FocusState.FINISHED
            finishCount++
            return true
        }
        return false
    }

    /** 切换预设/自定义时长（重置为未开始）。 */
    fun resetTo(minutes: Int) = resetToSeconds(minutes * 60)

    /** 以秒为最小单位设置时长（F6：支持 0:30 等秒级预设）。 */
    fun resetToSeconds(seconds: Int) {
        totalSeconds = seconds.coerceAtLeast(1)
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

        /** F6：秒级预设（30 秒 / 1 分钟 + 常用分钟档）。 */
        val PRESET_SECONDS = listOf(30, 60, 5 * 60, 10 * 60, 15 * 60, 25 * 60, 30 * 60, 60 * 60)
        const val DEFAULT_PRESET = 25

        /** 预设标签：不足 2 分钟显示 mm:ss，整分钟只显示数字。 */
        fun presetLabel(seconds: Int): String = when {
            seconds < 60 -> "0:%02d".format(seconds)
            seconds == 60 -> "1:00"
            seconds % 60 == 0 -> (seconds / 60).toString()
            else -> "%d:%02d".format(seconds / 60, seconds % 60)
        }
    }
}
