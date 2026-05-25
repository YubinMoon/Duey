package com.terry.duey.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.terry.duey.model.Category
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    fun getAllCategories(): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY sortOrder ASC, name ASC")
    suspend fun getCategoriesSnapshot(): List<Category>

    @Query("SELECT * FROM categories")
    suspend fun getAllCategoriesSnapshot(): List<Category>

    @Query("SELECT * FROM categories WHERE syncDirty = 1")
    suspend fun getDirtyCategories(): List<Category>

    @Query("SELECT * FROM categories WHERE remoteId = '' OR createdAt = '' OR updatedAt = ''")
    suspend fun getCategoriesMissingSyncMetadata(): List<Category>

    @Query("SELECT * FROM categories WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getCategoryByRemoteId(remoteId: String): Category?

    @Query("SELECT * FROM categories WHERE name = :name LIMIT 1")
    suspend fun getCategoryByName(name: String): Category?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategory(category: Category): Long

    @Update
    suspend fun updateCategories(categories: List<Category>)

    @Update
    suspend fun updateCategory(category: Category)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    @Query("UPDATE categories SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncDirty = 1 WHERE id = :id")
    suspend fun markDeleted(id: Long, deletedAt: String)

    @Query("UPDATE categories SET name = :newName WHERE id = :id")
    suspend fun updateCategoryName(id: Long, newName: String)

    @Query("UPDATE categories SET syncDirty = 0 WHERE remoteId IN (:remoteIds)")
    suspend fun clearDirtyByRemoteIds(remoteIds: List<String>)
}
