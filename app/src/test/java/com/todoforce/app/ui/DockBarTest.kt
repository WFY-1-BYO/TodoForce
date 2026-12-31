package com.todoforce.app.ui

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.todoforce.app.ui.theme.TodoForceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** V2.6 Dock：胶囊位移 + 新图标 scale 弹簧；可打断；reduced 立即到位。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp", application = Application::class)
class DockBarTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun clickingTabMovesIndicatorAndInvokesSelect() {
        val current = mutableStateOf(Tab.TODAY)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TodoForceTheme {
                DockBar(
                    current = current.value,
                    onSelect = { current.value = it },
                    reduced = false,
                )
            }
        }
        rule.mainClock.advanceTimeBy(50)
        val start = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value

        rule.onNodeWithTag("dock_item_CALENDAR").performClick()
        rule.mainClock.advanceTimeBy(160)
        assertEquals(Tab.CALENDAR, current.value)
        val mid = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        assertTrue("indicator should start moving, mid=$mid start=$start", mid > start)

        rule.mainClock.advanceTimeBy(1000)
        val end = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        assertTrue("indicator should travel one dock item, end=$end start=$start", end - start > 80f)
    }

    @Test
    fun rapidRetapsKeepMovingWithoutReset() {
        val current = mutableStateOf(Tab.TODAY)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TodoForceTheme {
                DockBar(
                    current = current.value,
                    onSelect = { current.value = it },
                    reduced = false,
                )
            }
        }
        rule.mainClock.advanceTimeBy(20)
        val start = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        rule.onNodeWithTag("dock_item_CALENDAR").performClick()
        rule.mainClock.advanceTimeBy(100)
        val afterFirst = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        rule.onNodeWithTag("dock_item_FOCUS").performClick()
        rule.mainClock.advanceTimeBy(60)
        val afterSecond = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        rule.onNodeWithTag("dock_item_SETTINGS").performClick()
        rule.mainClock.advanceTimeBy(60)
        val afterThird = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        rule.mainClock.advanceTimeBy(1200)
        val settled = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        assertEquals(Tab.SETTINGS, current.value)
        // 连续点击 3 次：从当前值续接，不跳回起点、不抖动
        assertTrue(afterFirst > start)
        assertTrue(afterSecond >= afterFirst - 1f)
        assertTrue(afterThird >= afterSecond - 1f)
        assertTrue(settled > afterThird)
    }

    @Test
    fun reducedMotionSnapsIndicatorImmediately() {
        val current = mutableStateOf(Tab.TODAY)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TodoForceTheme {
                DockBar(
                    current = current.value,
                    onSelect = { current.value = it },
                    reduced = true,
                )
            }
        }
        rule.mainClock.advanceTimeBy(20)
        val start = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        rule.onNodeWithTag("dock_item_SETTINGS").performClick()
        rule.mainClock.advanceTimeBy(100)
        val end = rule.onNodeWithTag("dock_indicator").getBoundsInRoot().left.value
        assertEquals(Tab.SETTINGS, current.value)
        assertTrue(end - start > 250f)
    }
}
