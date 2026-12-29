package com.todoforce.app.alarm

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.todoforce.app.data.model.AckAction
import com.todoforce.app.ui.reminder.ReminderScreen
import com.todoforce.app.ui.reminder.reminderClockLabel
import com.todoforce.app.ui.theme.TodoForceTheme
import kotlinx.coroutines.launch

/**
 * 强提醒全屏 Activity（T3）：
 *  - setShowWhenLocked / setTurnScreenOn + FULL_WAKE_LOCK(ACQUIRE_CAUSES_WAKEUP) 兼容 Android 10 旧 flag
 *  - 隐藏系统栏、常亮、无返回（BackHandler 消费）
 *  - 只有显式操作或紧急退出才结束
 */
class ReminderActivity : ComponentActivity() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureWindow()
        acquireScreenWakeLock()

        val todoId = intent.getStringExtra(EXTRA_TODO_ID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "待办提醒" }
        val timeText = intent.getStringExtra(EXTRA_TIME_TEXT).orEmpty()
        val missed = intent.getBooleanExtra(EXTRA_MISSED, false)

        setContent {
            TodoForceTheme(darkTheme = true) {
                androidx.activity.compose.BackHandler(enabled = true) { /* 禁止返回关闭 */ }
                ReminderScreen(
                    title = title,
                    timeText = timeText,
                    missed = missed,
                    onAction = { action -> handleAction(todoId, action) },
                    nowLabel = reminderClockLabel(),
                )
            }
        }

        // 已被其他入口处理（如通知按钮）时自动关闭；只响应 true→false 的“被处理”，
        // 避免广播先拉起页面、服务还没把 active 置 true 时被误关。
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var wasActive = false
                ReminderSession.active.collect { active ->
                    if (active) {
                        wasActive = true
                    } else if (wasActive) {
                        finish()
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ReminderSession.visible.value = true
        // 全屏页已经可见，收起服务提前铺的悬浮窗兜底层
        ReminderOverlay.dismiss()
    }

    override fun onStop() {
        ReminderSession.visible.value = false
        super.onStop()
    }

    private fun handleAction(todoId: String, action: AckAction) {
        ReminderOverlay.dismiss()
        sendBroadcast(
            Intent(this, ReminderActionReceiver::class.java).apply {
                this.action = ReminderActionReceiver.ACTION_ACK
                putExtra(ReminderActionReceiver.EXTRA_TODO_ID, todoId)
                putExtra(ReminderActionReceiver.EXTRA_ACTION, action.name)
            }
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) finishAndRemoveTask() else finish()
    }

    private fun configureWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        try {
            (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
                ?.requestDismissKeyguard(this, null)
        } catch (_: Exception) {
        }
    }

    private fun acquireScreenWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        @Suppress("DEPRECATION")
        val lock = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE,
            "TodoForce:fullscreen",
        )
        lock.setReferenceCounted(false)
        try {
            lock.acquire(10 * 60 * 1000L)
        } catch (_: Exception) {
        }
        wakeLock = lock
    }

    override fun onDestroy() {
        ReminderSession.visible.value = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TODO_ID = "extra_todo_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TIME_TEXT = "extra_time_text"
        const val EXTRA_MISSED = "extra_missed"

        fun intent(
            context: Context,
            todoId: String,
            title: String,
            timeText: String,
            missed: Boolean,
        ): Intent = Intent(context, ReminderActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TODO_ID, todoId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TIME_TEXT, timeText)
            putExtra(EXTRA_MISSED, missed)
        }
    }
}
