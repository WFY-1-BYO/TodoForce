package com.todoforce.app.ui.newtodo

import android.app.DatePickerDialog
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatRule
import com.todoforce.app.data.model.RepeatRuleCodec
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.domain.alarm.ReminderPlanner
import com.todoforce.app.domain.time.TimeInputModel
import com.todoforce.app.ui.components.ChipPill
import com.todoforce.app.ui.motion.LocalMotionSpec
import com.todoforce.app.ui.motion.SnappyTokens
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import java.time.LocalDate
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 新建事件模态（方案B）：
 * 顶栏 取消 / 新建事件 / 完成；分类胶囊；内容、时间、提醒方式、重复、优先级、备注。
 * H3：提醒方式只保留「任务发生时」+ 用户自己维护的常用提前量；重复支持自定义间隔。
 */
@Composable
fun NewTodoDialog(
    defaultOffsetMinutes: Int = 0,
    customOffsets: List<Int> = emptyList(),
    initial: TodoItem? = null,
    onAddCustomOffset: (Int) -> Unit = {},
    onRemoveCustomOffset: (Int) -> Unit = {},
    onDismiss: () -> Unit,
    onCreate: (TodoItem) -> Unit,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    // V2.3：提醒 / 日程 / 课程合并为「待办」；倒数日 / 生日 / 纪念日保留
    var category by remember { mutableStateOf(normalizeCategory(initial?.category ?: TodoCategory.REMINDER)) }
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

    // H3：自定义重复的编辑态
    val initialRule = remember { initial?.repeatRule ?: RepeatRule(RepeatType.NONE) }
    var customUnit by remember { mutableStateOf(initialRule.unit ?: "day") }
    var customIntervalText by remember { mutableStateOf(initialRule.interval.coerceAtLeast(1).toString()) }
    var customDays by remember { mutableStateOf(initialRule.daysOfWeek?.toSet() ?: emptySet<Int>()) }
    var customEndDate by remember { mutableStateOf(initialRule.endDate) }

    val editing = initial != null
    val customRule: () -> RepeatRule = {
        RepeatRule(
            type = RepeatType.CUSTOM,
            interval = customIntervalText.toIntOrNull()?.coerceIn(1, 99) ?: 1,
            daysOfWeek = if (customUnit == "week" && customDays.isNotEmpty()) customDays.sorted() else null,
            endDate = customEndDate,
            unit = customUnit,
        )
    }
    val buildItem: () -> TodoItem = {
        (initial ?: TodoItem(title = "")).copy(
            title = title.trim(),
            category = category,
            date = date,
            time = time,
            priority = priority,
            repeatType = repeat,
            repeatDetail = if (repeat == RepeatType.CUSTOM) RepeatRuleCodec.encode(customRule()) else initial?.repeatDetail,
            reminderOffsetMinutes = offset,
            note = note.takeIf { it.isNotBlank() },
        )
    }

    val categories = listOf(
        TodoCategory.REMINDER to "待办",
        TodoCategory.COUNTDOWN to "倒数日",
        TodoCategory.BIRTHDAY to "生日",
        TodoCategory.ANNIVERSARY to "纪念日",
    )

    val motion = LocalMotionSpec.current
    val scope = rememberCoroutineScope()
    val enter = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }

    fun closeThen(after: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            // reduced-motion：1ms 仅保留 opacity；正常路径 280ms 更硬弹簧退出
            enter.animateTo(
                targetValue = 0f,
                animationSpec = if (motion.reduced) SnappyTokens.reducedSpec else SnappyTokens.sheetOutSpring,
            )
            after()
        }
    }

    LaunchedEffect(Unit) {
        enter.animateTo(
            targetValue = 1f,
            animationSpec = if (motion.reduced) SnappyTokens.reducedSpec else SnappyTokens.sheetInSpring,
        )
    }

    // V2.6：规划面板从底部弹出（translateY 100% → 0，500ms ζ0.85；退出 280ms ζ0.90）
    Dialog(
        onDismissRequest = { closeThen(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            // 遮罩 opacity 0 → 0.34，共用进入曲线并 clamp 到 0..1；点遮罩关闭
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.34f * SnappyTokens.clamp01(enter.value)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { closeThen(onDismiss) }
            )
            Surface(
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (motion.reduced) {
                            alpha = SnappyTokens.clamp01(enter.value)
                        } else {
                            translationY = (1f - enter.value) * size.height
                        }
                    }
                    .testTag("new_todo_dialog"),
            ) {
                // G3：内容可滚动，小屏弹窗里编辑内容/备注不被键盘遮住
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { closeThen(onDismiss) }) { Text("取消", fontSize = 13.sp) }
                        Spacer(Modifier.weight(1f))
                        Text(if (editing) "编辑事件" else "新建事件", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            if (title.isNotBlank()) closeThen { onCreate(buildItem()) }
                        }) { Text(if (editing) "保存" else "完成", fontSize = 13.sp, color = Teal) }
                    }
                    Spacer(Modifier.height(6.dp))

                    // 4 行内容 + 保存按钮依次错峰 60ms 上浮 12px 并淡入（总延迟 180ms < 面板 500ms 落定）
                    StaggeredBlock(index = 0, reduced = motion.reduced) {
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
                    }

                    StaggeredBlock(index = 1, reduced = motion.reduced) {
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
                    }

                    StaggeredBlock(index = 2, reduced = motion.reduced) {
                        Text("提醒方式", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ChipPill("任务发生时", offset == 0, { offset = 0 }, Modifier.testTag("offset_chip_0"))
                            // H3：只展示用户自己添加的常用提前量，不再预设 5/15/30/60
                            customOffsets.forEach { minutes ->
                                ChipPill(
                                    text = "提前 $minutes 分钟",
                                    selected = offset == minutes,
                                    onClick = { offset = minutes },
                                    modifier = Modifier.testTag("offset_chip_$minutes"),
                                )
                            }
                            // 编辑一条历史待办时，它自己的提前量可能不在常用列表里，单独补一个
                            if (offset > 0 && offset !in customOffsets) {
                                ChipPill("提前 $offset 分钟", true, { })
                            }
                            ChipPill("+ 添加", false, { showOffsetDialog = true }, Modifier.testTag("offset_add"))
                        }
                        if (customOffsets.isEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "还没有常用提前量。需要提前提醒时点「+ 添加」输入分钟数，之后会一直留在这里。",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    StaggeredBlock(index = 3, reduced = motion.reduced) {
                        Text(
                            text = buildString {
                                append("重复 · ")
                                append(ReminderPlanner.describeRepeat(repeat, if (repeat == RepeatType.CUSTOM) customRule() else initialRule))
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                RepeatType.NONE to "不重复",
                                RepeatType.DAILY to "每天",
                                RepeatType.WEEKLY to "每周",
                                RepeatType.MONTHLY to "每月",
                                RepeatType.CUSTOM to "自定义",
                            ).forEach { (value, label) ->
                                ChipPill(label, repeat == value, { repeat = value }, Modifier.testTag("repeat_${value.name}"))
                            }
                        }
                        if (repeat == RepeatType.CUSTOM) {
                            Spacer(Modifier.height(8.dp))
                            CustomRepeatPanel(
                                intervalText = customIntervalText,
                                onIntervalChange = { customIntervalText = it },
                                unit = customUnit,
                                onUnitChange = { unit ->
                                    customUnit = unit
                                    if (unit != "week") customDays = emptySet()
                                },
                                days = customDays,
                                onToggleDay = { day ->
                                    customDays = if (day in customDays) customDays - day else customDays + day
                                },
                                endDate = customEndDate,
                                onPickEndDate = {
                                    val base = customEndDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                                        ?: LocalDate.now()
                                    DatePickerDialog(
                                        context,
                                        { _, year, month, day ->
                                            customEndDate = LocalDate.of(year, month + 1, day).toString()
                                        },
                                        base.year,
                                        base.monthValue - 1,
                                        base.dayOfMonth,
                                    ).show()
                                },
                                onClearEndDate = { customEndDate = null },
                            )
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
                    }

                    StaggeredBlock(index = 4, reduced = motion.reduced) {
                        Button(
                            onClick = {
                                if (title.isNotBlank()) closeThen { onCreate(buildItem()) }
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
        OffsetManagerDialog(
            offsets = customOffsets,
            current = offset,
            onAdd = onAddCustomOffset,
            onRemove = onRemoveCustomOffset,
            onPick = { offset = it },
            onDismiss = { showOffsetDialog = false },
        )
    }
}

/** V2.6：面板内内容错峰——延迟 index×60ms 后 translateY 12px→0 + opacity 0→1（opacity clamp 0..1）。 */
@Composable
private fun StaggeredBlock(
    index: Int,
    reduced: Boolean,
    content: @Composable () -> Unit,
) {
    val alpha = remember { Animatable(0f) }
    val slide = remember { Animatable(0f) }
    LaunchedEffect(index, reduced) {
        if (reduced) {
            alpha.snapTo(1f)
            slide.snapTo(1f)
        } else {
            delay(SnappyTokens.staggerDelayMs(index))
            coroutineScope {
                launch { alpha.animateTo(1f, SnappyTokens.staggerSpring) }
                launch { slide.animateTo(1f, SnappyTokens.staggerSpring) }
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = SnappyTokens.clamp01(alpha.value)
                translationY = (1f - slide.value) * SnappyTokens.STAGGER_OFFSET_DP.dp.toPx()
            }
            .testTag("new_todo_block_$index"),
    ) {
        content()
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

/**
 * H3：「我的常用提前量」管理弹窗。
 * 输入分钟数即可添加（1–1440），点击已有项可设为本次提前量，点 × 删除。
 * 常用提前量持久化在 DataStore，首次为空，不预设 5/15/30/60。
 */
@Composable
private fun OffsetManagerDialog(
    offsets: List<Int>,
    current: Int,
    onAdd: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val value = text.toIntOrNull()
    val valid = value != null && value in 1..1440
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("常用提前量", fontSize = 16.sp) },
        text = {
            Column {
                Text(
                    "添加后，新建事件时可以直接点选，不用每次输入。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { input -> text = input.filter { it.isDigit() }.take(4) },
                        label = { Text("提前分钟数") },
                        singleLine = true,
                        isError = text.isNotEmpty() && !valid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("custom_offset_input"),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            if (valid && value != null) {
                                onAdd(value)
                                onPick(value)
                                text = ""
                            }
                        },
                        enabled = valid,
                        modifier = Modifier.testTag("custom_offset_add"),
                    ) { Text("添加", color = Teal) }
                }
                if (text.isNotEmpty() && !valid) {
                    Text("请输入 1 - 1440 之间的整数", fontSize = 10.sp, color = Coral)
                }
                Spacer(Modifier.height(10.dp))
                if (offsets.isEmpty()) {
                    Text(
                        "还没有添加过常用提前量",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ChipRow {
                        offsets.forEach { minutes ->
                            Row(
                                Modifier
                                    .background(
                                        if (minutes == current) Teal else MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "提前 $minutes 分",
                                    fontSize = 12.sp,
                                    color = if (minutes == current) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clickable { onPick(minutes) }
                                        .testTag("offset_pick_$minutes"),
                                )
                                Text(
                                    "×",
                                    fontSize = 14.sp,
                                    color = if (minutes == current) Color.White else Coral,
                                    modifier = Modifier
                                        .clickable { onRemove(minutes) }
                                        .padding(horizontal = 8.dp)
                                        .testTag("offset_remove_$minutes"),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("offset_done")) {
                Text("完成", color = Teal)
            }
        },
    )
}

/** H3：自定义重复面板 —— 每隔 N 天/周/月，周可选星期几，可设结束日期。 */
@Composable
private fun CustomRepeatPanel(
    intervalText: String,
    onIntervalChange: (String) -> Unit,
    unit: String,
    onUnitChange: (String) -> Unit,
    days: Set<Int>,
    onToggleDay: (Int) -> Unit,
    endDate: String?,
    onPickEndDate: () -> Unit,
    onClearEndDate: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("每隔", fontSize = 12.sp)
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = intervalText,
                onValueChange = { input -> onIntervalChange(input.filter { it.isDigit() }.take(2)) },
                singleLine = true,
                isError = intervalText.toIntOrNull()?.let { it in 1..99 } != true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(76.dp).testTag("custom_repeat_interval"),
            )
            Spacer(Modifier.width(8.dp))
            listOf("day" to "天", "week" to "周", "month" to "月").forEach { (value, label) ->
                ChipPill(label, unit == value, { onUnitChange(value) }, Modifier.testTag("custom_unit_$value"))
                Spacer(Modifier.width(6.dp))
            }
        }
        if (unit == "week") {
            Spacer(Modifier.height(8.dp))
            Text("在星期几", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            ChipRow {
                (1..7).forEach { day ->
                    ChipPill(
                        text = listOf("一", "二", "三", "四", "五", "六", "日")[day - 1],
                        selected = day in days,
                        onClick = { onToggleDay(day) },
                        modifier = Modifier.testTag("custom_weekday_$day"),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (endDate == null) "不设结束日期" else "结束于 $endDate",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            DateTimeChip(if (endDate == null) "设置结束日期" else "修改", onPickEndDate)
            if (endDate != null) {
                Spacer(Modifier.width(6.dp))
                DateTimeChip("清除", onClearEndDate)
            }
        }
    }
}

/** 横向滚动的胶囊容器（避免引入实验性 FlowRow）。 */
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** V2.3：历史数据里的「日程 / 课程」编辑时统一归到「待办」。 */
private fun normalizeCategory(category: TodoCategory): TodoCategory = when (category) {
    TodoCategory.SCHEDULE, TodoCategory.COURSE -> TodoCategory.REMINDER
    else -> category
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
