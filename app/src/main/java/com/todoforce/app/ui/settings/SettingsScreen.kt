package com.todoforce.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.window.Dialog
import com.todoforce.app.alarm.AlarmTraceStore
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
    "high_power" to SettingGuide(
        title = "允许后台高耗电（vivo）",
        steps = listOf(
            "点击「去设置」进入应用详情页（vivo/iQOO 可再从 i管家进入）",
            "打开 i管家 → 应用管理 → TodoForce → 电池 / 后台高耗电 → 允许",
            "这是独立于「电池优化白名单」的另一套开关，系统没有 API 可查询",
            "允许后回到本页，点开本项并点「我已允许」才会记为已开启（离开系统页不会自动判定）",
        ),
    ),
    "power_save" to SettingGuide(
        title = "省电 / 超级省电模式限制",
        steps = listOf(
            "当前处于省电模式，系统可能延迟或拦截后台提醒",
            "点击「去设置」把 TodoForce 加入电池优化白名单",
            "超级省电模式下建议临时退出，或保留闹钟类应用白名单",
            "若仍无法提醒，重新打开 App 会补发错过的提醒",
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
    ringtoneName: String = "",
    onPickRingtone: (Uri) -> Unit = {},
    onClearRingtone: () -> Unit = {},
    share: com.todoforce.app.net.ShareState = com.todoforce.app.net.ShareState(),
    onToggleShare: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSyncManual: (String) -> Unit = {},
    onTestMcp: () -> Unit = {},
    reduceMotion: Boolean = false,
    onToggleReduceMotion: (Boolean) -> Unit = {},
    onConfirmHighPower: () -> Unit = {},
    motionDecision: com.todoforce.app.ui.motion.MotionDecision = com.todoforce.app.ui.motion.MotionDecision(),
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
        // V2.5：提醒诊断卡（放在「全部就绪」下方，沿用 SoftCard 样式）
        AlarmDiagnosticCard(state)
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
        if (!state.quickTestWarning.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "⚠ ${state.quickTestWarning}",
                fontSize = 11.sp,
                color = WeekendRed,
                modifier = Modifier.testTag("quick_test_warning"),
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

        // V2.2：自定义提醒铃声
        RingtoneCard(
            ringtoneName = ringtoneName,
            onPickRingtone = onPickRingtone,
            onClearRingtone = onClearRingtone,
        )
        Spacer(Modifier.height(16.dp))

        // V2.2：热点一键同步 + MCP 服务
        ShareCard(
            share = share,
            syncing = state.syncing,
            syncMessage = state.syncMessage,
            onSyncNow = onSyncNow,
            onSyncManual = onSyncManual,
            onToggleShare = onToggleShare,
        )
        Spacer(Modifier.height(16.dp))
        McpCard(
            share = share,
            onToggleShare = onToggleShare,
            onTestMcp = onTestMcp,
            mcpTesting = state.mcpTesting,
            mcpTestResult = state.mcpTestResult,
        )
        Spacer(Modifier.height(16.dp))

        // N1/V2.2：可选的外部 AI（下拉选择服务商/模型，配置好后可折叠）
        AiConfigCard(
            baseUrl = aiBaseUrl,
            apiKey = aiApiKey,
            model = aiModel,
            onSave = onSaveAi,
        )
        Spacer(Modifier.height(16.dp))

        // V2.3：动效降级开关
        MotionCard(
            reduceMotion = reduceMotion,
            onToggle = onToggleReduceMotion,
            decision = motionDecision,
        )
        Spacer(Modifier.height(16.dp))

        SoftCard(Modifier.fillMaxWidth()) {
            Column {
                Text("关于", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                val context = androidx.compose.ui.platform.LocalContext.current
                val versionName = remember {
                    runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull() ?: "2.2"
                }
                Text(
                    "TodoForce v$versionName · 纯本地优先 · 无广告 · 无强制账号\n" +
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
                Row {
                    if (key == "high_power") {
                        TextButton(
                            onClick = {
                                guideKey = null
                                onConfirmHighPower()
                            },
                            modifier = Modifier.testTag("guide_confirm_high_power"),
                        ) { Text("我已允许", color = Teal) }
                    }
                    TextButton(
                        onClick = {
                            guideKey = null
                            onOpenSetting(key)
                        },
                        modifier = Modifier.testTag("guide_confirm"),
                    ) { Text("去系统设置", color = Teal) }
                }
            },
            dismissButton = { TextButton(onClick = { guideKey = null }) { Text("取消") } },
        )
    }
}

/** V2.2：外部 AI 配置——服务商/模型下拉选择，配置好后默认折叠。 */
private data class AiProviderOption(
    val name: String,
    val baseUrl: String,
    val models: List<String>,
)

private val AI_PROVIDERS = listOf(
    AiProviderOption(
        "DeepSeek（默认）",
        "https://api.deepseek.com/v1",
        listOf("deepseek-chat", "deepseek-reasoner"),
    ),
    AiProviderOption(
        "OpenAI（GPT）",
        "https://api.openai.com/v1",
        listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1"),
    ),
    AiProviderOption(
        "Claude（Anthropic）",
        "https://api.anthropic.com/v1",
        listOf("claude-sonnet-4-5", "claude-haiku-4-5", "claude-opus-4-1"),
    ),
    AiProviderOption(
        "通义千问（Qwen）",
        "https://dashscope.aliyuncs.com/compatible-mode/v1",
        listOf("qwen-plus", "qwen-turbo", "qwen-max"),
    ),
    AiProviderOption(
        "硅基流动",
        "https://api.siliconflow.cn/v1",
        listOf("deepseek-ai/DeepSeek-V3", "Qwen/Qwen2.5-7B-Instruct"),
    ),
    AiProviderOption(
        "Kimi / Moonshot",
        "https://api.moonshot.cn/v1",
        listOf("moonshot-v1-8k", "kimi-k2-0711-preview"),
    ),
    AiProviderOption(
        "智谱 GLM",
        "https://open.bigmodel.cn/api/paas/v4",
        listOf("glm-4-flash", "glm-4-plus"),
    ),
    AiProviderOption("自定义", "", emptyList()),
)

@Composable
private fun AiConfigCard(
    baseUrl: String,
    apiKey: String,
    model: String,
    onSave: (String, String, String) -> Unit,
) {
    val configured = baseUrl.isNotBlank() || apiKey.isNotBlank() || model.isNotBlank()
    var expanded by remember { mutableStateOf(!configured) }
    var providerIndex by remember {
        mutableStateOf(
            AI_PROVIDERS.indexOfFirst { it.baseUrl.isNotBlank() && it.baseUrl == baseUrl }
                .let { if (it >= 0) it else if (baseUrl.isNotBlank()) AI_PROVIDERS.lastIndex else 0 }
        )
    }
    var url by remember(baseUrl) { mutableStateOf(baseUrl.ifBlank { AI_PROVIDERS.first().baseUrl }) }
    var key by remember(apiKey) { mutableStateOf(apiKey) }
    var modelName by remember(model) {
        mutableStateOf(model.ifBlank { AI_PROVIDERS.first().models.first() })
    }
    var customModel by remember(model) {
        mutableStateOf(
            model.isNotBlank() && AI_PROVIDERS.none { it.models.contains(model) }
        )
    }
    var providerMenu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    val provider = AI_PROVIDERS.getOrNull(providerIndex) ?: AI_PROVIDERS.first()
    val isCustomProvider = provider.baseUrl.isBlank()

    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.testTag("ai_toggle"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("外部 AI 结构化（可选）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (configured) "已配置：${provider.name} · ${modelName.ifBlank { "未填模型" }}" else "未配置 · 点击展开",
                        fontSize = 10.sp,
                        color = if (configured) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(if (expanded) "收起" else "展开", fontSize = 11.sp, color = Teal)
            }
            if (expanded) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "常用模型：DeepSeek / GPT / Claude，也支持通义千问、Kimi、智谱等。密钥只保存在本机。",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                // 服务商 / 接口地址下拉
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { providerMenu = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai_base_url"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("模型服务商", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (isCustomProvider) "自定义地址" else "${provider.name} · ${provider.baseUrl}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                        Text("▾", fontSize = 14.sp, color = Teal)
                    }
                    DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                        AI_PROVIDERS.forEachIndexed { index, option ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(option.name, fontSize = 13.sp)
                                        if (option.baseUrl.isNotBlank()) {
                                            Text(option.baseUrl, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                },
                                onClick = {
                                    providerMenu = false
                                    providerIndex = index
                                    if (option.baseUrl.isNotBlank()) {
                                        url = option.baseUrl
                                        if (option.models.isNotEmpty()) {
                                            modelName = option.models.first()
                                            customModel = false
                                        }
                                    } else {
                                        customModel = true
                                    }
                                },
                            )
                        }
                    }
                }
                if (isCustomProvider) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("自定义接口地址（OpenAI 兼容）") },
                        placeholder = { Text("https://api.example.com/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_base_url_custom"),
                    )
                }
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
                if (isCustomProvider) {
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        label = { Text("模型") },
                        placeholder = { Text("模型名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_model"),
                    )
                } else {
                    Box(Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { modelMenu = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("ai_model"),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("模型", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(modelName.ifBlank { "请选择模型" }, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                            }
                            Text("▾", fontSize = 14.sp, color = Teal)
                        }
                        DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                            provider.models.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option, fontSize = 13.sp) },
                                    onClick = {
                                        modelMenu = false
                                        modelName = option
                                        customModel = false
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("自定义模型…", fontSize = 13.sp, color = Teal) },
                                onClick = {
                                    modelMenu = false
                                    customModel = true
                                },
                            )
                        }
                    }
                    if (customModel) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = modelName,
                            onValueChange = { modelName = it },
                            label = { Text("自定义模型名") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("ai_model_custom"),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        val finalUrl = url.ifBlank { AI_PROVIDERS.first().baseUrl }
                        val finalModel = modelName.ifBlank { AI_PROVIDERS.first().models.first() }
                        onSave(finalUrl, key, finalModel)
                        expanded = false
                    },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("ai_save"),
                ) { Text("保存 AI 配置", fontSize = 12.sp, color = Teal) }
            }
        }
    }
}

