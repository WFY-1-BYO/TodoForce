package com.todoforce.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.todoforce.app.TodoForceApp
import com.todoforce.app.ui.theme.TodoForceTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2.3：AppRoot 转场壳层渲染冒烟测试（初始页面 / 底部 4 Tab 正常挂载）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp", application = TodoForceApp::class)
class AppRootMotionTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun appRootRendersTodayAndFourTabs() {
        rule.setContent { TodoForceTheme { AppRoot() } }
        rule.waitForIdle()
        rule.onNodeWithText("导入").assertExists()
        rule.onNodeWithText("今日").assertExists()
        rule.onNodeWithText("日历").assertExists()
        rule.onNodeWithText("倒计时").assertExists()
        rule.onNodeWithText("设置").assertExists()
    }
}
