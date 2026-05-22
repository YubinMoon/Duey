package com.terry.duey.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.terry.duey.model.AppDate
import com.terry.duey.model.RecurringTemplate
import kotlinx.coroutines.flow.Flow

@Dao
interface RecurringTemplateDao {
    @Query("SELECT * FROM recurring_templates WHERE deletedAt IS NULL")
    fun getAllTemplates(): Flow<List<RecurringTemplate>>

    @Query("SELECT * FROM recurring_templates WHERE deletedAt IS NULL")
    suspend fun getTemplatesSnapshot(): List<RecurringTemplate>

    @Query("SELECT * FROM recurring_templates")
    suspend fun getAllTemplatesSnapshot(): List<RecurringTemplate>

    @Query("SELECT * FROM recurring_templates WHERE syncDirty = 1")
    suspend fun getDirtyTemplates(): List<RecurringTemplate>

    @Query("SELECT * FROM recurring_templates WHERE remoteId = '' OR createdAt = '' OR updatedAt = ''")
    suspend fun getTemplatesMissingSyncMetadata(): List<RecurringTemplate>

    @Query("SELECT * FROM recurring_templates WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getTemplateByRemoteId(remoteId: String): RecurringTemplate?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: RecurringTemplate): Long

    @Update
    suspend fun updateTemplate(template: RecurringTemplate)

    @Update
    suspend fun updateTemplates(templates: List<RecurringTemplate>)

    @Query("DELETE FROM recurring_templates WHERE id = :id")
    suspend fun deleteTemplate(id: Long)

    @Query("UPDATE recurring_templates SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncDirty = 1 WHERE id = :id")
    suspend fun markDeleted(id: Long, deletedAt: String)

    @Query("UPDATE recurring_templates SET syncDirty = 0 WHERE remoteId IN (:remoteIds)")
    suspend fun clearDirtyByRemoteIds(remoteIds: List<String>)

    @Query("UPDATE recurring_templates SET lastGeneratedUntil = :lastGeneratedUntil, updatedAt = :updatedAt, syncDirty = 1 WHERE id = :id")
    suspend fun updateLastGeneratedUntil(id: Long, lastGeneratedUntil: AppDate, updatedAt: String)

    @Query("UPDATE recurring_templates SET categoryId = NULL, updatedAt = :updatedAt, syncDirty = 1 WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: Long, updatedAt: String)
}
