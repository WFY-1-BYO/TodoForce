package com.todoforce.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
    ringtoneName: String = "",
    onPickRingtone: (Uri) -> Unit = {},
    onClearRingtone: () -> Unit = {},
    share: com.todoforce.app.net.ShareState = com.todoforce.app.net.ShareState(),
    onToggleShare: () -> Unit = {},
    onSyncNow: () -> Unit = {},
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
            onToggleShare = onToggleShare,
        )
        Spacer(Modifier.height(16.dp))
        McpCard(share = share)
        Spacer(Modifier.height(16.dp))

        // N1/V2.2：可选的外部 AI（下拉选择服务商/模型，配置好后可折叠）
        AiConfigCard(
            baseUrl = aiBaseUrl,
            apiKey = aiApiKey,
            model = aiModel,
            onSave = onSaveAi,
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
        "OpenAI",
        "https://api.openai.com/v1",
        listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini"),
    ),
    AiProviderOption(
        "通义千问",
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
                    "本地中文 OCR 已可离线识别；若需要更强的整理能力，可选一个 OpenAI 兼容接口。密钥只保存在本机。",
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
                            Text("接口地址（服务商）", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        label = { Text("自定义接口地址") },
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
    onToggleShare: () -> Unit,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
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
                "手机开热点，平板连接热点（或两台设备连同一 Wi-Fi），两端都打开 TodoForce，任一端点「一键同步」就会自动找到对方并合并两端的待办。",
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
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(baseUrl))
                            android.widget.Toast.makeText(context, "地址已复制", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("复制地址", fontSize = 12.sp, color = Teal) }
                }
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
}

/** V2.2：独立 MCP 卡片，明确展示端点与接入方式。 */
@Composable
private fun McpCard(share: com.todoforce.app.net.ShareState) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var guideExpanded by remember { mutableStateOf(false) }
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
                "给 DeepSeek / Harness / WorkBuddy 等支持 MCP 的外部 AI 读取和新建待办。",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val endpoint = share.mcpUrl
            if (endpoint != null) {
                Spacer(Modifier.height(6.dp))
                Text("MCP 端点：$endpoint", fontSize = 12.sp, color = Teal, modifier = Modifier.testTag("mcp_endpoint"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(endpoint))
                            android.widget.Toast.makeText(context, "MCP 端点已复制", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("复制端点", fontSize = 12.sp, color = Teal) }
                    TextButton(
                        onClick = { guideExpanded = !guideExpanded },
                        modifier = Modifier.testTag("mcp_guide_toggle"),
                    ) { Text(if (guideExpanded) "收起接入说明" else "查看接入说明", fontSize = 12.sp, color = Teal) }
                }
            } else {
                Spacer(Modifier.height(4.dp))
                Text("等待网络地址：请先连接 Wi-Fi 或打开热点", fontSize = 11.sp, color = Coral)
            }
            if (guideExpanded) {
                Spacer(Modifier.height(4.dp))
                val steps = listOf(
                    "POST $endpoint （JSON-RPC 2.0，无需登录）",
                    "支持 initialize / tools/list / tools/call / ping",
                    "工具：list_todos（读取待办）、create_todo（新建待办）",
                    "客户端配置：类型选 Streamable HTTP / HTTP，地址填上面的端点",
                    "需要锁屏后也能访问时，打开上方「后台常驻互传」开关",
                )
                steps.forEachIndexed { index, step ->
                    Text(
                        "${index + 1}. $step",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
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
