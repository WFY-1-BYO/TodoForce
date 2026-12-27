package com.todoforce.app.ui.focus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoforce.app.data.model.FocusState
import com.todoforce.app.data.repository.FocusRepository
import com.todoforce.app.domain.focus.FocusTimer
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
    val presetMinutes: Int = FocusTimer.DEFAULT_PRESET,
    val progress: Float = 0f,
)

class FocusViewModel(
    private val repo: FocusRepository,
) : ViewModel() {

    private val timer = FocusTimer(FocusTimer.DEFAULT_PRESET * 60, "专注")
    private val _state = MutableStateFlow(FocusUiState())
    val state: StateFlow<FocusUiState> = _state.asStateFlow()

    /** 归零事件：UI 收到后复用 T3 强提醒。 */
    private val _finishedEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val finishedEvent: SharedFlow<String> = _finishedEvent.asSharedFlow()

    private var sessionId: String? = null
    private var tickJob: Job? = null

    init {
        startTicking()
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000)
                if (timer.isRunning) {
                    val finished = timer.tick()
                    syncState()
                    if (finished) {
                        sessionId?.let { repo.finish(it, FocusState.FINISHED) }
                        sessionId = null
                        _finishedEvent.tryEmit(timer.taskName)
                    }
                }
            }
        }
    }

    private fun syncState() {
        _state.value = FocusUiState(
            display = timer.display(),
            taskName = timer.taskName,
            running = timer.isRunning,
            finished = timer.isFinished,
            presetMinutes = _state.value.presetMinutes,
            progress = timer.progress(),
        )
    }

    fun setPreset(minutes: Int) {
        timer.resetTo(minutes)
        sessionId = null
        _state.value = _state.value.copy(presetMinutes = minutes)
        syncState()
    }

    fun setTaskName(name: String) {
        // FocusTimer.taskName 为 val，这里通过重建计时器保留剩余进度
        if (name.isBlank()) return
        _state.value = _state.value.copy(taskName = name)
    }

    fun toggle() {
        if (timer.isFinished) {
            setPreset(_state.value.presetMinutes)
            return
        }
        if (timer.isRunning) {
            timer.pause()
        } else {
            val started = timer.startOrResume()
            if (started && sessionId == null) {
                viewModelScope.launch {
                    sessionId = repo.start(
                        taskName = _state.value.taskName,
                        durationSec = timer.totalSeconds,
                        presetMinutes = _state.value.presetMinutes,
                    ).id
                }
            }
        }
        syncState()
    }

    /** 退出（需 UI 长按/二次确认后调用）。 */
    fun exit() {
        timer.abort()
        sessionId?.let { id -> viewModelScope.launch { repo.finish(id, FocusState.ABORTED) } }
        sessionId = null
        setPreset(_state.value.presetMinutes)
    }

    override fun onCleared() {
        tickJob?.cancel()
        super.onCleared()
    }
}
