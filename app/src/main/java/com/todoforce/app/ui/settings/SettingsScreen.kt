package com.todoforce.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.theme.WeekendRed

/** 设置 / 可靠性页（T7/T8）：权限状态、vivo 白名单引导、5 分钟测试提醒。 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    isPad: Boolean,
    onRefresh: () -> Unit,
    onOpenSetting: (String) -> Unit,
    onTestReminder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var guideExpanded by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = if (isPad) 28.dp else 16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(8.dp))
        Text("设置与可靠性", fontSize = if (isPad) 24.sp else 22.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "强提醒依赖系统权限与后台存活，建议全部开启",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))

        SoftCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state.allReady) "全部就绪" else "待设置 ${state.total - state.readyCount} 项",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.allReady) Teal else Coral,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "可用 ${state.readyCount}/${state.total}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = onRefresh) { Text("刷新状态", fontSize = 12.sp, color = Teal) }
                    if (state.foregroundServiceRunning) {
                        Text("响铃服务运行中", fontSize = 10.sp, color = Coral)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        state.items.forEach { item ->
            ReliabilityRow(item = item, onOpenSetting = onOpenSetting)
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onTestReminder,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Teal),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_reminder"),
        ) {
            Text("5 分钟后测试提醒", fontSize = 14.sp)
        }
        if (state.testScheduledAt != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "已排定 ${state.testScheduledAt} 的全屏强提醒，请锁屏等待",
                fontSize = 11.sp,
                color = Teal,
            )
        }
        Spacer(Modifier.height(16.dp))

        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Row(
                    Modifier.fillMaxWidth().clickable { guideExpanded = !guideExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("vivo S7 保活白名单设置", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(if (guideExpanded) "收起" else "展开", fontSize = 11.sp, color = Teal)
                }
                if (guideExpanded) {
                    Spacer(Modifier.height(8.dp))
                    val steps = listOf(
                        "设置 → 电池 → 后台耗电管理 → 允许 TodoForce 高耗电后台运行",
                        "设置 → 应用管理 → TodoForce → 自启动 / 关联启动 全部允许",
                        "最近任务卡片下拉锁定后台，避免一键清理",
                        "设置 → 电池 → 关闭睡眠模式 / 省电限制",
                        "本页逐项：通知、精确闹钟、全屏通知、悬浮窗、电池优化",
                        "完成设置后点击“5 分钟后测试提醒”，锁屏验证 ≤5s 亮屏响铃",
                    )
                    steps.forEachIndexed { index, step ->
                        Text(
                            "${index + 1}. $step",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Text("关于", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "TodoForce v1.0 · 纯本地优先 · 无广告 · 无强制账号\n" +
                        "强提醒：AlarmManager.setAlarmClock + 前台服务 + 全屏 Activity",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun ReliabilityRow(item: ReliabilityItem, onOpenSetting: (String) -> Unit) {
    SoftCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(9.dp)
                    .background(if (item.granted) Teal else WeekendRed, CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    item.description,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .background(
                        if (item.granted) Teal.copy(alpha = 0.1f) else Color(0xFFF3E7E4),
                        RoundedCornerShape(10.dp),
                    )
                    .clickable { onOpenSetting(item.key) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (item.granted) "已开启" else item.actionLabel,
                    fontSize = 11.sp,
                    color = if (item.granted) Teal else WeekendRed,
                )
            }
        }
    }
}
