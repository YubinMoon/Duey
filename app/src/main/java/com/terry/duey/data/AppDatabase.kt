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

@Database(entities = [TodoItem::class, Category::class, RecurringTemplate::class], version = 4, exportSchema = false)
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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addScheduleMetadataColumns(db)
                addSyncColumns(db, "todos")
                addSyncColumns(db, "categories")
                addSyncColumns(db, "recurring_templates")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addScheduleMetadataColumns(db)
                addSyncColumns(db, "todos")
                addSyncColumns(db, "categories")
                addSyncColumns(db, "recurring_templates")
            }
        }

        private fun addScheduleMetadataColumns(db: SupportSQLiteDatabase) {
            addColumnIfMissing(db, "todos", "scheduleType", "ALTER TABLE todos ADD COLUMN scheduleType TEXT NOT NULL DEFAULT 'PERIODIC_TASK'")
            addColumnIfMissing(db, "todos", "displayPolicy", "ALTER TABLE todos ADD COLUMN displayPolicy TEXT NOT NULL DEFAULT 'RANGE_ON_CALENDAR'")
            addColumnIfMissing(db, "todos", "status", "ALTER TABLE todos ADD COLUMN status TEXT NOT NULL DEFAULT 'ACTIVE'")
            addColumnIfMissing(db, "todos", "priority", "ALTER TABLE todos ADD COLUMN priority TEXT NOT NULL DEFAULT 'NORMAL'")
            addColumnIfMissing(db, "todos", "originalText", "ALTER TABLE todos ADD COLUMN originalText TEXT")
            addColumnIfMissing(db, "todos", "recurrenceRule", "ALTER TABLE todos ADD COLUMN recurrenceRule TEXT")
            addColumnIfMissing(db, "todos", "reminderRule", "ALTER TABLE todos ADD COLUMN reminderRule TEXT")
            addColumnIfMissing(db, "todos", "completionMode", "ALTER TABLE todos ADD COLUMN completionMode TEXT NOT NULL DEFAULT 'CHECK'")
        }

        private fun addSyncColumns(db: SupportSQLiteDatabase, tableName: String) {
            addColumnIfMissing(db, tableName, "remoteId", "ALTER TABLE $tableName ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, tableName, "createdAt", "ALTER TABLE $tableName ADD COLUMN createdAt TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, tableName, "updatedAt", "ALTER TABLE $tableName ADD COLUMN updatedAt TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, tableName, "deletedAt", "ALTER TABLE $tableName ADD COLUMN deletedAt TEXT")
            addColumnIfMissing(db, tableName, "syncDirty", "ALTER TABLE $tableName ADD COLUMN syncDirty INTEGER NOT NULL DEFAULT 0")
        }

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String,
            sql: String,
        ) {
            var exists = false
            db.query("PRAGMA table_info($tableName)").use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(cursor.getColumnIndexOrThrow("name")) == columnName) {
                        exists = true
                        break
                    }
                }
            }
            if (!exists) db.execSQL(sql)
        }
    }
}
