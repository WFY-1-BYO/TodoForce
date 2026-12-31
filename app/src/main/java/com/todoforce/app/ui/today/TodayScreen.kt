package com.todoforce.app.ui.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.ui.components.MonthCalendar
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.components.WeekStrip
import com.todoforce.app.ui.motion.LocalMotionSpec
import com.todoforce.app.ui.motion.SnappyTokens
import com.todoforce.app.ui.motion.rememberPressProgress
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.util.DateFormats
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/**
 * 今日页（方案B）：
 * Pad 展开 = 左月历 + 右上今日待办 + 右下倒数日；
 * Pad 折叠 = 周条胶囊 + 满宽双列；
 * 手机默认折叠 = 日期大标题 + 周条 + 待办卡片流 + 倒数日。
 */
@Composable
fun TodayScreen(
    state: TodayUiState,
    isPad: Boolean,
    calendarExpanded: Boolean,
    today: LocalDate,
    onToggleCalendar: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
    onEditTodo: (TodoItem) -> Unit = {},
    onNewTodo: () -> Unit,
    onImport: () -> Unit,
    onQuickAdd: () -> Unit = {},
    onOpenCountdown: (CountdownItem, Rect) -> Unit = { _, _ -> },
    hiddenCountdownId: String? = null,
    modifier: Modifier = Modifier,
) {
    val weekStart = state.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val motion = LocalMotionSpec.current
    Column(modifier.fillMaxSize().padding(horizontal = if (isPad) 28.dp else 16.dp)) {
        TodayTopBar(
            date = state.date,
            today = today,
            isPad = isPad,
            expanded = calendarExpanded,
            onToggleCalendar = onToggleCalendar,
            onNewTodo = onNewTodo,
            onImport = onImport,
        )
        Spacer(Modifier.height(10.dp))
        QuickAddBar(onClick = onQuickAdd)
        Spacer(Modifier.height(12.dp))

        when {
            calendarExpanded && isPad -> Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(0.42f).verticalScroll(rememberScrollState())) {
                    MonthCalendar(
                        month = YearMonth.from(state.date),
                        selectedDate = state.date,
                        today = today,
                        label = DateFormats.monthTitle(state.date),
                        onSelect = onSelectDate,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(24.dp))
                TodayLists(
                    state = state,
                    today = today,
                    modifier = Modifier.weight(0.58f),
                    twoColumn = false,
                    onToggleTodo = onToggleTodo,
                    onDeleteTodo = onDeleteTodo,
                    onEditTodo = onEditTodo,
                    onOpenCountdown = onOpenCountdown,
                    hiddenCountdownId = hiddenCountdownId,
                )
            }

            isPad -> Column(Modifier.fillMaxSize()) {
                WeekStrip(weekStart = weekStart, today = today, selectedDate = state.date, onSelect = onSelectDate)
                Spacer(Modifier.height(14.dp))
                TodayLists(
                    state = state,
                    today = today,
                    modifier = Modifier.weight(1f),
                    twoColumn = true,
                    onToggleTodo = onToggleTodo,
                    onDeleteTodo = onDeleteTodo,
                    onEditTodo = onEditTodo,
                    onOpenCountdown = onOpenCountdown,
                    hiddenCountdownId = hiddenCountdownId,
                )
            }

            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                // V2.3：展开/收起日历 180ms 高度动画，保留两种状态原有布局
                AnimatedContent(
                    targetState = calendarExpanded,
                    transitionSpec = {
                        (expandVertically(
                            animationSpec = tween(motion.calendarMs),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(tween(motion.calendarMs))).togetherWith(
                            shrinkVertically(
                                animationSpec = tween(motion.calendarMs),
                                shrinkTowards = Alignment.Top,
                            ) + fadeOut(tween(motion.calendarMs)),
                        ).using(
                            SizeTransform(
                                clip = true,
                                sizeAnimationSpec = { _, _ -> tween(motion.calendarMs) },
                            )
                        )
                    },
                    label = "calendar_toggle",
                ) { expanded ->
                    if (expanded) {
                        SoftCard(Modifier.fillMaxWidth()) {
                            MonthCalendar(
                                month = YearMonth.from(state.date),
                                selectedDate = state.date,
                                today = today,
                                label = DateFormats.monthTitle(state.date),
                                onSelect = onSelectDate,
                            )
                        }
                    } else {
                        WeekStrip(
                            weekStart = weekStart,
                            today = today,
                            selectedDate = state.date,
                            onSelect = onSelectDate,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                TodayLists(
                    state = state,
                    today = today,
                    twoColumn = false,
                    onToggleTodo = onToggleTodo,
                    onDeleteTodo = onDeleteTodo,
                    onEditTodo = onEditTodo,
                    onOpenCountdown = onOpenCountdown,
                    hiddenCountdownId = hiddenCountdownId,
                )
            }
        }
    }
}

@Composable
private fun TodayTopBar(
    date: LocalDate,
    today: LocalDate,
    isPad: Boolean,
    expanded: Boolean,
    onToggleCalendar: () -> Unit,
    onNewTodo: () -> Unit,
    onImport: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = DateFormats.todayHeader(date, today),
                fontSize = if (isPad) 26.sp else 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.testTag("today_header"),
            )
            Text(
                text = if (isPad) "规划今天，专注当下" else "轻触日期查看当日待办",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onToggleCalendar, modifier = Modifier.testTag("toggle_calendar")) {
            Text(if (expanded) "收起日历" else "展开日历", color = Teal, fontSize = 13.sp)
        }
        Spacer(Modifier.width(4.dp))
        PillAction(text = "新建", icon = PillIcon.ADD, onClick = onNewTodo, tag = "pill_new")
        Spacer(Modifier.width(8.dp))
        PillAction(text = "导入", icon = PillIcon.DOWN, onClick = onImport, tag = "pill_import")
    }
}

