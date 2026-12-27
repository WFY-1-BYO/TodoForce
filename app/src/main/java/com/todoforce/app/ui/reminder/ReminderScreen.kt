package com.todoforce.app.ui.reminder

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.data.model.AckAction
import com.todoforce.app.ui.theme.PureBlack
import com.todoforce.app.ui.theme.PureWhite
import com.todoforce.app.ui.theme.Teal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

/**
 * 强提醒全屏界面（方案B 规格）：
 * 左上当前时间 / 中间任务名 + 超大时间 + “响铃中” / 底部三个显式操作 / 右下紧急退出提示。
 * 没有关闭 X、没有导航栏，绝不自动消失。
 */
@Composable
fun ReminderScreen(
    title: String,
    timeText: String,
    missed: Boolean,
    onAction: (AckAction) -> Unit,
    nowLabel: String = "",
) {
    val pulse = rememberInfiniteTransition(label = "ringing")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dot",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(PureBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("reminder_screen"),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = nowLabel,
                    color = PureWhite.copy(alpha = 0.7f),
                    fontSize = 15.sp,
                    modifier = Modifier.testTag("reminder_clock"),
                )
                if (missed) {
                    Text(
                        text = "错过补响",
                        color = Color(0xFFD98C7A),
                        fontSize = 13.sp,
                        modifier = Modifier
                            .background(Color(0x33D98C7A), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = title,
                color = PureWhite.copy(alpha = 0.86f),
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_title"),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = timeText.ifBlank { "现在" },
                color = PureWhite,
                fontSize = 96.sp,
                fontWeight = FontWeight.Light,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_big_time"),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(Color(0xFFD98C7A).copy(alpha = dotAlpha), CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text("响铃中", color = PureWhite.copy(alpha = 0.72f), fontSize = 15.sp)
            }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = { onAction(AckAction.COMPLETE) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("btn_complete"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Teal, contentColor = PureWhite),
            ) {
                Text("完成", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            // F9：稍后提醒扩展为 5 / 10 / 30 / 60 分钟四档
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AckAction.SNOOZE_5M to ("5分钟" to "btn_snooze_5"),
                    AckAction.SNOOZE_10M to ("10分钟" to "btn_snooze_10"),
                    AckAction.SNOOZE_30M to ("30分钟" to "btn_snooze_30"),
                    AckAction.SNOOZE_1H to ("1小时" to "btn_snooze_60"),
                ).forEach { (action, labelAndTag) ->
                    val (label, tag) = labelAndTag
                    OutlinedButton(
                        onClick = { onAction(action) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag(tag),
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, PureWhite.copy(alpha = 0.4f)),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp),
                    ) {
                        Text("稍后$label", color = PureWhite, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                EmergencyExitArea(
                    onEmergencyExit = { onAction(AckAction.EMERGENCY_EXIT) },
                    modifier = Modifier.testTag("emergency_exit"),
                )
            }
        }
    }
}

/**
 * 紧急退出：长按 3 秒，或双指下滑，避免无法停下的死角。
 * 触发后记录日志（由调用方写库）。
 */
@Composable
fun EmergencyExitArea(onEmergencyExit: () -> Unit, modifier: Modifier = Modifier) {
    var pressing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pressing) {
        if (pressing) {
            progress = 0f
            val start = System.currentTimeMillis()
            while (pressing && progress < 1f) {
                delay(60)
                progress = ((System.currentTimeMillis() - start) / 3000f).coerceIn(0f, 1f)
            }
            if (progress >= 1f) {
                pressing = false
                progress = 0f
                onEmergencyExit()
            }
        } else {
            progress = 0f
        }
    }

    Column(
        modifier = modifier
            .background(Color(0x1AFFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressing = true
                    var twoFingerDy = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            twoFingerDy += pressed.sumOf { (it.position.y - it.previousPosition.y).toDouble() }.toFloat()
                            if (twoFingerDy > 220f) {
                                pressing = false
                                onEmergencyExit()
                                break
                            }
                        }
                    }
                    pressing = false
                }
            },
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            text = if (pressing) "继续按住 3 秒退出…" else "长按3秒或双指下滑紧急退出",
            color = PureWhite.copy(alpha = 0.45f),
            fontSize = 12.sp,
        )
        if (pressing) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.width(120.dp),
                color = Color(0xFFD98C7A),
                trackColor = Color(0x33FFFFFF),
            )
        }
    }
}

/** 顶部左侧时间标签：“23:59 周六”。 */
fun reminderClockLabel(now: java.time.LocalDateTime = java.time.LocalDateTime.now()): String {
    val date: LocalDate = now.toLocalDate()
    val time: LocalTime = now.toLocalTime()
    val week = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[date.dayOfWeek.value - 1]
    return "%02d:%02d %s".format(time.hour, time.minute, week)
}
