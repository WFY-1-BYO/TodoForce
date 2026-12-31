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
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.alarm.AlarmGateway
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * V2.5 F2：rescheduleAll 差量重排（不取消已存在的 SCHEDULED 闹钟、贴近触发点跳过）
 * 以及全链路互斥（不会并发覆盖正在进行的触发处理）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderCoordinatorRescheduleTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val startMillis: Long =
        LocalDateTime.parse("2026-12-26T09:00").atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()

    private class MutableClock(var now: Long) : AppClock {
        override fun nowMillis(): Long = now
    }

    private lateinit var db: AppDatabase
    private lateinit var gateway: FakeAlarmGateway
    private lateinit var clock: MutableClock
    private lateinit var coordinator: ReminderCoordinator
    private lateinit var repo: TodoRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        gateway = FakeAlarmGateway()
        clock = MutableClock(startMillis)
        coordinator = ReminderCoordinator(db.todoDao(), db.reminderAlarmDao(), gateway, clock, zone)
        repo = TodoRepository(db.todoDao(), db.reminderAlarmDao(), coordinator, clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun todo(
        title: String = "交作业",
        date: String? = "2026-12-27",
        time: String? = "23:59",
        offset: Int = 0,
    ) = TodoItem(
        title = title,
        category = TodoCategory.REMINDER,
        date = date,
        time = time,
        priority = Priority.HIGH,
        reminderOffsetMinutes = offset,
    )

    @Test
    fun `differential reschedule keeps existing scheduled alarms without cancelling`() = runBlocking {
        val saved = repo.save(todo())
        assertEquals(1, gateway.scheduled.size)
        gateway.cancelled.clear()

        val count = coordinator.rescheduleAll(differential = true)

        assertEquals(1, count)
        assertTrue("已存在的未来闹钟不应被取消", gateway.cancelled.isEmpty())
        assertEquals(1, gateway.scheduled.size)
        val active = db.reminderAlarmDao().getByTodo(saved.id).filter { it.state == AlarmState.SCHEDULED }
        assertEquals(1, active.size)
    }

    @Test
    fun `differential reschedule creates missing alarms for pending todos`() = runBlocking {
        val item = todo()
        db.todoDao().upsert(item)
        assertTrue(gateway.scheduled.isEmpty())

        val count = coordinator.rescheduleAll(differential = true)

        assertEquals(1, count)
        assertEquals(1, gateway.scheduled.size)
        assertEquals(AlarmKind.EXACT, gateway.scheduled.values.first().kind)
    }

    @Test
    fun `differential reschedule skips alarms within two seconds of trigger`() = runBlocking {
        val exact = LocalDateTime.parse("2026-12-26T09:00:01").atZone(zone).toInstant().toEpochMilli()
        clock.now = exact - 1_000L
        val item = todo(date = "2026-12-26", time = "09:00:01")
        db.todoDao().upsert(item)

        val count = coordinator.rescheduleAll(differential = true)

        assertEquals(0, count)
        assertTrue("贴近触发点的闹钟不重设", gateway.scheduled.isEmpty())
        assertTrue(gateway.cancelled.isEmpty())
    }

    @Test
    fun `differential reschedule keeps near-trigger scheduled alarm untouched`() = runBlocking {
        val exact = LocalDateTime.parse("2026-12-26T09:00:01").atZone(zone).toInstant().toEpochMilli()
        clock.now = exact - 500L
        val item = todo(date = "2026-12-26", time = "09:00:01")
        db.todoDao().upsert(item)
        val near = ReminderAlarm(
            todoId = item.id,
            triggerAt = exact,
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        db.reminderAlarmDao().upsert(near)
        gateway.scheduled[near.id] = near

        coordinator.rescheduleAll(differential = true)

        assertTrue("临近触发的闹钟不能被取消", gateway.cancelled.isEmpty())
        assertEquals(1, gateway.scheduled.size)
        assertTrue(near.id in gateway.scheduled)
    }

    @Test
    fun `differential reschedule cancels stale alarm and registers new one`() = runBlocking {
        val item = todo(date = "2026-12-28", time = "08:00")
        db.todoDao().upsert(item)
        // 库里残留一条旧时间（12-27 20:00）的 SCHEDULED 闹钟
        val old = ReminderAlarm(
            todoId = item.id,
            triggerAt = LocalDateTime.parse("2026-12-27T20:00").atZone(zone).toInstant().toEpochMilli(),
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        db.reminderAlarmDao().upsert(old)
        gateway.scheduled[old.id] = old

        val count = coordinator.rescheduleAll(differential = true)

        assertEquals(1, count)
        assertTrue("过期时间的旧闹钟应被取消", old.id in gateway.cancelled)
        assertEquals(1, gateway.scheduled.size)
        val remaining = db.reminderAlarmDao().getByTodo(item.id).filter { it.state == AlarmState.SCHEDULED }
        assertEquals(1, remaining.size)
        assertEquals(
            LocalDateTime.parse("2026-12-28T08:00").atZone(zone).toInstant().toEpochMilli(),
            remaining[0].triggerAt,
        )
    }

    @Test
    fun `default reschedule still re-registers all future alarms after system clear`() = runBlocking {
        repo.save(todo(offset = 30))
        repo.save(todo(title = "全天", time = null))
        gateway.scheduled.clear()

        val count = coordinator.rescheduleAll()

        assertEquals(1, count)
        assertEquals(2, gateway.scheduled.size)
    }

    /** 带闸门的网关：set 时阻塞，用于验证并发场景下互斥是否生效。 */
    private class GatedGateway(private val order: MutableList<String>, private val gate: CountDownLatch) : AlarmGateway {
        override fun set(alarm: ReminderAlarm, title: String) {
            order += "set:start"
            gate.await(3, TimeUnit.SECONDS)
            order += "set:done"
        }

        override fun cancel(alarm: ReminderAlarm) {
            order += "cancel"
        }
    }

    @Test
    fun `concurrent trigger handling waits for reschedule to finish`() = runBlocking {
        // 待办 A：缺少闹钟记录，差量重排会在 gateway.set 处被闸门阻塞
        val itemA = todo(title = "缺闹钟", date = "2026-12-27", time = "23:59")
        db.todoDao().upsert(itemA)
        // 待办 B：已有 SCHEDULED 闹钟，稍后并发触发 onFired
        val itemB = todo(title = "正在响", date = "2026-12-27", time = "23:58")
        db.todoDao().upsert(itemB)
        val alarmB = ReminderAlarm(
            todoId = itemB.id,
            triggerAt = LocalDateTime.parse("2026-12-27T23:58").atZone(zone).toInstant().toEpochMilli(),
            kind = AlarmKind.EXACT,
            state = AlarmState.SCHEDULED,
        )
        db.reminderAlarmDao().upsert(alarmB)

        val order = mutableListOf<String>()
        val gate = CountDownLatch(1)
        val gated = ReminderCoordinator(db.todoDao(), db.reminderAlarmDao(), GatedGateway(order, gate), clock, zone)

        val reschedule = async(Dispatchers.IO) { gated.rescheduleAll(differential = true) }
        val deadline = System.currentTimeMillis() + 3_000L
        while ("set:start" !in order && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
        }
        assertTrue("set:start" in order)

        val fired = async(Dispatchers.IO) { gated.onFired(alarmB.id) }
        Thread.sleep(200L)
        assertTrue("互斥下 onFired 不应在重排完成前取消闹钟", "cancel" !in order)

        gate.countDown()
        withTimeout(3_000L) { reschedule.await() }
        withTimeout(3_000L) { fired.await() }

        assertTrue("set:done" in order)
        assertTrue(order.indexOf("cancel") > order.indexOf("set:done"))
        val stored = db.reminderAlarmDao().getById(alarmB.id)
        assertEquals(AlarmState.FIRED, stored?.state)
    }
}
