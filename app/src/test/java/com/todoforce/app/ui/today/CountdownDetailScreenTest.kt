package com.todoforce.app.ui.today

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.ui.theme.TodoForceTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2.3：倒数日详情页（翻转放大目标页）渲染与返回。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h900dp", application = Application::class)
class CountdownDetailScreenTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun detailShowsCountdownInfoAndBack() {
        var backed = false
        var positioned = false
        val item = CountdownItem(
            TodoItem(
                title = "期末考试",
                category = TodoCategory.COUNTDOWN,
                date = "2027-04-12",
                note = "复习高数",
            ),
            103,
        )
        rule.setContent {
            TodoForceTheme {
                CountdownDetailScreen(
                    item = item,
                    bigCircleAlpha = 1f,
                    onBack = { backed = true },
                    onBigCirclePositioned = { positioned = true },
                )
            }
        }
        rule.onNodeWithText("期末考试").assertIsDisplayed()
        rule.onNodeWithText("103").assertIsDisplayed()
        rule.onNodeWithTag("countdown_big_circle").assertExists()
        assertTrue(positioned)

        rule.onNodeWithTag("countdown_detail_back").performClick()
        assertTrue(backed)
    }
}
