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
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.todoforce.app.data.model.TodoCategory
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
import com.todoforce.app.ui.motion.LocalMotionSpec
import com.todoforce.app.ui.motion.MotionConfig
import com.todoforce.app.ui.motion.MotionDecision
import com.todoforce.app.ui.motion.rememberMotionDecision
import com.todoforce.app.ui.motion.MotionCircleNode
import com.todoforce.app.ui.motion.MotionKind
import com.todoforce.app.ui.motion.MotionThresholds
import com.todoforce.app.ui.motion.SpringProgressState
import com.todoforce.app.ui.motion.edgeSwipeBack
import com.todoforce.app.ui.motion.rememberMotionConfig
import com.todoforce.app.ui.motion.verticalDragProgress
import com.todoforce.app.ui.newtodo.NewTodoDialog
import com.todoforce.app.ui.quickadd.QuickAddDialog
import com.todoforce.app.ui.settings.SettingsScreen
import com.todoforce.app.ui.settings.SettingsViewModel
import com.todoforce.app.ui.theme.Coral
import com.todoforce.app.ui.theme.Teal
import com.todoforce.app.ui.today.CountdownDetailScreen
import com.todoforce.app.ui.today.CountdownItem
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
    var awaitingHighPowerReturn by rememberSaveable { mutableStateOf(false) }
    var awaitingAutostartReturn by rememberSaveable { mutableStateOf(false) }
    // H2：返回/侧滑手势拦截 —— 第一次只提示，第二次才真正退出
    var showExitHint by remember { mutableStateOf(false) }
    // N4：一句话快速添加
    var showQuickAdd by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // V2.3 动效状态：Tab 抽纸上推 / 导入右推 / 倒数日翻转放大
    var sheetVisible by remember { mutableStateOf(false) }
    var sheetTab by remember { mutableStateOf<Tab?>(null) }
    var sheetCommitted by remember { mutableStateOf(false) }
    val sheetProgress = remember { SpringProgressState(1f, scope) }
    val pushProgress = remember { SpringProgressState(1f, scope) }
    val flipProgress = remember { SpringProgressState(0f, scope) }
    var flipItem by remember { mutableStateOf<CountdownItem?>(null) }
    var flipSource by remember { mutableStateOf<MotionCircleNode?>(null) }
    var flipTarget by remember { mutableStateOf<Rect?>(null) }
    var flipPending by remember { mutableStateOf(false) }
    val sheetDragStart = remember { mutableStateOf(0f) }
    val sheetDragTotal = remember { mutableStateOf(0f) }
    val importDragStart = remember { mutableStateOf(0f) }
    val importDragTotal = remember { mutableStateOf(0f) }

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
    LaunchedEffect(userSettings.backendHighPowerConfirmed) {
        settingsVm.setBackendHighPowerConfirmed(userSettings.backendHighPowerConfirmed)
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

    val motionDecision: MotionDecision = rememberMotionDecision(userSettings.reduceMotion)
    val motion = remember(motionDecision) { MotionConfig(reduced = motionDecision.reduced) }

    // V2.3 动效状态机与页面切换控制
    fun collapseSheetForOverlay() {
        if (!sheetVisible) return
        sheetProgress.cancel()
        if (!sheetCommitted) {
            sheetTab?.let { tab = it }
        }
        sheetVisible = false
        sheetCommitted = false
        sheetTab = null
        sheetProgress.snapTo(1f)
    }

    fun openImport() {
        collapseSheetForOverlay()
        if (showImport) return
        showImport = true
        pushProgress.animateFrom(1f, 0f, motion, MotionKind.PUSH, 0f)
    }

    fun closeImport() {
        if (!showImport) return
        pushProgress.animateTo(1f, motion, MotionKind.PUSH) {
            showImport = false
        }
    }

    fun settleSheet(target: Float, velocity: Float) {
        if (!sheetVisible) return
        sheetProgress.dragEnd(target, motion, MotionKind.SHEET, velocity) {
            if (target == 0f) {
                sheetTab?.let { tab = it }
                sheetCommitted = true
            } else {
                sheetVisible = false
                sheetCommitted = false
                sheetTab = null
            }
        }
    }

    fun selectTab(target: Tab) {
        if (!sheetVisible) {
            if (target == tab) return
            sheetTab = target
            sheetCommitted = false
            sheetVisible = true
            sheetProgress.animateFrom(1f, 0f, motion, MotionKind.SHEET, 0f) {
                tab = target
                sheetCommitted = true
            }
            return
        }
        val currentSheet = sheetTab
        if (target == currentSheet) {
            if (!sheetCommitted) {
                sheetProgress.animateTo(0f, motion, MotionKind.SHEET) {
                    tab = target
                    sheetCommitted = true
                }
            }
            return
        }
        if (!sheetCommitted && target == tab) {
            sheetProgress.animateTo(1f, motion, MotionKind.SHEET) {
                sheetVisible = false
                sheetCommitted = false
                sheetTab = null
            }
            return
        }
        if (sheetCommitted) {
            // 已提交后旧页就是当前页：再切其他 Tab 继续做上推，不退化为下拉收回
            sheetTab = target
            sheetCommitted = false
            sheetProgress.animateFrom(1f, 0f, motion, MotionKind.SHEET, 0f) {
                tab = target
                sheetCommitted = true
            }
        } else {
            // 动画中途改目标：保留当前进度与初速度，内容 110ms 交叉淡化
            sheetTab = target
            val velocity = sheetProgress.velocity
            sheetProgress.animateTo(0f, motion, MotionKind.SHEET, initialVelocity = velocity) {
                tab = target
                sheetCommitted = true
            }
        }
    }

    fun openCountdown(item: CountdownItem, rect: Rect) {
        collapseSheetForOverlay()
        val label = when (item.item.category) {
            TodoCategory.BIRTHDAY -> "生"
            TodoCategory.ANNIVERSARY -> "念"
            else -> "倒"
        }
        flipSource = MotionCircleNode(id = item.item.id, bounds = rect, label = label)
        flipTarget = null
        flipItem = item
        flipPending = true
        flipProgress.snapTo(0f)
    }

    fun closeCountdown() {
        if (flipItem == null) return
        flipProgress.animateTo(0f, motion, MotionKind.FLIP) {
            flipItem = null
            flipSource = null
            flipTarget = null
            flipPending = false
        }
    }

    LaunchedEffect(flipItem, flipTarget) {
        if (flipItem != null && flipPending && flipTarget != null && flipSource != null) {
            flipPending = false
            flipProgress.animateTo(1f, motion, MotionKind.FLIP, initialVelocity = 0f)
        }
    }

    BackHandler(enabled = true) {
        when {
            showQuickAdd -> showQuickAdd = false
            showNewTodo -> {
                showNewTodo = false
                editingTodo = null
            }
            flipItem != null -> closeCountdown()
            showImport -> closeImport()
            sheetVisible && !sheetCommitted -> {
                sheetProgress.animateTo(1f, motion, MotionKind.SHEET) {
                    sheetVisible = false
                    sheetCommitted = false
                    sheetTab = null
                }
            }
            sheetVisible && sheetCommitted && sheetTab != tab -> collapseSheetForOverlay()
            tab != Tab.TODAY -> selectTab(Tab.TODAY)
            else -> showExitHint = true
        }
    }

    val hiddenCountdownId by remember {
        derivedStateOf {
            if (flipItem != null && flipProgress.value > 0.04f) flipItem?.item?.id else null
        }
    }
    val showBasePage by remember {
        derivedStateOf {
            !sheetVisible || !sheetCommitted || sheetProgress.value > 0.0001f
        }
    }
    val bigCircleAlpha by remember(motion.reduced) {
        derivedStateOf {
            if (motion.reduced || flipProgress.value > 0.97f) 1f else 0f
        }
    }

    val pageContent: @Composable (Tab) -> Unit = { pageTab ->
        if (pageTab == Tab.FOCUS) {
            FocusScreen(
                state = focusState,
                onToggle = focusVm::toggle,
                onDuration = focusVm::setDuration,
                onTaskNameChange = focusVm::setTaskName,
                onExit = {
                    focusVm.exit()
                    selectTab(Tab.TODAY)
                },
                onBack = { selectTab(Tab.TODAY) },
            )
        } else {
            val content: @Composable (Modifier) -> Unit = { mod ->
                when (pageTab) {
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
                        onImport = { openImport() },
                        onQuickAdd = { showQuickAdd = true },
                        onOpenCountdown = { item, rect -> openCountdown(item, rect) },
                        hiddenCountdownId = hiddenCountdownId,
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
                        LaunchedEffect(pageTab) { settingsVm.refresh(); settingsVm.refreshDiagnostics() }
                        // G5：从系统设置页返回（ON_RESUME）自动刷新，无需手动点「刷新状态」
                        val lifecycleOwner = LocalLifecycleOwner.current
                        DisposableEffect(lifecycleOwner) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_RESUME) {
                                    if (awaitingAutostartReturn) {
                                        awaitingAutostartReturn = false
                                        settingsVm.confirmAutostart()
                                    }
                                    if (awaitingHighPowerReturn) {
                                        awaitingHighPowerReturn = false
                                        settingsVm.confirmBackendHighPower()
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
                            onRefresh = { settingsVm.refresh(); settingsVm.refreshDiagnostics() },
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
                                    if (key == "high_power") awaitingHighPowerReturn = true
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
                            reduceMotion = userSettings.reduceMotion,
                            motionDecision = motionDecision,
                            onToggleReduceMotion = { enabled ->
                                scope.launch { container.settingsRepository.setReduceMotion(enabled) }
                            },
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
                    NavRail(current = pageTab, onSelect = { selectTab(it) }, onImport = { openImport() })
                    Box(Modifier.weight(1f)) { content(Modifier) }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0),
                    bottomBar = {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                            Tab.entries.forEach { entry ->
                                NavigationBarItem(
                                    selected = pageTab == entry,
                                    onClick = { selectTab(entry) },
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
                    Box(Modifier.fillMaxSize().padding(padding).statusBarsPadding()) { content(Modifier) }
                }
            }
        }
    }

    CompositionLocalProvider(LocalMotionSpec provides motion) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val edgePx = with(density) { 26.dp.toPx() }

            // 基础页：标准路径下 Tab 抽纸 / 导入右推时保持在底层；
            // V2.5 B1：降级路径不叠页——有新页覆盖时不再渲染基础页，避免两页文字重叠
            val overlayActive = sheetVisible || showImport || flipItem != null
            if (showBasePage && !(motion.reduced && overlayActive)) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = if (showImport && !motion.reduced) {
                                -0.083f * widthPx * (1f - pushProgress.value)
                            } else {
                                0f
                            }
                        }
                ) {
                    pageContent(tab)
                }
            }

            // 转场 1：底部 4 Tab = 抽纸上推
            if (sheetVisible) {
                if (!sheetCommitted) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .graphicsLayer {
                                val p = sheetProgress.value
                                alpha = if (motion.reduced) 0f else 0.12f * (1f - p)
                            }
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        // V2.5 B2：不透明背景，转场首帧不露黑
                        .background(MaterialTheme.colorScheme.background)
                        .graphicsLayer {
                            val p = sheetProgress.value
                            if (motion.reduced) {
                                alpha = 1f - p
                            } else {
                                translationY = p * heightPx
                                // V2.5 B3：仅未铺满时才裁圆角/投影；p == 0 必须 clip=false，避免顶部圆角缺口
                                if (p > 0.001f) {
                                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                                    clip = true
                                    shadowElevation = 14.dp.toPx()
                                } else {
                                    clip = false
                                    shadowElevation = 0f
                                }
                            }
                        }
                        .verticalDragProgress(
                            // V2.5 B4：已提交铺满后禁止再拖动整页
                            enabled = !motion.reduced && !sheetCommitted,
                            onDragStart = {
                                sheetProgress.dragStart()
                                sheetDragStart.value = sheetProgress.value
                                sheetDragTotal.value = 0f
                            },
                            onDrag = { dy ->
                                sheetDragTotal.value += dy
                                val newP = (sheetDragStart.value + sheetDragTotal.value / heightPx.coerceAtLeast(1f))
                                    .coerceIn(0f, 1f)
                                sheetProgress.dragTo(newP)
                            },
                            onDragEnd = { vy ->
                                val pNow = sheetProgress.value
                                val v = vy / heightPx.coerceAtLeast(1f)
                                settleSheet(if (MotionThresholds.dismissSheet(pNow, v)) 1f else 0f, v)
                            },
                        )
                ) {
                    Crossfade(
                        targetState = sheetTab,
                        // V2.5 B1：降级路径不再交叉淡化，避免与旧页叠影
                        animationSpec = tween(if (motion.reduced) 0 else motion.crossfadeMs),
                        label = "tab_sheet_content",
                    ) { target ->
                        if (target != null) pageContent(target)
                    }
                }
            }

            // 转场 3：导入页 = 右侧推入
            if (showImport) {
                if (!motion.reduced) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .graphicsLayer {
                                val q = pushProgress.value
                                alpha = 0.12f * (1f - q)
                            }
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .graphicsLayer {
                            val q = pushProgress.value
                            if (motion.reduced) {
                                alpha = 1f - q
                            } else {
                                translationX = q * widthPx
                            }
                        }
                        .edgeSwipeBack(
                            enabled = !motion.reduced,
                            edgeWidthPx = edgePx,
                            onDragStart = {
                                pushProgress.dragStart()
                                importDragStart.value = pushProgress.value
                                importDragTotal.value = 0f
                            },
                            onDrag = { dx ->
                                importDragTotal.value += dx
                                val newQ = (importDragStart.value + importDragTotal.value / widthPx.coerceAtLeast(1f))
                                    .coerceIn(0f, 1f)
                                pushProgress.dragTo(newQ)
                            },
                            onDragEnd = { vx ->
                                val qNow = pushProgress.value
                                val v = vx / widthPx.coerceAtLeast(1f)
                                val target = if (MotionThresholds.dismissPush(qNow, v)) 1f else 0f
                                pushProgress.dragEnd(target, motion, MotionKind.PUSH, v) {
                                    if (target == 1f) showImport = false
                                }
                            },
                        )
                        .testTag("import_page")
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .statusBarsPadding(),
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            TextButton(onClick = { closeImport() }) {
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
                                    tab = Tab.SETTINGS
                                    closeImport()
                                },
                                onCommit = {
                                    importVm.commit { count ->
                                        if (count > 0) {
                                            val unscheduled = importVm.state.value.committedUnscheduled
                                            val tip = if (unscheduled > 0) {
                                                "已入库 $count 项，其中 $unscheduled 项无日期，已放入「待安排」"
                                            } else {
                                                "已入库 $count 项，提醒已注册"
                                            }
                                            Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
                                            tab = Tab.TODAY
                                            closeImport()
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // 转场 2：倒数日圆徽章 = 翻转放大
            val flip = flipItem
            if (flip != null) {
                if (!motion.reduced) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .graphicsLayer {
                                alpha = 0.16f * flipProgress.value.coerceIn(0f, 1f)
                            }
                    )
                }
                CountdownDetailScreen(
                    item = flip,
                    bigCircleAlpha = bigCircleAlpha,
                    onBack = { closeCountdown() },
                    onBigCirclePositioned = { flipTarget = it },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val m = flipProgress.value
                            alpha = if (motion.reduced) {
                                m.coerceIn(0f, 1f)
                            } else {
                                ((m - 0.08f) / 0.55f).coerceIn(0f, 1f)
                            }
                        },
                )
                val a0 = flipSource
                val a1 = flipTarget
                if (!motion.reduced && a0 != null && a1 != null) {
                    val letter = a0.label
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .size(34.dp)
                            .graphicsLayer {
                                val m = flipProgress.value
                                translationX = a0.bounds.left + (a1.left - a0.bounds.left) * m
                                translationY = a0.bounds.top + (a1.top - a0.bounds.top) * m
                                scaleX = 1f + (96f / 34f - 1f) * m
                                scaleY = 1f + (96f / 34f - 1f) * m
                                rotationY = 180f + 180f * m
                                transformOrigin = TransformOrigin(0f, 0f)
                                cameraDistance = 12f * density.density
                            }
                            .testTag("countdown_flip_fly")
                    ) {
                        // 背面（m < 0.5）与正面（m >= 0.5）在侧面切换，避免镜像文字
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationY = 180f
                                    alpha = if (flipProgress.value < 0.5f) 1f else 0f
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.fillMaxSize().background(Teal, CircleShape))
                            Text(letter, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (flipProgress.value >= 0.5f) 1f else 0f },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.fillMaxSize().background(Teal.copy(alpha = 0.12f), CircleShape))
                            Text(letter, color = Teal, fontSize = 13.sp)
                        }
                    }
                }
            }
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
