package com.todoforce.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.AlarmState
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.domain.alarm.ReminderPlanner
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * V2.5 F3：scanMissed 边界与「真丢失」判定。
 * - now == exact 不算过期（严格早于才过期）。
 * - 系统闹钟仍处于触发窗口（SCHEDULED 且刚触发/马上触发）时不再重复补响。
 * - 真丢失（无 SCHEDULED 或 SCHEDULED 早已过期未触发）才判 MISSED 并返回补响。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScanMissedTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val exactMillis: Long =
        LocalDateTime.parse("2026-12-26T13:44").atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()

    private class MutableClock(var now: Long) : AppClock {
        override fun nowMillis(): Long = now
    }

    private lateinit var db: AppDatabase
    private lateinit var gateway: FakeAlarmGateway
    private lateinit var clock: MutableClock
    private lateinit var coordinator: ReminderCoordinator

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        gateway = FakeAlarmGateway()
        clock = MutableClock(exactMillis)
        coordinator = ReminderCoordinator(db.todoDao(), db.reminderAlarmDao(), gateway, clock, zone)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun todo() = TodoItem(
        title = "交作业",
        category = TodoCategory.REMINDER,
        date = "2026-12-26",
        time = "13:44",
        priority = Priority.HIGH,
    )

    @Test
    fun `now equal to exact is not overdue`() {
        val item = todo()
        val now = Instant.ofEpochMilli(exactMillis)
        assertFalse(ReminderPlanner.isOverdue(item, now, zone))
        assertFalse(ReminderPlanner.isOverdue(item, now.minusMillis(1), zone))
        assertTrue(ReminderPlanner.isOverdue(item, now.plusMillis(1), zone))
    }

    @Test
    fun `now equal to exact is not marked missed by scan`() = runBlocking {
        val item = todo()
        db.todoDao().upsert(item)
        clock.now = exactMillis

        val missed = coordinator.scanMissed()

        assertTrue(missed.isEmpty())
        assertEquals(TodoStatus.PENDING, db.todoDao().getById(item.id)?.status)
    }

    @Test
    fun `pending todo with scheduled alarm just firing is not marked missed`() = runBlocking {
        val item = todo()
        db.todoDao().upsert(item)
        val alarm = ReminderAlarm(
            todoId = item.id,
            triggerAt = exactMillis,
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        db.reminderAlarmDao().upsert(alarm)
        clock.now = exactMillis + 500L

        val missed = coordinator.scanMissed()

        assertTrue("系统闹钟还在触发窗口，不应重复补响", missed.isEmpty())
        assertEquals(TodoStatus.PENDING, db.todoDao().getById(item.id)?.status)
        assertEquals(AlarmState.SCHEDULED, db.reminderAlarmDao().getById(alarm.id)?.state)
    }

    @Test
    fun `pending todo without scheduled alarm is truly missed`() = runBlocking {
        val item = todo()
        db.todoDao().upsert(item)
        clock.now = exactMillis + 60_000L

        val missed = coordinator.scanMissed()

        assertEquals(1, missed.size)
        assertEquals(item.id, missed[0].id)
        assertTrue(missed[0].missedRecall)
        assertEquals(TodoStatus.MISSED, db.todoDao().getById(item.id)?.status)
    }

    @Test
    fun `stale scheduled alarm far past trigger is treated as lost`() = runBlocking {
        val item = todo()
        db.todoDao().upsert(item)
        val alarm = ReminderAlarm(
            todoId = item.id,
            triggerAt = exactMillis,
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        db.reminderAlarmDao().upsert(alarm)
        clock.now = exactMillis + 60_000L

        val missed = coordinator.scanMissed()

        assertEquals(1, missed.size)
        assertEquals(TodoStatus.MISSED, db.todoDao().getById(item.id)?.status)
        assertEquals(AlarmState.MISSED, db.reminderAlarmDao().getById(alarm.id)?.state)
    }
}
