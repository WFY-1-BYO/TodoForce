package com.todoforce.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.geometry.Rect
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.ui.theme.TodoForceTheme
import com.todoforce.app.ui.today.CountdownItem
import com.todoforce.app.ui.today.TodayScreen
import com.todoforce.app.ui.today.TodayUiState
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 今日页两态（Pad 展开 / 手机折叠）渲染冒烟测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h900dp", application = Application::class)
class TodayScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val day = LocalDate.of(2026, 12, 26)

    private fun state() = TodayUiState(
        date = day,
        todos = listOf(
            TodoItem(title = "交物理作业", date = "2026-12-26", time = "23:59", priority = Priority.HIGH),
            TodoItem(title = "背单词", date = "2026-12-26", time = "07:00"),
        ),
        countdowns = listOf(
            CountdownItem(
                TodoItem(title = "期末考试", category = TodoCategory.COUNTDOWN, date = "2026-12-30"),
                4,
            )
        ),
        loading = false,
    )

    @Test
    fun padExpandedShowsCalendarAndLists() {
        rule.setContent {
            TodoForceTheme {
                TodayScreen(
                    state = state(),
                    isPad = true,
                    calendarExpanded = true,
                    today = day,
                    onToggleCalendar = {},
                    onSelectDate = {},
                    onToggleTodo = {},
                    onDeleteTodo = {},
                    onNewTodo = {},
                    onImport = {},
                )
            }
        }
        rule.onNodeWithText("今天 12月26日 周六").assertExists()
        rule.onNodeWithText("收起日历").assertExists()
        rule.onNodeWithText("今日待办").assertExists()
        rule.onNodeWithText("倒数日").assertExists()
        rule.onNodeWithTag("todo_card_交物理作业").assertExists()
    }

    @Test
    fun countdownBadgeClickReportsRectForFlipTransition() {
        var clicked: Pair<CountdownItem, Rect>? = null
        rule.setContent {
            TodoForceTheme {
                TodayScreen(
                    state = state(),
                    isPad = false,
                    calendarExpanded = false,
                    today = day,
                    onToggleCalendar = {},
                    onSelectDate = {},
                    onToggleTodo = {},
                    onDeleteTodo = {},
                    onNewTodo = {},
                    onImport = {},
                    onOpenCountdown = { item, rect -> clicked = item to rect },
                )
            }
        }
        rule.onNodeWithTag("countdown_card_期末考试").performClick()
        val result = clicked
        assertNotNull(result)
        assertTrue((result?.second?.width ?: 0f) > 0f)
    }

    @Test
    fun topPillButtonsTriggerNewAndImport() {
        var newClicks = 0
        var importClicks = 0
        rule.setContent {
            TodoForceTheme {
                TodayScreen(
                    state = state(),
                    isPad = false,
                    calendarExpanded = false,
                    today = day,
                    onToggleCalendar = {},
                    onSelectDate = {},
                    onToggleTodo = {},
                    onDeleteTodo = {},
                    onNewTodo = { newClicks++ },
                    onImport = { importClicks++ },
                )
            }
        }
        rule.onNodeWithTag("pill_new").assertExists().performClick()
        rule.onNodeWithTag("pill_import").assertExists().performClick()
        assertEquals(1, newClicks)
        assertEquals(1, importClicks)
    }

    @Test
    fun phoneCollapsedShowsWeekStripAndTasks() {
        rule.setContent {
            TodoForceTheme {
                TodayScreen(
                    state = state(),
                    isPad = false,
                    calendarExpanded = false,
                    today = day,
                    onToggleCalendar = {},
                    onSelectDate = {},
                    onToggleTodo = {},
                    onDeleteTodo = {},
                    onNewTodo = {},
                    onImport = {},
                )
            }
        }
        rule.onNodeWithText("展开日历").assertExists()
        rule.onNodeWithTag("today_header").assertExists()
        rule.onNodeWithText("交物理作业").assertExists()
    }

    @Test
    fun completedAndUndatedGroupsAreVisible() {
        val undated = TodoItem(title = "整理书桌", date = null, time = null)
        rule.setContent {
            TodoForceTheme {
                TodayScreen(
                    state = state().copy(
                        todos = emptyList(),
                        completed = listOf(
                            TodoItem(
                                title = "背单词",
                                date = "2026-12-26",
                                status = TodoStatus.COMPLETED,
                                completedAt = 1_790_000_000_000L,
                            )
                        ),
                        undated = listOf(undated),
                    ),
                    isPad = false,
                    calendarExpanded = false,
                    today = day,
                    onToggleCalendar = {},
                    onSelectDate = {},
                    onToggleTodo = {},
                    onDeleteTodo = {},
                    onEditTodo = {},
                    onNewTodo = {},
                    onImport = {},
                )
            }
        }
        rule.onNodeWithText("今日完成 1 项").assertExists()
        rule.onNodeWithText("待安排（无日期）").assertExists()
        rule.onNodeWithText("整理书桌").assertExists()
    }
}
