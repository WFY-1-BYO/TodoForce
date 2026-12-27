package com.todoforce.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.ui.components.ChipPill
import com.todoforce.app.ui.components.MonthCalendar
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.components.WeekStrip
import com.todoforce.app.ui.today.TodoCard
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.util.DateFormats

/** 日历 Tab：左月历密度点 + 当日待办 + 本周 7 列密度条 + 月/周切换。 */
@Composable
fun CalendarScreen(
    state: CalendarUiState,
    isPad: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onPreviousWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onToday: () -> Unit,
    onJumpTo: (java.time.YearMonth) -> Unit,
    onSelectDate: (java.time.LocalDate) -> Unit,
    onModeChange: (CalendarMode) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    val isWeek = state.mode == CalendarMode.WEEK
    Column(modifier.fillMaxSize().padding(horizontal = if (isPad) 28.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { if (isWeek) onPreviousWeek() else onPreviousMonth() },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(34.dp).testTag("calendar_prev"),
            ) { Text("‹", fontSize = 22.sp, color = Teal) }
            Text(
                text = if (isWeek) weekTitle(state.selectedDate) else DateFormats.monthTitle(state.month),
                fontSize = if (isPad) 22.sp else 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable { showPicker = true }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("calendar_title"),
            )
            TextButton(
                onClick = { if (isWeek) onNextWeek() else onNextMonth() },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(34.dp).testTag("calendar_next"),
            ) { Text("›", fontSize = 22.sp, color = Teal) }
            TextButton(onClick = onToday, modifier = Modifier.testTag("calendar_today")) {
                Text("今天", fontSize = 12.sp, color = Teal)
            }
            Spacer(Modifier.weight(1f))
            ChipPill("月", state.mode == CalendarMode.MONTH, { onModeChange(CalendarMode.MONTH) })
            Spacer(Modifier.width(6.dp))
            ChipPill("周", isWeek, { onModeChange(CalendarMode.WEEK) })
        }
        Spacer(Modifier.height(12.dp))

        val calendar: @Composable (Modifier) -> Unit = { mod ->
            SoftCard(mod) {
                if (state.mode == CalendarMode.WEEK) {
                    Column {
                        Text(
                            "本周",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        WeekStrip(
                            weekStart = state.selectedDate.with(
                                java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)
                            ),
                            today = state.today,
                            selectedDate = state.selectedDate,
                            onSelect = onSelectDate,
                        )
                    }
                } else {
                    MonthCalendar(
                        month = state.month,
                        selectedDate = state.selectedDate,
                        today = state.today,
                        label = "点击日期查看当日待办",
                        density = state.density,
                        onSelect = onSelectDate,
                    )
                }
            }
        }

        if (isPad) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(0.46f)) { calendar(Modifier.fillMaxWidth()) }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(0.54f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    DayList(state, onToggleTodo, onDeleteTodo)
                    Spacer(Modifier.height(18.dp))
                    WeekOverview(state)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                calendar(Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                DayList(state, onToggleTodo, onDeleteTodo)
                Spacer(Modifier.height(16.dp))
                WeekOverview(state)
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showPicker) {
        MonthYearPickerDialog(
            initial = state.month,
            today = state.today,
            onDismiss = { showPicker = false },
            onConfirm = { target ->
                onJumpTo(target)
                showPicker = false
            },
        )
    }
}

/** 周模式标题：显示本周一~周日，跨月时带上月份。 */
private fun weekTitle(date: java.time.LocalDate): String {
    val start = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
    val end = start.plusDays(6)
    return if (start.monthValue == end.monthValue) {
        "${start.monthValue}月${start.dayOfMonth}日 - ${end.dayOfMonth}日"
    } else {
        "${start.monthValue}月${start.dayOfMonth}日 - ${end.monthValue}月${end.dayOfMonth}日"
    }
}

/** 年/月快速选择面板：上下切换年份，点月份直接跳转。 */
@Composable
private fun MonthYearPickerDialog(
    initial: java.time.YearMonth,
    today: java.time.LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (java.time.YearMonth) -> Unit,
) {
    var year by remember { mutableStateOf(initial.year) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳到年 / 月", fontSize = 16.sp) },
        text = {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { year -= 1 }) { Text("‹", fontSize = 20.sp, color = Teal) }
                    Text(
                        "$year 年",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(96.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    TextButton(onClick = { year += 1 }) { Text("›", fontSize = 20.sp, color = Teal) }
                    TextButton(onClick = { year = today.year }) { Text("今年", fontSize = 11.sp, color = Teal) }
                }
                Spacer(Modifier.height(8.dp))
                repeat(3) { row ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(4) { col ->
                            val monthValue = row * 4 + col + 1
                            val target = java.time.YearMonth.of(year, monthValue)
                            val selected = target == initial
                            Box(
                                Modifier
                                    .weight(1f)
                                    .padding(3.dp)
                                    .background(
                                        if (selected) Teal else MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onConfirm(target) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$monthValue 月",
                                    fontSize = 12.sp,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun DayList(
    state: CalendarUiState,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${DateFormats.monthDayCn(state.selectedDate)} ${DateFormats.weekdayCn(state.selectedDate)}",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(8.dp))
        Text("${state.dayTodos.size} 项", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(8.dp))
    if (state.dayTodos.isEmpty()) {
        Text(
            "当日暂无待办",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .padding(14.dp),
        )
    } else {
        state.dayTodos.forEach { item ->
            TodoCard(item = item, isToday = true, onToggle = onToggleTodo, onDelete = onDeleteTodo)
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun WeekOverview(state: CalendarUiState) {
    Text("本周总览", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    val max = (state.weekCounts.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        state.weekCounts.forEach { (date, count) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    text = if (count > 0) count.toString() else "",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    Modifier
                        .width(14.dp)
                        .height((10 + 56f * count / max).dp)
                        .background(
                            if (date == state.today) Coral else Teal.copy(alpha = 0.55f),
                            RoundedCornerShape(6.dp),
                        ),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = DateFormats.weekdayShort(date),
                    fontSize = 11.sp,
                    color = if (date == state.today) Coral else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = date.dayOfMonth.toString(),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