/** V2.5：提醒诊断卡——展示最近 3 条 AlarmTrace 与已注册闹钟数，用于区分 R1/R2/R3/R4。 */
@Composable
private fun AlarmDiagnosticCard(state: SettingsUiState) {
    SoftCard(Modifier.fillMaxWidth().testTag("alarm_diagnostic_card")) {
        Column {
            Text("提醒诊断", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            if (state.recentAlarms.isEmpty()) {
                Text(
                    "暂无提醒记录：设一条提醒后，这里会显示 计划 / 到达 / 响铃 时间。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.recentAlarms.take(3).forEachIndexed { index, trace ->
                    if (index > 0) Spacer(Modifier.height(6.dp))
                    Text(
                        if (index == 0) "最近一次提醒" else "更早一条",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val arrived = trace.arrivedAt?.let { AlarmTraceStore.formatClock(it) } ?: "未到达"
                    val delta = AlarmTraceStore.formatDelta(trace.triggerAt, trace.arrivedAt)
                        ?.let { "（$it）" }.orEmpty()
                    val ring = trace.ringStartedAt?.let { AlarmTraceStore.formatClock(it) } ?: "未响铃"
                    Text(
                        "计划 ${AlarmTraceStore.formatClock(trace.triggerAt)} · 到达 $arrived$delta · 响铃 $ring",
                        fontSize = 11.sp,
                        modifier = Modifier.testTag("alarm_diag_line_$index"),
                    )
                    val name = trace.title.ifBlank { trace.todoId.ifBlank { "未知任务" } }
                    Text(
                        "路径：${AlarmTraceStore.sourceLabel(trace.source)} · $name",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val next = state.nextAlarmAt?.let { "（最近 ${AlarmTraceStore.formatMinute(it)}）" } ?: ""
            val noAlarmWithPending = state.pendingScheduledCount > 0 && state.scheduledAlarmCount == 0
            Text(
                "已注册闹钟：${state.scheduledAlarmCount} 条$next",
                fontSize = 11.sp,
                color = if (noAlarmWithPending) Coral else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("alarm_diag_registered"),
            )
            if (noAlarmWithPending) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "⚠ 有 ${state.pendingScheduledCount} 条待办但已注册闹钟 0 条：闹钟可能被系统清除，打开 App 会自动重排",
                    fontSize = 10.sp,
                    color = Coral,
                    modifier = Modifier.testTag("alarm_diag_r1_hint"),
                )
            }
        }
    }
}

/** V2.3：应用内「减少动效」开关（降级为约 150ms 纯淡入）。 */
@Composable
private fun MotionCard(
    reduceMotion: Boolean,
    onToggle: (Boolean) -> Unit,
    decision: com.todoforce.app.ui.motion.MotionDecision = com.todoforce.app.ui.motion.MotionDecision(),
) {
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("减少动效", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (reduceMotion) {
                            "已开启：转场改为约 150ms 纯淡入，关闭 3D 翻转与手势跟手"
                        } else {
                            "低内存 / 系统动画缩放为 0 时自动降级；省电 / 超级省电模式保留完整动效"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    // V2.5 B6：当前动效状态与降级原因，真机上一眼自查
                    Text(
                        "当前：${decision.summary()}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("motion_decision_line"),
                    )
                }
                Switch(
                    checked = reduceMotion,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("reduce_motion_switch"),
                )
            }
        }
    }
}

/** V2.2：自定义提醒铃声（上传 MP3/音频，仅存本机）。 */
@Composable
private fun RingtoneCard(
    ringtoneName: String,
    onPickRingtone: (Uri) -> Unit,
    onClearRingtone: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickRingtone(uri)
    }
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Text("提醒铃声", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (ringtoneName.isBlank()) "当前：系统默认闹铃" else "当前：$ringtoneName（自定义）",
                fontSize = 11.sp,
                color = if (ringtoneName.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Teal,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "系统铃声有前奏、听起来像延迟？可上传自己的 MP3 / M4A / WAV 作为闹铃，只保存在本机。",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { picker.launch(arrayOf("audio/*")) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.testTag("pick_ringtone"),
                ) { Text("选择音频文件", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { com.todoforce.app.alarm.RingtoneStore.preview(context) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("preview_ringtone"),
                ) { Text("试听", fontSize = 12.sp, color = Teal) }
                if (ringtoneName.isNotBlank()) {
                    TextButton(
                        onClick = onClearRingtone,
                        modifier = Modifier.testTag("clear_ringtone"),
                    ) { Text("恢复默认", fontSize = 12.sp, color = Coral) }
                }
            }
        }
    }
}

/** V2.2：热点一键同步卡片（手机开热点、平板连热点，任一端点一下即可合并待办）。 */
@Composable
private fun ShareCard(
    share: com.todoforce.app.net.ShareState,
    syncing: Boolean,
    syncMessage: String?,
    onSyncNow: () -> Unit,
    onSyncManual: (String) -> Unit,
    onToggleShare: () -> Unit,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var showManualIp by remember { mutableStateOf(false) }
    var manualIp by remember { mutableStateOf("") }
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("热点数据互传", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (share.running) "已就绪" else "未启动",
                    fontSize = 11.sp,
                    color = if (share.running) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "手机开热点，平板连热点；或两台设备连同一个 Wi-Fi（支持多播/同网段）。两端都打开 TodoForce，任一端点「一键同步」自动找到对方并合并待办。",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (share.running && share.baseUrl != null) {
                Spacer(Modifier.height(4.dp))
                Text("本机地址：${share.baseUrl}", fontSize = 11.sp, color = Teal)
            }
            if (!share.error.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(share.error, fontSize = 11.sp, color = Coral)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onSyncNow,
                    enabled = !syncing,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                    modifier = Modifier.testTag("sync_now"),
                ) {
                    Text(if (syncing) "正在查找并同步…" else "一键同步", fontSize = 13.sp)
                }
                val baseUrl = share.baseUrl
                if (baseUrl != null) {
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(baseUrl))
                            android.widget.Toast.makeText(context, "地址已复制", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("复制地址", fontSize = 12.sp, color = Teal) }
                }
                TextButton(
                    onClick = { showManualIp = true },
                    modifier = Modifier.testTag("sync_manual_open"),
                ) { Text("手动输入 IP", fontSize = 12.sp, color = Teal) }
            }
            if (!syncMessage.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    syncMessage,
                    fontSize = 11.sp,
                    color = if (syncMessage.startsWith("已与")) Teal else Coral,
                    modifier = Modifier.testTag("sync_message"),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("后台常驻互传（供浏览器 / MCP 锁屏访问）", fontSize = 11.sp)
                    Text(
                        "不开也能在 App 前台一键同步；需要锁屏后外部 AI / 浏览器继续访问时再开",
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = share.background,
                    onCheckedChange = { onToggleShare() },
                    modifier = Modifier.testTag("toggle_share"),
                )
            }
        }
    }
    if (showManualIp) {
        AlertDialog(
            onDismissRequest = { showManualIp = false },
            title = { Text("手动输入对端 IP", fontSize = 15.sp) },
            text = {
                Column {
                    Text(
                        "在另一端设置页的「本机地址」可以看到 IP，例如 192.168.43.2；适用于禁止广播/多播的校园 Wi-Fi。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        singleLine = true,
                        label = { Text("对端 IP（可带端口）") },
                        placeholder = { Text("192.168.43.2") },
                        modifier = Modifier.fillMaxWidth().testTag("sync_manual_ip"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val host = manualIp.trim()
                        if (host.isNotBlank()) {
                            showManualIp = false
                            onSyncManual(host)
                        }
                    },
                    modifier = Modifier.testTag("sync_manual_confirm"),
                ) { Text("开始同步", color = Teal) }
            },
            dismissButton = { TextButton(onClick = { showManualIp = false }) { Text("取消") } },
        )
    }
}

