package com.todoforce.app.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.todoforce.app.TodoForceApp
import com.todoforce.app.alarm.ReminderService
import com.todoforce.app.data.prefs.UserSettings
import com.todoforce.app.domain.ocr.OcrAiEnhancer
import com.todoforce.app.domain.ocr.OcrEngine
import com.todoforce.app.net.ShareService
import com.todoforce.app.net.ShareSession
import com.todoforce.app.ui.calendar.CalendarScreen
import com.todoforce.app.ui.calendar.CalendarViewModel
import com.todoforce.app.ui.focus.FocusScreen
import com.todoforce.app.ui.focus.FocusViewModel
import com.todoforce.app.ui.importscreen.ImportScreen
import com.todoforce.app.ui.importscreen.ImportViewModel
import com.todoforce.app.ui.newtodo.NewTodoDialog
import com.todoforce.app.ui.quickadd.QuickAddDialog
import com.todoforce.app.ui.settings.SettingsScreen
import com.todoforce.app.ui.settings.SettingsViewModel
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.today.TodayScreen
import com.todoforce.app.ui.today.TodayViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val label: String, val icon: ImageVector) {
    TODAY("今日", Icons.Filled.Home),
    CALENDAR("日历", Icons.Filled.DateRange),
    FOCUS("倒计时", Icons.Filled.PlayArrow),
    SETTINGS("设置", Icons.Filled.Settings),
}

