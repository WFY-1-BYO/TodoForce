package com.todoforce.app.ui.newtodo

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.todoforce.app.ui.motion.LocalMotionSpec
import com.todoforce.app.ui.motion.MotionConfig
import com.todoforce.app.ui.theme.TodoForceTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2.6：新建事件规划面板从底部弹出，内容错峰落定，取消后延时退出再关闭。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp", application = Application::class)
class NewTodoDialogTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun sheetShowsAllStaggeredBlocksAfterEnterSettles() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TodoForceTheme {
                NewTodoDialog(onDismiss = {}, onCreate = {})
            }
        }
        rule.mainClock.advanceTimeBy(60)
        rule.onNodeWithTag("new_todo_dialog").assertExists()
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithTag("new_todo_title").assertExists()
        (0..4).forEach { index ->
            rule.onNodeWithTag("new_todo_block_$index").assertExists()
        }
        rule.onNodeWithTag("new_todo_confirm").assertExists()
    }

    @Test
    fun cancelWaitsForExitAnimationBeforeDismiss() {
        var dismissed = false
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TodoForceTheme {
                NewTodoDialog(onDismiss = { dismissed = true }, onCreate = {})
            }
        }
        rule.mainClock.advanceTimeBy(700)
        rule.onNodeWithText("取消").performClick()
        // 退出 280ms：立刻检查还没关，走完弹簧后才回调
        rule.mainClock.advanceTimeBy(40)
        assertTrue("dismiss should wait for exit spring", !dismissed)
        rule.mainClock.advanceTimeBy(500)
        assertTrue(dismissed)
    }

    @Test
    fun reducedMotionShowsContentWithoutStaggerDelay() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TodoForceTheme {
                CompositionLocalProvider(LocalMotionSpec provides MotionConfig(reduced = true)) {
                    NewTodoDialog(onDismiss = {}, onCreate = {})
                }
            }
        }
        rule.mainClock.advanceTimeBy(20)
        rule.onNodeWithTag("new_todo_dialog").assertExists()
        (0..4).forEach { index ->
            rule.onNodeWithTag("new_todo_block_$index").assertExists()
        }
    }
}
