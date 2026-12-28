package com.todoforce.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.todoforce.app.MainActivity
import com.todoforce.app.R
import com.todoforce.app.TodoForceApp
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.domain.alarm.ReminderPlanner
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * N3：今日待办桌面小组件（RemoteViews，无新增依赖）。
 *  - 展示今日未完成待办最多 5 条 + 今日完成数 + 最近倒数日
 *  - 点标题进 App，点勾选框走广播直接完成并刷新
 */
class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = loadSnapshot(context)
                appWidgetIds.forEach { id ->
                    appWidgetManager.updateAppWidget(id, buildViews(context, snapshot))
                }
            } catch (e: Exception) {
                Log.e(TAG, "widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TOGGLE) return
        val todoId = intent.getStringExtra(EXTRA_TODO_ID).orEmpty()
        if (todoId.isBlank()) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = (context.applicationContext as TodoForceApp).container.todoRepository
                repo.getById(todoId)?.let { repo.toggleCompleted(it) }
                refreshNow(context)
            } catch (e: Exception) {
                Log.e(TAG, "widget toggle failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun loadSnapshot(context: Context): WidgetData.Snapshot {
        val repo = (context.applicationContext as TodoForceApp).container.todoRepository
        val today = LocalDate.now()
        val todayItems = repo.observeByDate(today.toString()).first()
        val countdowns = repo.observeCountdowns().first()
        return WidgetData.snapshot(todayItems, countdowns, today)
    }

    private fun buildViews(context: Context, snapshot: WidgetData.Snapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today)
        views.removeAllViews(R.id.widget_rows)
        views.setTextViewText(R.id.widget_count, snapshot.countText)
        views.setViewVisibility(
            R.id.widget_empty,
            if (snapshot.pending.isEmpty()) View.VISIBLE else View.GONE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, 9000))
        views.setOnClickPendingIntent(R.id.widget_empty, openAppIntent(context, 9001))

        snapshot.pending.forEachIndexed { index, item ->
            views.addView(R.id.widget_rows, rowViews(context, item, index))
        }

        val countdown = snapshot.countdown
        val days = snapshot.countdownDays
        if (countdown != null && days != null) {
            views.setViewVisibility(R.id.widget_countdown, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_countdown,
                if (days == 0L) "就是今天：${countdown.title}" else "距离「${countdown.title}」还有 $days 天",
            )
        } else {
            views.setViewVisibility(R.id.widget_countdown, View.GONE)
        }
        return views
    }

    private fun rowViews(context: Context, item: TodoItem, index: Int): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_row)
        row.setTextViewText(R.id.row_time, item.time ?: "全天")
        row.setTextViewText(R.id.row_title, item.title)
        row.setOnClickPendingIntent(R.id.row_title, openAppIntent(context, 9100 + index))
        row.setOnClickPendingIntent(R.id.row_check, toggleIntent(context, item.id, index))
        return row
    }

    private fun openAppIntent(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun toggleIntent(context: Context, todoId: String, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            (todoId.hashCode() and 0x0FFFFFFF) + index,
            Intent(context, TodayWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE
                putExtra(EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private suspend fun refreshNow(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val views = buildViews(context, loadSnapshot(context))
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    companion object {
        private const val TAG = "TodayWidget"
        const val ACTION_TOGGLE = "com.todoforce.app.action.WIDGET_TOGGLE"
        const val EXTRA_TODO_ID = "extra_todo_id"

        /** 数据变化后请求刷新（异步，调用方无需等待）。 */
        fun requestRefresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching {
                    val appContext = context.applicationContext
                    val repo = (appContext as TodoForceApp).container.todoRepository
                    val today = LocalDate.now()
                    val snapshot = WidgetData.snapshot(
                        repo.observeByDate(today.toString()).first(),
                        repo.observeCountdowns().first(),
                        today,
                    )
                    val provider = TodayWidgetProvider()
                    val views = provider.buildViews(appContext, snapshot)
                    ids.forEach { manager.updateAppWidget(it, views) }
                }.onFailure { Log.e(TAG, "requestRefresh failed", it) }
            }
        }
    }
}
