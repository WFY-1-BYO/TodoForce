package com.todoforce.app.alarm

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import com.todoforce.app.domain.alarm.RingRoute
import java.io.File

/**
 * V2.2：用户自定义提醒铃声。
 * 选中的音频会复制到应用私有目录（filesDir/ringtones），之后不依赖临时 URI 权限；
 * 未设置或文件丢失时回退到系统默认闹铃声。
 */
object RingtoneStore {

    private const val TAG = "RingtoneStore"
    private const val DIR = "ringtones"

    fun dir(context: Context): File = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    /** 当前生效的自定义铃声文件；没有返回 null。 */
    fun customFile(context: Context): File? =
        runCatching {
            dir(context).listFiles()
                ?.filter { it.isFile && it.length() > 0 }
                ?.maxByOrNull { it.lastModified() }
        }.getOrNull()

    /**
     * 把用户选择的音频复制到私有目录。
     * @return 原始文件名（用于界面回显）；读取失败返回 null。
     */
    fun import(context: Context, uri: Uri): String? {
        val resolver = context.applicationContext.contentResolver
        val displayName = queryDisplayName(context, uri)
        val ext = displayName.substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "amr") }
            ?: "audio"
        val target = File(dir(context), "custom.$ext")
        val temp = File(dir(context), "custom.${System.currentTimeMillis()}.tmp")
        return try {
            val input = resolver.openInputStream(uri) ?: return null
            input.use { src -> temp.outputStream().use { dst -> src.copyTo(dst) } }
            if (temp.length() <= 0L) {
                temp.delete()
                return null
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            // 只保留最新一份自定义铃声
            dir(context).listFiles()?.filter { it != target && it.name.startsWith("custom.") }?.forEach { it.delete() }
            displayName.ifBlank { target.name }
        } catch (e: Exception) {
            Log.e(TAG, "import ringtone failed", e)
            temp.delete()
            null
        }
    }

    fun clear(context: Context) {
        runCatching { dir(context).listFiles()?.forEach { it.delete() } }
    }

    fun defaultUri(): Uri? =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    /** 设置页试听：播放 3 秒后自动停止。 */
    fun preview(context: Context) {
        val custom = customFile(context)
        val player = MediaPlayer()
        try {
            // V2.3：试听与正式响铃保持一致的耳机单路路由
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            val headphones = audioManager?.let { RingRoute.headphonesConnected(it) } ?: false
            player.setAudioAttributes(RingRoute.attributes(headphones))
            if (headphones) audioManager?.let { RingRoute.headphoneDevice(it)?.let { dev -> player.setPreferredDevice(dev) } }
            if (custom != null) {
                player.setDataSource(custom.absolutePath)
            } else {
                val uri = defaultUri() ?: return
                player.setDataSource(context.applicationContext, uri)
            }
            player.prepare()
            player.start()
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching { player.stop() }
                runCatching { player.release() }
            }, 3000L)
        } catch (e: Exception) {
            Log.w(TAG, "preview failed", e)
            runCatching { player.release() }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String = runCatching {
        context.applicationContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "自定义铃声"
}