/** V2.2/V2.3：独立 MCP 卡片 + 分步接入向导。 */
@Composable
private fun McpCard(
    share: com.todoforce.app.net.ShareState,
    onToggleShare: () -> Unit,
    onTestMcp: () -> Unit,
    mcpTesting: Boolean,
    mcpTestResult: String?,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var showWizard by remember { mutableStateOf(false) }
    SoftCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MCP 服务（外部 AI 接入）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (share.running) "可用" else "未启动",
                    fontSize = 11.sp,
                    color = if (share.running) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "给 DeepSeek / Harness / WorkBuddy 等支持 MCP 的外部 AI 读取和新建待办。不知道从哪开始？点向导一步步来。",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val endpoint = share.mcpUrl
            if (endpoint != null) {
                Spacer(Modifier.height(6.dp))
                Text("MCP 端点：$endpoint", fontSize = 12.sp, color = Teal, modifier = Modifier.testTag("mcp_endpoint"))
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { showWizard = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Teal),
                        modifier = Modifier.testTag("mcp_wizard_open"),
                    ) { Text("开始接入向导", fontSize = 12.sp) }
                    Spacer(Modifier.width(6.dp))
                    TextButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(endpoint))
                            android.widget.Toast.makeText(context, "MCP 端点已复制", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("复制端点", fontSize = 12.sp, color = Teal) }
                }
            } else {
                Spacer(Modifier.height(4.dp))
                Text("等待网络地址：请先连接 Wi-Fi 或打开热点", fontSize = 11.sp, color = Coral)
            }
        }
    }
    if (showWizard) {
        McpWizardDialog(
            share = share,
            onDismiss = { showWizard = false },
            onToggleShare = onToggleShare,
            onTestMcp = onTestMcp,
            mcpTesting = mcpTesting,
            mcpTestResult = mcpTestResult,
        )
    }
}

