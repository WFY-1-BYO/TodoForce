package com.todoforce.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.AlarmState
import com.todoforce.app.data.model.FocusSession
import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    @Query("SELECT * FROM todo_items ORDER BY (date IS NULL), date ASC, (time IS NULL), time ASC, createdAt ASC")
    fun observeAll(): Flow<List<TodoItem>>

    @Query("SELECT * FROM todo_items WHERE date = :date ORDER BY (time IS NULL), time ASC, createdAt ASC")
    fun observeByDate(date: String): Flow<List<TodoItem>>

    @Query("SELECT * FROM todo_items WHERE date IS NULL ORDER BY createdAt ASC")
    fun observeUndated(): Flow<List<TodoItem>>

    @Query(
        "SELECT * FROM todo_items WHERE category IN ('COUNTDOWN','BIRTHDAY','ANNIVERSARY') AND date IS NOT NULL " +
            "ORDER BY date ASC"
    )
    fun observeCountdowns(): Flow<List<TodoItem>>

    @Query("SELECT * FROM todo_items WHERE id = :id")
    fun observeById(id: String): Flow<TodoItem?>

    @Query("SELECT * FROM todo_items WHERE id = :id")
    suspend fun getById(id: String): TodoItem?

    @Query("SELECT * FROM todo_items")
    suspend fun getAll(): List<TodoItem>

    @Query("SELECT * FROM todo_items WHERE status = 'PENDING' AND date IS NOT NULL AND time IS NOT NULL")
    suspend fun getScheduledPending(): List<TodoItem>

    @Query("SELECT * FROM todo_items WHERE status IN ('PENDING','SNOOZED') AND snoozeUntil IS NOT NULL")
    suspend fun getSnoozed(): List<TodoItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TodoItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TodoItem>)

    @Update
    suspend fun update(item: TodoItem)

    @Query("DELETE FROM todo_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE todo_items SET status = :status, completedAt = :completedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: TodoStatus, updatedAt: Long, completedAt: Long?)

    @Query("SELECT COUNT(*) FROM todo_items")
    suspend fun count(): Int
}

@Dao
interface ReminderAlarmDao {

    @Query("SELECT * FROM reminder_alarms WHERE todoId = :todoId ORDER BY triggerAt ASC")
    suspend fun getByTodo(todoId: String): List<ReminderAlarm>

    @Query("SELECT * FROM reminder_alarms WHERE todoId = :todoId AND kind = :kind ORDER BY triggerAt DESC LIMIT 1")
    suspend fun latestOf(todoId: String, kind: AlarmKind): ReminderAlarm?

    @Query("SELECT * FROM reminder_alarms WHERE state = 'SCHEDULED' AND triggerAt <= :now ORDER BY triggerAt ASC")
    suspend fun overdue(now: Long): List<ReminderAlarm>

    @Query("SELECT * FROM reminder_alarms WHERE state = 'SCHEDULED' ORDER BY triggerAt ASC")
    suspend fun allScheduled(): List<ReminderAlarm>

    @Query("SELECT * FROM reminder_alarms WHERE id = :id")
    suspend fun getById(id: String): ReminderAlarm?

    @Query("SELECT * FROM reminder_alarms WHERE todoId = :todoId AND triggerAt = :triggerAt AND kind = :kind LIMIT 1")
    suspend fun find(todoId: String, triggerAt: Long, kind: AlarmKind): ReminderAlarm?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alarm: ReminderAlarm)

    @Query("UPDATE reminder_alarms SET state = :state WHERE todoId = :todoId AND state = 'SCHEDULED'")
    suspend fun markTodoAlarms(todoId: String, state: AlarmState)

    @Query("DELETE FROM reminder_alarms WHERE todoId = :todoId")
    suspend fun deleteByTodo(todoId: String)

    @Query("SELECT COUNT(*) FROM reminder_alarms")
    suspend fun count(): Int
}

@Dao
interface FocusSessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: FocusSession)

    @Query("SELECT * FROM focus_sessions WHERE id = :id")
    suspend fun getById(id: String): FocusSession?

    @Query("SELECT * FROM focus_sessions ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<FocusSession>>

    @Query("SELECT * FROM focus_sessions ORDER BY startedAt DESC LIMIT 1")
    suspend fun latest(): FocusSession?

    @Query("SELECT COUNT(*) FROM focus_sessions WHERE state = 'FINISHED'")
    suspend fun finishedCount(): Int
}
