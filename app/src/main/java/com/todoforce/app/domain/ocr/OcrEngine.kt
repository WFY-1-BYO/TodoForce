package com.todoforce.app.domain.ocr

import android.content.Context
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
        val image = InputImage.fromFilePath(context, uri)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    // 按视觉行拼接，保留换行以便清洗器判断「软换行合行」
                    val lines = result.textBlocks
                        .flatMap { it.lines }
                        .joinToString("\n") { it.text }
                    cont.resume(if (lines.isBlank()) result.text else lines)
                }
                .addOnFailureListener { error ->
                    Log.e("OcrEngine", "recognize failed", error)
                    cont.resume("")
                }
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
