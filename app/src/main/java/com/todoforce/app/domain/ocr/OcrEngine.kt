package com.todoforce.app.domain.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * N1：本地离线 OCR（ML Kit 中文识别，模型随 APK 打包，飞行模式可用）。
 * 只负责「图片 → 纯文本」，清洗与结构化交给 LooseTextCleaner + TodoImportParser。
 */
class OcrEngine(private val context: Context) {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /** 识别单张图片；失败抛异常由调用方决定是否提示。 */
    suspend fun recognize(uri: Uri): String {
        // V2.2：统一用 ImageDecoder 解码（自动应用 EXIF 旋转）并限制最长边，
        // 避免大图 OOM/超时，也避免个别机型 fromFilePath 方向处理不一致导致整页识别错乱。
        val bitmap = decodeForOcr(uri)
        val image = if (bitmap != null) {
            InputImage.fromBitmap(bitmap, 0)
        } else {
            InputImage.fromFilePath(context, uri)
        }
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    // 按视觉行拼接，保留换行以便清洗器判断「软换行合行」
                    val lines = result.textBlocks
                        .flatMap { it.lines }
                        .joinToString("\n") { it.text }
                    bitmap?.recycle()
                    cont.resume(if (lines.isBlank()) result.text else lines)
                }
                .addOnFailureListener { error ->
                    Log.e("OcrEngine", "recognize failed", error)
                    bitmap?.recycle()
                    cont.resume("")
                }
        }
    }

    private fun decodeForOcr(uri: Uri): Bitmap? = runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val longest = maxOf(width, height, 1)
            val target = longest.coerceIn(1024, 2400)
            if (target != longest) {
                val scale = target.toFloat() / longest
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()

    fun close() {
        runCatching { recognizer.close() }
    }
}