/** V2.3：MCP 接入向导——4 步大按钮引导，不再堆一段技术说明。 */
@Composable
private fun McpWizardDialog(
    share: com.todoforce.app.net.ShareState,
    onDismiss: () -> Unit,
    onToggleShare: () -> Unit,
    onTestMcp: () -> Unit,
    mcpTesting: Boolean,
    mcpTestResult: String?,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var step by remember { mutableStateOf(0) }
    var copiedEndpoint by remember { mutableStateOf(false) }
    var copiedConfig by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf("通用 MCP 客户端") }
    val endpoint = share.mcpUrl
    val configJson = """{
  "mcpServers": {
    "todoforce": {
      "type": "http",
      "url": "${endpoint ?: "http://本机IP:${com.todoforce.app.net.ShareService.PORT}/mcp"}"
    }
  }
}"""
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MCP 接入向导", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("步骤 ${step + 1}/4", fontSize = 11.sp, color = Teal, modifier = Modifier.testTag("mcp_wizard_step"))
                }
                Spacer(Modifier.height(10.dp))

                when (step) {
                    0 -> {
                        Text("① 确认 MCP 服务已开启", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (share.running) {
                                "✓ 本机服务已就绪，端点：${endpoint ?: "等待网络地址"}"
                            } else {
                                "服务尚未就绪：请确认已连接 Wi-Fi / 热点，并保持 App 在前台"
                            },
                            fontSize = 11.sp,
                            color = if (share.running) Teal else Coral,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "App 在前台时自动可用；如果希望锁屏/切后台后外部 AI 也能访问，请开启后台常驻。",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onToggleShare,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (share.background) Coral else Teal,
                            ),
                            modifier = Modifier.testTag("mcp_wizard_background"),
                        ) {
                            Text(if (share.background) "✓ 已开启后台常驻（点此关闭）" else "开启后台常驻互传（推荐）", fontSize = 12.sp)
                        }
                    }
                    1 -> {
                        Text("② 复制 MCP 端点", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            endpoint ?: "等待网络地址：请先连接 Wi-Fi 或热点",
                            fontSize = 12.sp,
                            color = Teal,
                            modifier = Modifier.testTag("mcp_wizard_endpoint"),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "这个地址只在同一局域网内有效，不要发给外网设备。下一步会把它填到外部 AI 客户端里。",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (endpoint != null) {
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(endpoint))
                                    copiedEndpoint = true
                                    android.widget.Toast.makeText(context, "MCP 端点已复制", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = endpoint != null,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.testTag("mcp_wizard_copy"),
                        ) { Text(if (copiedEndpoint) "已复制 ✓" else "复制端点", fontSize = 12.sp) }
                    }
                    2 -> {
                        Text("③ 在外部 AI 客户端中添加", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("通用 MCP 客户端", "DeepSeek", "WorkBuddy", "Harness").forEach { name ->
                                val selected = client == name
                                Button(
                                    onClick = { client = name },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) Teal else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) { Text(name, fontSize = 11.sp) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val steps = listOf(
                            "打开 $client（需支持 MCP 的版本）",
                            "进入 设置 / 工具 / MCP 服务器",
                            "选择「添加 HTTP / Streamable HTTP 服务」",
                            "名称填 TodoForce，URL 粘贴第②步的端点",
                            "保存后回到本向导，点下一步测试连接",
                        )
                        steps.forEachIndexed { index, line ->
                            Text(
                                "${index + 1}. $line",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(configJson))
                                    copiedConfig = true
                                    android.widget.Toast.makeText(context, "配置 JSON 已复制", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                modifier = Modifier.testTag("mcp_wizard_copy_config"),
                            ) { Text(if (copiedConfig) "配置已复制 ✓" else "复制配置 JSON", fontSize = 12.sp) }
                            Spacer(Modifier.width(6.dp))
                            OutlinedButton(
                                onClick = { openMcpClient(context) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("mcp_wizard_open_client"),
                            ) { Text("打开客户端", fontSize = 12.sp, color = Teal) }
                        }
                    }
                    else -> {
                        Text("④ 测试连接", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "点下面按钮会在本机调用一次 MCP initialize，确认服务正常；外部 AI 客户端是否连通还取决于第③步是否保存成功。",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onTestMcp,
                            enabled = !mcpTesting,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.testTag("mcp_wizard_test"),
                        ) { Text(if (mcpTesting) "测试中…" else "测试 MCP 连接", fontSize = 12.sp) }
                        if (!mcpTestResult.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                mcpTestResult,
                                fontSize = 11.sp,
                                color = if (mcpTestResult.startsWith("✓")) Teal else Coral,
                                modifier = Modifier.testTag("mcp_test_result"),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step-- },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("mcp_wizard_prev"),
                        ) { Text("上一步", fontSize = 12.sp, color = Teal) }
                    }
                    Spacer(Modifier.weight(1f))
                    if (step < 3) {
                        Button(
                            onClick = { step++ },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.testTag("mcp_wizard_next"),
                        ) { Text("下一步", fontSize = 12.sp) }
                    } else {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.testTag("mcp_wizard_done"),
                        ) { Text("完成", fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

private fun openMcpClient(context: android.content.Context) {
    val packages = listOf(
        "com.deepseek.chat",
        "com.tencent.workbuddy",
        "com.trae.app",
        "com.anthropic.claude",
    )
    val intent = packages.asSequence()
        .mapNotNull { pkg -> context.packageManager.getLaunchIntentForPackage(pkg) }
        .firstOrNull()
    if (intent != null) {
        context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    } else {
        android.widget.Toast.makeText(context, "未找到已安装的 MCP 客户端，请手动打开", android.widget.Toast.LENGTH_SHORT).show()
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
                    .testTag("reliability_action_${item.key}")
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
