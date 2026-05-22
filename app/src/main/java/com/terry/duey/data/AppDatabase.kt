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
        @Volatile
        private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase = instance ?: synchronized(this) {
            val database =
                Room
                    .databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        "duey_v1_database",
                    )
                    .addMigrations(MIGRATION_1_2)
                    .build()
            instance = database
            database
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addScheduleMetadataColumns(db)
                addSyncColumns(db, "todos")
                addSyncColumns(db, "categories")
                addSyncColumns(db, "recurring_templates")
            }
        }

        private fun addScheduleMetadataColumns(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE todos ADD COLUMN scheduleType TEXT NOT NULL DEFAULT 'PERIODIC_TASK'")
            db.execSQL("ALTER TABLE todos ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'")
            db.execSQL("ALTER TABLE todos ADD COLUMN priority TEXT NOT NULL DEFAULT 'NORMAL'")
            db.execSQL("ALTER TABLE todos ADD COLUMN originalText TEXT")
            db.execSQL("ALTER TABLE todos ADD COLUMN recurrenceRule TEXT")
            db.execSQL("ALTER TABLE todos ADD COLUMN reminderRule TEXT")
            db.execSQL("ALTER TABLE todos ADD COLUMN completionMode TEXT NOT NULL DEFAULT 'CHECK'")
        }

        private fun addSyncColumns(db: SupportSQLiteDatabase, tableName: String) {
            db.execSQL("ALTER TABLE $tableName ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $tableName ADD COLUMN createdAt TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $tableName ADD COLUMN updatedAt TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $tableName ADD COLUMN deletedAt TEXT")
            db.execSQL("ALTER TABLE $tableName ADD COLUMN syncDirty INTEGER NOT NULL DEFAULT 0")
        }
    }
}
