package com.todoforce.app.data.repository

import com.todoforce.app.data.local.ReminderAlarmDao
import com.todoforce.app.data.local.TodoDao
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.domain.time.AppClock
import kotlinx.coroutines.flow.Flow

/** 待办仓库：页面唯一数据入口，负责落库 + 联动提醒调度。 */
class TodoRepository(
    private val todoDao: TodoDao,
    private val alarmDao: ReminderAlarmDao,
    private val coordinator: ReminderCoordinator,
    private val clock: AppClock,
) {

    fun observeAll(): Flow<List<TodoItem>> = todoDao.observeAll()

    fun observeByDate(date: String): Flow<List<TodoItem>> = todoDao.observeByDate(date)

    fun observeUndated(): Flow<List<TodoItem>> = todoDao.observeUndated()

    fun observeCountdowns(): Flow<List<TodoItem>> = todoDao.observeCountdowns()

    fun observeById(id: String): Flow<TodoItem?> = todoDao.observeById(id)

    suspend fun getById(id: String): TodoItem? = todoDao.getById(id)

    /** 新增/更新后按需注册提醒。 */
    suspend fun save(item: TodoItem): TodoItem {
        val now = clock.nowMillis()
        val normalized = item.copy(
            title = item.title.trim().ifBlank { "未命名任务" },
            updatedAt = now,
            createdAt = if (item.createdAt == 0L) now else item.createdAt,
        )
        todoDao.upsert(normalized)
        if (normalized.status == TodoStatus.PENDING) {
            coordinator.scheduleFor(normalized)
        }
        return normalized
    }

    suspend fun saveAll(items: List<TodoItem>): Int {
        val now = clock.nowMillis()
        val normalized = items.map {
            it.copy(
                title = it.title.trim().ifBlank { "未命名任务" },
                createdAt = if (it.createdAt == 0L) now else it.createdAt,
                updatedAt = now,
            )
        }
        todoDao.upsertAll(normalized)
        normalized.forEach { coordinator.scheduleFor(it) }
        return normalized.size
    }

    suspend fun setStatus(id: String, status: TodoStatus) {
        val now = clock.nowMillis()
        todoDao.updateStatus(
            id = id,
            status = status,
            updatedAt = now,
            completedAt = if (status == TodoStatus.COMPLETED) now else null,
        )
        if (status == TodoStatus.COMPLETED) {
            coordinator.cancelScheduled(id)
        }
    }

    /** 勾选/取消勾选：完成时记录 completedAt，取消时清空并重新注册提醒。 */
    suspend fun toggleCompleted(item: TodoItem) {
        if (item.status == TodoStatus.COMPLETED) {
            val restored = item.copy(
                status = TodoStatus.PENDING,
                completedAt = null,
                updatedAt = clock.nowMillis(),
            )
            todoDao.upsert(restored)
            coordinator.scheduleFor(restored)
        } else {
            val completed = item.copy(
                status = TodoStatus.COMPLETED,
                completedAt = clock.nowMillis(),
                updatedAt = clock.nowMillis(),
            )
            todoDao.upsert(completed)
            coordinator.cancelScheduled(completed.id)
        }
    }

    suspend fun delete(id: String) {
        coordinator.cancelScheduled(id)
        alarmDao.deleteByTodo(id)
        todoDao.deleteById(id)
    }

    suspend fun count(): Int = todoDao.count()

    /** V2.5：设置页「提醒诊断」卡用——已注册（SCHEDULED）闹钟数量 / 最近触发时刻 / 待办数。 */
    suspend fun scheduledAlarmCount(): Int = alarmDao.allScheduled().size

    suspend fun nextScheduledAlarmAt(): Long? = alarmDao.allScheduled().minOfOrNull { it.triggerAt }

    suspend fun pendingScheduledCount(): Int = todoDao.getScheduledPending().size

    /** V2.2：热点同步用，导出全量待办。 */
    suspend fun exportAll(): List<TodoItem> = todoDao.getAll()

    /**
     * V2.2：把对端快照按 id + updatedAt 合并进本机（LWW），并重新注册/取消提醒。
     * 不删除本机独有数据，保证两端最终并集一致。
     */
    suspend fun mergeFromPeer(remote: List<TodoItem>): SyncMergeResult {
        val localById = todoDao.getAll().associateBy { it.id }
        var added = 0
        var updated = 0
        val changed = mutableListOf<TodoItem>()
        remote.forEach { incoming ->
            val existing = localById[incoming.id]
            if (existing == null) {
                added++
                changed += incoming.copy(
                    title = incoming.title.trim().ifBlank { "未命名任务" },
                    createdAt = if (incoming.createdAt == 0L) clock.nowMillis() else incoming.createdAt,
                    updatedAt = if (incoming.updatedAt == 0L) clock.nowMillis() else incoming.updatedAt,
                )
            } else if (incoming.updatedAt > existing.updatedAt) {
                updated++
                changed += incoming.copy(
                    title = incoming.title.trim().ifBlank { "未命名任务" },
                    createdAt = if (incoming.createdAt == 0L) existing.createdAt else incoming.createdAt,
                )
            }
        }
        if (changed.isNotEmpty()) {
            todoDao.upsertAll(changed)
            changed.forEach { item ->
                when (item.status) {
                    TodoStatus.PENDING -> coordinator.scheduleFor(item)
                    TodoStatus.SNOOZED -> {
                        coordinator.cancelScheduled(item.id)
                        val until = item.snoozeUntil
                        if (until != null && until > clock.nowMillis()) {
                            coordinator.scheduleSnoozeAt(item, until)
                        }
                    }
                    else -> coordinator.cancelScheduled(item.id)
                }
            }
        }
        return SyncMergeResult(added = added, updated = updated, total = todoDao.count())
    }
}

/** V2.2：对端合并结果（新增 / 更新 / 合并后总数）。 */
data class SyncMergeResult(val added: Int, val updated: Int, val total: Int)