/**
 * 应用主壳（方案B 响应式）：
 * ≥840dp 平板 = 左侧窄导航 + 左右分栏；手机 = 底部 4 Tab + 上下堆叠。
 * 倒计时与导入为全屏页面（隐藏导航）。
 */
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as TodoForceApp).container
    val activity = context.findActivity()
    val widthSizeClass = activity?.let { calculateWindowSizeClass(it).widthSizeClass }
    val isPad = widthSizeClass == WindowWidthSizeClass.Expanded

    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var calendarExpanded by rememberSaveable { mutableStateOf(widthSizeClass == WindowWidthSizeClass.Expanded) }
    var showNewTodo by remember { mutableStateOf(false) }
    var editingTodo by remember { mutableStateOf<com.todoforce.app.data.model.TodoItem?>(null) }
    var showImport by remember { mutableStateOf(false) }
    // G5：去厂商自启动页后，返回时标记为已确认
    var awaitingAutostartReturn by rememberSaveable { mutableStateOf(false) }
    // H2：返回/侧滑手势拦截 —— 第一次只提示，第二次才真正退出
    var showExitHint by remember { mutableStateOf(false) }
    // N4：一句话快速添加
    var showQuickAdd by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = true) {
        when {
            showQuickAdd -> showQuickAdd = false
            showImport -> showImport = false
            showNewTodo -> {
                showNewTodo = false
                editingTodo = null
            }
            tab != Tab.TODAY -> tab = Tab.TODAY
            else -> showExitHint = true
        }
    }

    val todayVm: TodayViewModel = viewModel(
        factory = viewModelFactory { initializer { TodayViewModel(container.todoRepository) } }
    )
    val calendarVm: CalendarViewModel = viewModel(
        factory = viewModelFactory { initializer { CalendarViewModel(container.todoRepository) } }
    )
    val focusVm: FocusViewModel = viewModel(
        factory = viewModelFactory { initializer { FocusViewModel(container.focusRepository) } }
    )
    val importVm: ImportViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                ImportViewModel(
                    container.todoRepository,
                    OcrEngine(context.applicationContext),
                    OcrAiEnhancer(container.settingsRepository),
                )
            }
        }
    )
    val settingsVm: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SettingsViewModel(context.applicationContext, container.todoRepository, container.settingsRepository)
            }
        }
    )

    val todayState by todayVm.uiState.collectAsStateWithLifecycle()
    val calendarState by calendarVm.uiState.collectAsStateWithLifecycle()
    val focusState by focusVm.state.collectAsStateWithLifecycle()
    val importState by importVm.state.collectAsStateWithLifecycle()
    val settingsState by settingsVm.state.collectAsStateWithLifecycle()
    val userSettings by container.settingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = UserSettings()
    )

    // G5：偏好里的自启动确认状态同步给设置页（重启后仍保持）
    LaunchedEffect(userSettings.autostartConfirmed) {
        settingsVm.setAutostartConfirmed(userSettings.autostartConfirmed)
    }

    // 通知权限（Android 13+）
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val shareState by ShareSession.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 倒计时归零 → 复用 T3 强提醒
    LaunchedEffect(Unit) {
        focusVm.finishedEvent.collect { taskName ->
            ReminderService.start(context, "", "专注结束 · $taskName", "00:00")
        }
    }

    if (showImport) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
        ) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton(onClick = { showImport = false }) {
                    Text("← 返回", fontSize = 13.sp, color = Teal)
                }
            }
            Box(Modifier.weight(1f)) {
                ImportScreen(
                    state = importState,
                    isPad = isPad,
                    onTextChange = importVm::updateText,
                    onFilePicked = { uri, name ->
                        val resolver = context.applicationContext.contentResolver
                        importVm.loadFromFile(name) {
                            resolver.openInputStream(uri)?.use { it.readBytes() }
                        }
                    },
                    onLooseChange = importVm::setLooseMode,
                    onToggleRow = importVm::toggleRow,
                    onToggleAll = importVm::toggleAll,
                    onEditTitle = importVm::editTitle,
                    onEditDate = importVm::editDate,
                    onEditTime = importVm::editTime,
                    onEditNote = importVm::editNote,
                    onEditPriority = importVm::editPriority,
                    onEditRepeat = importVm::editRepeat,
                    onOcrImages = importVm::recognizeImages,
                    onAiEnhance = importVm::enhanceWithAi,
                    aiConfigured = userSettings.aiBaseUrl.isNotBlank() && userSettings.aiModel.isNotBlank(),
                    aiSummary = userSettings.aiModel.ifBlank { userSettings.aiBaseUrl },
                    onOpenAiSettings = {
                        showImport = false
                        tab = Tab.SETTINGS
                    },
                    onCommit = {                        importVm.commit { count ->
                            if (count > 0) {
                                val unscheduled = importVm.state.value.committedUnscheduled
                                val tip = if (unscheduled > 0) {
                                    "已入库 $count 项，其中 $unscheduled 项无日期，已放入「待安排」"
                                } else {
                                    "已入库 $count 项，提醒已注册"
                                }
                                Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
                                showImport = false
                                tab = Tab.TODAY
                            }
                        }
                    },
                )
            }
        }
        return
    }

    if (tab == Tab.FOCUS) {
        FocusScreen(
            state = focusState,
            onToggle = focusVm::toggle,
            onDuration = focusVm::setDuration,
            onTaskNameChange = focusVm::setTaskName,
            onExit = {
                focusVm.exit()
                tab = Tab.TODAY
            },
            onBack = { tab = Tab.TODAY },
        )
        return
    }

    val screens: @Composable (Modifier) -> Unit = { mod ->
        when (tab) {
            Tab.TODAY -> TodayScreen(
                state = todayState,
                isPad = isPad,
                calendarExpanded = calendarExpanded,
                today = java.time.LocalDate.now(),
                onToggleCalendar = { calendarExpanded = !calendarExpanded },
                onSelectDate = { date ->
                    todayVm.selectDate(date)
                    calendarVm.selectDate(date)
                },
                onToggleTodo = todayVm::toggle,
                onDeleteTodo = todayVm::delete,
                onEditTodo = { item ->
                    editingTodo = item
                    showNewTodo = true
                },
                onNewTodo = { editingTodo = null; showNewTodo = true },
                onImport = { showImport = true },
                onQuickAdd = { showQuickAdd = true },
                modifier = mod,
            )

            Tab.CALENDAR -> CalendarScreen(
                state = calendarState,
                isPad = isPad,
                onPreviousMonth = calendarVm::previousMonth,
                onNextMonth = calendarVm::nextMonth,
                onPreviousWeek = calendarVm::previousWeek,
                onNextWeek = calendarVm::nextWeek,
                onToday = calendarVm::goToday,
                onJumpTo = calendarVm::jumpTo,
                onSelectDate = calendarVm::selectDate,
                onModeChange = calendarVm::setMode,
                onToggleTodo = calendarVm::toggle,
                onDeleteTodo = { },
                modifier = mod,
            )

            Tab.SETTINGS -> {
                LaunchedEffect(tab) { settingsVm.refresh() }
                // G5：从系统设置页返回（ON_RESUME）自动刷新，无需手动点「刷新状态」
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            if (awaitingAutostartReturn) {
                                awaitingAutostartReturn = false
                                settingsVm.confirmAutostart()
                            }
                            settingsVm.refresh()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                SettingsScreen(
                    state = settingsState,
                    isPad = isPad,
                    onRefresh = settingsVm::refresh,
                    onOpenSetting = { key ->
                        // G4：不做 resolveActivity 预检（Android 11+ 包可见性会误判为 null、导致只弹窗不跳转），
                        // 直接 startActivity，捕获异常后按顺序回退下一个系统页
                        var opened = false
                        for (intent in settingsVm.settingsIntents(key)) {
                            try {
                                context.startActivity(intent)
                                opened = true
                                break
                            } catch (e: ActivityNotFoundException) {
                                // 本机型没有该页面，继续尝试下一个
                            } catch (e: SecurityException) {
                                // 页面存在但无权打开，继续回退
                            }
                        }
                        if (opened) {
                            if (key == "autostart") awaitingAutostartReturn = true
                        } else {
                            Toast.makeText(context, "未找到对应系统页面，请在系统设置中手动开启", Toast.LENGTH_LONG).show()
                        }
                    },
                    onTestReminder = { settingsVm.scheduleTestReminder() },
                    onTestFullScreen = { settingsVm.testFullScreenNow() },
                    aiBaseUrl = userSettings.aiBaseUrl,
                    aiApiKey = userSettings.aiApiKey,
                    aiModel = userSettings.aiModel,
                    onSaveAi = { base, key, model ->
                        scope.launch { container.settingsRepository.setAiConfig(base, key, model) }
                        Toast.makeText(context, "AI 配置已保存（仅存本机）", Toast.LENGTH_SHORT).show()
                    },
                    ringtoneName = userSettings.customRingtoneName,
                    onPickRingtone = { uri ->
                        scope.launch {
                            val name = withContext(Dispatchers.IO) {
                                com.todoforce.app.alarm.RingtoneStore.import(context, uri)
                            }
                            if (name != null) {
                                container.settingsRepository.setCustomRingtoneName(name)
                                Toast.makeText(context, "铃声已保存：$name", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "无法读取该音频文件，请换一个 MP3 / M4A / WAV", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onClearRingtone = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                com.todoforce.app.alarm.RingtoneStore.clear(context)
                            }
                            container.settingsRepository.setCustomRingtoneName("")
                            Toast.makeText(context, "已恢复系统默认铃声", Toast.LENGTH_SHORT).show()
                        }
                    },
                    share = shareState,
                    onToggleShare = {
                        if (shareState.background) ShareService.stop(context) else ShareService.start(context)
                    },
                    onSyncNow = { settingsVm.syncNow() },
                    onSyncManual = { host -> settingsVm.syncNow(host) },
                    onTestMcp = settingsVm::testMcpConnection,
                    modifier = mod,
                )
            }

            else -> Unit
        }
    }

    if (isPad) {
        Row(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
        ) {
            NavRail(current = tab, onSelect = { tab = it }, onImport = { showImport = true })
            Box(Modifier.weight(1f)) { screens(Modifier) }
        }
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    Tab.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            icon = { Icon(entry.icon, contentDescription = entry.label, modifier = Modifier.size(20.dp)) },
                            label = { Text(entry.label, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Teal,
                                selectedTextColor = Teal,
                                indicatorColor = Teal.copy(alpha = 0.12f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).statusBarsPadding()) { screens(Modifier) }
        }
    }

    if (showNewTodo) {
        NewTodoDialog(
            defaultOffsetMinutes = userSettings.defaultReminderOffsetMinutes,
            customOffsets = userSettings.customOffsets,
            initial = editingTodo,
            onAddCustomOffset = { minutes ->
                scope.launch { container.settingsRepository.addCustomOffset(minutes) }
            },
            onRemoveCustomOffset = { minutes ->
                scope.launch { container.settingsRepository.removeCustomOffset(minutes) }
            },
            onDismiss = {
                showNewTodo = false
                editingTodo = null
            },
            onCreate = { item ->
                scope.launch { container.todoRepository.save(item) }
                showNewTodo = false
                editingTodo = null
            },
        )
    }

    // N4：一句话添加（纯本地规则解析）
    if (showQuickAdd) {
        QuickAddDialog(
            onDismiss = { showQuickAdd = false },
            onCreate = { result ->
                val item = com.todoforce.app.data.model.TodoItem(
                    title = result.title,
                    date = result.date,
                    time = result.time,
                    priority = result.priority,
                    repeatType = result.repeatType,
                    repeatDetail = result.repeatDetail,
                    reminderOffsetMinutes = result.offsetMinutes,
                )
                scope.launch { container.todoRepository.save(item) }
                showQuickAdd = false
            },
        )
    }

    // H2：第一次返回/侧滑只弹提示；在提示上再次返回（onDismissRequest）或点「退出」才真正结束
    if (showExitHint) {
        AlertDialog(
            onDismissRequest = {
                showExitHint = false
                activity?.finish()
            },
            title = { Text("要退出 TodoForce 吗？", fontSize = 16.sp) },
            text = {
                Text(
                    "再按一次返回键（或从屏幕边缘再滑一次）才会退出应用",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitHint = false
                        activity?.finish()
                    },
                    modifier = Modifier.testTag("exit_confirm"),
                ) { Text("退出", color = Coral) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExitHint = false },
                    modifier = Modifier.testTag("exit_cancel"),
                ) { Text("继续使用", color = Teal) }
            },
        )
    }
}

@Composable
private fun NavRail(
    current: Tab,
    onSelect: (Tab) -> Unit,
    onImport: () -> Unit,
) {
    Column(
        Modifier
            .width(96.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("TodoForce", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Teal)
        Spacer(Modifier.height(10.dp))
        Tab.entries.forEach { entry ->
            val selected = entry == current
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .background(
                        if (selected) Teal.copy(alpha = 0.12f) else Color.Transparent,
                        RoundedCornerShape(14.dp),
                    )
                    .clickable { onSelect(entry) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    entry.icon,
                    contentDescription = entry.label,
                    tint = if (selected) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    entry.label,
                    fontSize = 10.sp,
                    color = if (selected) Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "导入",
            fontSize = 11.sp,
            color = Teal,
            modifier = Modifier
                .background(Teal.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                .clickable { onImport() }
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
