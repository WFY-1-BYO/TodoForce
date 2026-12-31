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
import kotlin.math.max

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

    /** 为待办注册提前 + 到点闹钟，返回新落库的闹钟记录（未来的）。 */
    suspend fun scheduleFor(
        item: TodoItem,
        source: String = AlarmTraceStore.SOURCE_SCHEDULE,
    ): List<ReminderAlarm> {
        cancelScheduled(item.id)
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
    suspend fun cancelScheduled(todoId: String) {
        alarmDao.getByTodo(todoId)
            .filter { it.state == AlarmState.SCHEDULED }
            .forEach { alarm ->
                gateway.cancel(alarm)
                alarmDao.upsert(alarm.copy(state = AlarmState.ACKNOWLEDGED))
            }
    }

    /** 闹钟触发：记录 FIRED。 */
    suspend fun onFired(alarmId: String): ReminderAlarm? {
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
    suspend fun acknowledge(todoId: String, action: AckAction): TodoItem? {
        val now = clock.nowMillis()
        val todo = todoDao.getById(todoId)
        alarmDao.getByTodo(todoId)
            .filter { it.state == AlarmState.FIRED }
            .forEach { alarmDao.upsert(it.copy(state = AlarmState.ACKNOWLEDGED, ackAction = action)) }
        if (todo == null) return null

        return when (action) {
            AckAction.COMPLETE -> {
                cancelScheduled(todoId)
                val completed = todo.copy(
                    status = TodoStatus.COMPLETED,
                    missedRecall = false,
                    snoozeUntil = null,
                    updatedAt = now,
                )
                todoDao.upsert(completed)
                createNextRepeat(completed)
                completed
            }

            // 紧急退出：停止响铃但不算完成，标记为 MISSED（已处理，不再补响）
            AckAction.EMERGENCY_EXIT -> {
                cancelScheduled(todoId)
                val exited = todo.copy(
                    status = TodoStatus.MISSED,
                    missedRecall = false,
                    snoozeUntil = null,
                    updatedAt = now,
                )
                todoDao.upsert(exited)
                exited
            }

            AckAction.SNOOZE_5M -> snooze(todo, 5)
            AckAction.SNOOZE_10M -> snooze(todo, 10)
            AckAction.SNOOZE_30M -> snooze(todo, 30)
            AckAction.SNOOZE_1H -> snooze(todo, 60)
        }
    }

    /** 稍后提醒：落库 + 注册新的精确闹钟。 */
    suspend fun snooze(todo: TodoItem, minutes: Int): TodoItem {
        val now = Instant.ofEpochMilli(clock.nowMillis())
        val until = ReminderPlanner.snoozeUntil(now, minutes)
        cancelScheduled(todo.id)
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
    suspend fun scheduleSnoozeAt(todo: TodoItem, untilMillis: Long) {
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
    suspend fun createNextRepeat(completed: TodoItem): TodoItem? {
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
        scheduleFor(nextItem)
        return nextItem
    }

    /** 重启/启动时重排未来闹钟，返回重排数量。 */
    suspend fun rescheduleAll(
        source: String = AlarmTraceStore.SOURCE_RESCHEDULE,
    ): Int {
        val pending = todoDao.getScheduledPending()
        var count = 0
        pending.forEach { item ->
            val created = scheduleFor(item, source)
            if (created.isNotEmpty()) count++
        }
        todoDao.getSnoozed().forEach { item ->
            val until = item.snoozeUntil ?: return@forEach
            if (until > clock.nowMillis()) {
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
     * @return 需要立刻补弹全屏响铃的待办
     */
    suspend fun scanMissed(): List<TodoItem> {
        val now = Instant.ofEpochMilli(clock.nowMillis())
        val missed = mutableListOf<TodoItem>()
        todoDao.getScheduledPending()
            .filter { it.status == TodoStatus.PENDING }
            .forEach { item ->
                if (ReminderPlanner.isOverdue(item, now, zone)) {
                    val updated = item.copy(
                        status = TodoStatus.MISSED,
                        missedRecall = true,
                        updatedAt = clock.nowMillis(),
                    )
                    todoDao.upsert(updated)
                    alarmDao.getByTodo(item.id)
                        .filter { it.state == AlarmState.SCHEDULED }
                        .forEach { alarmDao.upsert(it.copy(state = AlarmState.MISSED)) }
                    missed += updated
                }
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
        /** 优先级排序权重（高优在前）。 */
        fun priorityWeight(priority: Priority): Int = when (priority) {
            Priority.HIGH -> 0
            Priority.MEDIUM -> 1
            Priority.LOW -> 2
        }
    }
}
