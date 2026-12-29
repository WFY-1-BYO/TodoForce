package com.todoforce.app.domain.nlp

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatRuleCodec
import com.todoforce.app.data.model.RepeatType
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** N4：中文自然语言解析（今天 2026-12-29 周二 10:00）。 */
class QuickAddParserTest {

    private val today = LocalDate.of(2026, 12, 29)
    private val now = LocalTime.of(10, 0)

    private fun parse(text: String) = QuickAddParser.parse(text, today, now)

    @Test
    fun `tomorrow afternoon three`() {
        val r = parse("明天下午3点交材料")
        assertEquals("2026-12-30", r.date)
        assertEquals("15:00", r.time)
        assertEquals("交材料", r.title)
    }

    @Test
    fun `explicit colon time stays today`() {
        val r = parse("18:30 健身")
        assertEquals("2026-12-29", r.date)
        assertEquals("18:30", r.time)
        assertEquals("健身", r.title)
    }

    @Test
    fun `half past with chinese hour`() {
        val r = parse("下午三点半开会")
        assertEquals("15:30", r.time)
        assertEquals("开会", r.title)
    }

    @Test
    fun `day after tomorrow noon`() {
        val r = parse("后天中午12点吃饭")
        assertEquals("2026-12-31", r.date)
        assertEquals("12:00", r.time)
        assertEquals("吃饭", r.title)
    }

    @Test
    fun `next monday`() {
        val r = parse("下周一交周报")
        assertEquals("2027-01-04", r.date)
        assertEquals("交周报", r.title)
    }

    @Test
    fun `this friday afternoon`() {
        val r = parse("本周五下午3点汇报")
        assertEquals("2027-01-01", r.date)
        assertEquals("15:00", r.time)
        assertEquals("汇报", r.title)
    }

    @Test
    fun `weekly on mon wed fri with lead minutes`() {
        val r = parse("每周一三五 晨跑 提前10分钟")
        assertEquals(RepeatType.WEEKLY, r.repeatType)
        assertEquals(
            listOf(1, 3, 5),
            RepeatRuleCodec.decode(RepeatType.WEEKLY, r.repeatDetail).daysOfWeek,
        )
        assertEquals(10, r.offsetMinutes)
        assertEquals("晨跑", r.title)
    }

    @Test
    fun `daily at eight`() {
        val r = parse("每天8点吃药")
        assertEquals(RepeatType.DAILY, r.repeatType)
        assertEquals("08:00", r.time)
        assertEquals("吃药", r.title)
    }

    @Test
    fun `after three days high priority`() {
        val r = parse("3天后 交房租 重要")
        assertEquals("2027-01-01", r.date)
        assertEquals(Priority.HIGH, r.priority)
        assertEquals("交房租", r.title)
    }

    @Test
    fun `month day later this year`() {
        val r = parse("12月31日 年终总结")
        assertEquals("2026-12-31", r.date)
        assertEquals("年终总结", r.title)
    }

    @Test
    fun `month day already passed rolls to next year`() {
        val r = parse("1月5日 体检 上午9点")
        assertEquals("2027-01-05", r.date)
        assertEquals("09:00", r.time)
        assertEquals("体检", r.title)
    }

    @Test
    fun `custom repeat every two days`() {
        val r = parse("每隔2天浇花")
        assertEquals(RepeatType.CUSTOM, r.repeatType)
        assertEquals(2, RepeatRuleCodec.decode(RepeatType.CUSTOM, r.repeatDetail).interval)
        assertEquals("day", RepeatRuleCodec.decode(RepeatType.CUSTOM, r.repeatDetail).unit)
        assertEquals("浇花", r.title)
    }

    @Test
    fun `bare weekly`() {
        val r = parse("每周复盘")
        assertEquals(RepeatType.WEEKLY, r.repeatType)
        assertEquals("复盘", r.title)
    }

    @Test
    fun `no date or time falls back to today`() {
        val r = parse("提醒我 买牛奶")
        assertEquals("2026-12-29", r.date)
        assertEquals(null, r.time)
        assertEquals("买牛奶", r.title)
    }

    @Test
    fun `tomorrow evening eight`() {
        val r = parse("明晚8点看电影")
        assertEquals("2026-12-30", r.date)
        assertEquals("20:00", r.time)
        assertEquals("看电影", r.title)
    }

    @Test
    fun `time already passed today rolls to tomorrow`() {
        val r = parse("8点 吃药")
        assertEquals("2026-12-30", r.date)
        assertEquals("08:00", r.time)
    }

    @Test
    fun `lead half hour`() {
        val r = parse("提前半小时 提醒 开会")
        assertEquals(30, r.offsetMinutes)
        assertEquals("开会", r.title)
    }

    @Test
    fun `empty input becomes generic todo`() {
        val r = parse("   ")
        assertEquals("待办", r.title)
    }

    // V2.2：相对时间（用户实测「两分钟后，回到图书馆」之前被解析成全天）
    @Test
    fun `two minutes later relative time`() {
        val r = parse("两分钟后，回到图书馆")
        assertEquals("2026-12-29", r.date)
        assertEquals("10:02", r.time)
        assertEquals("回到图书馆", r.title)
    }

    @Test
    fun `half hour later relative time`() {
        val r = parse("半小时后喝水")
        assertEquals("10:30", r.time)
        assertEquals("喝水", r.title)
    }

    @Test
    fun `two hours later relative time`() {
        val r = parse("2小时后 开会")
        assertEquals("12:00", r.time)
        assertEquals("开会", r.title)
    }

    @Test
    fun `relative minutes cross midnight`() {
        val r = QuickAddParser.parse("20分钟后 睡觉", LocalDate.of(2026, 12, 29), LocalTime.of(23, 50))
        assertEquals("2026-12-30", r.date)
        assertEquals("00:10", r.time)
        assertEquals("睡觉", r.title)
    }
}