@Composable
private fun QuickAddBar(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("quick_add_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("一句话添加", fontSize = 12.sp, color = Teal, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(10.dp))
        Text(
            text = "试试「明天下午3点 交材料」",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("→", fontSize = 13.sp, color = Teal)
    }
}

private enum class PillIcon { ADD, DOWN }

/**
 * V2.6：顶部「新建 / 导入」按钮按压反馈（iOS Snappy）：
 * - 按下 80ms 线性压到 scale 0.93，同时图标 rotate 0→90°、scale 1→1.14、按钮亮度压到 0.92；
 * - 松手 220ms 弹簧回弹（同一条 press 进度驱动缩放与旋转，共用同一弹簧、同一时长）；
 * - 可打断，从当前进度续接；reduced 模式不做缩放/旋转，仅保留按钮正常外观。
 */
@Composable
private fun PillAction(text: String, icon: PillIcon?, onClick: () -> Unit, tag: String) {
    val motion = LocalMotionSpec.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val progress = rememberPressProgress(pressed = pressed, reduced = motion.reduced)
    val scale = SnappyTokens.pressButtonScale(progress, motion.reduced)
    val dim = SnappyTokens.pressDimAlpha(progress, motion.reduced)
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Teal)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                val vector = if (icon == PillIcon.ADD) Icons.Default.Add else Icons.Default.KeyboardArrowDown
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            rotationZ = SnappyTokens.pressIconRotation(progress, motion.reduced)
                            val iconScale = SnappyTokens.pressIconScale(progress, motion.reduced)
                            scaleX = iconScale
                            scaleY = iconScale
                        },
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(text, color = Color.White, fontSize = 13.sp)
        }
        if (dim > 0f) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = dim)))
        }
    }
}

