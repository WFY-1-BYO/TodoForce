package com.todoforce.app.ui.settings

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.todoforce.app.alarm.AlarmReceiver
import com.todoforce.app.alarm.AlarmTrace
import com.todoforce.app.alarm.AlarmTraceStore
import com.todoforce.app.alarm.ReminderSession
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.prefs.SettingsRepository
import com.todoforce.app.data.repository.TodoRepository
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReliabilityItem(
    val key: String,
    val title: String,
    val description: String,
    val granted: Boolean,
    val actionLabel: String = "去设置",
)

data class SettingsUiState(
    val items: List<ReliabilityItem> = emptyList(),
    val allReady: Boolean = false,
    val readyCount: Int = 0,
    val total: Int = 7,
    val foregroundServiceRunning: Boolean = false,
    val testScheduledAt: String? = null,
    /** H1：立即全屏测试的触发时刻（HH:mm:ss），用于页面回显。 */
    val quickTestAt: String? = null,
    /** V2.2：立即测试前的权限缺口提示（悬浮窗/全屏通知/精确闹钟）。 */
    val quickTestWarning: String? = null,
    /** V2.2：热点一键同步状态。 */
    val syncing: Boolean = false,
    val syncMessage: String? = null,
    /** V2.3：MCP 接入向导的连接测试状态。 */
    val mcpTesting: Boolean = false,
    val mcpTestResult: String? = null,
    /** V2.5：提醒诊断——最近 3 条 AlarmTrace（最新在前）与已注册闹钟数量。 */
    val recentAlarms: List<AlarmTrace> = emptyList(),
    val scheduledAlarmCount: Int = 0,
    val nextAlarmAt: Long? = null,
    val pendingScheduledCount: Int = 0,
)

