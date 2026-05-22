package com.terry.duey.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.terry.duey.model.Category
import com.terry.duey.model.RecurringTemplate
import com.terry.duey.model.TodoItem

@Database(entities = [TodoItem::class, Category::class, RecurringTemplate::class], version = 2, exportSchema = false)
@TypeConverters(DateConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao
    abstract fun categoryDao(): CategoryDao
    abstract fun recurringTemplateDao(): RecurringTemplateDao

    companion object {
        private val migrationFrom1To2 =
            object : Migration(1, 2) {
                override fun migrate(database: SupportSQLiteDatabase) {
                    database.execSQL("ALTER TABLE todos ADD COLUMN scheduleType TEXT NOT NULL DEFAULT 'PERIODIC_TASK'")
                    database.execSQL("ALTER TABLE todos ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'")
                    database.execSQL("ALTER TABLE todos ADD COLUMN priority TEXT NOT NULL DEFAULT 'NORMAL'")
                    database.execSQL("ALTER TABLE todos ADD COLUMN originalText TEXT")
                    database.execSQL("ALTER TABLE todos ADD COLUMN recurrenceRule TEXT")
                    database.execSQL("ALTER TABLE todos ADD COLUMN reminderRule TEXT")
                    database.execSQL("ALTER TABLE todos ADD COLUMN completionMode TEXT NOT NULL DEFAULT 'CHECK'")
                }
            }

        @Volatile
        private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase = instance ?: synchronized(this) {
            val database =
                Room
                    .databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        "duey_v1_database",
                    ).addMigrations(migrationFrom1To2)
                    .build()
            instance = database
            database
        }
    }
}
