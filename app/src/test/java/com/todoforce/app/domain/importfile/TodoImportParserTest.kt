package com.todoforce.app.domain.importfile

import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T5 导入解析单测：正常/空字段/非法值/无表头/超列。 */
class TodoImportParserTest {

    private val validFile = """
        # TodoForce 导入文件 v1
        # 生成日期: 2026-12-26
        任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
        -----|------|------|--------|------|------
        背单词 | 2026-12-27 | 07:00 | 高 | 每天 | Unit5
        交物理作业 | 2026-12-27 | 23:59 | 高 | 不重复 |
        买文具 | 2026-12-28 |  | 低 | 不重复 | 笔+本
        开班会 |  |  |  |  | 
    """.trimIndent()

    @Test
    fun `parses specs file with header`() {
        val result = TodoImportParser.parse(validFile)
        assertTrue(result.headerDetected)
        assertFalse(result.looseMode)
        assertEquals(4, result.items.size)
        val first = result.items[0]
        assertEquals("背单词", first.title)
        assertEquals("2026-12-27", first.date)
        assertEquals("07:00", first.time)
        assertEquals(Priority.HIGH, first.priority)
        assertEquals(RepeatType.DAILY, first.repeatType)
        assertEquals("Unit5", first.note)
        assertTrue(first.valid)
    }

    @Test
    fun `empty optional fields fall back to defaults`() {
        val result = TodoImportParser.parse(validFile)
        val stationery = result.items.first { it.title == "买文具" }
        assertEquals("2026-12-28", stationery.date)
        assertNull(stationery.time)
        assertEquals(Priority.LOW, stationery.priority)
        assertEquals(RepeatType.NONE, stationery.repeatType)
        assertEquals("笔+本", stationery.note)

        val meeting = result.items.first { it.title == "开班会" }
        assertNull(meeting.date)
        assertNull(meeting.time)
        assertEquals(Priority.MEDIUM, meeting.priority)
        assertEquals(RepeatType.NONE, meeting.repeatType)
        assertTrue(meeting.valid)
    }

    @Test
    fun `illegal values fall back with row errors`() {
        val text = """
            任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
            -----|------|------|--------|------|------
            写报告 | 2026-13-45 | 25:99 | 紧急 | 每年 | 备注A
        """.trimIndent()
        val result = TodoImportParser.parse(text)
        val item = result.items.single()
        assertNull(item.date)
        assertNull(item.time)
        assertEquals(Priority.MEDIUM, item.priority)
        assertEquals(RepeatType.NONE, item.repeatType)
        assertTrue(item.valid)
        assertEquals(4, item.errors.size)
        assertTrue(result.warnings.any { it.contains("第3行") })
    }

    @Test
    fun `row without title is invalid but does not block others`() {
        val text = """
            任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
            -----|------|------|--------|------|------
             | 2026-12-27 | 08:00 | 高 | 不重复 | 无标题
            正常任务 | 2026-12-28 | 09:00 | 中 | 不重复 |
        """.trimIndent()
        val result = TodoImportParser.parse(text)
        assertEquals(2, result.items.size)
        assertFalse(result.items[0].valid)
        assertTrue(result.items[1].valid)
        assertFalse(result.items[0].selected)
        assertEquals(1, result.invalidCount)
    }

    @Test
    fun `extra columns merged into note`() {
        val text = """
            任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
            -----|------|------|--------|------|------
            整理资料 | 2026-12-29 | 10:00 | 中 | 不重复 | 第一段|第二段|第三段
        """.trimIndent()
        val result = TodoImportParser.parse(text)
        assertEquals("第一段 | 第二段 | 第三段", result.items.single().note)
    }

    @Test
    fun `missing columns padded to empty`() {
        val text = """
            任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
            -----|------|------|--------|------|------
            只写任务名
            两个字段 | 2026-12-30
        """.trimIndent()
        val result = TodoImportParser.parse(text)
        assertEquals(2, result.items.size)
        assertEquals("只写任务名", result.items[0].title)
        assertNull(result.items[0].date)
        assertEquals(Priority.MEDIUM, result.items[0].priority)
        assertEquals("2026-12-30", result.items[1].date)
        assertNull(result.items[1].time)
    }

    @Test
    fun `no header falls back to loose mode with regex extraction`() {
        val text = """
            明天 2026-12-27 07:30 去图书馆借书
            2026/12/28 15:00 小组讨论
            跑步 30 分钟
        """.trimIndent()
        val result = TodoImportParser.parse(text)
        assertFalse(result.headerDetected)
        assertTrue(result.looseMode)
        assertEquals(3, result.items.size)
        assertEquals("2026-12-27", result.items[0].date)
        assertEquals("07:30", result.items[0].time)
        assertEquals("2026-12-28", result.items[1].date)
        assertEquals("15:00", result.items[1].time)
        assertNull(result.items[2].date)
        assertNull(result.items[2].time)
        assertTrue(result.warnings.any { it.contains("宽松模式") })
    }

    @Test
    fun `loose mode keeps readable title without date time tokens`() {
        val result = TodoImportParser.parse("2026-12-27 08:00 晨跑", looseMode = true)
        val item = result.items.single()
        assertEquals("晨跑", item.title)
        assertEquals("2026-12-27", item.date)
        assertEquals("08:00", item.time)
    }

    @Test
    fun `loose mode detects priority and repeat keywords`() {
        val result = TodoImportParser.parse("高优先 每天 背单词 2026-12-27", looseMode = true)
        val item = result.items.single()
        assertEquals(Priority.HIGH, item.priority)
        assertEquals(RepeatType.DAILY, item.repeatType)
    }

    @Test
    fun `comments blank lines and separators are skipped`() {
        val text = buildString {
            appendLine("# TodoForce 导入文件 v1")
            appendLine("# 生成日期: 2026-12-26")
            appendLine()
            appendLine("任务名 | 日期 | 时间 | 优先级 | 重复 | 备注")
            appendLine("-----|------|------|--------|------|------")
            appendLine("任务一 | 2026-12-27 | 08:00 | 高 | 不重复 | 备注")
            appendLine("   ")
            appendLine("# 中间的注释")
        }
        val result = TodoImportParser.parse(text)
        assertEquals(1, result.items.size)
        assertEquals(6, result.items[0].lineNumber)
    }

    @Test
    fun `crlf bom and fullwidth pipes are tolerated`() {
        val text = "\uFEFF任务名 ｜ 日期 ｜ 时间 ｜ 优先级 ｜ 重复 ｜ 备注\r\n" +
            "-----｜------｜------｜--------｜------｜------\r\n" +
            "背单词 ｜ 2026-12-27 ｜ 07:00 ｜ 高 ｜ 每天 ｜ Unit5\r\n"
        val result = TodoImportParser.parse(text)
        assertTrue(result.headerDetected)
        val item = result.items.single()
        assertEquals("背单词", item.title)
        assertEquals("07:00", item.time)
        assertEquals("Unit5", item.note)
    }

    @Test
    fun `zero time and single digit hour normalized`() {
        val text = """
            任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
            -----|------|------|--------|------|------
            早读 | 2026-12-27 | 7:05 | 低 | 每月 | 
        """.trimIndent()
        val item = TodoImportParser.parse(text).items.single()
        assertEquals("07:05", item.time)
    }

    @Test
    fun `empty input yields empty result`() {
        val result = TodoImportParser.parse("")
        assertTrue(result.items.isEmpty())
        assertFalse(result.headerDetected)
    }
}
