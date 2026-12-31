package com.todoforce.app.ui.settings

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
}
