package com.todoforce.app.ui.importscreen

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.theme.WeekendRed

/**
 * 导入页（T5）：SAF 选文件 / 粘贴文本 / 宽松模式 / 预览框 / 草稿核对表 / 批量入库。
 * Pad 双栏、手机上下堆叠。
 */
@Composable
fun ImportScreen(
    state: ImportUiState,
    isPad: Boolean,
    onTextChange: (String) -> Unit,
    onLooseChange: (Boolean) -> Unit,
    onToggleRow: (Int) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onEditTitle: (Int, String) -> Unit,
    onEditDate: (Int, String) -> Unit,
    onEditTime: (Int, String) -> Unit,
    onEditNote: (Int, String) -> Unit,
    onEditPriority: (Int, Priority) -> Unit,
    onEditRepeat: (Int, RepeatType) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showPaste by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val name = queryDisplayName(context, uri)
        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (content != null) {
            onTextChange(content)
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = if (isPad) 28.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("导入待办", fontSize = if (isPad) 24.sp else 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "支持 .todo / .txt / .md（UTF-8），也可直接粘贴文本",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.rows.isNotEmpty()) {
                Text(
                    "已选 ${state.selectedCount}/${state.rows.size}",
                    fontSize = 11.sp,
                    color = Teal,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (isPad) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(0.42f)) {
                    EntryPane(
                        state = state,
                        onPickFile = { picker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                        onPaste = { showPaste = true },
                        onLooseChange = onLooseChange,
                        onTextChange = onTextChange,
                    )
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(0.58f)) {
                    DraftPane(
                        state = state,
                        onToggleRow = onToggleRow,
                        onToggleAll = onToggleAll,
                        onEditTitle = onEditTitle,
                        onEditDate = onEditDate,
                        onEditTime = onEditTime,
                        onEditNote = onEditNote,
                        onEditPriority = onEditPriority,
                        onEditRepeat = onEditRepeat,
                        onCommit = onCommit,
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                EntryPane(
                    state = state,
                    onPickFile = { picker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                    onPaste = { showPaste = true },
                    onLooseChange = onLooseChange,
                    onTextChange = onTextChange,
                )
                Spacer(Modifier.height(16.dp))
                DraftPane(
                    state = state,
                    onToggleRow = onToggleRow,
                    onToggleAll = onToggleAll,
                    onEditTitle = onEditTitle,
                    onEditDate = onEditDate,
                    onEditTime = onEditTime,
                    onEditNote = onEditNote,
                    onEditPriority = onEditPriority,
                    onEditRepeat = onEditRepeat,
                    onCommit = onCommit,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPaste) {
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("粘贴导入文本") },
            text = {
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    placeholder = { Text("任务名 | 日期 | 时间 | 优先级 | 重复 | 备注") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onTextChange(pasteText)
                    pasteText = ""
                    showPaste = false
                }) { Text("解析") }
            },
            dismissButton = { TextButton(onClick = { showPaste = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun EntryPane(
    state: ImportUiState,
    onPickFile: () -> Unit,
    onPaste: () -> Unit,
    onLooseChange: (Boolean) -> Unit,
    onTextChange: (String) -> Unit,
) {
    Column {
        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("导入入口", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    if (state.fileName != null) {
                        Text(state.fileName, fontSize = 10.sp, color = Teal)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onPickFile,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Teal),
                        modifier = Modifier.testTag("pick_file"),
                    ) { Text("选择文件", fontSize = 13.sp) }
                    Button(
                        onClick = onPaste,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.testTag("paste_text"),
                    ) { Text("粘贴文字", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = state.looseMode, onCheckedChange = onLooseChange)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("宽松模式", fontSize = 12.sp)
                        Text(
                            if (state.effectiveLoose) "整行作任务名，自动提取日期/时间" else "严格按 6 列规范解析",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("预览", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 220.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            BasicTextField(
                value = state.rawText,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth().testTag("import_preview"),
                textStyle = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(Teal),
                decorationBox = { inner ->
                    if (state.rawText.isEmpty()) {
                        Text(
                            "在此粘贴，或先选择文件…",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                },
            )
        }
        if (state.warnings.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            state.warnings.take(4).forEach { warning ->
                Text("· $warning", fontSize = 10.sp, color = Coral)
            }
        }
    }
}

@Composable
private fun DraftPane(
    state: ImportUiState,
    onToggleRow: (Int) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onEditTitle: (Int, String) -> Unit,
    onEditDate: (Int, String) -> Unit,
    onEditTime: (Int, String) -> Unit,
    onEditNote: (Int, String) -> Unit,
    onEditPriority: (Int, Priority) -> Unit,
    onEditRepeat: (Int, RepeatType) -> Unit,
    onCommit: () -> Unit,
) {
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("草稿核对", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(
                    "合法 ${state.rows.size - state.invalidCount} · 非法 ${state.invalidCount}",
                    fontSize = 10.sp,
                    color = if (state.invalidCount > 0) WeekendRed else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onToggleAll(true) }) { Text("全选", fontSize = 11.sp, color = Teal) }
                TextButton(onClick = { onToggleAll(false) }) { Text("全不选", fontSize = 11.sp, color = Teal) }
            }
            Spacer(Modifier.height(4.dp))
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                HeaderRow()
                state.rows.forEach { row ->
                    DraftRowView(
                        row = row,
                        onToggle = { onToggleRow(row.key) },
                        onEditTitle = { onEditTitle(row.key, it) },
                        onEditDate = { onEditDate(row.key, it) },
                        onEditTime = { onEditTime(row.key, it) },
                        onEditNote = { onEditNote(row.key, it) },
                        onEditPriority = { onEditPriority(row.key, it) },
                        onEditRepeat = { onEditRepeat(row.key, it) },
                    )
                }
                if (state.rows.isEmpty()) {
                    Text(
                        "解析结果会显示在这里",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onCommit,
                enabled = state.selectedCount > 0,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("commit_import"),
            ) {
                Text("批量入库（${state.selectedCount} 项）", fontSize = 14.sp)
            }
            if (state.committedCount != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "已入库 ${state.committedCount} 项，提醒已注册",
                    fontSize = 11.sp,
                    color = Teal,
                )
            }
        }
    }
}

private val COL_CHECK = 44.dp
private val COL_TITLE = 170.dp
private val COL_DATE = 110.dp
private val COL_TIME = 78.dp
private val COL_PRIORITY = 64.dp
private val COL_REPEAT = 76.dp
private val COL_NOTE = 150.dp

@Composable
private fun HeaderRow() {
    Row(
        Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(
            "" to COL_CHECK,
            "任务" to COL_TITLE,
            "日期" to COL_DATE,
            "时间" to COL_TIME,
            "优先级" to COL_PRIORITY,
            "重复" to COL_REPEAT,
            "备注" to COL_NOTE,
        ).forEach { (text, width) ->
            Text(
                text = text,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(width).padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun DraftRowView(
    row: DraftRow,
    onToggle: () -> Unit,
    onEditTitle: (String) -> Unit,
    onEditDate: (String) -> Unit,
    onEditTime: (String) -> Unit,
    onEditNote: (String) -> Unit,
    onEditPriority: (Priority) -> Unit,
    onEditRepeat: (RepeatType) -> Unit,
) {
    val rowBg = if (row.valid) Color.Transparent else WeekendRed.copy(alpha = 0.08f)
    Column {
        Row(
            Modifier
                .background(rowBg, RoundedCornerShape(8.dp))
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(COL_CHECK), contentAlignment = Alignment.Center) {
                Checkbox(
                    checked = row.selected,
                    onCheckedChange = { onToggle() },
                    enabled = row.valid,
                    colors = CheckboxDefaults.colors(checkedColor = Teal),
                )
            }
            Cell(row.title, COL_TITLE, onEditTitle, "任务名")
            Cell(row.date.orEmpty(), COL_DATE, onEditDate, "YYYY-MM-DD")
            Cell(row.time.orEmpty(), COL_TIME, onEditTime, "HH:MM")
            Box(Modifier.width(COL_PRIORITY), contentAlignment = Alignment.Center) {
                Text(
                    text = when (row.priority) {
                        Priority.HIGH -> "高"
                        Priority.MEDIUM -> "中"
                        Priority.LOW -> "低"
                    },
                    fontSize = 11.sp,
                    color = when (row.priority) {
                        Priority.HIGH -> Coral
                        Priority.MEDIUM -> Teal
                        Priority.LOW -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .clickable {
                            onEditPriority(
                                when (row.priority) {
                                    Priority.HIGH -> Priority.LOW
                                    Priority.MEDIUM -> Priority.HIGH
                                    Priority.LOW -> Priority.MEDIUM
                                }
                            )
                        }
                        .padding(4.dp),
                )
            }
            Box(Modifier.width(COL_REPEAT), contentAlignment = Alignment.Center) {
                Text(
                    text = when (row.repeatType) {
                        RepeatType.NONE -> "不重复"
                        RepeatType.DAILY -> "每天"
                        RepeatType.WEEKLY -> "每周"
                        RepeatType.MONTHLY -> "每月"
                        RepeatType.CUSTOM -> "自定义"
                    },
                    fontSize = 10.sp,
                    color = Teal,
                    modifier = Modifier
                        .clickable {
                            onEditRepeat(
                                when (row.repeatType) {
                                    RepeatType.NONE -> RepeatType.DAILY
                                    RepeatType.DAILY -> RepeatType.WEEKLY
                                    RepeatType.WEEKLY -> RepeatType.MONTHLY
                                    RepeatType.MONTHLY -> RepeatType.NONE
                                    RepeatType.CUSTOM -> RepeatType.NONE
                                }
                            )
                        }
                        .padding(4.dp),
                )
            }
            Cell(row.note.orEmpty(), COL_NOTE, onEditNote, "备注")
        }
        if (!row.valid || row.errors.isNotEmpty()) {
            Text(
                text = row.errors.joinToString("；").ifEmpty { "任务名不能为空" },
                fontSize = 9.sp,
                color = WeekendRed,
                modifier = Modifier.padding(start = COL_CHECK + 6.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun Cell(value: String, width: androidx.compose.ui.unit.Dp, onChange: (String) -> Unit, hint: String) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(Teal),
        modifier = Modifier
            .width(width)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                if (value.isEmpty()) {
                    Text(hint, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                }
                inner()
            }
        },
    )
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "导入文件"
}
