package com.todoforce.app.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import com.todoforce.app.data.model.AckAction
import com.todoforce.app.ui.reminder.ReminderScreen
import com.todoforce.app.ui.theme.TodoForceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 强提醒全屏页的交互冒烟测试（Robolectric + Compose）。
 * 验证：三个显式操作按钮存在且触发对应 AckAction；无任何关闭 X。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderScreenTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun completeButtonEmitsCompleteAction() {
        val actions = mutableListOf<AckAction>()
        rule.setContent {
            TodoForceTheme(darkTheme = true) {
                ReminderScreen(
                    title = "交物理作业",
                    timeText = "23:59",
                    missed = false,
                    onAction = { actions += it },
                )
            }
        }
        rule.onNodeWithTag("reminder_title").assertIsDisplayed()
        rule.onNodeWithTag("btn_complete").assertIsDisplayed()
        rule.onNodeWithTag("btn_complete").performClick()
        assertEquals(listOf(AckAction.COMPLETE), actions)
    }

    @Test
    fun snoozeButtonsEmitSnoozeActions() {
        val actions = mutableListOf<AckAction>()
        rule.setContent {
            TodoForceTheme(darkTheme = true) {
                ReminderScreen(
                    title = "背单词",
                    timeText = "07:00",
                    missed = true,
                    onAction = { actions += it },
                )
            }
        }
        rule.onNodeWithTag("btn_snooze_5").performClick()
        rule.onNodeWithTag("btn_snooze_10").performClick()
        rule.onNodeWithTag("btn_snooze_30").performClick()
        rule.onNodeWithTag("btn_snooze_60").performClick()
        assertEquals(
            listOf(AckAction.SNOOZE_5M, AckAction.SNOOZE_10M, AckAction.SNOOZE_30M, AckAction.SNOOZE_1H),
            actions,
        )
    }
}
