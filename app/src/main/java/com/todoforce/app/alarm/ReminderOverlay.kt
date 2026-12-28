package com.todoforce.app.alarm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.todoforce.app.data.model.AckAction

/**
 * H1 悬浮窗兜底层：
 * Android 10+ 后台禁止直接 startActivity，全屏页可能被系统静默拦截。
 * 若重试多次仍不可见，就用 TYPE_APPLICATION_OVERLAY 铺一层「到点提醒」，
 * 保证用户一定能看到并处理（完成 / 稍后 / 打开应用）。
 *
 * 手写 View 而不是 Compose：Service 里没有 LifecycleOwner，ComposeView 需要额外的宿主管家。
 */
object ReminderOverlay {

    private const val TAG = "ReminderOverlay"
    private const val BG = 0xF20E1A1C.toInt()

    private var root: View? = null
    private var windowManager: WindowManager? = null

    /** 是否已获得「显示在其他应用上层」权限。 */
    fun canShow(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = root != null

    fun show(context: Context, todoId: String, title: String, timeText: String): Boolean {
        if (!canShow(context)) return false
        dismiss()
        return try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val layout = buildLayout(context, todoId, title, timeText)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.RGBA_8888,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            wm.addView(layout, params)
            windowManager = wm
            root = layout
            true
        } catch (e: Exception) {
            Log.e(TAG, "overlay addView failed", e)
            false
        }
    }

    fun dismiss() {
        val view = root ?: return
        try {
            windowManager?.removeView(view)
        } catch (e: Exception) {
            Log.w(TAG, "removeView failed", e)
        }
        root = null
        windowManager = null
    }

    private fun buildLayout(context: Context, todoId: String, title: String, timeText: String): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(BG)
        }
        val pad = (context.resources.displayMetrics.density * 28).toInt()
        container.setPadding(pad, pad, pad, pad)

        container.addView(
            TextView(context).apply {
                text = "待办提醒"
                setTextColor(0xFF7FD1C8.toInt())
                textSize = 14f
                gravity = Gravity.CENTER
            }
        )
        container.addView(
            TextView(context).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 26f
                gravity = Gravity.CENTER
                setPadding(0, pad / 3, 0, pad / 6)
            }
        )
        container.addView(
            TextView(context).apply {
                text = timeText.ifBlank { "现在" }
                setTextColor(0xFFB9C6C4.toInt())
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, pad)
            }
        )

        fun button(label: String, bg: Int, onTap: () -> Unit) {
            container.addView(
                Button(context).apply {
                    text = label
                    textSize = 16f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        cornerRadius = pad.toFloat()
                        setColor(bg)
                    }
                    setOnClickListener { onTap() }
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (context.resources.displayMetrics.density * 56).toInt(),
                    )
                    lp.topMargin = pad / 2
                    layoutParams = lp
                }
            )
        }

        button("完成", 0xFF17A398.toInt()) {
            ack(context, todoId, AckAction.COMPLETE)
        }
        button("稍后 10 分钟", 0x33FFFFFF) {
            ack(context, todoId, AckAction.SNOOZE_10M)
        }
        button("打开应用", 0x22FFFFFF) {
            dismiss()
            ReminderLauncher.launch(context, todoId, title, timeText)
        }
        return container
    }

    private fun ack(context: Context, todoId: String, action: AckAction) {
        dismiss()
        context.sendBroadcast(
            Intent(context, ReminderActionReceiver::class.java).apply {
                this.action = ReminderActionReceiver.ACTION_ACK
                putExtra(ReminderActionReceiver.EXTRA_TODO_ID, todoId)
                putExtra(ReminderActionReceiver.EXTRA_ACTION, action.name)
            }
        )
    }
}
