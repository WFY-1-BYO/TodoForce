package com.todoforce.app.domain.importfile

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * 导入文件准入检查：体积上限 + 二进制/乱码识别。
 * 选择图片等非文本文件时给出明确提示，而不是在主线程里把二进制当文本解析导致卡死。
 */
object ImportFileGuard {

    /** 单文件最大 2MB，超出直接拒绝。 */
    const val MAX_BYTES = 2 * 1024 * 1024

    private const val PROBE_BYTES = 8 * 1024

    /** 探测区内控制字符占比超过该比例即判定为二进制。 */
    private const val CONTROL_RATIO_LIMIT = 0.02

    sealed interface Verdict {
        /** 可解析的 UTF-8 文本（已去掉 BOM）。 */
        data class Ok(val text: String, val bytes: Int) : Verdict

        /** 空文件。 */
        data object Empty : Verdict

        /** 超过 2MB。 */
        data class TooLarge(val bytes: Int) : Verdict

        /** 二进制/非 UTF-8 文本（图片、PDF、压缩包等）。 */
        data class NotText(val reason: String) : Verdict
    }

    fun check(bytes: ByteArray): Verdict {
        if (bytes.isEmpty()) return Verdict.Empty
        if (bytes.size > MAX_BYTES) return Verdict.TooLarge(bytes.size)

        val probe = if (bytes.size > PROBE_BYTES) bytes.copyOf(PROBE_BYTES) else bytes
        if (probe.any { it == 0.toByte() }) {
            return Verdict.NotText("检测到二进制内容（可能不是文本文件）")
        }
        val controlCount = probe.count { b ->
            val v = b.toInt() and 0xFF
            v < 0x09 || (v in 0x0E..0x1F) || v == 0x7F
        }
        if (controlCount > probe.size * CONTROL_RATIO_LIMIT) {
            return Verdict.NotText("检测到大量不可见字符（可能不是文本文件）")
        }

        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            return Verdict.NotText("文件不是 UTF-8 编码文本")
        }
        return Verdict.Ok(text.removePrefix("\uFEFF"), bytes.size)
    }
}
