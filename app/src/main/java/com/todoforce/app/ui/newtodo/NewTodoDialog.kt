package com.todoforce.app.ui.newtodo

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.domain.time.TimeInputModel
import com.todoforce.app.ui.components.ChipPill
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import java.time.LocalDate

/**
 * 新建事件模态（方案B）：
 * 顶栏 取消 / 新建事件 / 完成；分类胶囊；内容、时间、提醒方式（默认任务发生时）、重复（默认不重复）、备注。
 */
@Composable
fun NewTodoDialog(
    defaultOffsetMinutes: Int = 0,
    initial: TodoItem? = null,
    onDismiss: () -> Unit,
    onCreate: (TodoItem) -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: TodoCategory.REMINDER) }
    var date by remember {
        mutableStateOf(if (initial != null) initial.date else LocalDate.now().toString())
    }
    var time by remember { mutableStateOf(initial?.time) }
    var offset by remember { mutableStateOf(initial?.reminderOffsetMinutes ?: defaultOffsetMinutes) }
    var repeat by remember { mutableStateOf(initial?.repeatType ?: RepeatType.NONE) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var priority by remember { mutableStateOf(initial?.priority ?: Priority.MEDIUM) }
    var showOffsetDialog by remember { mutableStateOf(false) }
    var showTimeDialog by remember { mutableStateOf(false) }
    val editing = initial != null
    val buildItem: () -> TodoItem = {
        (initial ?: TodoItem(title = "")).copy(
            title = title.trim(),
            category = category,
            date = date,
            time = time,
            priority = priority,
            repeatType = repeat,
            reminderOffsetMinutes = offset,
            note = note.takeIf { it.isNotBlank() },
        )
    }

    val categories = listOf(
        TodoCategory.REMINDER to "提醒",
        TodoCategory.SCHEDULE to "日程",
        TodoCategory.COURSE to "课程",
        TodoCategory.COUNTDOWN to "倒数日",
        TodoCategory.BIRTHDAY to "生日",
        TodoCategory.ANNIVERSARY to "纪念日",
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().testTag("new_todo_dialog"),
        ) {
            // G3：内容可滚动，小屏弹窗里编辑内容/备注不被键盘遮住
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("取消", fontSize = 13.sp) }
                    Spacer(Modifier.weight(1f))
                    Text(if (editing) "编辑事件" else "新建事件", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        if (title.isNotBlank()) onCreate(buildItem())
                    }) { Text(if (editing) "保存" else "完成", fontSize = 13.sp, color = Teal) }
                }
                Spacer(Modifier.height(6.dp))

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { (value, label) ->
                        ChipPill(label, category == value, { category = value })
                    }
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("内容") },
                    placeholder = { Text("要做什么？") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_todo_title"),
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DateTimeChip(
                        text = date ?: "选择日期",
                        onClick = {
                            val base = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    date = LocalDate.of(year, month + 1, day).toString()
                                },
                                base.year,
                                base.monthValue - 1,
                                base.dayOfMonth,
                            ).show()
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    DateTimeChip(
                        text = time ?: "设置时间",
                        onClick = { showTimeDialog = true },
                    )
                    Spacer(Modifier.width(8.dp))
                    DateTimeChip(text = "清除时间", onClick = { time = null })
                    Spacer(Modifier.width(8.dp))
                    DateTimeChip(text = "清除日期", onClick = { date = null })
                }
                Spacer(Modifier.height(6.dp))
                // G1：提醒预览，明确回显「哪天几点」会响铃
                Text(
                    text = TimeInputModel.preview(date, time, offset),
                    fontSize = 11.sp,
                    color = if (time == null || date == null) MaterialTheme.colorScheme.onSurfaceVariant else Teal,
                    modifier = Modifier.testTag("new_todo_time_preview"),
                )
                Spacer(Modifier.height(12.dp))

                Text("提醒方式", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "任务发生时", 5 to "提前5分钟", 15 to "提前15分钟", 30 to "提前30分钟", 60 to "提前60分钟")
                        .forEach { (minutes, label) ->
                            ChipPill(label, offset == minutes, { offset = minutes })
                        }
                    // F3：任意 1-1440 分钟的提前量
                    ChipPill(
                        text = if (offset in PRESET_OFFSETS) "自定义" else "提前${offset}分钟",
                        selected = offset !in PRESET_OFFSETS,
                        onClick = { showOffsetDialog = true },
                    )
                }
                Spacer(Modifier.height(12.dp))

                Text("重复", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        RepeatType.NONE to "不重复",
                        RepeatType.DAILY to "每天",
                        RepeatType.WEEKLY to "每周",
                        RepeatType.MONTHLY to "每月",
                    ).forEach { (value, label) ->
                        ChipPill(label, repeat == value, { repeat = value })
                    }
                }
                Spacer(Modifier.height(12.dp))

                Text("优先级", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Priority.HIGH to "高", Priority.MEDIUM to "中", Priority.LOW to "低").forEach { (value, label) ->
                        ChipPill(label, priority == value, { priority = value })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "高 = 最优先（先做）· 中 = 默认 · 低 = 有空再做",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                )
                Spacer(Modifier.height(10.dp))

                Button(
                    onClick = {
                        if (title.isNotBlank()) onCreate(buildItem())
                    },
                    enabled = title.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("new_todo_confirm"),
                ) {
                    Text(if (editing) "保存" else "完成", fontSize = 14.sp)
                }
            }
        }
    }

    if (showTimeDialog) {
        TimeInputDialog(
            initial = time,
            date = date,
            offsetMinutes = offset,
            onDismiss = { showTimeDialog = false },
            onConfirm = {
                time = it
                showTimeDialog = false
            },
        )
    }

    if (showOffsetDialog) {
        CustomOffsetDialog(
            current = offset,
            onDismiss = { showOffsetDialog = false },
            onConfirm = {
                offset = it
                showOffsetDialog = false
            },
        )
    }
}

