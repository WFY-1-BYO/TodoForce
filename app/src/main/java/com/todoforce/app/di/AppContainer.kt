package com.todoforce.app.di

import android.content.Context
import com.todoforce.app.alarm.AndroidAlarmGateway
import com.todoforce.app.data.local.AppDatabase
import com.todoforce.app.data.prefs.SettingsRepository
import com.todoforce.app.data.remote.NoopSyncAdapter
import com.todoforce.app.data.remote.SyncAdapter
import com.todoforce.app.data.repository.FocusRepository
import com.todoforce.app.data.repository.ReminderCoordinator
import com.todoforce.app.data.repository.TodoRepository
import com.todoforce.app.domain.alarm.AlarmGateway
import com.todoforce.app.domain.time.AppClock
import com.todoforce.app.domain.time.RealClock

/** 轻量手工依赖容器（MVP 不引入 Hilt，减少构建复杂度）。 */
class AppContainer(
    context: Context,
    val clock: AppClock = RealClock,
) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.build(appContext)
    val todoDao get() = database.todoDao()
    val alarmDao get() = database.reminderAlarmDao()
    val focusDao get() = database.focusSessionDao()

    val alarmGateway: AlarmGateway = AndroidAlarmGateway(appContext)
    val coordinator: ReminderCoordinator =
        ReminderCoordinator(todoDao, alarmDao, alarmGateway, clock)
    val todoRepository = TodoRepository(todoDao, alarmDao, coordinator, clock)
    val focusRepository = FocusRepository(focusDao, clock)
    val settingsRepository = SettingsRepository(appContext)
    val syncAdapter: SyncAdapter = NoopSyncAdapter()
}
