package com.todoforce.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.todoforce.app.data.model.FocusSession
import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.data.model.TodoItem

@Database(
    entities = [TodoItem::class, ReminderAlarm::class, FocusSession::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao
    abstract fun reminderAlarmDao(): ReminderAlarmDao
    abstract fun focusSessionDao(): FocusSessionDao

    companion object {
        const val NAME = "todoforce.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build()
    }
}
