package com.todoforce.app.domain.importfile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** G2：宽松模式文本清洗（扫描件/OCR）单测。 */
class LooseTextCleanerTest {

    private fun clean(vararg lines: String): List<String> =
        LooseTextCleaner.clean(lines.mapIndexed { index, line -> LooseTextCleaner.CleanLine(index + 1, line) })
            .map { it.text }

    @Test
    fun `合并被 OCR 断开的行并沿用首行行号`() {
        val cleaned = LooseTextCleaner.clean(
            listOf(
                LooseTextCleaner.CleanLine(3, "明天下午去行政楼办理入职手续并领取"),
                LooseTextCleaner.CleanLine(4, "工牌和办公用品"),
            )
        )
        assertEquals(1, cleaned.size)
        assertEquals(3, cleaned.single().lineNumber)
        assertEquals("明天下午去行政楼办理入职手续并领取工牌和办公用品", cleaned.single().text)
    }

    @Test
    fun `句末有标点的行不合并`() {
        val cleaned = clean(
            "请各组在周五前提交材料。",
            "另需准备一份纸质版",
        )
        assertEquals(listOf("请各组在周五前提交材料。", "另需准备一份纸质版"), cleaned)
    }

    @Test
    fun `冒号字段行不参与合行`() {
        val cleaned = clean(
            "本周工作安排如下请注意查收",
            "时间：2026年12月18日 18:30",
        )
        assertEquals(listOf("本周工作安排如下请注意查收", "时间：2026年12月18日 18:30"), cleaned)
    }

    @Test
    fun `去掉页码与页眉页脚`() {
        val cleaned = clean(
            "第 3 页 共 12 页",
            "3/12",
            "- 3 -",
            "共 12 页",
            "Page 3 of 12",
            "18:30 开会",
        )
        assertEquals(listOf("18:30 开会"), cleaned)
    }

    @Test
    fun `去掉项目符号与序号`() {
        val cleaned = clean(
            "• 买牛奶",
            "1. 交电费",
            "（2）预约体检",
            "一、准备材料",
            "- 打印合同",
        )
        assertEquals(listOf("买牛奶", "交电费", "预约体检", "准备材料", "打印合同"), cleaned)
    }

    @Test
    fun `丢掉纯符号乱码行并压缩空白`() {
        val cleaned = clean(
            "——————",
            "||||  |  |",
            "。。。。。",
            "  买   牛奶  ",
        )
        assertEquals(listOf("买 牛奶"), cleaned)
    }

    @Test
    fun `全角空格与零宽字符被清理`() {
        val cleaned = clean("\u200B开会\u3000\u3000讨论\u00A0预算")
        assertEquals(listOf("开会 讨论 预算"), cleaned)
    }

    @Test
    fun `识别页码行`() {
        assertTrue(LooseTextCleaner.isPageMarker("第 3 页"))
        assertTrue(LooseTextCleaner.isPageMarker("3/12"))
        assertTrue(LooseTextCleaner.isPageMarker("- 3 -"))
        assertFalse(LooseTextCleaner.isPageMarker("2026-12-27 开会"))
    }

    @Test
    fun `任务名去掉已提取的日期时间与优先级重复词`() {
        assertEquals("晨跑", LooseTextCleaner.titleOf("2026-12-27 08:00 晨跑"))
        assertEquals("背单词", LooseTextCleaner.titleOf("高优先 每天 背单词 2026-12-27"))
        assertEquals("小组讨论", LooseTextCleaner.titleOf("【中】2026/12/28 15:00 小组讨论"))
        assertEquals("交物理作业", LooseTextCleaner.titleOf("交物理作业"))
        assertEquals("高中同学聚会", LooseTextCleaner.titleOf("高中同学聚会"))
    }

    @Test
    fun `扫描件整段清洗后条数清晰可读`() {
        val scanned = """
            第 1 页 共 2 页
            • 明天下午 6 点半去行政楼办理入职手续并领取工牌
            和办公用品
            1. 2026年12月19日 09:00 参加部门周会并汇报本周进展
            。。。。
            2/2
        """.trimIndent()

        val result = TodoImportParser.parse(scanned, looseMode = true)

        assertEquals(2, result.items.size)
        assertEquals("明天下午 6 点半去行政楼办理入职手续并领取工牌和办公用品", result.items[0].title)
        assertEquals("参加部门周会并汇报本周进展", result.items[1].title)
        assertEquals("2026-12-19", result.items[1].date)
        assertEquals("09:00", result.items[1].time)
    }

    @Test
    fun `装饰性分隔符被剥除`() {
        val cleaned = clean("——— 会议纪要 ———")
        assertEquals(listOf("会议纪要"), cleaned)
    }

    @Test
    fun `V2_3 OCR 截图表头碎片与元信息被过滤`() {
        val cleaned = clean(
            "主",
            "学生待清平",
            "日期、周二姓名:李明学号:2023",
            "10、40 高等数学课(教室 A203)",
            "口 跑步3km",
            "白 食堂午饭 +午休 20 分钟",
        )
        assertEquals(
            listOf(
                "10:40 高等数学课(教室 A203)",
                "跑步3km",
                "食堂午饭 +午休 20 分钟",
            ),
            cleaned,
        )
    }

    @Test
    fun `V2_3 OCR 截图清洗后解析出三条干净待办`() {
        val raw = """
            主
            学生待清平
            日期、周二姓名:李明学号:2023
            10、40 高等数学课(教室 A203)
            口 跑步3km
            白 食堂午饭 +午休 20 分钟
        """.trimIndent()

        val result = TodoImportParser.parse(raw, looseMode = true)

        assertEquals(3, result.items.size)
        assertEquals("高等数学课(教室 A203)", result.items[0].title)
        assertEquals("10:40", result.items[0].time)
        assertEquals("跑步3km", result.items[1].title)
        assertEquals("食堂午饭 +午休 20 分钟", result.items[2].title)
    }
}
