package com.todoforce.app.domain.importfile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F11：导入文件准入检查（体积 / 二进制 / 编码）单测。 */
class ImportFileGuardTest {

    private val utf8Text = """
        任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
        背单词 | 2026-12-27 | 07:00 | 高 | 每天 | Unit5
    """.trimIndent()

    @Test
    fun `utf8 text accepted and bom stripped`() {
        val bytes = ("\uFEFF" + utf8Text).toByteArray(Charsets.UTF_8)
        val verdict = ImportFileGuard.check(bytes)
        assertTrue(verdict is ImportFileGuard.Verdict.Ok)
        val ok = verdict as ImportFileGuard.Verdict.Ok
        assertTrue(ok.text.startsWith("任务名"))
        assertEquals(bytes.size, ok.bytes)
    }

    @Test
    fun `empty file rejected`() {
        assertEquals(ImportFileGuard.Verdict.Empty, ImportFileGuard.check(ByteArray(0)))
    }

    @Test
    fun `oversized file rejected`() {
        val bytes = ByteArray(ImportFileGuard.MAX_BYTES + 1) { 'a'.code.toByte() }
        val verdict = ImportFileGuard.check(bytes)
        assertTrue(verdict is ImportFileGuard.Verdict.TooLarge)
        assertEquals(bytes.size, (verdict as ImportFileGuard.Verdict.TooLarge).bytes)
    }

    @Test
    fun `png bytes rejected as binary`() {
        val png = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        )
        assertTrue(ImportFileGuard.check(png) is ImportFileGuard.Verdict.NotText)
    }

    @Test
    fun `control char heavy payload rejected`() {
        val bytes = ByteArray(256) { 0x01 }
        assertTrue(ImportFileGuard.check(bytes) is ImportFileGuard.Verdict.NotText)
    }

    @Test
    fun `gbk encoded text rejected as not utf8`() {
        // "中文" 的 GBK 编码，不是合法 UTF-8 序列
        val gbk = byteArrayOf(0xD6.toByte(), 0xD0.toByte(), 0xCE.toByte(), 0xC4.toByte())
        val verdict = ImportFileGuard.check(gbk)
        assertTrue(verdict is ImportFileGuard.Verdict.NotText)
        assertTrue((verdict as ImportFileGuard.Verdict.NotText).reason.contains("UTF-8"))
    }

    @Test
    fun `exactly max size still accepted`() {
        val body = ByteArray(ImportFileGuard.MAX_BYTES) { 'b'.code.toByte() }
        assertTrue(ImportFileGuard.check(body) is ImportFileGuard.Verdict.Ok)
    }
}
