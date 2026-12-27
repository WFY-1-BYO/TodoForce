package com.todoforce.app.ui.focus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoforce.app.data.model.FocusState
import com.todoforce.app.data.repository.FocusRepository
import com.todoforce.app.domain.focus.FocusTimer
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.domain.time.RealClock
import kotlin.math.ceil
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class FocusUiState(
    val display: String = "25:00",
    val taskName: String = "专注",
    val running: Boolean = false,
    val finished: Boolean = false,
    /** 当前时长（秒），预设高亮与自定义回显都以秒为准（F6）。 */
    val presetSeconds: Int = FocusTimer.DEFAULT_PRESET * 60,
    val progress: Float = 0f,
)

class FocusViewModel(
    private val repo: FocusRepository,
    private val clock: AppClock = RealClock,
) : ViewModel() {

    private val timer = FocusTimer(FocusTimer.DEFAULT_PRESET * 60, "专注")
    private val _state = MutableStateFlow(FocusUiState())
    val state: StateFlow<FocusUiState> = _state.asStateFlow()

    /** 归零事件：UI 收到后复用 T3 强提醒。 */
    private val _finishedEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val finishedEvent: SharedFlow<String> = _finishedEvent.asSharedFlow()

    private var sessionId: String? = null
    private var tickJob: Job? = null

    /** 运行中的截止时间戳（F7：用时间戳校准剩余秒数，消除 delay 漂移）。 */
    private var deadline: Long? = null

    init {
        startTicking()
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                if (!timer.isRunning) continue
                val end = deadline ?: (clock.nowMillis() + timer.remainingSeconds * 1000L)
                    .also { deadline = it }
                val remaining = ceil((end - clock.nowMillis()) / 1000.0).toInt().coerceAtLeast(0)
                val before = timer.remainingSeconds
                val finished = timer.syncRemaining(remaining)
                if (finished || timer.remainingSeconds != before) {
                    syncState()
                }
                if (finished) {
                    deadline = null
                    sessionId?.let { repo.finish(it, FocusState.FINISHED) }
                    sessionId = null
                    _finishedEvent.tryEmit(timer.taskName)
                }
            }
        }
    }

    private fun syncState() {
        _state.value = FocusUiState(
            display = timer.display(),
            taskName = _state.value.taskName,
            running = timer.isRunning,
            finished = timer.isFinished,
            presetSeconds = _state.value.presetSeconds,
            progress = timer.progress(),
        )
    }

    /** 以秒为单位设置时长（F6：0:30 / 1:30 等）。 */
    fun setDuration(seconds: Int) {
        timer.resetToSeconds(seconds)
        deadline = null
        sessionId = null
        _state.value = _state.value.copy(presetSeconds = timer.totalSeconds)
        syncState()
    }

    fun setTaskName(name: String) {
        // FocusTimer.taskName 为 val，这里通过状态回填保留剩余进度
        if (name.isBlank()) return
        _state.value = _state.value.copy(taskName = name)
    }

    fun toggle() {
        if (timer.isFinished) {
            setDuration(_state.value.presetSeconds)
            return
        }
        if (timer.isRunning) {
            timer.pause()
            deadline = null
        } else {
            val started = timer.startOrResume()
            if (started) {
                deadline = clock.nowMillis() + timer.remainingSeconds * 1000L
            }
            if (started && sessionId == null) {
                viewModelScope.launch {
                    sessionId = repo.start(
                        taskName = _state.value.taskName,
                        durationSec = timer.totalSeconds,
                        presetMinutes = timer.totalSeconds / 60,
                    ).id
                }
            }
        }
        syncState()
    }

    /** 退出（需 UI 长按/二次确认后调用）。 */
    fun exit() {
        timer.abort()
        deadline = null
        sessionId?.let { id -> viewModelScope.launch { repo.finish(id, FocusState.ABORTED) } }
        sessionId = null
        setDuration(_state.value.presetSeconds)
    }

    override fun onCleared() {
        tickJob?.cancel()
        super.onCleared()
    }

    companion object {
        /** 250ms 轮询 + 时间戳换算，60 秒误差不超过 1 秒。 */
        const val TICK_INTERVAL_MS = 250L
    }
}
