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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.todoforce.app.ui.components.SoftCard
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.theme.WeekendRed

/** 单项设置的系统页操作说明（F10：先讲步骤，再跳转）。 */
private data class SettingGuide(val title: String, val steps: List<String>)

private val SETTINGS_GUIDES: Map<String, SettingGuide> = mapOf(
    "notification" to SettingGuide(
        title = "开启通知权限",
        steps = listOf(
            "点击下方「去设置」进入本应用的通知设置页",
            "打开「允许通知」开关",
            "返回本页点「刷新状态」确认已开启",
        ),
    ),
    "exact_alarm" to SettingGuide(
        title = "允许精确闹钟",
        steps = listOf(
            "点击「去设置」进入「闹钟和提醒」页面",
            "打开「允许设定闹钟和提醒」",
            "返回本页刷新，状态变为已允许",
        ),
    ),
    "fullscreen" to SettingGuide(
        title = "允许全屏通知",
        steps = listOf(
            "点击「去设置」进入「全屏通知」页面",
            "打开「允许全屏通知」开关",
            "锁屏时即可直接全屏弹提醒",
        ),
    ),
    "overlay" to SettingGuide(
        title = "允许后台弹出界面 / 悬浮窗（必开）",
        steps = listOf(
            "点击「去设置」进入「显示在其他应用上层」页面",
            "打开开关并确认弹窗",
            "Android 10+ 禁止后台直接启动页面，全屏页被拦时改用悬浮窗兜底",
            "未开启时，到点可能只有铃声、没有关铃界面",
        ),
    ),
    "battery" to SettingGuide(
        title = "加入电池优化白名单",
        steps = listOf(
            "点击「去设置」进入电池优化页面",
            "选择「允许」或「不优化」TodoForce",
            "避免后台被系统清理导致漏响",
        ),
    ),
    "autostart" to SettingGuide(
        title = "允许自启动 / 关联启动（vivo）",
        steps = listOf(
            "点击「去设置」，vivo/iQOO 会优先打开「自启动管理」",
            "把 TodoForce 的自启动、关联启动全部打开",
            "若跳到了应用详情页：进入「权限」→「自启动」手动允许",
            "最近任务里下拉锁定卡片，避免被一键清理",
        ),
    ),
)

