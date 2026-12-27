package com.todoforce.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    onSelectDate: (java.time.LocalDate) -> Unit,
    onModeChange: (CalendarMode) -> Unit,
    onToggleTodo: (TodoItem) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = if (isPad) 28.dp else 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = DateFormats.monthTitle(state.month),
                fontSize = if (isPad) 24.sp else 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("calendar_title"),
            )
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = onPreviousMonth) { Text("上月", fontSize = 12.sp, color = Teal) }
            TextButton(onClick = onNextMonth) { Text("下月", fontSize = 12.sp, color = Teal) }
            Spacer(Modifier.weight(1f))
            ChipPill("月", state.mode == CalendarMode.MONTH, { onModeChange(CalendarMode.MONTH) })
            Spacer(Modifier.width(6.dp))
            ChipPill("周", state.mode == CalendarMode.WEEK, { onModeChange(CalendarMode.WEEK) })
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
