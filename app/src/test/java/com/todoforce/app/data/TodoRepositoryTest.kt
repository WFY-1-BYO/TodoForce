package com.todoforce.app.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.model.AckAction
import com.todoforce.app.data.model.AlarmKind
import com.todoforce.app.data.model.AlarmState
import com.todoforce.app.data.model.FocusState
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.model.TodoCategory
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.model.TodoStatus
import com.todoforce.app.data.repository.FocusRepository
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T2 数据层 + T3 状态流转单测（Robolectric + 内存 Room）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TodoRepositoryTest {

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
    private lateinit var focusRepo: FocusRepository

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
        focusRepo = FocusRepository(db.focusSessionDao(), clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun todo(
        title: String = "交物理作业",
        date: String? = "2026-12-27",
        time: String? = "23:59",
        offset: Int = 0,
        repeat: RepeatType = RepeatType.NONE,
        category: TodoCategory = TodoCategory.REMINDER,
        status: TodoStatus = TodoStatus.PENDING,
    ) = TodoItem(
        title = title,
        category = category,
        date = date,
        time = time,
        priority = Priority.HIGH,
        repeatType = repeat,
        reminderOffsetMinutes = offset,
        status = status,
    )

    @Test
    fun `merge from peer adds new updates newer and keeps local only`() = runBlocking {
        val local = repo.save(todo(title = "本机独有", date = "2026-12-27", time = "10:00"))
        val shared = repo.save(todo(title = "旧标题", date = "2026-12-28", time = "09:00"))
        val remoteNew = TodoItem(
            id = "remote-new",
            title = "对端新增",
            date = "2026-12-29",
            time = "11:00",
            updatedAt = 5000L,
        )
        val remoteNewer = shared.copy(
            title = "对端更新后的标题",
            updatedAt = clock.nowMillis() + 1000,
        )
        val remoteOlder = local.copy(title = "过期的旧标题", updatedAt = 1L)

        val result = repo.mergeFromPeer(listOf(remoteNew, remoteNewer, remoteOlder))

        assertEquals(1, result.added)
        assertEquals(1, result.updated)
        assertEquals(3, result.total)
        assertEquals("对端新增", repo.getById("remote-new")?.title)
        assertEquals("对端更新后的标题", repo.getById(shared.id)?.title)
        // 本机独有数据不被删除，且更旧的对端版本不会覆盖本机
        assertEquals("本机独有", repo.getById(local.id)?.title)
        // 合并后的新任务会注册闹钟
        assertTrue(db.reminderAlarmDao().getByTodo("remote-new").isNotEmpty())
    }

    @Test
    fun `save persists and schedules lead plus exact alarms`() = runBlocking {
        val saved = repo.save(todo(offset = 15))
        val alarms = db.reminderAlarmDao().getByTodo(saved.id)
        assertEquals(2, alarms.size)
        assertEquals(setOf(AlarmKind.LEAD, AlarmKind.EXACT), alarms.map { it.kind }.toSet())
        assertTrue(alarms.all { it.state == AlarmState.SCHEDULED })
        assertEquals(2, gateway.scheduled.size)
        assertNotNull(saved.createdAt.takeIf { it > 0 })
    }

    @Test
    fun `all day todo saves without alarms`() = runBlocking {
        val saved = repo.save(todo(time = null))
        assertTrue(db.reminderAlarmDao().getByTodo(saved.id).isEmpty())
        assertTrue(gateway.scheduled.isEmpty())
        assertTrue(saved.isAllDay)
    }

    @Test
    fun `observe by date emits saved items`() = runBlocking {
        repo.save(todo(title = "A"))
        repo.save(todo(title = "B", date = "2026-12-28"))
        val list = repo.observeByDate("2026-12-27").first()
        assertEquals(1, list.size)
        assertEquals("A", list[0].title)
    }

    @Test
    fun `toggle completed cancels future alarms and can be restored`() = runBlocking {
        val saved = repo.save(todo(offset = 5))
        repo.toggleCompleted(saved)
        val completed = repo.getById(saved.id)!!
        assertEquals(TodoStatus.COMPLETED, completed.status)
        // F4：完成时记录 completedAt
        assertEquals(clock.now, completed.completedAt)
        assertTrue(gateway.scheduled.isEmpty())
        assertTrue(db.reminderAlarmDao().getByTodo(saved.id).none { it.state == AlarmState.SCHEDULED })

        repo.toggleCompleted(completed)
        assertEquals(TodoStatus.PENDING, repo.getById(saved.id)!!.status)
        assertNull(repo.getById(saved.id)!!.completedAt)
        assertEquals(2, gateway.scheduled.size)
    }

    @Test
    fun `set status completed records completedAt and clears it when reopened`() = runBlocking {
        val saved = repo.save(todo())
        repo.setStatus(saved.id, TodoStatus.COMPLETED)
        assertEquals(clock.now, repo.getById(saved.id)!!.completedAt)

        clock.now = startMillis + 60_000
        repo.setStatus(saved.id, TodoStatus.PENDING)
        assertNull(repo.getById(saved.id)!!.completedAt)
    }

    @Test
    fun `acknowledge complete marks alarm and todo`() = runBlocking {
        val saved = repo.save(todo())
        val alarm = db.reminderAlarmDao().getByTodo(saved.id).first()
        coordinator.onFired(alarm.id)
        assertEquals(AlarmState.FIRED, db.reminderAlarmDao().getById(alarm.id)!!.state)

        val result = coordinator.acknowledge(saved.id, AckAction.COMPLETE)
        assertEquals(TodoStatus.COMPLETED, result!!.status)
        assertEquals(AckAction.COMPLETE, db.reminderAlarmDao().getById(alarm.id)!!.ackAction)
        assertEquals(AlarmState.ACKNOWLEDGED, db.reminderAlarmDao().getById(alarm.id)!!.state)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun `snooze five minutes reschedules exact alarm`() = runBlocking {
        val saved = repo.save(todo(offset = 0))
        val result = coordinator.acknowledge(saved.id, AckAction.SNOOZE_5M)!!
        assertEquals(TodoStatus.SNOOZED, result.status)
        assertEquals(startMillis + 5 * 60 * 1000L, result.snoozeUntil)
        val scheduled = db.reminderAlarmDao().getByTodo(saved.id).filter { it.state == AlarmState.SCHEDULED }
        assertEquals(1, scheduled.size)
        assertEquals(startMillis + 5 * 60 * 1000L, scheduled[0].triggerAt)
        assertEquals(1, gateway.scheduled.size)
    }

    @Test
    fun `emergency exit stops ringing without completing`() = runBlocking {
        val saved = repo.save(todo())
        val alarm = db.reminderAlarmDao().getByTodo(saved.id).first()
        coordinator.onFired(alarm.id)
        val result = coordinator.acknowledge(saved.id, AckAction.EMERGENCY_EXIT)!!
        assertEquals(TodoStatus.MISSED, result.status)
        assertFalse(result.missedRecall)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun `snooze one hour uses 60 minutes`() = runBlocking {        val saved = repo.save(todo())
        val result = coordinator.acknowledge(saved.id, AckAction.SNOOZE_1H)!!
        assertEquals(startMillis + 60 * 60 * 1000L, result.snoozeUntil)
    }

    @Test
    fun `snooze ten and thirty minutes use matching offsets`() = runBlocking {
        val ten = repo.save(todo(title = "十分钟"))
        assertEquals(
            startMillis + 10 * 60 * 1000L,
            coordinator.acknowledge(ten.id, AckAction.SNOOZE_10M)!!.snoozeUntil,
        )
        val thirty = repo.save(todo(title = "三十分钟"))
        assertEquals(
            startMillis + 30 * 60 * 1000L,
            coordinator.acknowledge(thirty.id, AckAction.SNOOZE_30M)!!.snoozeUntil,
        )
    }

    @Test
    fun `missed scan marks only overdue pending items`() = runBlocking {
        val overdue = repo.save(todo(title = "过期", date = "2026-12-25", time = "08:00"))
        val future = repo.save(todo(title = "未来", date = "2026-12-28", time = "08:00"))
        val missed = coordinator.scanMissed()
        assertEquals(1, missed.size)
        assertEquals("过期", missed[0].title)
        assertTrue(missed[0].missedRecall)
        assertEquals(TodoStatus.MISSED, repo.getById(overdue.id)!!.status)
        assertEquals(TodoStatus.PENDING, repo.getById(future.id)!!.status)
    }

    @Test
    fun `reschedule after reboot re-registers future alarms`() = runBlocking {
        repo.save(todo(offset = 30))
        repo.save(todo(title = "全天", time = null))
        gateway.scheduled.clear()
        val count = coordinator.rescheduleAll()
        assertEquals(1, count)
        assertEquals(2, gateway.scheduled.size)
    }

    @Test
    fun `delete removes todo and its alarms`() = runBlocking {
        val saved = repo.save(todo())
        repo.delete(saved.id)
        assertNull(repo.getById(saved.id))
        assertTrue(db.reminderAlarmDao().getByTodo(saved.id).isEmpty())
    }

    @Test
    fun `complete repeat daily creates next occurrence`() = runBlocking {
        val saved = repo.save(todo(repeat = RepeatType.DAILY))
        coordinator.acknowledge(saved.id, AckAction.COMPLETE)
        val all = repo.observeAll().first()
        assertEquals(2, all.size)
        val next = all.first { it.id != saved.id }
        assertEquals("2026-12-28", next.date)
        assertEquals(TodoStatus.PENDING, next.status)
        assertEquals(RepeatType.DAILY, next.repeatType)
    }

    @Test
    fun `countdown category observable and sorted asc`() = runBlocking {
        repo.save(todo(title = "生日", category = TodoCategory.BIRTHDAY, date = "2027-01-05", time = null))
        repo.save(todo(title = "考试", category = TodoCategory.COUNTDOWN, date = "2026-12-30", time = null))
        val list = repo.observeCountdowns().first()
        assertEquals(listOf("考试", "生日"), list.map { it.title })
    }

    @Test
    fun `focus session lifecycle persisted`() = runBlocking {
        val session = focusRepo.start("专注写作", 25 * 60, 25)
        assertEquals(FocusState.RUNNING, session.state)
        focusRepo.finish(session.id, FocusState.FINISHED)
        assertEquals(1, focusRepo.finishedCount())
        assertEquals(FocusState.FINISHED, focusRepo.latest()!!.state)
    }
}
