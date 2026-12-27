package com.todoforce.app.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.todoforce.app.TodoForceApp
import kotlinx.coroutines.flow.MutableStateFlow

/** 响铃会话状态（供全屏 Activity 感知“已被处理”并自动关闭）。 */
object ReminderSession {
    val active = MutableStateFlow(false)
}

/**
 * 强提醒前台服务：
 *  - USAGE_ALARM 循环渐强音频（默认闹铃声，失败回退 ToneGenerator）
 *  - 持续震动
 *  - 常驻通知 + 全屏 Intent（锁屏直弹）
 *  - 绝不自动停止，只能由“完成 / 稍后 / 紧急退出”终止
 */
class ReminderService : Service() {

    private var player: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private var toneRunnable: Runnable? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var audioManager: AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private var rampStep = 0
    private var currentTitle: String = ""
    private var currentTodoId: String = ""
    private var currentTimeText: String = ""
    private var startedAt: Long = 0L

    private val rampRunnable = object : Runnable {
        override fun run() {
            rampStep++
            val level = (0.25f + rampStep * 0.09f).coerceAtMost(1f)
            try {
                player?.setVolume(level, level)
            } catch (e: IllegalStateException) {
                Log.w("ReminderService", "setVolume failed", e)
            }
            if (rampStep < 9) handler.postDelayed(this, 1200)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ReminderNotifier.ensureChannels(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        ReminderSession.active.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopRinging()
            stopSelf()
            return START_NOT_STICKY
        }
        currentTodoId = intent?.getStringExtra(EXTRA_TODO_ID).orEmpty()
        currentTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "待办提醒" }
        currentTimeText = intent?.getStringExtra(EXTRA_TIME_TEXT).orEmpty()
        val missed = intent?.getBooleanExtra(EXTRA_MISSED, false) ?: false
        if (startedAt == 0L) startedAt = System.currentTimeMillis()

        startForegroundInternal(missed)
        if (player == null && toneGenerator == null) {
            startRinging()
        }
        attemptFullScreen()
        return START_STICKY
    }

    private fun startForegroundInternal(missed: Boolean) {
        val notification = ReminderNotifier.buildRingingNotification(
            context = this,
            todoId = currentTodoId,
            title = currentTitle,
            timeText = currentTimeText.ifBlank { "现在" },
            missed = missed,
        )
        ServiceCompat.startForeground(
            this,
            ReminderNotifier.NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            },
        )
    }

    private fun startRinging() {
        acquireWakeLock()
        playAlarmSound()
        startVibration()
    }

    private fun playAlarmSound() {
        requestAudioFocus()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        try {
            if (uri != null) {
                player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(this@ReminderService, uri)
                    isLooping = true
                    prepare()
                    setVolume(0.25f, 0.25f)
                    start()
                }
            }
        } catch (e: Exception) {
            Log.e("ReminderService", "MediaPlayer failed, fallback to ToneGenerator", e)
            releasePlayer()
        }
        if (player == null) {
            startToneLoop()
        }
        rampStep = 0
        handler.postDelayed(rampRunnable, 1200)
    }

    /** 兜底：设备无闹铃资源时用系统音调间歇鸣响。 */
    private fun startToneLoop() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
            toneGenerator = tone
        } catch (e: Exception) {
            Log.e("ReminderService", "ToneGenerator unavailable", e)
            return
        }
        val runnable = object : Runnable {
            override fun run() {
                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
                handler.postDelayed(this, 1200)
            }
        }
        toneRunnable = runnable
        handler.post(runnable)
    }

    private fun startVibration() {
        val vibratorService = getSystemService<Vibrator>() ?: return
        vibrator = vibratorService
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibratorService.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 700, 300), 0)
                )
            } else {
                @Suppress("DEPRECATION")
                vibratorService.vibrate(longArrayOf(0, 700, 300), 0)
            }
        } catch (e: Exception) {
            Log.e("ReminderService", "vibrate failed", e)
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService<PowerManager>() ?: return
        @Suppress("DEPRECATION")
        val lock = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE,
            "TodoForce:ring",
        )
        lock.setReferenceCounted(false)
        try {
            // 不设超时：响铃必须持续，直到用户显式处理
            lock.acquire()
        } catch (e: Exception) {
            Log.e("ReminderService", "wakeLock acquire failed", e)
        }
        wakeLock = lock
    }

    /** 全屏弹出：锁屏/息屏由 fullScreenIntent 兜底，应用在前台时直接拉起。 */
    private fun attemptFullScreen() {
        try {
            val intent = ReminderActivity.intent(
                this,
                currentTodoId,
                currentTitle,
                currentTimeText,
                false,
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ContextCompat.startActivity(this, intent, null)
        } catch (e: Exception) {
            Log.w("ReminderService", "direct fullscreen launch blocked, rely on FSI", e)
        }
    }

    private fun requestAudioFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .build()
                audioManager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                )
            }
        } catch (e: Exception) {
            Log.w("ReminderService", "audio focus request failed", e)
        }
    }

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        toneRunnable?.let { handler.removeCallbacks(it) }
        releasePlayer()
        toneGenerator?.release()
        toneGenerator = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        ReminderSession.active.value = false
        ReminderNotifier.cancel(this)
    }

    private fun releasePlayer() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }

    override fun onDestroy() {
        stopRinging()
        ReminderSession.active.value = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.todoforce.app.action.START_RINGING"
        const val ACTION_STOP = "com.todoforce.app.action.STOP_RINGING"
        const val EXTRA_TODO_ID = "extra_todo_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TIME_TEXT = "extra_time_text"
        const val EXTRA_MISSED = "extra_missed"

        fun start(context: Context, todoId: String, title: String, timeText: String, missed: Boolean = false) {
            val intent = Intent(context, ReminderService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TODO_ID, todoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TIME_TEXT, timeText)
                putExtra(EXTRA_MISSED, missed)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ReminderService::class.java).apply { action = ACTION_STOP })
        }
    }
}
