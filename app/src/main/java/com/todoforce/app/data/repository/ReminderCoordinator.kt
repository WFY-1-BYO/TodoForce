package com.todoforce.app.data.repository

import com.todoforce.app.alarm.AlarmTraceStore
import com.todoforce.app.data.local.ReminderAlarmDao
import com.todoforce.app.data.local.TodoDao
import com.todoforce.app.data.model.AckAction
import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.AlarmState
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.data.model.RepeatRuleCodec
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.domain.alarm.AlarmGateway
import com.todoforce.app.domain.alarm.ReminderPlanner
import com.todoforce.app.domain.time.AppClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 提醒编排：负责“待办 → 闹钟记录 → 系统闹钟”的落地，以及响铃后的状态流转。
 * 依赖均为接口/纯逻辑，可在 JVM 单测中用内存数据库 + FakeAlarmGateway 验证。
 */
class ReminderCoordinator(
    private val todoDao: TodoDao,
    private val alarmDao: ReminderAlarmDao,
    private val gateway: AlarmGateway,
    private val clock: AppClock,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {

    /** V2.5 F2：全链路互斥锁——调度、取消、重排、触发、处理、稍后全串行，避免并发覆盖。 */
    private val mutex = Mutex()

    /** 为待办注册提前 + 到点闹钟，返回新落库的闹钟记录（未来的）。 */
    suspend fun scheduleFor(
        item: TodoItem,
        source: String = AlarmTraceStore.SOURCE_SCHEDULE,
    ): List<ReminderAlarm> = mutex.withLock { scheduleForLocked(item, source) }

    private suspend fun scheduleForLocked(
        item: TodoItem,
        source: String,
    ): List<ReminderAlarm> {
        cancelScheduledLocked(item.id)
        val now = Instant.ofEpochMilli(clock.nowMillis())
        val triggers = ReminderPlanner.triggersFor(item, now, zone)
        val created = triggers.map { trigger ->
            ReminderAlarm(
                todoId = item.id,
                triggerAt = trigger.atMillis,
                kind = trigger.kind,
                state = AlarmState.SCHEDULED,
            )
        }
        created.forEach { alarm ->
            alarmDao.upsert(alarm)
            gateway.set(alarm, item.title, source, item.time.orEmpty())
        }
        return created
    }

    /** 取消该待办所有未触发的系统闹钟，并把库中 SCHEDULED 记录置为 ACKNOWLEDGED。 */
    suspend fun cancelScheduled(todoId: String) = mutex.withLock { cancelScheduledLocked(todoId) }

    private suspend fun cancelScheduledLocked(todoId: String) {
        alarmDao.getByTodo(todoId)
            .filter { it.state == AlarmState.SCHEDULED }
            .forEach { alarm ->
                gateway.cancel(alarm)
                alarmDao.upsert(alarm.copy(state = AlarmState.ACKNOWLEDGED))
            }
    }

    /** 闹钟触发：记录 FIRED。 */
    suspend fun onFired(alarmId: String): ReminderAlarm? = mutex.withLock { onFiredLocked(alarmId) }

    private suspend fun onFiredLocked(alarmId: String): ReminderAlarm? {
        val alarm = alarmDao.getById(alarmId) ?: return null
        val fired = alarm.copy(state = AlarmState.FIRED, firedAt = clock.nowMillis())
        alarmDao.upsert(fired)
        // 一次性闹钟触发后不再需要系统侧 PendingIntent，取消以保证状态与系统一致
        gateway.cancel(fired)
        val todo = todoDao.getById(alarm.todoId)
        if (todo != null && todo.status == TodoStatus.SNOOZED) {
            todoDao.upsert(todo.copy(status = TodoStatus.PENDING, updatedAt = clock.nowMillis()))
        }
        return fired
    }

    /**
     * 用户显式处理提醒（完成 / 稍后5分钟 / 稍后1小时 / 紧急退出）。
     * @return 处理后的待办（可能为 null，例如待办已被删除）
     */
    suspend fun acknowledge(todoId: String, action: AckAction): TodoItem? =
        mutex.withLock { acknowledgeLocked(todoId, action) }

    private suspend fun acknowledgeLocked(todoId: String, action: AckAction): TodoItem? {
        val now = clock.nowMillis()
        val todo = todoDao.getById(todoId)
        alarmDao.getByTodo(todoId)
            .filter { it.state == AlarmState.FIRED }
            .forEach { alarmDao.upsert(it.copy(state = AlarmState.ACKNOWLEDGED, ackAction = action)) }
        if (todo == null) return null

        return when (action) {
            AckAction.COMPLETE -> {
                cancelScheduledLocked(todoId)
                val completed = todo.copy(
                    status = TodoStatus.COMPLETED,
                    missedRecall = false,
                    snoozeUntil = null,
                    updatedAt = now,
                )
                todoDao.upsert(completed)
                createNextRepeatLocked(completed)
                completed
            }

            // 紧急退出：停止响铃但不算完成，标记为 MISSED（已处理，不再补响）
            AckAction.EMERGENCY_EXIT -> {
                cancelScheduledLocked(todoId)
                val exited = todo.copy(
                    status = TodoStatus.MISSED,
                    missedRecall = false,
                    snoozeUntil = null,
                    updatedAt = now,
                )
                todoDao.upsert(exited)
                exited
            }

            AckAction.SNOOZE_5M -> snoozeLocked(todo, 5)
            AckAction.SNOOZE_10M -> snoozeLocked(todo, 10)
            AckAction.SNOOZE_30M -> snoozeLocked(todo, 30)
            AckAction.SNOOZE_1H -> snoozeLocked(todo, 60)
        }
    }

    /** 稍后提醒：落库 + 注册新的精确闹钟。 */
    suspend fun snooze(todo: TodoItem, minutes: Int): TodoItem = mutex.withLock { snoozeLocked(todo, minutes) }

    private suspend fun snoozeLocked(todo: TodoItem, minutes: Int): TodoItem {
        val now = Instant.ofEpochMilli(clock.nowMillis())
        val until = ReminderPlanner.snoozeUntil(now, minutes)
        cancelScheduledLocked(todo.id)
        val snoozed = todo.copy(
            status = TodoStatus.SNOOZED,
            snoozeUntil = until.toEpochMilli(),
            updatedAt = clock.nowMillis(),
        )
        todoDao.upsert(snoozed)
        val alarm = ReminderAlarm(
            todoId = todo.id,
            triggerAt = until.toEpochMilli(),
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        alarmDao.upsert(alarm)
        gateway.set(alarm, todo.title, AlarmTraceStore.SOURCE_SCHEDULE, todo.time.orEmpty())
        return snoozed
    }

    /** V2.2：按指定的 snoozeUntil 时间戳重挂稍后闹钟（同步合并后用）。 */
    suspend fun scheduleSnoozeAt(todo: TodoItem, untilMillis: Long) = mutex.withLock {
        scheduleSnoozeAtLocked(todo, untilMillis)
    }

    private suspend fun scheduleSnoozeAtLocked(todo: TodoItem, untilMillis: Long) {
        val alarm = ReminderAlarm(
            todoId = todo.id,
            triggerAt = untilMillis,
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        alarmDao.upsert(alarm)
        gateway.set(alarm, todo.title, AlarmTraceStore.SOURCE_SCHEDULE, todo.time.orEmpty())
    }

    /** 重复任务完成后生成下一周期实例（P3 能力，MVP 已可用；H3 起支持自定义重复）。 */
    suspend fun createNextRepeat(completed: TodoItem): TodoItem? =
        mutex.withLock { createNextRepeatLocked(completed) }

    private suspend fun createNextRepeatLocked(completed: TodoItem): TodoItem? {
        if (completed.repeatType == RepeatType.NONE) return null
        val after = Instant.ofEpochMilli(clock.nowMillis())
        val next = ReminderPlanner.nextOccurrence(completed, after, zone) ?: return null
        val nextDate = next.atZone(zone).toLocalDate()
        val nextItem = completed.copy(
            id = java.util.UUID.randomUUID().toString(),
            date = ReminderPlanner.formatDate(nextDate),
            status = TodoStatus.PENDING,
            snoozeUntil = null,
            missedRecall = false,
            createdAt = clock.nowMillis(),
            updatedAt = clock.nowMillis(),
        )
        todoDao.upsert(nextItem)
        scheduleForLocked(nextItem, AlarmTraceStore.SOURCE_SCHEDULE)
        return nextItem
    }

    /**
     * 重启/启动时重排未来闹钟，返回重排数量。
     * @param differential V2.5 F2：差量模式——已存在且匹配的 SCHEDULED 闹钟不取消不重设；
     *   仅补齐缺失、取消过期残留；`triggerAt` 落在触发窗口（now ± 2s）内的不碰，交给 AlarmReceiver / scanMissed。
     *   默认 false 保持「系统闹钟丢失后全部重新注册」的兜底语义（开机 / 启动时用）。
     */
    suspend fun rescheduleAll(
        source: String = AlarmTraceStore.SOURCE_RESCHEDULE,
        differential: Boolean = false,
    ): Int = mutex.withLock { rescheduleAllLocked(source, differential) }

    private suspend fun rescheduleAllLocked(source: String, differential: Boolean): Int {
        val nowMs = clock.nowMillis()
        val now = Instant.ofEpochMilli(nowMs)
        var count = 0

        todoDao.getScheduledPending().forEach { item ->
            val existing = alarmDao.getByTodo(item.id).filter { it.state == AlarmState.SCHEDULED }
            val triggers = ReminderPlanner.triggersFor(item, now, zone)
            // 触发窗口内（约 2s）的触发点不重设也不取消，避免打断正在触发的闹钟
            val desired = triggers.filter { it.atMillis > nowMs + NEAR_TRIGGER_WINDOW_MS }
            val desiredKeys = desired.map { it.kind to it.atMillis }.toSet()

            val keepExisting = existing.filter { alarm ->
                if (differential) {
                    (alarm.kind to alarm.triggerAt) in desiredKeys ||
                        alarm.triggerAt in (nowMs - NEAR_TRIGGER_WINDOW_MS)..(nowMs + NEAR_TRIGGER_WINDOW_MS)
                } else {
                    // 全量模式也保护正在触发的闹钟，其余全部取消重设
                    alarm.triggerAt in (nowMs - NEAR_TRIGGER_WINDOW_MS)..(nowMs + NEAR_TRIGGER_WINDOW_MS)
                }
            }
            val keepKeys = keepExisting.map { it.kind to it.triggerAt }.toSet()
            // 取消不再需要的 SCHEDULED（差量模式下已匹配的保留）
            existing.filter { it !in keepExisting }.forEach { alarm ->
                gateway.cancel(alarm)
                alarmDao.upsert(alarm.copy(state = AlarmState.ACKNOWLEDGED))
            }
            // 补齐缺失的未来触发点
            var touched = keepExisting.isNotEmpty()
            desired.forEach { trigger ->
                if ((trigger.kind to trigger.atMillis) in keepKeys) return@forEach
                val alarm = ReminderAlarm(
                    todoId = item.id,
                    triggerAt = trigger.atMillis,
                    kind = trigger.kind,
                    state = AlarmState.SCHEDULED,
                )
                alarmDao.upsert(alarm)
                gateway.set(alarm, item.title, source, item.time.orEmpty())
                touched = true
            }
            if (touched) count++
        }

        todoDao.getSnoozed().forEach { item ->
            val until = item.snoozeUntil ?: return@forEach
            if (until > nowMs) {
                val existing = alarmDao.getByTodo(item.id)
                    .filter { it.state == AlarmState.SCHEDULED && it.kind == AlarmKind.EXACT && it.triggerAt == until }
                if (existing.isNotEmpty() && differential) {
                    count++
                    return@forEach
                }
                existing.forEach { alarm ->
                    gateway.cancel(alarm)
                    alarmDao.upsert(alarm.copy(state = AlarmState.ACKNOWLEDGED))
                }
                val alarm = ReminderAlarm(
                    todoId = item.id,
                    triggerAt = until,
                    kind = AlarmKind.EXACT,
                    state = AlarmState.SCHEDULED,
                )
                alarmDao.upsert(alarm)
                gateway.set(alarm, item.title, source, item.time.orEmpty())
                count++
            }
        }
        return count
    }

    /**
     * 扫描过期未处理的待办 → 标记 MISSED（错过补响）。
     * V2.5 F3：只有「真丢失」才补——系统闹钟记录仍处于触发窗口（刚触发/马上触发）时不重复补响；
     * 早已过期仍是 SCHEDULED 的说明系统侧已丢，按丢失处理。
     * @return 需要立刻补弹全屏响铃的待办
     */
    suspend fun scanMissed(): List<TodoItem> = mutex.withLock { scanMissedLocked() }

    private suspend fun scanMissedLocked(): List<TodoItem> {
        val nowMs = clock.nowMillis()
        val now = Instant.ofEpochMilli(nowMs)
        val missed = mutableListOf<TodoItem>()
        todoDao.getScheduledPending()
            .filter { it.status == TodoStatus.PENDING }
            .forEach { item ->
                if (!ReminderPlanner.isOverdue(item, now, zone)) return@forEach
                val firingNow = alarmDao.getByTodo(item.id)
                    .filter { it.state == AlarmState.SCHEDULED }
                    .any { it.triggerAt in (nowMs - NEAR_TRIGGER_WINDOW_MS)..(nowMs + NEAR_TRIGGER_WINDOW_MS) }
                if (firingNow) return@forEach
                val updated = item.copy(
                    status = TodoStatus.MISSED,
                    missedRecall = true,
                    updatedAt = nowMs,
                )
                todoDao.upsert(updated)
                alarmDao.getByTodo(item.id)
                    .filter { it.state == AlarmState.SCHEDULED }
                    .forEach { alarmDao.upsert(it.copy(state = AlarmState.MISSED)) }
                missed += updated
            }
        return missed
    }

    /** 未来 N 天内的提醒数量（设置页/自检展示用）。 */
    suspend fun upcomingCount(days: Int = 7): Int {
        val now = clock.nowMillis()
        val limit = now + days * 24L * 60 * 60 * 1000
        return alarmDao.allScheduled().count { it.triggerAt in now..limit }
    }

    companion object {
        /** V2.5 F2/F3：触发窗口（毫秒）——该窗口内的闹钟视为正在触发，不取消不重设也不重复补响。 */
        const val NEAR_TRIGGER_WINDOW_MS = 2_000L

        /** 优先级排序权重（高优在前）。 */
        fun priorityWeight(priority: Priority): Int = when (priority) {
            Priority.HIGH -> 0
            Priority.MEDIUM -> 1
            Priority.LOW -> 2
        }
    }
}
