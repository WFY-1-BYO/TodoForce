package com.todoforce.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.todoforce.app.TodoForceApp
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.di.AppContainer
import com.todoforce.app.domain.alarm.ReminderPlanner
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * V2.5 F4a：进程存活时的自愈——动态监听「退出省电模式」与「解锁」，节流 1 分钟触发对账。
 * 注意：Android 8+ 下这两个隐式广播不在豁免清单里，manifest 静态注册收不到，只能进程内动态注册。
 * 进程被杀时由 [ReconcileJobService] 周期对账兜底（F4b）。
 */
object SelfHeal {

    private const val TAG = "SelfHeal"
    private const val THROTTLE_MS = 60_000L

    @Volatile
    private var installed = false

    /** 在 Application.onCreate 调用：注册动态广播并安排周期对账。 */
    fun install(app: TodoForceApp) {
        if (installed) return
        installed = true
        val gate = SelfHealGate(
            throttle = ReconcileThrottle(THROTTLE_MS),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            onReconcile = {
                reconcile(app.container, app, AlarmTraceStore.SOURCE_RESCHEDULE)
            },
        )
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val now = System.currentTimeMillis()
                when (intent.action) {
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                        gate.onPowerSaveModeChanged(power?.isPowerSaveMode != false, now)
                    }
                    Intent.ACTION_USER_PRESENT -> gate.onUserPresent(now)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure { Log.w(TAG, "register self-heal receiver failed", it) }
        ReconcileJobService.schedule(app)
    }

    /**
     * 对账：仅在「有 PENDING 且无 SCHEDULED」时差量重排 + 扫描过期补响。
     * @return true 表示本次执行了重排
     */
    suspend fun reconcile(
        container: AppContainer,
        context: Context?,
        source: String,
    ): Boolean {
        val pending = container.todoDao.getScheduledPending().count { it.status == TodoStatus.PENDING }
        val scheduled = container.alarmDao.allScheduled().size
        if (!ReconcileDecision.shouldReconcile(pending, scheduled)) return false
        val rescheduled = container.coordinator.rescheduleAll(source, differential = true)
        val missed = container.coordinator.scanMissed()
        Log.i(TAG, "reconcile pending=$pending scheduled=$scheduled rescheduled=$rescheduled missed=${missed.size}")
        val first = missed.firstOrNull()
        if (context != null && first != null) {
            val triggerAt = ReminderPlanner.exactInstant(first, ZoneId.systemDefault())?.toEpochMilli() ?: 0L
            AlarmTraceStore.get(context).recordFallbackAsync(
                todoId = first.id,
                title = first.title,
                triggerAt = triggerAt,
                at = System.currentTimeMillis(),
                source = source,
            )
            runCatching {
                ReminderService.start(
                    context = context,
                    todoId = first.id,
                    title = first.title,
                    timeText = first.time ?: "",
                    missed = true,
                    triggerAt = triggerAt.takeIf { it > 0L },
                )
            }.onFailure { Log.e(TAG, "start missed reminder failed", it) }
        }
        return true
    }
}

/** V2.5 F4a：自愈事件闸门——只有真正「退出省电」或解锁等事件才触发，且 1 分钟内只执行一次。 */
class SelfHealGate(
    private val throttle: ReconcileThrottle,
    private val scope: CoroutineScope,
    private val onReconcile: suspend () -> Unit,
) {

    fun onPowerSaveModeChanged(isPowerSaveMode: Boolean, nowMs: Long) {
        if (isPowerSaveMode) return
        trigger(nowMs)
    }

    fun onUserPresent(nowMs: Long) = trigger(nowMs)

    fun onPeriodicTick(nowMs: Long) = trigger(nowMs)

    private fun trigger(nowMs: Long) {
        if (!throttle.shouldRun(nowMs)) return
        scope.launch {
            runCatching { onReconcile() }.onFailure { Log.e("SelfHeal", "reconcile failed", it) }
        }
    }
}
