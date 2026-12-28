package com.todoforce.app.domain.ocr

import android.util.Log
import com.todoforce.app.data.prefs.SettingsRepository
import com.todoforce.app.data.prefs.UserSettings
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * N1 可选增强：把 OCR 原文交给外部 AI（OpenAI 兼容 /chat/completions）整理成
 * 「任务名 | 日期 | 时间 | 优先级 | 重复 | 备注」六列规范格式，随后走严格解析入库。
 *
 * 默认关闭：设置里没填接口地址时直接返回 null，纯本地流程不受影响。
 */
class OcrAiEnhancer(private val settingsRepository: SettingsRepository) {

    suspend fun enhance(rawText: String): Result? {
        if (rawText.isBlank()) return null
        val config = settingsRepository.settings.first()
        if (config.aiBaseUrl.isBlank() || config.aiModel.isBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching { request(config, rawText) }
                .onFailure { Log.e("OcrAiEnhancer", "external AI failed", it) }
                .getOrNull()
        }
    }

    data class Result(val text: String)

    private fun request(config: UserSettings, rawText: String): Result? {
        val endpoint = config.aiBaseUrl.trimEnd('/').let {
            if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
        }
        val payload = JSONObject().apply {
            put("model", config.aiModel)
            put("temperature", 0)
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "system")
                            put("content", PROMPT)
                        }
                    )
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", rawText.take(6000))
                        }
                    )
                },
            )
        }
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (config.aiApiKey.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${config.aiApiKey}")
            }
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                Log.w("OcrAiEnhancer", "http $code: ${body.take(200)}")
                return null
            }
            val content = JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            val cleaned = content
                .replace("```", "")
                .lines()
                .filter { it.contains("|") }
                .joinToString("\n")
                .trim()
            return cleaned.takeIf { it.isNotBlank() }?.let(::Result)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val PROMPT = """
            你是待办清单整理助手。把用户提供的文本整理成待办列表，只输出以下格式，不要解释：
            任务名|日期|时间|优先级|重复|备注
            2026-12-30|2026-12-30|15:30|高|不重复|
            规则：
            1) 第一行必须是表头；
            2) 日期用 yyyy-MM-dd，没有就留空；时间用 HH:mm，没有就留空；
            3) 优先级只能是 高/中/低，默认 中；重复只能是 不重复/每天/每周/每月；
            4) 一行一个任务，不要合并，不要输出多余文字。
        """.trimIndent()
    }
}
