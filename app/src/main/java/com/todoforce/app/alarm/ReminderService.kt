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
import com.todoforce.app.domain.alarm.RingRoute
import kotlinx.coroutines.flow.MutableStateFlow

/** 响铃会话状态（供全屏 Activity 感知“已被处理”并自动关闭）。 */
object ReminderSession {
    val active = MutableStateFlow(false)

    /** H1：全屏提醒页是否真的显示在前台；服务据此停止重试拉起。 */
    val visible = MutableStateFlow(false)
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

    /** F8：当前是否有耳机输出（有线 / USB / 蓝牙）。 */
    private var headphones: Boolean = false

    /** 插拔耳机/连接蓝牙时实时切换声音路由。 */
    private val deviceCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) = refreshRoute()

        override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>) = refreshRoute()
    }

    private val rampRunnable = object : Runnable {
        override fun run() {
            rampStep++
            val level = (START_VOLUME + rampStep * 0.1f).coerceAtMost(1f)
            try {
                player?.setVolume(level, level)
            } catch (e: IllegalStateException) {
                Log.w("ReminderService", "setVolume failed", e)
            }
            if (rampStep < 5) handler.postDelayed(this, 800)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ReminderNotifier.ensureChannels(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        headphones = detectHeadphones()
        runCatching { audioManager.registerAudioDeviceCallback(deviceCallback, handler) }
        ReminderSession.active.value = true
    }

    private fun detectHeadphones(): Boolean = runCatching {
        RingRoute.hasHeadphones(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type })
    }.getOrDefault(false)

    /** 路由变化时重建音频输出，保证「连耳机→耳机响、拔耳机→恢复外放」。 */
    private fun refreshRoute() {
        val now = detectHeadphones()
        if (now == headphones) return
        headphones = now
        if (player == null && toneGenerator == null) return
        stopSoundOnly()
        playAlarmSound()
    }

    private fun stopSoundOnly() {
        handler.removeCallbacks(rampRunnable)
        toneRunnable?.let { handler.removeCallbacks(it) }
        toneRunnable = null
        releasePlayer()
        toneGenerator?.release()
        toneGenerator = null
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
        val triggerAt = if (intent?.hasExtra(EXTRA_TRIGGER_AT) == true) {
            intent.getLongExtra(EXTRA_TRIGGER_AT, 0L).takeIf { it > 0L }
        } else {
            null
        }
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
        // V2.5：响铃埋点——在 startForegroundInternal 之前记录，异步写，不阻塞响铃
        AlarmTraceStore.get(this).recordRingStartedAsync(
            todoId = currentTodoId,
            title = currentTitle,
            triggerAt = triggerAt,
            ringStartedAt = System.currentTimeMillis(),
        )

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
        // V2.2：优先播放用户上传的自定义铃声；没有则回退系统默认闹铃
        val custom = RingtoneStore.customFile(this)
        if (custom != null) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(RingRoute.attributes(headphones))
                    // V2.3：戴耳机时强制只从耳机输出，避免耳机+手机外放同时响
                    if (headphones) RingRoute.headphoneDevice(audioManager)?.let { setPreferredDevice(it) }
                    setDataSource(custom.absolutePath)
                    isLooping = true
                    prepare()
                    setVolume(START_VOLUME, START_VOLUME)
                    start()
                }
            } catch (e: Exception) {
                Log.e("ReminderService", "custom ringtone failed, fallback to default", e)
                releasePlayer()
            }
        }
        if (player == null) {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            try {
                if (uri != null) {
                    player = MediaPlayer().apply {
                        setAudioAttributes(RingRoute.attributes(headphones))
                        // V2.3：戴耳机时强制只从耳机输出，避免耳机+手机外放同时响
                        if (headphones) RingRoute.headphoneDevice(audioManager)?.let { setPreferredDevice(it) }
                        setDataSource(this@ReminderService, uri)
                        isLooping = true
                        prepare()
                        setVolume(START_VOLUME, START_VOLUME)
                        start()
                    }
                }
            } catch (e: Exception) {
                Log.e("ReminderService", "MediaPlayer failed, fallback to ToneGenerator", e)
                releasePlayer()
            }
        }
        if (player == null) {
            startToneLoop()
        }
        rampStep = 0
        handler.postDelayed(rampRunnable, 800)
    }

    /** 兜底：设备无闹铃资源时用系统音调间歇鸣响。 */
    private fun startToneLoop() {
        try {
            val tone = ToneGenerator(RingRoute.stream(headphones), 90)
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

    /** 全屏弹出：锁屏/息屏由 fullScreenIntent 兜底，其余场景多次重试拉起，悬浮窗快速兜底。 */
    private var fullScreenAttempt = 0

    /** 重试节奏：0s / 1s / 3s / 8s，覆盖后台启动被拦后系统稍后放行的场景。 */
    private val fullScreenRunnable = object : Runnable {
        override fun run() {
            if (!ReminderSession.active.value) return
            if (ReminderSession.visible.value) {
                ReminderOverlay.dismiss()
                return
            }
            ReminderLauncher.launch(this@ReminderService, currentTodoId, currentTitle, currentTimeText)
            fullScreenAttempt++
            if (fullScreenAttempt == 1) {
                // V2.2：后台 startActivity 被系统静默拦截时，不能等 20 多秒才兜底；
                // 1.5 秒内全屏页还没可见就直接铺悬浮窗（需已授权「显示在其他应用上层」）。
                handler.postDelayed(overlayRunnable, OVERLAY_FALLBACK_DELAY_MS)
            }
            if (fullScreenAttempt < FULL_SCREEN_DELAYS.size) {
                handler.postDelayed(this, FULL_SCREEN_DELAYS[fullScreenAttempt])
            }
        }
    }

    private val overlayRunnable = object : Runnable {
        override fun run() {
            if (!ReminderSession.active.value) return
            if (ReminderSession.visible.value) return
            if (ReminderOverlay.isShowing()) return
            if (ReminderOverlay.canShow(this@ReminderService)) {
                ReminderOverlay.show(
                    this@ReminderService,
                    currentTodoId,
                    currentTitle,
                    currentTimeText.ifBlank { "现在" },
                )
            } else {
                Log.w("ReminderService", "fullscreen blocked and overlay permission missing")
            }
        }
    }

    private fun attemptFullScreen() {
        fullScreenAttempt = 0
        handler.removeCallbacks(fullScreenRunnable)
        handler.removeCallbacks(overlayRunnable)
        handler.post(fullScreenRunnable)
    }

    private fun requestAudioFocus() {
        try {
            val attributes = RingRoute.attributes(headphones)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes)
                    .build()
                audioManager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    RingRoute.stream(headphones),
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                )
            }
        } catch (e: Exception) {
            Log.w("ReminderService", "audio focus request failed", e)
        }
    }

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        ReminderOverlay.dismiss()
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
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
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
        const val EXTRA_TRIGGER_AT = "extra_trigger_at"

        /** H1：全屏页拉起重试节奏（毫秒）。 */
        private val FULL_SCREEN_DELAYS = longArrayOf(0L, 1000L, 3000L, 8000L)

        /** V2.2：后台启动被拦时，多久后改用悬浮窗兜底（毫秒）。 */
        private const val OVERLAY_FALLBACK_DELAY_MS = 1500L

        /** V2.2：起始音量调高，避免渐强听起来像「铃声延迟几秒」。 */
        private const val START_VOLUME = 0.55f

        fun start(
            context: Context,
            todoId: String,
            title: String,
            timeText: String,
            missed: Boolean = false,
            triggerAt: Long? = null,
        ) {
            val intent = Intent(context, ReminderService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TODO_ID, todoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TIME_TEXT, timeText)
                putExtra(EXTRA_MISSED, missed)
                if (triggerAt != null) putExtra(EXTRA_TRIGGER_AT, triggerAt)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ReminderService::class.java).apply { action = ACTION_STOP })
        }
    }
}
