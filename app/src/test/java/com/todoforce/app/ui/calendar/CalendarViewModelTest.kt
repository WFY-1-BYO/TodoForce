package com.todoforce.app.ui.calendar

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import com.todoforce.app.testutil.MainDispatcherRule
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F2：日历月/周导航与年月快速跳转。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CalendarViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var vm: CalendarViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val clock = AppClock { 0L }
        val coordinator = ReminderCoordinator(
            db.todoDao(), db.reminderAlarmDao(), FakeAlarmGateway(), clock, ZoneId.of("Asia/Shanghai"),
        )
        val repo = TodoRepository(db.todoDao(), db.reminderAlarmDao(), coordinator, clock)
        vm = CalendarViewModel(repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** 订阅后等待满足条件的 state（stateIn + WhileSubscribed 需要活跃收集者）。 */
    private fun awaitState(predicate: (CalendarUiState) -> Boolean): CalendarUiState = runBlocking {
        withTimeout(5_000) { vm.uiState.first(predicate) }
    }

    @Test
    fun `jump to arbitrary year and month`() {
        val target = YearMonth.of(2031, 7)
        runBlocking { vm.uiState.first() }
        vm.jumpTo(target)
        val state = awaitState { it.month == target }
        assertEquals(target, state.month)
        assertEquals(YearMonth.from(state.selectedDate), target)
    }

    @Test
    fun `month navigation moves one month at a time`() {
        runBlocking { vm.uiState.first() }
        vm.jumpTo(YearMonth.of(2030, 1))
        awaitState { it.month == YearMonth.of(2030, 1) }
        vm.previousMonth()
        assertEquals(YearMonth.of(2029, 12), awaitState { it.month == YearMonth.of(2029, 12) }.month)
        vm.nextMonth()
        assertEquals(YearMonth.of(2030, 1), awaitState { it.month == YearMonth.of(2030, 1) }.month)
    }

    @Test
    fun `week navigation shifts selected date by seven days`() {
        val start = awaitState { true }.selectedDate
        vm.nextWeek()
        assertEquals(start.plusDays(7), awaitState { it.selectedDate == start.plusDays(7) }.selectedDate)
        vm.previousWeek()
        assertEquals(start, awaitState { it.selectedDate == start }.selectedDate)
    }

    @Test
    fun `today button returns to current month and date`() {
        vm.jumpTo(YearMonth.of(2028, 3))
        awaitState { it.month == YearMonth.of(2028, 3) }
        vm.goToday()
        val state = awaitState { it.month == YearMonth.now() }
        assertEquals(LocalDate.now(), state.selectedDate)
    }

    @Test
    fun `week mode flag and week range stay consistent`() {
        vm.setMode(CalendarMode.WEEK)
        val state = awaitState { it.mode == CalendarMode.WEEK }
        assertEquals(7, state.weekCounts.size)
        val span = ChronoUnit.DAYS.between(state.weekCounts.first().first, state.weekCounts.last().first)
        assertEquals(6L, span)
        assertTrue(state.weekCounts.first().first.dayOfWeek.value == 1)
    }
}
