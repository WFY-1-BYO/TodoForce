package com.todoforce.app.ui.settings

import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.prefs.SettingsRepository
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.testutil.FakeAlarmGateway
import com.todoforce.app.testutil.MainDispatcherRule
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

/** F10 + G5：白名单跳转 Intent（厂商页 + 回退应用详情）与自启动确认状态。 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private lateinit var db: AppDatabase
    private lateinit var settingsRepo: SettingsRepository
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
        settingsRepo = SettingsRepository(context)
        vm = SettingsViewModel(context, repo, settingsRepo)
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

    @Test
    fun `autostart item flips to granted after confirm`() {
        val before = vm.state.value
        assertFalse(before.items.first { it.key == "autostart" }.granted)

        vm.setAutostartConfirmed(true)

        val after = vm.state.value
        val item = after.items.first { it.key == "autostart" }
        assertTrue(item.granted)
        assertEquals("已按引导在系统页开启（系统无 API 可校验）", item.description)
        // 待设置项数同步减少
        assertEquals(before.readyCount + 1, after.readyCount)
    }

    @Test
    fun `confirmAutostart persists to preferences`() {
        vm.confirmAutostart()
        val saved = runBlocking {
            withTimeout(5_000) { settingsRepo.settings.first { it.autostartConfirmed } }
        }
        assertTrue(saved.autostartConfirmed)
    }

    @Test
    fun `high power item is listed and flips to granted after confirm`() {
        val before = vm.state.value
        assertEquals(9, before.total)
        assertEquals("high_power", before.items[7].key)
        assertFalse(before.items.first { it.key == "high_power" }.granted)

        vm.setBackendHighPowerConfirmed(true)

        val after = vm.state.value
        val item = after.items.first { it.key == "high_power" }
        assertTrue(item.granted)
        assertEquals("已按引导在系统页允许后台高耗电（系统无 API 可校验）", item.description)
        assertEquals(before.readyCount + 1, after.readyCount)
    }

    @Test
    fun `high power intent falls back to app details`() {
        val intents = vm.settingsIntents("high_power")
        assertTrue(intents.isNotEmpty())
        val last = intents.last()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, last.action)
        assertEquals(
            "package:${ApplicationProvider.getApplicationContext<Context>().packageName}",
            last.data.toString(),
        )
    }

    @Test
    fun `confirmBackendHighPower persists to preferences`() {
        vm.confirmBackendHighPower()
        val saved = runBlocking {
            withTimeout(5_000) { settingsRepo.settings.first { it.backendHighPowerConfirmed } }
        }
        assertTrue(saved.backendHighPowerConfirmed)
    }
}
