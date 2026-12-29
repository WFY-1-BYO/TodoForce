package com.todoforce.app.ui.importscreen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoSource
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.importfile.ImportFileGuard
import com.todoforce.app.domain.importfile.ParseResult
import com.todoforce.app.domain.importfile.ParsedTodo
import com.todoforce.app.domain.importfile.TodoImportParser
import com.todoforce.app.domain.ocr.OcrAiEnhancer
import com.todoforce.app.domain.ocr.OcrEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val committedUnscheduled: Int = 0,
    val loading: Boolean = false,
    val fileError: String? = null,
    /** N1：本地 OCR 识别中（拍照/相册转文字）。 */
    val ocrLoading: Boolean = false,
    val ocrImageCount: Int = 0,
    /** V2.2：本次 OCR 导入的原始图片，用于在界面里对照原图与识别结果。 */
    val ocrImages: List<Uri> = emptyList(),
    /** N1：外部 AI 结构化中（可选能力）。 */
    val aiLoading: Boolean = false,
) {
    val selectedCount: Int get() = rows.count { it.selected && it.valid }
    val invalidCount: Int get() = rows.count { !it.valid }
    val unscheduledCount: Int get() = rows.count { it.selected && it.valid && it.date.isNullOrBlank() }
}

class ImportViewModel(
    private val repo: TodoRepository,
    private val ocr: OcrEngine? = null,
    private val ai: OcrAiEnhancer? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    private var nextKey = 0

    fun updateText(text: String) {
        _state.value = _state.value.copy(
            rawText = text, fileName = null, committedCount = null, fileError = null,
        )
        reparse()
    }

    fun loadFile(name: String, content: String) {
        _state.value = _state.value.copy(
            rawText = content,
            fileName = name,
            committedCount = null,
            fileError = null,
            ocrImages = emptyList(),
        )
        reparse()
    }

    /** 从 SAF/文件读取字节后调用：体积与二进制校验全部在 IO 线程完成。 */
    fun loadFromFile(name: String, read: suspend () -> ByteArray?) {
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true, fileError = null, committedCount = null)
        viewModelScope.launch {
            val bytes = withContext(io) { runCatching { read() }.getOrNull() }
            if (bytes == null) {
                _state.value = _state.value.copy(
                    loading = false,
                    fileError = "无法读取文件，请重试或改用「粘贴文字」",
                )
                return@launch
            }
            when (val verdict = ImportFileGuard.check(bytes)) {
                is ImportFileGuard.Verdict.Ok -> {
                    _state.value = _state.value.copy(
                        loading = false,
                        fileError = null,
                        fileName = name,
                        rawText = verdict.text,
                        ocrImages = emptyList(),
                    )
                    reparse()
                }
                is ImportFileGuard.Verdict.Empty -> {
                    _state.value = _state.value.copy(loading = false, fileError = "文件内容为空，请重新选择")
                }
                is ImportFileGuard.Verdict.TooLarge -> {
                    _state.value = _state.value.copy(
                        loading = false,
                        fileError = "文件 ${verdict.bytes / 1024}KB 超过 2MB 上限，请拆分后再导入",
                    )
                }
                is ImportFileGuard.Verdict.NotText -> {
                    _state.value = _state.value.copy(
                        loading = false,
                        fileError = "${verdict.reason}，请选择文本文件（.todo / .txt / .md）",
                    )
                }
            }
        }
    }

    fun setLooseMode(enabled: Boolean) {
        _state.value = _state.value.copy(looseMode = enabled, committedCount = null)
        reparse()
    }

    /**
     * N1：本地 OCR 图片转待办。
     * 逐张识别（离线 ML Kit 中文）→ 合并文本 → 走「宽松模式」自动断句与清洗 → 生成草稿。
     */
    fun recognizeImages(uris: List<Uri>) {
        val engine = ocr
        if (uris.isEmpty()) return
        if (engine == null) {
            _state.value = _state.value.copy(fileError = "当前设备不支持本地 OCR")
            return
        }
        if (_state.value.ocrLoading) return
        _state.value = _state.value.copy(
            ocrLoading = true,
            ocrImageCount = uris.size,
            ocrImages = uris,
            fileError = null,
            committedCount = null,
        )
        viewModelScope.launch {
            val texts = withContext(io) {
                uris.map { uri -> runCatching { engine.recognize(uri) }.getOrDefault("") }
            }
            val joined = texts.filter { it.isNotBlank() }.joinToString("\n")
            if (joined.isBlank()) {
                _state.value = _state.value.copy(
                    ocrLoading = false,
                    fileError = "没有识别到文字，请对照上方原图换一张更清晰、光线更均匀的照片",
                )
                return@launch
            }
            _state.value = _state.value.copy(
                ocrLoading = false,
                fileName = if (uris.size > 1) "${uris.size} 张图片识别结果" else "图片识别结果",
                rawText = joined,
                looseMode = true,
                fileError = null,
                ocrImages = uris,
            )
            reparse()
        }
    }

    /**
     * N1 可选：把当前文本交给外部 AI 整理成六列规范格式后再解析。
     * 未配置接口时给出提示，本地流程不受影响。
     */
    fun enhanceWithAi() {
        val enhancer = ai ?: return
        val raw = _state.value.rawText
        if (raw.isBlank() || _state.value.aiLoading) return
        _state.value = _state.value.copy(aiLoading = true, fileError = null)
        viewModelScope.launch {
            val result = enhancer.enhance(raw)
            if (result == null) {
                _state.value = _state.value.copy(
                    aiLoading = false,
                    fileError = "外部 AI 未配置或调用失败，可继续使用本地识别结果",
                )
                return@launch
            }
            _state.value = _state.value.copy(
                aiLoading = false,
                rawText = result.text,
                looseMode = false,
                fileName = "AI 结构化结果",
                fileError = null,
            )
            reparse()
        }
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
        val unscheduled = rows.count { it.date.isNullOrBlank() }
        viewModelScope.launch {
            val count = repo.saveAll(rows.map { it.toTodoItem() })
            _state.value = _state.value.copy(
                committedCount = count,
                committedUnscheduled = unscheduled,
            )
            onDone(count)
        }
    }

    fun clear() {
        _state.value = ImportUiState()
    }
}