/** 设置/可靠性页（T7/T8）：逐项权限状态 + vivo 保活引导 + 5分钟测试提醒。 */
class SettingsViewModel(
    private val context: Context,
    private val repo: TodoRepository,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    /** G5：厂商自启动无系统 API，只能记录用户「已去系统页确认」。 */
    private var autostartConfirmed = false

    /** V2.5 F5：vivo「后台高耗电」无系统 API，只能记录用户已去系统页确认。 */
    private var backendHighPowerConfirmed = false

    init {
        refresh()
    }

    /** G5：由外部（已订阅偏好流的调用方）推送自启动确认状态，变化时立即重建列表。 */
    fun setAutostartConfirmed(confirmed: Boolean) {
        if (autostartConfirmed == confirmed) return
        autostartConfirmed = confirmed
        refresh()
    }

    /** G5：从厂商自启动页返回后标记为已确认，待设置数立即变化。 */
    fun confirmAutostart() {
        viewModelScope.launch { settingsRepo.setAutostartConfirmed(true) }
    }

    /** V2.5 F5：由偏好流推送「后台高耗电」确认状态。 */
    fun setBackendHighPowerConfirmed(confirmed: Boolean) {
        if (backendHighPowerConfirmed == confirmed) return
        backendHighPowerConfirmed = confirmed
        refresh()
    }

    /** V2.5 F5：从 vivo 电池页返回后标记为已确认。 */
    fun confirmBackendHighPower() {
        viewModelScope.launch { settingsRepo.setBackendHighPowerConfirmed(true) }
    }

    fun refresh() {
        val items = buildItems()
        _state.value = _state.value.copy(
            items = items,
            readyCount = items.count { it.granted },
            allReady = items.all { it.granted },
            total = items.size,
            foregroundServiceRunning = ReminderSession.active.value,
        )
    }

    /**
     * V2.5：异步加载提醒诊断数据（AlarmTrace 最近 3 条 + 已注册闹钟数），不阻塞页面刷新。
     * 由设置页进入时显式触发，避免与现有刷新流程耦合。
     */
    fun refreshDiagnostics() {
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                runCatching {
                    AlarmDiagnosticsSnapshot(
                        recent = AlarmTraceStore.get(context).traces().takeLast(3).reversed(),
                        scheduledCount = repo.scheduledAlarmCount(),
                        nextAt = repo.nextScheduledAlarmAt(),
                        pendingCount = repo.pendingScheduledCount(),
                    )
                }.getOrNull()
            } ?: return@launch
            _state.value = _state.value.copy(
                recentAlarms = snapshot.recent,
                scheduledAlarmCount = snapshot.scheduledCount,
                nextAlarmAt = snapshot.nextAt,
                pendingScheduledCount = snapshot.pendingCount,
            )
        }
    }

    private data class AlarmDiagnosticsSnapshot(
        val recent: List<AlarmTrace>,
        val scheduledCount: Int,
        val nextAt: Long?,
        val pendingCount: Int,
    )

    private fun buildItems(): List<ReliabilityItem> {
        val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val exact = exactAlarmAllowed()
        val fullScreen = fullScreenIntentAllowed()
        val overlay = Settings.canDrawOverlays(context)
        val battery = batteryIgnored()
        val autoStart = autostartConfirmed
        val fgs = ReminderSession.active.value
        val powerSave = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        return listOf(
            ReliabilityItem(
                key = "notification",
                title = "通知权限",
                description = if (notifications) "已开启，可展示强提醒通知" else "未开启，强提醒无法展示",
                granted = notifications,
            ),
            ReliabilityItem(
                key = "exact_alarm",
                title = "精确闹钟",
                description = if (exact) "已允许，可分钟级准时唤醒" else "未允许，可能延迟提醒",
                granted = exact,
            ),
            ReliabilityItem(
                key = "fullscreen",
                title = "全屏通知 / 悬浮窗",
                description = if (fullScreen) "已允许全屏弹出" else "锁屏/息屏可能无法直接全屏",
                granted = fullScreen,
            ),
            ReliabilityItem(
                key = "overlay",
                title = "后台弹出界面 / 悬浮窗（必开）",
                description = if (overlay) {
                    "已允许显示在其他应用上层，后台被拦时可兜底弹出关铃界面"
                } else {
                    "未开启「显示在其他应用上层 / 悬浮窗」：后台只剩铃声，无法自动弹出关铃页"
                },
                granted = overlay,
            ),
            ReliabilityItem(
                key = "battery",
                title = "电池优化白名单",
                description = if (battery) "已忽略电池优化" else "未加入白名单，后台可能被限制",
                granted = battery,
            ),
            ReliabilityItem(
                key = "power_save",
                title = "省电 / 超级省电模式",
                description = when {
                    powerSave && !battery -> "当前处于省电模式且未加入白名单，系统可能延迟或拦截提醒"
                    powerSave -> "当前处于省电模式，已加入白名单可降低漏响风险"
                    else -> "未处于省电模式"
                },
                granted = !powerSave || battery,
                actionLabel = if (battery) "查看" else "去设置",
            ),
            ReliabilityItem(
                key = "autostart",
                title = "自启动 / 关联启动",
                description = if (autoStart) {
                    "已按引导在系统页开启（系统无 API 可校验）"
                } else {
                    "vivo 需在应用管理手动允许（系统无 API）"
                },
                granted = autoStart,
                actionLabel = if (autoStart) "再次设置" else "查看引导",
            ),
            ReliabilityItem(
                key = "high_power",
                title = "后台高耗电（vivo）",
                description = if (backendHighPowerConfirmed) {
                    "已按引导在系统页允许后台高耗电（系统无 API 可校验）"
                } else {
                    "尚未确认：vivo 需在 i管家 → 应用管理 → TodoForce → 电池 中允许后台高耗电，允许后回到本页点「我已允许」（系统无 API）"
                },
                granted = backendHighPowerConfirmed,
                actionLabel = if (backendHighPowerConfirmed) "再次设置" else "查看引导",
            ),
            ReliabilityItem(
                key = "fgs",
                title = "前台服务状态",
                description = if (fgs) "响铃前台服务运行中" else "当前无响铃服务（正常）",
                granted = true,
                actionLabel = "刷新",
            ),
        )
    }

    fun exactAlarmAllowed(): Boolean {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.canScheduleExactAlarms() else true
    }

    fun fullScreenIntentAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.canUseFullScreenIntent()
    }

    fun batteryIgnored(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** V2.2/V2.3：一键查找同热点/同 Wi-Fi 的另一端，合并两端待办；可手动指定对端 IP。 */
    fun syncNow(manualHost: String? = null) {
        if (_state.value.syncing) return
        _state.value = _state.value.copy(
            syncing = true,
            syncMessage = if (manualHost.isNullOrBlank()) "正在查找另一端设备…" else "正在连接 $manualHost…",
        )
        viewModelScope.launch {
            val result = com.todoforce.app.net.PeerSync.sync(context, manualHost = manualHost)
            result.onSuccess { out ->
                val extra = if (out.added == 0 && out.updated == 0) "两端数据已一致" else "新增 ${out.added} 项，更新 ${out.updated} 项"
                _state.value = _state.value.copy(
                    syncing = false,
                    syncMessage = "已与 ${out.peerName} 同步：$extra（共 ${out.total} 项）",
                )
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    syncing = false,
                    syncMessage = error.message ?: "同步失败，请重试",
                )
            }
        }
    }

    /** V2.3：测试本机 MCP 端点是否可用（MCP 接入向导最后一步）。 */
    fun testMcpConnection() {
        if (_state.value.mcpTesting) return
        _state.value = _state.value.copy(mcpTesting = true, mcpTestResult = "正在测试本机 MCP 端点…")
        viewModelScope.launch {
            val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val conn = (java.net.URL("http://127.0.0.1:${com.todoforce.app.net.ShareService.PORT}/mcp")
                        .openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 3000
                        readTimeout = 5000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                    }
                    try {
                        val body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{},"clientInfo":{"name":"TodoForce","version":"2.3"}}}"""
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode
                        val text = conn.inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        if (code != 200) error("HTTP $code")
                        val json = org.json.JSONObject(text)
                        if (json.has("error")) {
                            error(json.optJSONObject("error")?.optString("message") ?: "MCP 返回错误")
                        }
                        val info = json.optJSONObject("result")?.optJSONObject("serverInfo")
                        val name = info?.optString("name")?.ifBlank { "TodoForce" } ?: "TodoForce"
                        val version = info?.optString("version").orEmpty()
                        "✓ 连接成功：$name $version 可用（工具 list_todos / create_todo）"
                    } finally {
                        conn.disconnect()
                    }
                }
            }
            _state.value = _state.value.copy(
                mcpTesting = false,
                mcpTestResult = outcome.getOrElse { "测试失败：${it.message ?: "无法连接本机 MCP 服务"}" },
            )
        }
    }

    /** 5 分钟后测试提醒：真实落库 + 真实闹钟，走完整强提醒链路；V2.2 精确到秒。 */
    fun scheduleTestReminder() {
        viewModelScope.launch {
            val target = LocalDateTime.now().plusMinutes(5).withNano(0)
            val timeText = target.format(DateTimeFormatter.ofPattern("HH:mm:ss"))
            val item = TodoItem(
                title = "测试提醒（5分钟后）",
                date = target.format(DateTimeFormatter.ISO_LOCAL_DATE),
                time = timeText,
                note = "用于验证全屏、响铃与震动",
            )
            repo.save(item)
            _state.value = _state.value.copy(
                testScheduledAt = timeText,
            )
        }
    }

    /**
     * H1：立即测试全屏提醒。
     * 3 秒后真实触发一次闹钟广播（AlarmReceiver → 全屏页 + 响铃服务），
     * 用户可先按 Home 键 / 锁屏，验证后台与息屏状态下能否自动弹出关铃界面。
     */
    fun testFullScreenNow(delaySeconds: Long = 3) {
        val triggerAt = System.currentTimeMillis() + delaySeconds * 1000
        val pending = PendingIntent.getBroadcast(
            context,
            QUICK_TEST_REQUEST_CODE,
            Intent(context, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_FIRE
                putExtra(AlarmReceiver.EXTRA_ALARM_ID, "")
                putExtra(AlarmReceiver.EXTRA_TODO_ID, "")
                putExtra(AlarmReceiver.EXTRA_TITLE, "全屏提醒测试")
                putExtra(AlarmReceiver.EXTRA_TRIGGER_AT, triggerAt)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
            _state.value = _state.value.copy(
                quickTestAt = java.time.LocalTime.now()
                    .plusSeconds(delaySeconds)
                    .format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                quickTestWarning = quickTestWarnings(),
            )
        } catch (e: SecurityException) {
            _state.value = _state.value.copy(quickTestAt = null, quickTestWarning = null)
        }
    }

    /** V2.2：测试前先把会导致「后台只响铃不弹页」的权限缺口说清楚。 */
    private fun quickTestWarnings(): String? {
        val missing = buildList {
            if (!Settings.canDrawOverlays(context)) add("未开启「显示在其他应用上层 / 悬浮窗」，后台被拦时无法铺关铃界面")
            if (!fullScreenIntentAllowed()) add("未开启「全屏通知」，锁屏/息屏时可能无法全屏弹出")
            if (!exactAlarmAllowed()) add("未允许「精确闹钟」，提醒可能延迟")
        }
        return missing.takeIf { it.isNotEmpty() }?.joinToString("；")
    }

    fun settingsIntent(key: String): Intent? = when (key) {
        "notification" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        "exact_alarm" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else null
        "fullscreen" -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        "battery", "power_save" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        "autostart", "high_power" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        else -> null
    }

    /**
     * F10：返回可依次尝试的跳转 Intent 列表。
     * vivo/iQOO 先试厂商自启动页组件，失败/不存在时回退到应用详情页。
     */
    fun settingsIntents(key: String): List<Intent> = when (key) {
        "autostart" -> buildList {
            if (isVivoFamily()) {
                add(
                    Intent().setComponent(
                        android.content.ComponentName(
                            "com.vivo.permissionmanager",
                            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                        )
                    )
                )
                add(
                    Intent().setComponent(
                        android.content.ComponentName(
                            "com.iqoo.secure",
                            "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                        )
                    )
                )
            }
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            )
        }
        "high_power" -> buildList {
            if (isVivoFamily()) {
                // vivo 后台高耗电通常位于 i管家/电池管理，无公开组件则回退应用详情页
                add(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                )
            } else {
                add(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                )
            }
        }
        else -> listOfNotNull(settingsIntent(key))
    }

    private fun isVivoFamily(): Boolean {
        val brand = (Build.BRAND + Build.MANUFACTURER).lowercase()
        return brand.contains("vivo") || brand.contains("iqoo")
    }

    companion object {
        /** H1：立即测试用的一次性闹钟请求码。 */
        private const val QUICK_TEST_REQUEST_CODE = 7301
    }
}
