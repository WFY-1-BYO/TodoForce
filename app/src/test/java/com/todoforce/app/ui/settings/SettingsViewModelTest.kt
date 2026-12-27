package com.todoforce.app.ui.settings

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F10：白名单跳转 Intent（厂商页 + 回退应用详情）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsViewModelTest {

    private lateinit var db: AppDatabase
    private lateinit var vm: SettingsViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val clock = AppClock { 0L }
        val coordinator = ReminderCoordinator(
            db.todoDao(), db.reminderAlarmDao(), FakeAlarmGateway(), clock, ZoneId.of("Asia/Shanghai"),
        )
        val repo = TodoRepository(db.todoDao(), db.reminderAlarmDao(), coordinator, clock)
        vm = SettingsViewModel(context, repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `notification intent targets app notification settings`() {
        val intents = vm.settingsIntents("notification")
        assertEquals(1, intents.size)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intents.first().action)
    }

    @Test
    fun `autostart falls back to app details when vendor page unavailable`() {
        val intents = vm.settingsIntents("autostart")
        assertTrue(intents.isNotEmpty())
        val last = intents.last()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, last.action)
        assertEquals("package:${ApplicationProvider.getApplicationContext<Context>().packageName}", last.data.toString())
    }
}
