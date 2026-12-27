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
        val target = month.value.plusMonths(1)
        jumpTo(target)
    }

    fun previousMonth() {
        val target = month.value.minusMonths(1)
        jumpTo(target)
    }

    /** 年/月快速跳转：只换展示月份，选中日期落到该月 1 号以避免同号越界。 */
    fun jumpTo(target: YearMonth) {
        month.value = target
        if (YearMonth.from(selected.value) != target) {
            selected.value = target.atDay(1)
        }
    }

    /** 周模式：前后翻一周，选中日期同步移动。 */
    fun previousWeek() {
        val target = selected.value.minusWeeks(1)
        selected.value = target
        month.value = YearMonth.from(target)
    }

    fun nextWeek() {
        val target = selected.value.plusWeeks(1)
        selected.value = target
        month.value = YearMonth.from(target)
    }

    fun goToday() {
        val now = LocalDate.now()
        selected.value = now
        month.value = YearMonth.from(now)
    }

    fun setMode(mode: CalendarMode) {
        this.mode.value = mode
    }

    fun toggle(item: TodoItem) {
        viewModelScope.launch { repo.toggleCompleted(item) }
    }
}
