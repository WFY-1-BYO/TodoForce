package com.todoforce.app.ui.focus

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.todoforce.app.domain.focus.FocusTimer
import com.todoforce.app.ui.components.ChipPill
import com.todoforce.app.ui.theme.PureBlack
import com.todoforce.app.ui.theme.PureWhite
import com.todoforce.app.ui.theme.Teal

/**
 * 沉浸倒计时（纯黑全屏）：
 * 隐藏态仅超大数字 + 任务名 + “轻触屏幕呼出控制”；
 * 呼出态底部半透明控制条：5/10/15/25/30/60（25 默认高亮）/自定义/开始暂停/退出。
 */
@Composable
fun FocusScreen(
    state: FocusUiState,
    onToggle: () -> Unit,
    onDuration: (Int) -> Unit,
    onTaskNameChange: (String) -> Unit,
    onExit: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var controlsVisible by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var customText by remember { mutableStateOf("") }

    KeepScreenOnAndImmersive()

    Box(
        modifier
            .fillMaxSize()
            .background(PureBlack)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { controlsVisible = !controlsVisible }
            .testTag("focus_screen"),
    ) {
        // 右上常亮
        Text(
            text = "常亮",
            color = PureWhite.copy(alpha = 0.35f),
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(20.dp),
        )
        if (onBack != null) {
            TextButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(8.dp),
            ) {
                Text("← 今日", color = PureWhite.copy(alpha = 0.45f), fontSize = 12.sp)
            }
        }

        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = state.display,
                color = PureWhite,
                fontSize = if (state.display.length > 5) 84.sp else 104.sp,
                fontFamily = FontFamily.Monospace,
                // V2.3：最低亮度下 Thin 字重过细难辨认，改为 Light 提亮数字可读性
                fontWeight = FontWeight.Light,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("focus_timer"),
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.taskName,
                    color = PureWhite.copy(alpha = 0.8f),
                    fontSize = 18.sp,
                    modifier = Modifier
                        .clickable { showRename = true }
                        .padding(6.dp)
                        .testTag("focus_task"),
                )
            }
            Spacer(Modifier.height(18.dp))
            if (!controlsVisible) {
                Text(
                    text = "轻触屏幕呼出控制",
                    color = PureWhite.copy(alpha = 0.35f),
                    fontSize = 12.sp,
                )
            } else {
                Text(
                    text = if (state.running) "专注中…" else if (state.finished) "已完成" else "已暂停",
                    color = Teal,
                    fontSize = 12.sp,
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xCC111111), RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FocusTimer.PRESET_SECONDS.forEach { seconds ->
                        ChipPill(
                            text = FocusTimer.presetLabel(seconds),
                            selected = state.presetSeconds == seconds,
                            onClick = { onDuration(seconds) },
                        )
                    }
                    ChipPill(
                        text = if (state.presetSeconds in FocusTimer.PRESET_SECONDS) {
                            "自定义"
                        } else {
                            FocusTimer.presetLabel(state.presetSeconds)
                        },
                        selected = state.presetSeconds !in FocusTimer.PRESET_SECONDS,
                        onClick = { showCustom = true },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onToggle,
                        modifier = Modifier.weight(1f).height(52.dp).testTag("focus_toggle"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    ) {
                        Text(
                            text = when {
                                state.running -> "暂停"
                                state.finished -> "重新开始"
                                else -> "开始"
                            },
                            fontSize = 15.sp,
                            color = PureWhite,
                        )
                    }
                    TextButton(
                        onClick = { showExitConfirm = true },
                        modifier = Modifier.weight(0.6f).height(52.dp).testTag("focus_exit"),
                    ) {
                        Text("退出", color = PureWhite.copy(alpha = 0.65f), fontSize = 14.sp)
                    }
                }
                Text(
                    text = "轻触空白处隐藏控制条",
                    color = PureWhite.copy(alpha = 0.3f),
                    fontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (showCustom) {
        val parsed = parseDurationInput(customText)
        AlertDialog(
            onDismissRequest = { showCustom = false },
            title = { Text("自定义时长（分:秒 或 分钟）") },
            text = {
                Column {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it.filter { ch -> ch.isDigit() || ch == ':' }.take(6) },
                        singleLine = true,
                        placeholder = { Text("例如 1:30 或 45") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (parsed != null) {
                            "计时 ${"%02d:%02d".format(parsed / 60, parsed % 60)}，归零后触发强提醒"
                        } else {
                            "支持 mm:ss（如 1:30）或纯分钟数（如 45）"
                        },
                        fontSize = 11.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (parsed != null) onDuration(parsed)
                        customText = ""
                        showCustom = false
                    },
                    enabled = parsed != null,
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showCustom = false }) { Text("取消") } },
        )
    }

    if (showRename) {
        var name by remember { mutableStateOf(state.taskName) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("专注任务名") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    onTaskNameChange(name)
                    showRename = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showRename = false }) { Text("取消") } },
        )
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("退出专注？") },
            text = { Text("当前计时将被终止。归零时会自动触发强提醒。") },
            confirmButton = {
                TextButton(onClick = {
                    showExitConfirm = false
                    onExit()
                }) { Text("确认退出", color = Color(0xFFD98C7A)) }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("继续专注") }
            },
        )
    }
}

/** 解析自定义时长输入：支持 mm:ss 与纯分钟，返回秒数（1..99 小时）。 */
private fun parseDurationInput(input: String): Int? {
    val text = input.trim()
    if (text.isEmpty()) return null
    if (text.contains(':')) {
        val parts = text.split(':')
        if (parts.size != 2 || parts[1].isEmpty()) return null
        val minutes = parts[0].toIntOrNull() ?: 0
        val seconds = parts[1].toIntOrNull() ?: return null
        if (minutes < 0 || seconds !in 0..59) return null
        return (minutes * 60 + seconds).takeIf { it in 1..99 * 3600 }
    }
    val minutes = text.toIntOrNull() ?: return null
    return (minutes * 60).takeIf { minutes in 1..999 }
}

/** 倒计时页常亮 + 隐藏系统栏 + 最低亮度（V2.3：纯黑 OLED 省电）。 */
@Composable
private fun KeepScreenOnAndImmersive() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val activity = view.context as? Activity
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (window != null) {
            // V2.3：全黑背景下把屏幕亮度压到最低，降低背光/发光功耗（接近息屏观感）
            val params = window.attributes
            params.screenBrightness = MIN_FOCUS_BRIGHTNESS
            window.attributes = params
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, view).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                // 退出沉浸页恢复系统自动亮度
                val params = window.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
                WindowInsetsControllerCompat(window, view).show(WindowInsetsCompat.Type.systemBars())
                WindowCompat.setDecorFitsSystemWindows(window, true)
            }
        }
    }
}

// V2.3：纯黑底 + 局部文字发光，0.18 亮度在暗光可读且远低于常规亮度；
// 真正熄屏会看不到倒计时，因此保留常亮并以最低可读亮度省电。
private const val MIN_FOCUS_BRIGHTNESS = 0.18f
