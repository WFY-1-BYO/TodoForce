package com.todoforce.app.widget

import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** N3：小组件数据快照规则（条目上限、排序、完成统计、倒数日取最近未来项）。 */
class WidgetDataTest {

    private val today = LocalDate.of(2026, 12, 29)

    private fun todo(
        title: String,
        time: String? = null,
        status: TodoStatus = TodoStatus.PENDING,
        category: TodoCategory = TodoCategory.REMINDER,
        date: String? = "2026-12-29",
    ) = TodoItem(
        title = title,
        category = category,
        date = date,
        time = time,
        status = status,
    )

    @Test
    fun `pending sorted by time then all day, capped at five`() {
        val items = listOf(
            todo("无时间任务"),
            todo("8:00 任务", "08:00"),
            todo("已完成", "07:00", status = TodoStatus.COMPLETED),
            todo("9:30 任务", "09:30"),
            todo("10:00 任务", "10:00"),
            todo("11:00 任务", "11:00"),
            todo("12:00 任务", "12:00"),
        )
        val snapshot = WidgetData.snapshot(items, emptyList(), today)
        assertEquals(5, snapshot.pending.size)
        assertEquals(listOf("08:00", "09:30", "10:00", "11:00", "12:00"), snapshot.pending.map { it.time })
        assertEquals(7, snapshot.total)
        assertEquals(1, snapshot.done)
        assertEquals("完成 1/7", snapshot.countText)
    }

    @Test
    fun `empty today shows friendly text`() {
        val snapshot = WidgetData.snapshot(emptyList(), emptyList(), today)
        assertEquals("今天暂无安排", snapshot.countText)
        assertEquals(0, snapshot.pending.size)
        assertNull(snapshot.countdown)
    }

    @Test
    fun `countdown picks nearest future item and ignores past`() {
        val countdowns = listOf(
            todo("已过去", category = TodoCategory.BIRTHDAY, date = "2026-12-20"),
            todo("三天后", category = TodoCategory.COUNTDOWN, date = "2027-01-01"),
            todo("十天后", category = TodoCategory.ANNIVERSARY, date = "2027-01-08"),
            todo("今天", category = TodoCategory.COUNTDOWN, date = "2026-12-29"),
        )
        val snapshot = WidgetData.snapshot(emptyList(), countdowns, today)
        assertEquals("今天", snapshot.countdown?.title)
        assertEquals(0L, snapshot.countdownDays)
    }
}
