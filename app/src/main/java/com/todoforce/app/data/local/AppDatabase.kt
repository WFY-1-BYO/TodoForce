package com.todoforce.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.todoforce.app.data.model.FocusSession
import com.todoforce.app.data.model.ReminderAlarm
import com.todoforce.app.data.model.TodoItem

@Database(
    entities = [TodoItem::class, ReminderAlarm::class, FocusSession::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao
    abstract fun reminderAlarmDao(): ReminderAlarmDao
    abstract fun focusSessionDao(): FocusSessionDao

    companion object {
        const val NAME = "todoforce.db"

        /** v1 → v2：新增完成时间戳列，老数据保留为 NULL（视为未记录完成时间）。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `todo_items` ADD COLUMN `completedAt` INTEGER")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
