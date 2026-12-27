package com.todoforce.app.ui.importscreen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoSource
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.importfile.ParseResult
import com.todoforce.app.domain.importfile.ParsedTodo
import com.todoforce.app.domain.importfile.TodoImportParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 草稿行：可勾选、可行内编辑，非法行标红但不阻塞合法行。 */
data class DraftRow(
    val key: Int,
    val lineNumber: Int,
    val title: String,
    val date: String?,
    val time: String?,
    val priority: Priority,
    val repeatType: RepeatType,
    val note: String?,
    val selected: Boolean,
    val errors: List<String> = emptyList(),
) {
    val valid: Boolean get() = title.isNotBlank()

    fun toTodoItem(): TodoItem = TodoItem(
        title = title.trim(),
        category = TodoCategory.REMINDER,
        date = TodoImportParser.parseDateOrNull(date ?: ""),
        time = TodoImportParser.parseTimeOrNull(time ?: ""),
        priority = priority,
        repeatType = repeatType,
        note = note?.takeIf { it.isNotBlank() },
        source = TodoSource.IMPORT,
    )
}

data class ImportUiState(
    val rawText: String = "",
    val fileName: String? = null,
    val looseMode: Boolean = false,
    val headerDetected: Boolean = false,
    val effectiveLoose: Boolean = false,
    val warnings: List<String> = emptyList(),
    val rows: List<DraftRow> = emptyList(),
    val committedCount: Int? = null,
) {
    val selectedCount: Int get() = rows.count { it.selected && it.valid }
    val invalidCount: Int get() = rows.count { !it.valid }
}

class ImportViewModel(
    private val repo: TodoRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    private var nextKey = 0

    fun updateText(text: String) {
        _state.value = _state.value.copy(rawText = text, fileName = null, committedCount = null)
        reparse()
    }

    fun loadFile(name: String, content: String) {
        _state.value = _state.value.copy(rawText = content, fileName = name, committedCount = null)
        reparse()
    }

    fun setLooseMode(enabled: Boolean) {
        _state.value = _state.value.copy(looseMode = enabled, committedCount = null)
        reparse()
    }

    private fun reparse() {
        val current = _state.value
        val result: ParseResult = TodoImportParser.parse(current.rawText, current.looseMode)
        _state.value = current.copy(
            headerDetected = result.headerDetected,
            effectiveLoose = result.looseMode,
            warnings = result.warnings,
            rows = result.items.map { it.toDraftRow() },
        )
    }

    private fun ParsedTodo.toDraftRow(): DraftRow = DraftRow(
        key = nextKey++,
        lineNumber = lineNumber,
        title = title,
        date = date,
        time = time,
        priority = priority,
        repeatType = repeatType,
        note = note,
        selected = selected,
        errors = errors,
    )

    fun toggleRow(key: Int) {
        _state.value = _state.value.copy(
            rows = _state.value.rows.map { if (it.key == key && it.valid) it.copy(selected = !it.selected) else it }
        )
    }

    fun toggleAll(selected: Boolean) {
        _state.value = _state.value.copy(
            rows = _state.value.rows.map { if (it.valid) it.copy(selected = selected) else it }
        )
    }

    fun editTitle(key: Int, title: String) = updateRow(key) { row ->
        row.copy(
            title = title,
            errors = if (title.isBlank()) listOf("任务名不能为空") else emptyList(),
            selected = title.isNotBlank(),
        )
    }

    fun editDate(key: Int, date: String) = updateRow(key) { row -> row.copy(date = date) }

    fun editTime(key: Int, time: String) = updateRow(key) { row -> row.copy(time = time) }

    fun editNote(key: Int, note: String) = updateRow(key) { row -> row.copy(note = note) }

    fun editPriority(key: Int, priority: Priority) = updateRow(key) { it.copy(priority = priority) }

    fun editRepeat(key: Int, repeat: RepeatType) = updateRow(key) { it.copy(repeatType = repeat) }

    private fun updateRow(key: Int, transform: (DraftRow) -> DraftRow) {
        _state.value = _state.value.copy(
            rows = _state.value.rows.map { if (it.key == key) transform(it) else it }
        )
    }

    /** 批量入库并注册提醒（T5 最后一步）。 */
    fun commit(onDone: (Int) -> Unit) {
        val rows = _state.value.rows.filter { it.selected && it.valid }
        if (rows.isEmpty()) return
        viewModelScope.launch {
            val count = repo.saveAll(rows.map { it.toTodoItem() })
            _state.value = _state.value.copy(committedCount = count)
            onDone(count)
        }
    }

    fun clear() {
        _state.value = ImportUiState()
    }
}