@Composable
private fun TodayLists(
    state: TodayUiState,
    today: LocalDate,
    modifier: Modifier = Modifier,
    twoColumn: Boolean,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
    onEditTodo: (TodoItem) -> Unit,
    onOpenCountdown: (CountdownItem, Rect) -> Unit,
    hiddenCountdownId: String?,
) {
    if (twoColumn) {
        Row(modifier.fillMaxSize()) {
            Column(Modifier.weight(1f)) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Column {
                            SectionTitle("今日待办", "${state.pendingCount} 项")
                            PriorityLegend()
                        }
                    }
                    items(state.todos, key = { it.id }) { item ->
                        TodoCard(
                            item = item,
                            isToday = item.date == today.toString(),
                            onToggle = onToggleTodo,
                            onDelete = onDeleteTodo,
                            onEdit = onEditTodo,
                        )
                    }
                    if (state.todos.isEmpty()) {
                        item { EmptyHint("今天还没有待办，点右上角新建或导入") }
                    }
                    item {
                        Spacer(Modifier.height(10.dp))
                        SectionTitle("已完成", "今日完成 ${state.completedCount} 项")
                    }
                    items(state.completed, key = { it.id }) { item ->
                        TodoCard(
                            item = item,
                            isToday = item.date == today.toString(),
                            onToggle = onToggleTodo,
                            onDelete = onDeleteTodo,
                            onEdit = onEditTodo,
                        )
                    }
                    if (state.completed.isEmpty()) {
                        item { CompletedHint() }
                    }
                    item {
                        Spacer(Modifier.height(10.dp))
                        SectionTitle("待安排（无日期）", "${state.undated.size} 项")
                    }
                    items(state.undated, key = { it.id }) { item ->
                        TodoCard(
                            item = item,
                            isToday = false,
                            onToggle = onToggleTodo,
                            onDelete = onDeleteTodo,
                            onEdit = onEditTodo,
                        )
                    }
                    if (state.undated.isEmpty()) {
                        item { UndatedHint() }
                    }
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                SectionTitle("倒数日", "升序")
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.countdowns, key = { it.item.id }) {
                        CountdownCard(
                            item = it,
                            badgeAlpha = if (hiddenCountdownId == it.item.id) 0f else 1f,
                            onClick = { rect -> onOpenCountdown(it, rect) },
                        )
                    }
                    if (state.countdowns.isEmpty()) {
                        item { EmptyHint("新建“倒数日/生日/纪念日”后会显示在这里") }
                    }
                }
            }
        }
    } else {
        Column(modifier) {
            SectionTitle("今日待办", "${state.pendingCount} 项")
            PriorityLegend()
            Spacer(Modifier.height(8.dp))
            state.todos.forEach { item ->
                TodoCard(
                    item = item,
                    isToday = item.date == today.toString(),
                    onToggle = onToggleTodo,
                    onDelete = onDeleteTodo,
                    onEdit = onEditTodo,
                )
                Spacer(Modifier.height(10.dp))
            }
            if (state.todos.isEmpty()) {
                EmptyHint("今天还没有待办，点右上角新建或导入")
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(4.dp))
            SectionTitle("已完成", "今日完成 ${state.completedCount} 项")
            Spacer(Modifier.height(8.dp))
            if (state.completed.isEmpty()) {
                CompletedHint()
                Spacer(Modifier.height(12.dp))
            } else {
                state.completed.forEach { item ->
                    TodoCard(
                        item = item,
                        isToday = item.date == today.toString(),
                        onToggle = onToggleTodo,
                        onDelete = onDeleteTodo,
                        onEdit = onEditTodo,
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            SectionTitle("待安排（无日期）", "${state.undated.size} 项")
            Spacer(Modifier.height(8.dp))
            if (state.undated.isEmpty()) {
                UndatedHint()
                Spacer(Modifier.height(12.dp))
            } else {
                state.undated.forEach { item ->
                    TodoCard(
                        item = item,
                        isToday = false,
                        onToggle = onToggleTodo,
                        onDelete = onDeleteTodo,
                        onEdit = onEditTodo,
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            SectionTitle("倒数日", "按剩余天数升序")
            Spacer(Modifier.height(8.dp))
            state.countdowns.forEach { item ->
                CountdownCard(
                    item = item,
                    badgeAlpha = if (hiddenCountdownId == item.item.id) 0f else 1f,
                    onClick = { rect -> onOpenCountdown(item, rect) },
                )
                Spacer(Modifier.height(10.dp))
            }
            if (state.countdowns.isEmpty()) {
                EmptyHint("新建“倒数日/生日/纪念日”后会显示在这里")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** F13：无日期任务的空态说明。 */
@Composable
private fun UndatedHint() {
    Text(
        text = "暂无无日期任务；导入或新建时未选日期的待办会进入这里，点卡片可补日期",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** F5：优先级含义说明，新建页与列表使用同一套文案。 */
@Composable
private fun PriorityLegend() {
    Text(
        text = PRIORITY_LEGEND,
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp).testTag("priority_legend"),
    )
}

@Composable
private fun CompletedHint() {
    Text(
        text = "还没有完成项，勾选待办后会进入这里并记录完成时间",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 优先级说明文案（新建模态与今日列表共用）。 */
const val PRIORITY_LEGEND = "优先级：高 = 最优先 · 中 = 默认 · 低 = 有空再做"

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    val motion = LocalMotionSpec.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.width(8.dp))
        // V2.3：完成计数变化 150ms 淡入淡出
        Crossfade(
            targetState = subtitle,
            animationSpec = tween(motion.microMs),
            label = "section_subtitle",
        ) { text ->
            Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TodoCard(
    item: TodoItem,
    isToday: Boolean,
    onToggle: (TodoItem) -> Unit,
    onDelete: (TodoItem) -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((TodoItem) -> Unit)? = null,
) {
    val done = item.status == TodoStatus.COMPLETED
    val motion = LocalMotionSpec.current
    val scope = rememberCoroutineScope()
    var deleting by remember(item.id) { mutableStateOf(false) }
    val deleteOffset = remember(item.id) { Animatable(0f) }
    // V2.5 B5：删除位移按 dp 换算，手机/平板视觉一致
    val deleteShiftPx = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
    val deleteAlpha = remember(item.id) { Animatable(1f) }
    // V2.3：勾选完成 150ms 标题置灰（勾选框由 Material3 自带过渡）
    val titleColor by animateColorAsState(
        targetValue = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(durationMillis = motion.microMs),
        label = "todo_title_color",
    )
    SoftCard(
        modifier
            .fillMaxWidth()
            .testTag("todo_card_${item.title}")
            .graphicsLayer {
                translationX = deleteOffset.value
                alpha = deleteAlpha.value
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = done,
                onCheckedChange = { onToggle(item) },
                colors = CheckboxDefaults.colors(checkedColor = Teal, uncheckedColor = MaterialTheme.colorScheme.outline),
                modifier = Modifier.testTag("todo_check_${item.title}"),
            )
            Column(
                Modifier
                    .weight(1f)
                    .then(if (onEdit != null) Modifier.clickable { onEdit(item) } else Modifier)
            ) {
                Text(
                    text = item.title,
                    fontSize = 15.sp,
                    color = titleColor,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val timeLabel = when {
                        item.snoozeUntil != null && item.status == TodoStatus.SNOOZED -> "稍后提醒"
                        item.time.isNullOrBlank() -> "全天"
                        else -> item.time
                    }
                    Text(timeLabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    PriorityTag(item.priority)
                    if (done && item.completedAt != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "完成于 ${completionTimeLabel(item.completedAt)}",
                            fontSize = 10.sp,
                            color = Teal,
                            modifier = Modifier.testTag("completed_at_${item.title}"),
                        )
                    }
                    if (item.status == TodoStatus.MISSED) {
                        Spacer(Modifier.width(8.dp))
                        Text("错过补响", fontSize = 10.sp, color = Coral)
                    }
                    if (item.repeatType != com.todoforce.app.data.model.RepeatType.NONE) {
                        Spacer(Modifier.width(8.dp))
                        Text("重复", fontSize = 10.sp, color = Teal)
                    }
                }
            }
            IconButton(
                onClick = {
                    if (deleting) return@IconButton
                    deleting = true
                    scope.launch {
                        // V2.3：删除待办 180ms 右滑淡出后再从数据源移除
                        val duration = if (motion.reduced) 0 else motion.deleteMs
                        val spec = tween<Float>(durationMillis = duration, easing = FastOutSlowInEasing)
                        coroutineScope {
                            launch { deleteOffset.animateTo(deleteShiftPx, spec) }
                            launch { deleteAlpha.animateTo(0f, spec) }
                        }
                        onDelete(item)
                    }
                },
                enabled = !deleting,
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun PriorityTag(priority: Priority) {
    val (text, color) = when (priority) {
        Priority.HIGH -> "高" to Coral
        Priority.MEDIUM -> "中" to Teal
        Priority.LOW -> "低" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(text, fontSize = 10.sp, color = color)
    }
}

/** 完成时间展示：HH:mm（同一天）。 */
private fun completionTimeLabel(completedAt: Long): String =
    java.time.Instant.ofEpochMilli(completedAt)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalTime()
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

@Composable
fun CountdownCard(
    item: CountdownItem,
    badgeAlpha: Float = 1f,
    onClick: (Rect) -> Unit = {},
) {
    var badgeRect by remember(item.item.id) { mutableStateOf(Rect.Zero) }
    SoftCard(
        Modifier
            .fillMaxWidth()
            .clickable { onClick(badgeRect) }
            .testTag("countdown_card_${item.item.title}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(34.dp)
                    .graphicsLayer { alpha = badgeAlpha }
                    .background(Teal.copy(alpha = 0.12f), CircleShape)
                    .onGloballyPositioned {
                        badgeRect = it.boundsInRoot()
                    }
                    .testTag("countdown_badge_${item.item.title}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when (item.item.category) {
                        com.todoforce.app.data.model.TodoCategory.BIRTHDAY -> "生"
                        com.todoforce.app.data.model.TodoCategory.ANNIVERSARY -> "念"
                        else -> "倒"
                    },
                    fontSize = 13.sp,
                    color = Teal,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.item.title, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                Text(item.item.date ?: "", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = DateFormats.countdownLabel(item.days),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if ((item.days ?: 0) <= 7) Coral else Teal,
            )
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(14.dp),
    )
}
