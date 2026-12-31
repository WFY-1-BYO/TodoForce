package com.todoforce.app

import android.app.Application
import com.todoforce.app.alarm.MissedRecallGate
import com.todoforce.app.alarm.ReminderNotifier
import com.todoforce.app.alarm.SelfHeal
import com.todoforce.app.di.AppContainer

class TodoForceApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderNotifier.ensureChannels(this)
        MissedRecallGate.scanOnAppStart(container, this)
        // V2.5 F4：进程内存活时动态监听退出省电/解锁，并安排 15 分钟周期对账兜底
        SelfHeal.install(this)
    }
}