/** 设置 / 可靠性页（T7/T8）：权限状态、vivo 白名单引导、5 分钟测试提醒。 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    isPad: Boolean,
    onRefresh: () -> Unit,
    onOpenSetting: (String) -> Unit,
    onTestReminder: () -> Unit,
    onTestFullScreen: () -> Unit,
    aiBaseUrl: String = "",
    aiApiKey: String = "",
    aiModel: String = "",
    onSaveAi: (String, String, String) -> Unit = { _, _, _ -> },
    share: com.todoforce.app.net.ShareState = com.todoforce.app.net.ShareState(),
    onToggleShare: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var guideExpanded by remember { mutableStateOf(false) }
    var guideKey by remember { mutableStateOf<String?>(null) }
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
            ReliabilityRow(
                item = item,
                onOpenSetting = { key ->
                    if (key == "fgs") onRefresh() else guideKey = key
                },
            )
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
        Spacer(Modifier.height(8.dp))
        // H1：立刻走一遍「闹钟广播 → 全屏页 + 响铃服务」链路，便于验证后台/息屏能否自动弹出
        OutlinedButton(
            onClick = onTestFullScreen,
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Teal),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_fullscreen"),
        ) {
            Text("立即测试全屏提醒（3 秒后）", fontSize = 14.sp, color = Teal)
        }
        if (state.quickTestAt != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "将在 ${state.quickTestAt} 弹出全屏关铃界面：建议先按 Home 键或锁屏观察",
                fontSize = 11.sp,
                color = Coral,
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

        // N2/N5：局域网互传 + MCP 服务
        ShareCard(share = share, onToggle = onToggleShare)
        Spacer(Modifier.height(16.dp))

        // N1：可选的外部 AI（本地 OCR 已离线可用，这里只是增强）
        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Text("外部 AI 结构化（可选）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "本地中文 OCR 已可离线识别；若需要更强的整理能力，可填 OpenAI 兼容接口。密钥只保存在本机。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                AiConfigFields(
                    baseUrl = aiBaseUrl,
                    apiKey = aiApiKey,
                    model = aiModel,
                    onSave = onSaveAi,
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Text("关于", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "TodoForce v1.2 · 纯本地优先 · 无广告 · 无强制账号\n" +
                        "强提醒：AlarmManager.setAlarmClock + 前台服务 + 全屏 Activity",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    val key = guideKey
    if (key != null) {
        val guide = SETTINGS_GUIDES[key]
        AlertDialog(
            onDismissRequest = { guideKey = null },
            title = { Text(guide?.title ?: "操作说明", fontSize = 16.sp) },
            text = {
                Column {
                    (guide?.steps ?: listOf("点击「去设置」进入系统页面", "按页面提示开启对应权限", "返回本页刷新状态"))
                        .forEachIndexed { index, step ->
                            Text(
                                "${index + 1}. $step",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 3.dp),
                            )
                        }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        guideKey = null
                        onOpenSetting(key)
                    },
                    modifier = Modifier.testTag("guide_confirm"),
                ) { Text("去系统设置", color = Teal) }
            },
            dismissButton = { TextButton(onClick = { guideKey = null }) { Text("取消") } },
        )
    }
}

/** N1：外部 AI 三项配置（地址 / 密钥 / 模型），保存后立即生效。 */
@Composable
private fun AiConfigFields(
    baseUrl: String,
    apiKey: String,
    model: String,
    onSave: (String, String, String) -> Unit,
) {
    var url by remember(baseUrl) { mutableStateOf(baseUrl) }
    var key by remember(apiKey) { mutableStateOf(apiKey) }
    var modelName by remember(model) { mutableStateOf(model) }
    Column {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("接口地址") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ai_base_url"),
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text("API Key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("ai_api_key"),
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = modelName,
            onValueChange = { modelName = it },
            label = { Text("模型") },
            placeholder = { Text("gpt-4o-mini") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("ai_model"),
        )
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = { onSave(url, key, modelName) },
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
            modifier = Modifier.testTag("ai_save"),
        ) { Text("保存 AI 配置", fontSize = 12.sp, color = Teal) }
    }
}

/** N2/N5：局域网互传 + MCP 卡片。 */
@Composable
private fun ShareCard(share: com.todoforce.app.net.ShareState, onToggle: () -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("局域网互传 / MCP", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (share.running) "运行中" else "已停止",
                    fontSize = 11.sp,
                    color = if (share.running) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "手机开热点后，平板/电脑浏览器打开地址即可查看并新增待办；同时提供 MCP 端点给 DeepSeek 等外部 AI 读取。",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (share.running) {
                Spacer(Modifier.height(6.dp))
                Text("访问地址：${share.baseUrl ?: "等待网络地址"}", fontSize = 12.sp, color = Teal)
                Text(
                    "MCP 端点：${share.baseUrl ?: ""}/mcp",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!share.ssid.isNullOrBlank()) {
                    Text(
                        "热点：${share.ssid} / 密码：${share.password ?: "-"}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!share.error.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(share.error, fontSize = 11.sp, color = Coral)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onToggle,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (share.running) Coral else Teal,
                    ),
                    modifier = Modifier.testTag("toggle_share"),
                ) {
                    Text(if (share.running) "关闭互传" else "开启互传", fontSize = 13.sp)
                }
                val address = share.baseUrl
                if (share.running && address != null) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(address))
                            android.widget.Toast.makeText(context, "地址已复制", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("复制地址", fontSize = 12.sp, color = Teal) }
                }
            }
        }
    }
}

@Composable
private fun ReliabilityRow(item: ReliabilityItem, onOpenSetting: (String) -> Unit) {    SoftCard(Modifier.fillMaxWidth()) {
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
