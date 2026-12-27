package com.todoforce.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.data.repository.TodoRepository
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CountdownItem(val item: TodoItem, val days: Long?)

data class TodayUiState(
    val date: LocalDate = LocalDate.now(),
    val todos: List<TodoItem> = emptyList(),
    val completed: List<TodoItem> = emptyList(),
    val undated: List<TodoItem> = emptyList(),
    val countdowns: List<CountdownItem> = emptyList(),
    val missed: List<TodoItem> = emptyList(),
    val loading: Boolean = true,
) {
    val completedCount: Int get() = completed.size
    val pendingCount: Int get() = todos.size
}

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val repo: TodoRepository,
) : ViewModel() {

    private val selectedDate = MutableStateFlow(LocalDate.now())

    val uiState: StateFlow<TodayUiState> = selectedDate.flatMapLatest { date ->
        combine(repo.observeAll(), repo.observeCountdowns()) { all, countdowns ->
            val dateString = date.toString()
            val dayItems = all.filter { item ->
                item.date == dateString ||
                    (item.snoozeUntil != null && item.status == TodoStatus.SNOOZED)
            }
            val pending = dayItems
                .filter { it.status != TodoStatus.COMPLETED }
                .sortedWith(compareBy({ priorityWeight(it.priority) }, { it.time ?: "99:99" }))
            val completed = dayItems
                .filter { it.status == TodoStatus.COMPLETED }
                .sortedByDescending { it.completedAt ?: it.updatedAt }
            val countItems = countdowns
                .map { CountdownItem(it, com.todoforce.app.domain.alarm.ReminderPlanner.daysUntil(it.date, date)) }
                .sortedWith(compareBy({ (it.days ?: Long.MAX_VALUE) < 0 }, { it.days ?: Long.MAX_VALUE }))
            TodayUiState(
                date = date,
                todos = pending,
                completed = completed,
                undated = all.filter { it.date.isNullOrBlank() && it.status != TodoStatus.COMPLETED }
                    .sortedWith(compareBy({ priorityWeight(it.priority) }, { it.createdAt })),
                countdowns = countItems,
                missed = all.filter { it.status == TodoStatus.MISSED },
                loading = false,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    fun selectDate(date: LocalDate) {
        selectedDate.value = date
    }

    fun toggle(item: TodoItem) {
        viewModelScope.launch { repo.toggleCompleted(item) }
    }

    fun delete(item: TodoItem) {
        viewModelScope.launch { repo.delete(item.id) }
    }

    fun markStatus(item: TodoItem, status: TodoStatus) {
        viewModelScope.launch { repo.setStatus(item.id, status) }
    }

    fun isCountdownCategory(category: TodoCategory): Boolean = category in setOf(
        TodoCategory.COUNTDOWN, TodoCategory.BIRTHDAY, TodoCategory.ANNIVERSARY,
    )

    private fun priorityWeight(priority: Priority): Int = when (priority) {
        Priority.HIGH -> 0
        Priority.MEDIUM -> 1
        Priority.LOW -> 2
    }
}
