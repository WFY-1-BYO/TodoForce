package com.todoforce.app.domain.alarm

import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatRule
import com.todoforce.app.data.model.RepeatRuleCodec
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T3 调度计算单测：提前 N 分钟 + 到点、全天/无日期、过期、重复下次。 */
class ReminderPlannerTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(dateTime: String): Instant =
        LocalDateTime.parse(dateTime).atZone(zone).toInstant()

    private fun todo(
        date: String? = "2026-12-27",
        time: String? = "23:59",
        offset: Int = 0,
        repeat: RepeatType = RepeatType.NONE,
        repeatDetail: String? = null,
    ) = TodoItem(
        title = "交物理作业",
        date = date,
        time = time,
        priority = Priority.HIGH,
        repeatType = repeat,
        repeatDetail = repeatDetail,
        reminderOffsetMinutes = offset,
    )

    @Test
    fun `parse date and time with padding and leniency`() {
        assertEquals(LocalDate.of(2026, 12, 27), ReminderPlanner.parseDate("2026-12-27"))
        assertNull(ReminderPlanner.parseDate("2026/12/27"))
        assertNull(ReminderPlanner.parseDate(""))
        assertNull(ReminderPlanner.parseDate(null))
        assertEquals(7, ReminderPlanner.parseTime("7:00")?.hour)
        assertEquals(0, ReminderPlanner.parseTime("07:00")?.minute)
        assertNull(ReminderPlanner.parseTime("25:00"))
        assertNull(ReminderPlanner.parseTime(" "))
    }

    @Test
    fun `offset zero only registers exact alarm`() {
        val now = at("2026-12-27T10:00")
        val triggers = ReminderPlanner.triggersFor(todo(offset = 0), now, zone)
        assertEquals(1, triggers.size)
        assertEquals(AlarmKind.EXACT, triggers[0].kind)
        assertEquals(at("2026-12-27T23:59").toEpochMilli(), triggers[0].atMillis)
    }

    @Test
    fun `offset 15 registers lead and exact`() {
        val now = at("2026-12-27T10:00")
        val triggers = ReminderPlanner.triggersFor(todo(offset = 15), now, zone)
        assertEquals(2, triggers.size)
        assertEquals(AlarmKind.LEAD, triggers[0].kind)
        assertEquals(at("2026-12-27T23:44").toEpochMilli(), triggers[0].atMillis)
        assertEquals(AlarmKind.EXACT, triggers[1].kind)
        assertEquals(at("2026-12-27T23:59").toEpochMilli(), triggers[1].atMillis)
    }

    @Test
    fun `offset options 5 30 60 compute correctly`() {
        val now = at("2026-12-27T10:00")
        listOf(5, 30, 60).forEach { offset ->
            val lead = ReminderPlanner.leadInstant(todo(offset = offset), zone)
            assertEquals(at("2026-12-27T23:59").minusSeconds(offset * 60L), lead)
        }
    }

    @Test
    fun `past reminder produces no future trigger`() {
        val now = at("2026-12-28T00:30")
        val triggers = ReminderPlanner.triggersFor(todo(offset = 30), now, zone)
        assertTrue(triggers.isEmpty())
        assertTrue(ReminderPlanner.isOverdue(todo(offset = 30), now, zone))
    }

    @Test
    fun `all day or undated never schedules alarms`() {
        val now = at("2026-12-27T10:00")
        assertTrue(ReminderPlanner.triggersFor(todo(time = null), now, zone).isEmpty())
        assertTrue(ReminderPlanner.triggersFor(todo(date = null), now, zone).isEmpty())
        assertTrue(ReminderPlanner.triggersFor(todo(date = "2026-12-27", time = "  "), now, zone).isEmpty())
        assertFalse(ReminderPlanner.isOverdue(todo(time = null), now, zone))
    }

    @Test
    fun `snooze adds minutes`() {
        val now = at("2026-12-27T10:00")
        assertEquals(at("2026-12-27T10:05"), ReminderPlanner.snoozeUntil(now, 5))
        assertEquals(at("2026-12-27T11:00"), ReminderPlanner.snoozeUntil(now, 60))
    }

    @Test
    fun `daily repeat next occurrence`() {
        val item = todo(repeat = RepeatType.DAILY)
        val after = at("2026-12-27T23:59").plusSeconds(60)
        assertEquals(at("2026-12-28T23:59"), ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `weekly repeat with days of week`() {
        val rule = RepeatRule(RepeatType.WEEKLY, 1, daysOfWeek = listOf(1, 3, 5))
        val item = todo(repeat = RepeatType.WEEKLY, repeatDetail = RepeatRuleCodec.encode(rule))
        // 2026-12-27 是周日 → 下一个命中为周一 12-28
        val after = at("2026-12-27T23:59").plusSeconds(60)
        assertEquals(at("2026-12-28T23:59"), ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `monthly repeat clamps to month end`() {
        val item = todo(date = "2026-01-31", repeat = RepeatType.MONTHLY)
        val after = at("2026-01-31T23:59").plusSeconds(60)
        assertEquals(at("2026-02-28T23:59"), ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `repeat stops at end date`() {
        val rule = RepeatRule(RepeatType.DAILY, 1, endDate = "2026-12-27")
        val item = todo(repeat = RepeatType.DAILY, repeatDetail = RepeatRuleCodec.encode(rule))
        val after = at("2026-12-27T23:59").plusSeconds(60)
        assertNull(ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `no repeat returns null`() {
        assertNull(ReminderPlanner.nextOccurrence(todo(), at("2026-12-27T23:59"), zone))
    }

    @Test
    fun `custom repeat every n days`() {
        val rule = RepeatRule(RepeatType.CUSTOM, interval = 3, unit = "day")
        val item = todo(repeat = RepeatType.CUSTOM, repeatDetail = RepeatRuleCodec.encode(rule))
        val after = at("2026-12-27T23:59").plusSeconds(60)
        assertEquals(at("2026-12-30T23:59"), ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `custom repeat every n weeks on selected weekdays`() {
        val rule = RepeatRule(RepeatType.CUSTOM, interval = 1, daysOfWeek = listOf(2, 4), unit = "week")
        val item = todo(repeat = RepeatType.CUSTOM, repeatDetail = RepeatRuleCodec.encode(rule))
        // 2026-12-27 是周日 → 下一个命中为周二 12-29
        val after = at("2026-12-27T23:59").plusSeconds(60)
        assertEquals(at("2026-12-29T23:59"), ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `custom repeat every n months`() {
        val rule = RepeatRule(RepeatType.CUSTOM, interval = 2, unit = "month")
        val item = todo(repeat = RepeatType.CUSTOM, repeatDetail = RepeatRuleCodec.encode(rule))
        val after = at("2026-12-27T23:59").plusSeconds(60)
        assertEquals(at("2027-02-27T23:59"), ReminderPlanner.nextOccurrence(item, after, zone))
    }

    @Test
    fun `custom repeat respects end date`() {
        val rule = RepeatRule(RepeatType.CUSTOM, interval = 1, unit = "day", endDate = "2026-12-27")
        val item = todo(repeat = RepeatType.CUSTOM, repeatDetail = RepeatRuleCodec.encode(rule))
        assertNull(ReminderPlanner.nextOccurrence(item, at("2026-12-27T23:59").plusSeconds(60), zone))
    }

    @Test
    fun `describe repeat in chinese`() {
        assertEquals("不重复", ReminderPlanner.describeRepeat(RepeatType.NONE, RepeatRule.NONE))
        assertEquals("每天", ReminderPlanner.describeRepeat(RepeatType.DAILY, RepeatRule(RepeatType.DAILY)))
        assertEquals(
            "每 2 周 · 周一、周三",
            ReminderPlanner.describeRepeat(
                RepeatType.CUSTOM,
                RepeatRule(RepeatType.CUSTOM, 2, listOf(1, 3), unit = "week"),
            ),
        )
        assertEquals(
            "每 3 天 · 直到 2026-12-31",
            ReminderPlanner.describeRepeat(
                RepeatType.CUSTOM,
                RepeatRule(RepeatType.CUSTOM, 3, endDate = "2026-12-31", unit = "day"),
            ),
        )
    }

    @Test
    fun `days until counts down`() {
        val today = LocalDate.of(2026, 12, 26)
        assertEquals(1L, ReminderPlanner.daysUntil("2026-12-27", today))
        assertEquals(0L, ReminderPlanner.daysUntil("2026-12-26", today))
        assertEquals(-2L, ReminderPlanner.daysUntil("2026-12-24", today))
        assertNull(ReminderPlanner.daysUntil("bad-date", today))
        assertNull(ReminderPlanner.daysUntil(null, today))
    }

    @Test
    fun `repeat rule codec round trips`() {
        val rule = RepeatRule(RepeatType.WEEKLY, 2, listOf(1, 4), 15, "2027-01-01")
        val encoded = RepeatRuleCodec.encode(rule)!!
        assertEquals(rule, RepeatRuleCodec.decode(RepeatType.WEEKLY, encoded))
        assertNull(RepeatRuleCodec.encode(RepeatRule.NONE))
        assertEquals(RepeatRule(RepeatType.NONE), RepeatRuleCodec.decode(RepeatType.NONE, null))
    }
}
