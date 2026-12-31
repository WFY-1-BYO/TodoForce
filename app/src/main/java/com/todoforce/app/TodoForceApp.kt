package com.todoforce.app

import android.app.Application
import com.todoforce.app.alarm.MissedRecallGate
import com.todoforce.app.alarm.ReminderNotifier
import com.todoforce.app.di.AppContainer

class TodoForceApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderNotifier.ensureChannels(this)
        MissedRecallGate.scanOnAppStart(container, this)
    }
}
