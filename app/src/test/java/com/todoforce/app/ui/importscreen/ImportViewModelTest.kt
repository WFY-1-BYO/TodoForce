package com.todoforce.app.ui.importscreen

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.model.Priority
import com.todoforce.app.data.model.RepeatType
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import com.todoforce.app.testutil.MainDispatcherRule
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T5 草稿核对表 + 批量入库 的 ViewModel 单测。 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImportViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val fixedMillis: Long =
        LocalDateTime.parse("2026-12-26T09:00").atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()

    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository
    private lateinit var vm: ImportViewModel

    private val content = """
        # TodoForce 导入文件 v1
        # 生成日期: 2026-12-26
        任务名 | 日期 | 时间 | 优先级 | 重复 | 备注
        -----|------|------|--------|------|------
        背单词 | 2026-12-27 | 07:00 | 高 | 每天 | Unit5
        交物理作业 | 2026-12-27 | 23:59 | 高 | 不重复 |
        买文具 | 2026-12-28 |  | 低 | 不重复 | 笔+本
         | 2026-12-28 | 08:00 | 中 | 不重复 | 缺任务名
    """.trimIndent()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val clock = AppClock { fixedMillis }
        val coordinator = ReminderCoordinator(db.todoDao(), db.reminderAlarmDao(), FakeAlarmGateway(), clock, zone)
        repo = TodoRepository(db.todoDao(), db.reminderAlarmDao(), coordinator, clock)
        vm = ImportViewModel(repo, io = UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `load file parses draft rows with invalid row flagged`() {
        vm.loadFile("plan.todo", content)
        val state = vm.state.value
        assertEquals(4, state.rows.size)
        assertEquals(1, state.invalidCount)
        assertEquals(3, state.selectedCount)
        assertTrue(state.headerDetected)
        assertFalse(state.effectiveLoose)
        assertEquals("背单词", state.rows[0].title)
        assertEquals(Priority.HIGH, state.rows[0].priority)
        assertEquals(RepeatType.DAILY, state.rows[0].repeatType)
    }

    @Test
    fun `toggle row excludes it from commit`() {
        vm.loadFile("plan.todo", content)
        val firstKey = vm.state.value.rows[0].key
        vm.toggleRow(firstKey)
        assertEquals(2, vm.state.value.selectedCount)
        vm.toggleRow(firstKey)
        assertEquals(3, vm.state.value.selectedCount)
    }

    @Test
    fun `inline edit updates title and validity`() {
        vm.loadFile("plan.todo", content)
        val invalidKey = vm.state.value.rows.first { !it.valid }.key
        vm.editTitle(invalidKey, "补上任务名")
        val row = vm.state.value.rows.first { it.key == invalidKey }
        assertTrue(row.valid)
        assertEquals(4, vm.state.value.selectedCount)
    }

    @Test
    fun `loose mode toggle reparses as free text`() {
        vm.updateText("2026-12-27 07:30 去图书馆借书")
        assertTrue(vm.state.value.effectiveLoose)
        vm.setLooseMode(true)
        assertEquals(1, vm.state.value.rows.size)
        assertEquals("2026-12-27", vm.state.value.rows[0].date)
    }

    @Test
    fun `commit persists only selected valid rows`() = runBlocking {
        vm.loadFile("plan.todo", content)
        var committed = -1
        vm.commit { count -> committed = count }
        withTimeout(10_000) { while (committed < 0) delay(20) }
        assertEquals(3, committed)
        assertEquals(3, repo.count())
        val stored = repo.observeAll().first()
        assertEquals(3, stored.size)
        assertTrue(stored.all { it.source == com.todoforce.app.data.model.TodoSource.IMPORT })
        assertEquals(2, db.reminderAlarmDao().count())
    }

    @Test
    fun `binary file picked reports error instead of parsing`() {
        val png = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00,
        )
        vm.loadFromFile("photo.png") { png }
        val state = vm.state.value
        assertFalse(state.loading)
        assertTrue(state.fileError!!.contains("文本文件"))
        assertTrue(state.rows.isEmpty())
        assertEquals("", state.rawText)
    }

    @Test
    fun `text file read from bytes parses draft rows`() {
        vm.loadFromFile("plan.todo") { content.toByteArray(Charsets.UTF_8) }
        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(null, state.fileError)
        assertEquals("plan.todo", state.fileName)
        assertEquals(4, state.rows.size)
    }

    @Test
    fun `read failure is reported and loading cleared`() {
        vm.loadFromFile("broken.todo") { throw IllegalStateException("io") }
        val state = vm.state.value
        assertFalse(state.loading)
        assertTrue(state.fileError!!.contains("无法读取"))
    }

    @Test
    fun `commit counts rows without date`() = runBlocking {
        vm.updateText("整理书桌")
        var committed = -1
        vm.commit { count -> committed = count }
        withTimeout(10_000) { while (committed < 0) delay(20) }
        assertEquals(1, committed)
        assertEquals(1, vm.state.value.committedUnscheduled)
    }
}
