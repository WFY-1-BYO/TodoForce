package com.todoforce.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.LineSoft
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.theme.WeekendRed
import com.todoforce.app.util.DateFormats
import com.todoforce.app.util.LunarCalendar
import java.time.LocalDate
import java.time.YearMonth

/** 月历（含农历小字、节日、周末红、今天圆形高亮、密度点）。 */
@Composable
fun MonthCalendar(
    month: YearMonth,
    selectedDate: LocalDate?,
    today: LocalDate,
    label: String = "月历",
    density: Map<LocalDate, Int> = emptyMap(),
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val firstDay = month.atDay(1)
    // 周一为一周起点
    val leading = (firstDay.dayOfWeek.value - 1)
    val daysInMonth = month.lengthOfMonth()
    val totalCells = leading + daysInMonth
    val weeks = (totalCells + 6) / 7

    Column(modifier) {
        Text(
            text = label,
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { index, day ->
                Text(
                    text = day,
                    fontSize = 11.sp,
                    color = if (index >= 5) WeekendRed else colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        repeat(weeks) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { column ->
                    val cellIndex = week * 7 + column
                    val dayNumber = cellIndex - leading + 1
                    val date = if (dayNumber in 1..daysInMonth) month.atDay(dayNumber) else null
                    Box(Modifier.weight(1f)) {
                        if (date != null) {
                            DayCell(
                                date = date,
                                isToday = date == today,
                                isSelected = date == selectedDate,
                                isWeekend = column >= 5,
                                density = density[date] ?: 0,
                                onClick = { onSelect(date) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    isWeekend: Boolean,
    density: Int,
    onClick: () -> Unit,
) {
    val lunar = LunarCalendar.label(date)
    val colors = MaterialTheme.colorScheme
    val highlight = when {
        isToday -> Coral
        isSelected -> Teal
        else -> Color.Transparent
    }
    val textColor = when {
        isToday || isSelected -> Color.White
        isWeekend -> WeekendRed
        else -> colors.onSurface
    }
    // 固定格高 + 绝对定位密度点：不再用 aspectRatio 挤压，农历/节日两行也能完整显示
    Box(
        modifier = Modifier
            .padding(2.dp)
            .fillMaxWidth()
            .height(CELL_HEIGHT)
            .background(
                highlight.copy(alpha = if (isToday || isSelected) 1f else 0f),
                RoundedCornerShape(12.dp),
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                fontSize = 15.sp,
                lineHeight = 17.sp,
                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
            )
            Text(
                text = lunar,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                maxLines = 2,
                softWrap = true,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                color = if (LunarCalendar.isFestival(date) && !isToday && !isSelected) {
                    Coral
                } else {
                    textColor.copy(alpha = 0.62f)
                },
                modifier = Modifier.padding(horizontal = 1.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
                .size(4.dp)
                .background(
                    if (density > 0) {
                        if (isToday || isSelected) Color.White.copy(alpha = 0.85f) else Teal.copy(alpha = 0.75f)
                    } else {
                        Color.Transparent
                    },
                    CircleShape,
                )
        )
    }
}

/** 月历单元格固定高度，保证 7 行对齐且农历小字不被裁切。 */
private val CELL_HEIGHT = 54.dp

/** 周条：一~日 胶囊，今天高亮。 */
@Composable
fun WeekStrip(
    weekStart: LocalDate,
    today: LocalDate,
    selectedDate: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        repeat(7) { offset ->
            val date = weekStart.plusDays(offset.toLong())
            val isToday = date == today
            val isSelected = date == selectedDate
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .background(
                        when {
                            isToday -> Coral
                            isSelected -> Teal.copy(alpha = 0.16f)
                            else -> Color.Transparent
                        },
                        RoundedCornerShape(20.dp),
                    )
                    .clickable { onSelect(date) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = DateFormats.weekdayShort(date),
                    fontSize = 11.sp,
                    color = if (isToday) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = date.dayOfMonth.toString(),
                    fontSize = 15.sp,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday) Color.White else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 通用浅色卡片。 */
@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .border(1.dp, LineSoft.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) { content() }
}

/** 分类/筛选胶囊。 */
@Composable
fun ChipPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .background(
                if (selected) Teal else colors.surfaceVariant,
                RoundedCornerShape(14.dp),
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            color = if (selected) Color.White else colors.onSurfaceVariant,
        )
    }
}

@Composable
fun SmallTag(text: String, color: Color = Teal, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 11.sp, color = color)
    }
}

@Composable
fun HSpacer(width: Int = 8) = Spacer(Modifier.width(width.dp))
