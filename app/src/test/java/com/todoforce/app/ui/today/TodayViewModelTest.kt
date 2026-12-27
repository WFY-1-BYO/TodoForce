package com.todoforce.app.ui.today

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.TodoItem
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import com.todoforce.app.testutil.MainDispatcherRule
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F4 / F13：今日页完成分组、完成时间与「待安排」分组。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TodayViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val today: LocalDate = LocalDate.now()
    private val nowMillis: Long =
        LocalDateTime.now().atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()

    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository
    private lateinit var vm: TodayViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val clock = AppClock { nowMillis }
        val coordinator = ReminderCoordinator(
            db.todoDao(), db.reminderAlarmDao(), FakeAlarmGateway(), clock, zone,
        )
        repo = TodoRepository(db.todoDao(), db.reminderAlarmDao(), coordinator, clock)
        vm = TodayViewModel(repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun awaitState(predicate: (TodayUiState) -> Boolean): TodayUiState = runBlocking {
        withTimeout(5_000) { vm.uiState.first(predicate) }
    }

    @Test
    fun `completed todo moves into completed group with timestamp`() {
        val item = runBlocking {
            repo.save(TodoItem(title = "背单词", date = today.toString(), time = "07:00", priority = Priority.HIGH))
        }
        val pending = awaitState { it.todos.any { todo -> todo.id == item.id } }
        assertEquals(1, pending.pendingCount)
        assertEquals(0, pending.completedCount)

        runBlocking { vm.toggle(item) }
        val afterToggle = awaitState { state -> state.completed.any { it.id == item.id } }
        assertEquals(0, afterToggle.pendingCount)
        assertEquals(1, afterToggle.completedCount)
        assertNotNull(afterToggle.completed.first().completedAt)
        assertTrue(afterToggle.todos.none { it.id == item.id })
    }

    @Test
    fun `unchecking a completed todo restores it to pending`() {
        val item = runBlocking {
            repo.save(TodoItem(title = "交作业", date = today.toString(), time = "23:00"))
        }
        runBlocking { vm.toggle(item) }
        val completed = awaitState { state -> state.completed.any { it.id == item.id } }
        runBlocking { vm.toggle(completed.completed.first()) }
        val restored = awaitState { state -> state.todos.any { it.id == item.id } }
        assertEquals(1, restored.pendingCount)
        assertFalse(restored.completed.any { it.id == item.id })
    }

    @Test
    fun `undated todo appears in unscheduled group`() {
        val item = runBlocking { repo.save(TodoItem(title = "整理书桌", date = null, time = null)) }
        val state = awaitState { it.undated.any { todo -> todo.id == item.id } }
        assertEquals(1, state.undated.size)
        assertTrue(state.todos.none { it.id == item.id })
    }
}
