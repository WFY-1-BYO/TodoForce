package com.todoforce.app.domain.time

import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.domain.alarm.ReminderPlanner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** G1 单测：显式 时:分 输入 → 规范化 → 闹钟精确到分钟。 */
class TimeInputModelTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(dateTime: String): Instant =
        LocalDateTime.parse(dateTime).atZone(zone).toInstant()

    @Test
    fun `输入18时30分规范化为18_30并精确注册18点30分闹钟`() {
        val normalized = TimeInputModel.normalize("18", "30")
        assertEquals("18:30", normalized)

        val item = TodoItem(
            title = "明天下午 6 点半要办事",
            date = "2026-12-29",
            time = normalized,
            priority = Priority.HIGH,
        )
        val triggers = ReminderPlanner.triggersFor(item, now = at("2026-12-28T09:00"), zone = zone)

        assertEquals(1, triggers.size)
        assertEquals(AlarmKind.EXACT, triggers[0].kind)
        assertEquals(at("2026-12-29T18:30"), Instant.ofEpochMilli(triggers[0].atMillis))
        assertEquals(
            LocalTime.of(18, 30),
            Instant.ofEpochMilli(triggers[0].atMillis).atZone(zone).toLocalTime(),
        )
    }

    @Test
    fun `单数字输入同样精确到分钟`() {
        assertEquals("18:05", TimeInputModel.normalize("18", "5"))
        assertEquals("08:05", TimeInputModel.normalize(" 8 ", " 5 "))
        assertEquals("00:00", TimeInputModel.normalize("0", "0"))
        assertEquals("23:59", TimeInputModel.normalize("23", "59"))
    }

    @Test
    fun `越界或非数字返回null`() {
        assertNull(TimeInputModel.normalize("24", "00"))
        assertNull(TimeInputModel.normalize("12", "60"))
        assertNull(TimeInputModel.normalize("", "30"))
        assertNull(TimeInputModel.normalize("ab", "30"))
        assertNull(TimeInputModel.normalize("-1", "30"))
    }

    @Test
    fun `split回显时与分`() {
        assertEquals("18" to "30", TimeInputModel.split("18:30"))
        assertEquals("08" to "05", TimeInputModel.split("8:05"))
        assertEquals("" to "", TimeInputModel.split(null))
        assertEquals("" to "", TimeInputModel.split("乱码"))
    }

    @Test
    fun `分钟步进自动进位借位与跨天回绕`() {
        assertEquals("18:35", TimeInputModel.step("18:30", 5))
        assertEquals("18:25", TimeInputModel.step("18:30", -5))
        assertEquals("19:03", TimeInputModel.step("18:58", 5))
        assertEquals("23:57", TimeInputModel.step("00:02", -5))
        assertEquals("00:02", TimeInputModel.step("23:57", 5))
        // 未设置时间时从默认时间（整点后 30 分钟）起步再步进
        assertEquals("10:35", TimeInputModel.step(null, 5, LocalTime.of(10, 0)))
    }

    @Test
    fun `默认时间为当前整点后30分钟`() {
        assertEquals("14:30", TimeInputModel.defaultTime(LocalTime.of(14, 12)))
        assertEquals("00:30", TimeInputModel.defaultTime(LocalTime.of(0, 5)))
        assertEquals("23:30", TimeInputModel.defaultTime(LocalTime.of(23, 59)))
    }

    @Test
    fun `常用时刻包含18点30分`() {
        assertTrue("18:30" in TimeInputModel.QUICK_TIMES)
        assertTrue(TimeInputModel.QUICK_TIMES.all { TimeInputModel.normalize(it.substringBefore(':'), it.substringAfter(':')) == it })
    }

    @Test
    fun `预览文案显示相对日期与精确时刻`() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals("将在 明天 18:30 提醒", TimeInputModel.preview("2026-12-29", "18:30", 0, today))
        assertEquals("将在 今天 18:30 提醒", TimeInputModel.preview("2026-12-28", "18:30", 0, today))
        assertEquals("将在 后天 18:30 提醒", TimeInputModel.preview("2026-12-30", "18:30", 0, today))
        assertEquals(
            "将在 12月31日（周四） 18:30 提醒",
            TimeInputModel.preview("2026-12-31", "18:30", 0, today),
        )
    }

    @Test
    fun `预览文案带提前量时给出先响时刻`() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals(
            "将在 明天 18:30 提醒（提前 5 分钟，18:25 先响一次）",
            TimeInputModel.preview("2026-12-29", "18:30", 5, today),
        )
        assertEquals(
            "将在 明天 00:10 提醒（提前 15 分钟，23:55 先响一次）",
            TimeInputModel.preview("2026-12-29", "00:10", 15, today),
        )
    }

    @Test
    fun `预览文案提示全天或未设日期不响铃`() {
        assertEquals("全天事件 · 不会响铃提醒", TimeInputModel.preview("2026-12-29", null, 0))
        assertEquals("未设置日期 · 不会响铃提醒", TimeInputModel.preview(null, "18:30", 0))
    }
}
