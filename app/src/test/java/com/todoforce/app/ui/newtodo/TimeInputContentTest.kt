package com.todoforce.app.ui.newtodo

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.todoforce.app.ui.theme.TodoForceTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * G1：时间输入（时 : 分）UI 单测。
 * 单独测内容组件而非 Dialog —— Robolectric 下 Dialog 内的文本框会触发布局死循环。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp", application = Application::class)
class TimeInputContentTest {

    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.now().toString()

    @Test
    fun typingHourAndMinuteShows1830Preview() {
        var normalized: String? = null
        rule.setContent {
            TodoForceTheme {
                Column(Modifier.padding(16.dp)) {
                    TimeInputContent(
                        initial = "09:00",
                        date = today,
                        offsetMinutes = 0,
                        onNormalizedChange = { normalized = it },
                    )
                }
            }
        }

        rule.onNodeWithTag("time_hour_input").performClick()
        rule.onNodeWithTag("time_hour_input").performTextClearance()
        rule.onNodeWithTag("time_hour_input").performTextInput("18")
        rule.onNodeWithTag("time_minute_input").performClick()
        rule.onNodeWithTag("time_minute_input").performTextClearance()
        rule.onNodeWithTag("time_minute_input").performTextInput("30")

        rule.onNodeWithTag("time_dialog_preview").assertTextEquals("将在 今天 18:30 提醒")
        assertEquals("18:30", normalized)
    }

    @Test
    fun quickTimeChipSelects1830() {
        var normalized: String? = null
        rule.setContent {
            TodoForceTheme {
                Column(Modifier.padding(16.dp)) {
                    TimeInputContent(
                        initial = null,
                        date = today,
                        offsetMinutes = 5,
                        onNormalizedChange = { normalized = it },
                    )
                }
            }
        }
        rule.onNodeWithTag("quick_time_18:30").performClick()
        rule.onNodeWithTag("time_dialog_preview")
            .assertTextEquals("将在 今天 18:30 提醒（提前 5 分钟，18:25 先响一次）")
        assertEquals("18:30", normalized)
    }

    @Test
    fun invalidMinuteKeepsConfirmDisabledAndShowsFallback() {
        var normalized: String? = null
        rule.setContent {
            TodoForceTheme {
                Column(Modifier.padding(16.dp)) {
                    TimeInputContent(
                        initial = null,
                        date = today,
                        offsetMinutes = 0,
                        onNormalizedChange = { normalized = it },
                    )
                }
            }
        }
        rule.onNodeWithTag("time_minute_input").performClick()
        rule.onNodeWithTag("time_minute_input").performTextClearance()
        rule.onNodeWithTag("time_minute_input").performTextInput("99")
        rule.onNodeWithTag("time_dialog_preview").assertTextContains("全天事件 · 不会响铃提醒")
        assertEquals(null, normalized)
    }
}
