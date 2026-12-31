package com.todoforce.app.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.todoforce.app.alarm.AlarmTrace
import com.todoforce.app.alarm.AlarmTraceStore
import com.todoforce.app.net.ShareState
import com.todoforce.app.ui.theme.TodoForceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F10：先弹操作说明，确认后才跳转系统页。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val state = SettingsUiState(
        items = listOf(
            ReliabilityItem(
                key = "battery",
                title = "电池优化白名单",
                description = "未加入白名单",
                granted = false,
            ),
        ),
        total = 1,
        readyCount = 0,
    )

    @Test
    fun guideDialogShownBeforeOpeningSystemPage() {
        val opened = mutableListOf<String>()
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = state,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = { opened += it },
                    onTestReminder = {},
                    onTestFullScreen = {},
                )
            }
        }
        rule.onNodeWithText("去设置").performClick()
        // 说明对话框出现，此时还没有跳转
        rule.onNodeWithText("加入电池优化白名单").assertIsDisplayed()
        assertEquals(emptyList<String>(), opened)

        rule.onNodeWithTag("guide_confirm").performClick()
        assertEquals(listOf("battery"), opened)
    }

    @Test
    fun highPowerRequiresExplicitAllowConfirmation() {
        var confirmed = 0
        var opened = 0
        val highPowerState = SettingsUiState(
            items = listOf(
                ReliabilityItem(
                    key = "high_power",
                    title = "后台高耗电（vivo）",
                    description = "尚未确认",
                    granted = false,
                    actionLabel = "查看引导",
                ),
            ),
            total = 1,
            readyCount = 0,
        )
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = highPowerState,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = { opened++ },
                    onTestReminder = {},
                    onTestFullScreen = {},
                    onConfirmHighPower = { confirmed++ },
                )
            }
        }
        rule.onNodeWithTag("reliability_action_high_power").performClick()
        rule.onNodeWithText("允许后台高耗电（vivo）").assertIsDisplayed()
        rule.onNodeWithTag("guide_confirm_high_power").assertIsDisplayed().performClick()
        assertEquals(1, confirmed)
        assertEquals(0, opened)
    }

    @Test
    fun mcpWizardGuidesStepByStep() {
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = state,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = {},
                    onTestReminder = {},
                    onTestFullScreen = {},
                    share = ShareState(running = true, ip = "192.168.1.10"),
                )
            }
        }
        rule.onNodeWithTag("mcp_wizard_open").performScrollTo().performClick()
        rule.onNodeWithText("步骤 1/4").assertIsDisplayed()
        rule.onNodeWithTag("mcp_wizard_next").performClick()
        rule.onNodeWithText("步骤 2/4").assertIsDisplayed()
        rule.onNodeWithTag("mcp_wizard_endpoint").assertIsDisplayed()
    }

    @Test
    fun reduceMotionSwitchInvokesToggle() {
        val toggled = mutableListOf<Boolean>()
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = state,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = {},
                    onTestReminder = {},
                    onTestFullScreen = {},
                    reduceMotion = false,
                    onToggleReduceMotion = { toggled += it },
                )
            }
        }
        rule.onNodeWithTag("reduce_motion_switch").performScrollTo().performClick()
        assertEquals(listOf(true), toggled)
    }

    @Test
    fun alarmDiagnosticCardShowsLatestTrace() {
        val triggerAt = 1_700_000_000_000L
        val withDiag = state.copy(
            recentAlarms = listOf(
                AlarmTrace(
                    todoId = "t1",
                    title = "交作业",
                    triggerAt = triggerAt,
                    scheduledAt = triggerAt - 10_000L,
                    api = AlarmTraceStore.API_ALARM_CLOCK,
                    arrivedAt = triggerAt + 67_000L,
                    ringStartedAt = triggerAt + 67_200L,
                    source = AlarmTraceStore.SOURCE_APP_START,
                )
            ),
            scheduledAlarmCount = 1,
            nextAlarmAt = triggerAt,
            pendingScheduledCount = 1,
        )
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = withDiag,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = {},
                    onTestReminder = {},
                    onTestFullScreen = {},
                )
            }
        }
        rule.onNodeWithTag("alarm_diagnostic_card").assertIsDisplayed()
        rule.onNodeWithTag("alarm_diag_line_0").assertTextContains("+67s", substring = true)
        rule.onNodeWithTag("alarm_diag_registered").assertTextContains("1 条", substring = true)
    }

    @Test
    fun alarmDiagnosticCardWarnsWhenPendingButNoRegisteredAlarm() {
        val withR1 = state.copy(
            recentAlarms = emptyList(),
            scheduledAlarmCount = 0,
            pendingScheduledCount = 2,
        )
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = withR1,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = {},
                    onTestReminder = {},
                    onTestFullScreen = {},
                )
            }
        }
        rule.onNodeWithTag("alarm_diag_r1_hint").assertIsDisplayed()
        rule.onNodeWithTag("alarm_diag_registered").assertTextContains("0 条", substring = true)
    }

    @Test
    fun motionDecisionLineShowsReducedReason() {
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = state,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = {},
                    onTestReminder = {},
                    onTestFullScreen = {},
                    motionDecision = com.todoforce.app.ui.motion.MotionDecision(
                        reduced = true,
                        reasons = setOf(com.todoforce.app.ui.motion.MotionReason.ANIMATOR_SCALE_ZERO),
                    ),
                )
            }
        }
        rule.onNodeWithTag("motion_decision_line").assertTextContains("降级（原因：系统动画缩放为 0）", substring = true)
    }

    @Test
    fun motionDecisionLineShowsStandardWhenNotReduced() {
        rule.setContent {
            TodoForceTheme {
                SettingsScreen(
                    state = state,
                    isPad = false,
                    onRefresh = {},
                    onOpenSetting = {},
                    onTestReminder = {},
                    onTestFullScreen = {},
                )
            }
        }
        rule.onNodeWithTag("motion_decision_line").assertTextContains("当前：标准", substring = true)
    }
}