/** G1：显式「时 : 分」时间选择 —— 可直接输入到分钟，支持 ±5 分钟步进与常用时刻。 */
@Composable
private fun TimeInputDialog(
    initial: String?,
    date: String?,
    offsetMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var normalized by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置时间（精确到分钟）", fontSize = 16.sp) },
        text = {
            TimeInputContent(
                initial = initial,
                date = date,
                offsetMinutes = offsetMinutes,
                onNormalizedChange = { normalized = it },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { normalized?.let(onConfirm) },
                enabled = normalized != null,
            ) { Text("确定", color = Teal) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 时间输入本体（抽出来便于在无 Dialog 环境下做 Compose UI 测试）。 */
@Composable
internal fun TimeInputContent(
    initial: String?,
    date: String?,
    offsetMinutes: Int,
    modifier: Modifier = Modifier,
    onNormalizedChange: (String?) -> Unit = {},
) {
    val seeded = remember(initial) { initial ?: TimeInputModel.defaultTime() }
    var hourText by remember { mutableStateOf(TimeInputModel.split(seeded).first) }
    var minuteText by remember { mutableStateOf(TimeInputModel.split(seeded).second) }
    val normalized = TimeInputModel.normalize(hourText, minuteText)
    SideEffect { onNormalizedChange(normalized) }

    fun applyTime(value: String) {
        val (hour, minute) = TimeInputModel.split(value)
        hourText = hour
        minuteText = minute
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = hourText,
                onValueChange = { input -> hourText = input.filter { it.isDigit() }.take(2) },
                label = { Text("时") },
                singleLine = true,
                isError = hourText.toIntOrNull()?.let { it in 0..23 } != true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(80.dp).testTag("time_hour_input"),
            )
            Text(":", fontSize = 22.sp, modifier = Modifier.padding(horizontal = 6.dp))
            OutlinedTextField(
                value = minuteText,
                onValueChange = { input -> minuteText = input.filter { it.isDigit() }.take(2) },
                label = { Text("分") },
                singleLine = true,
                isError = minuteText.toIntOrNull()?.let { it in 0..59 } != true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(80.dp).testTag("time_minute_input"),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = normalized ?: "--:--",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (normalized != null) Teal else Coral,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "可直接输入 0-23 时、0-59 分，例如 18 时 30 分即为 18:30",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DateTimeChip("-5 分钟", onClick = {
                applyTime(TimeInputModel.step(normalized ?: TimeInputModel.defaultTime(), -TimeInputModel.MINUTE_STEP))
            })
            DateTimeChip("+5 分钟", onClick = {
                applyTime(TimeInputModel.step(normalized ?: TimeInputModel.defaultTime(), TimeInputModel.MINUTE_STEP))
            })
        }
        Spacer(Modifier.height(10.dp))

        Text("常用时刻", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TimeInputModel.QUICK_TIMES.forEach { value ->
                ChipPill(
                    text = value,
                    selected = normalized == value,
                    onClick = { applyTime(value) },
                    modifier = Modifier.testTag("quick_time_$value"),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = TimeInputModel.preview(date, normalized, offsetMinutes),
            fontSize = 11.sp,
            color = if (normalized != null) Teal else Coral,
            modifier = Modifier.testTag("time_dialog_preview"),
        )
    }
}

/** 预设提前量，其余值视为「自定义」。 */
private val PRESET_OFFSETS = listOf(0, 5, 15, 30, 60)

/** F3：自定义提前分钟（1–1440）。 */
@Composable
private fun CustomOffsetDialog(
    current: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var text by remember { mutableStateOf(current.coerceIn(1, 1440).toString()) }
    val value = text.toIntOrNull()
    val valid = value != null && value in 1..1440
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义提前时间", fontSize = 16.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { input -> text = input.filter { it.isDigit() }.take(4) },
                    label = { Text("提前分钟数") },
                    singleLine = true,
                    isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("custom_offset_input"),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (valid) "将在任务时间前 $value 分钟响铃" else "请输入 1 - 1440 之间的整数",
                    fontSize = 11.sp,
                    color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else Coral,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (valid && value != null) onConfirm(value) },
                enabled = valid,
            ) { Text("确定", color = Teal) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun DateTimeChip(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}
