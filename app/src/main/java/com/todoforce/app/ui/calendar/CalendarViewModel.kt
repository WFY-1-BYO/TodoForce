package com.todoforce.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.data.repository.TodoRepository
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CalendarUiState(
    val month: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val mode: CalendarMode = CalendarMode.MONTH,
    val density: Map<LocalDate, Int> = emptyMap(),
    val dayTodos: List<TodoItem> = emptyList(),
    val weekCounts: List<Pair<LocalDate, Int>> = emptyList(),
    val today: LocalDate = LocalDate.now(),
)

enum class CalendarMode { MONTH, WEEK }

class CalendarViewModel(
    private val repo: TodoRepository,
) : ViewModel() {

    private val month = MutableStateFlow(YearMonth.now())
    private val selected = MutableStateFlow(LocalDate.now())
    private val mode = MutableStateFlow(CalendarMode.MONTH)

    val uiState: StateFlow<CalendarUiState> =
        combine(repo.observeAll(), month, selected, mode) { all, m, date, md ->
            val density = mutableMapOf<LocalDate, Int>()
            all.filter { it.date != null && it.status != TodoStatus.COMPLETED }.forEach { item ->
                runCatching { LocalDate.parse(item.date) }.getOrNull()?.let { d ->
                    density[d] = (density[d] ?: 0) + 1
                }
            }
            val weekStart = date.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            CalendarUiState(
                month = m,
                selectedDate = date,
                mode = md,
                density = density,
                dayTodos = all.filter { it.date == date.toString() },
                weekCounts = (0..6).map { offset ->
                    val d = weekStart.plusDays(offset.toLong())
                    d to (density[d] ?: 0)
                },
                today = LocalDate.now(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun selectDate(date: LocalDate) {
        selected.value = date
        month.value = YearMonth.from(date)
    }

    fun nextMonth() {
        month.value = month.value.plusMonths(1)
    }

    fun previousMonth() {
        month.value = month.value.minusMonths(1)
    }

    fun setMode(mode: CalendarMode) {
        this.mode.value = mode
    }

    fun toggle(item: TodoItem) {
        viewModelScope.launch { repo.toggleCompleted(item) }
    }
}
