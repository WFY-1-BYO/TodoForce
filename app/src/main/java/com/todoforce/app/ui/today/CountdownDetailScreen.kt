package com.todoforce.app.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.theme.Cream
import com.todoforce.app.ui.theme.Teal

/**
 * 倒数日详情页（翻转放大目标页）。
 * 仅展示现有 TodoItem 字段，不新增业务逻辑；配色沿用 Cream / Teal / SoftCard。
 */
@Composable
fun CountdownDetailScreen(
    item: CountdownItem,
    bigCircleAlpha: Float,
    onBack: () -> Unit,
    onBigCirclePositioned: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val todo = item.item
    val days = item.days
    val letter = when (todo.category) {
        TodoCategory.BIRTHDAY -> "生"
        TodoCategory.ANNIVERSARY -> "念"
        else -> "倒"
    }
    val daysText = when {
        days == null -> "—"
        days >= 0 -> days.toString()
        else -> (-days).toString()
    }
    val daysUnit = when {
        days == null -> ""
        days >= 0 -> "天后 · ${todo.date.orEmpty()}"
        else -> "天前 · ${todo.date.orEmpty()}"
    }
    val categoryLabel = when (todo.category) {
        TodoCategory.BIRTHDAY -> "生日"
        TodoCategory.ANNIVERSARY -> "纪念日"
        else -> "倒数日"
    }
    val repeatLabel = when (todo.repeatType) {
        RepeatType.NONE -> "不重复"
        RepeatType.DAILY -> "每天"
        RepeatType.WEEKLY -> "每周"
        RepeatType.MONTHLY -> "每月"
        RepeatType.CUSTOM -> "自定义"
    }
    val reminderLabel = if (todo.reminderOffsetMinutes > 0) {
        "提前 ${todo.reminderOffsetMinutes} 分钟 · 强提醒已注册"
    } else {
        "到点提醒 · 强提醒已注册"
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFEEF2F1), Cream)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .testTag("countdown_detail"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag("countdown_detail_back"),
            ) {
                Text("← 返回", fontSize = 13.sp, color = Teal)
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(96.dp)
                    .graphicsLayer { alpha = bigCircleAlpha }
                    .clip(CircleShape)
                    .background(Teal.copy(alpha = 0.12f))
                    .onGloballyPositioned { onBigCirclePositioned(it.boundsInRoot()) }
                    .testTag("countdown_big_circle"),
                contentAlignment = Alignment.Center,
            ) {
                Text(letter, fontSize = 34.sp, color = Teal, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = todo.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "${todo.date.orEmpty()} · $categoryLabel",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = daysText,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
                color = Teal,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = daysUnit,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DetailCard("重复", repeatLabel)
            DetailCard("提醒", reminderLabel)
            if (!todo.note.isNullOrBlank()) {
                DetailCard("备注", todo.note)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DetailCard(label: String, value: String) {
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(value, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
