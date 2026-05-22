package com.terry.duey.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.terry.duey.model.TodoItem
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos WHERE deletedAt IS NULL")
    fun getAllTodos(): Flow<List<TodoItem>>

    @Query("SELECT * FROM todos")
    suspend fun getAllTodosSnapshot(): List<TodoItem>

    @Query("SELECT * FROM todos WHERE syncDirty = 1")
    suspend fun getDirtyTodos(): List<TodoItem>

    @Query("SELECT * FROM todos WHERE remoteId = '' OR createdAt = '' OR updatedAt = ''")
    suspend fun getTodosMissingSyncMetadata(): List<TodoItem>

    @Query("SELECT * FROM todos WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getTodoByRemoteId(remoteId: String): TodoItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTodo(todo: TodoItem)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTodos(todos: List<TodoItem>)

    @Update
    suspend fun updateTodo(todo: TodoItem)

    @Update
    suspend fun updateTodos(todos: List<TodoItem>)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteTodo(id: Long)

    @Query("DELETE FROM todos WHERE id IN (:ids)")
    suspend fun deleteTodosByIds(ids: List<Long>)

    @Query("UPDATE todos SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncDirty = 1 WHERE id = :id")
    suspend fun markDeleted(id: Long, deletedAt: String)

    @Query("UPDATE todos SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncDirty = 1 WHERE id IN (:ids)")
    suspend fun markDeletedByIds(ids: List<Long>, deletedAt: String)

    @Query("UPDATE todos SET syncDirty = 0 WHERE remoteId IN (:remoteIds)")
    suspend fun clearDirtyByRemoteIds(remoteIds: List<String>)

    @Query("UPDATE todos SET deletedAt = :deletedAt, updatedAt = :deletedAt, syncDirty = 1 WHERE recurringTemplateId = :templateId AND isCompleted = 0")
    suspend fun markIncompleteTodosDeletedByTemplateId(templateId: Long, deletedAt: String)

    @Query("UPDATE todos SET recurringTemplateId = NULL, recurringOccurrenceDate = NULL, updatedAt = :updatedAt, syncDirty = 1 WHERE recurringTemplateId = :templateId AND isCompleted = 1")
    suspend fun detachCompletedTodosByTemplateId(templateId: Long, updatedAt: String)

    @Query("UPDATE todos SET isCompleted = NOT isCompleted, updatedAt = :updatedAt, syncDirty = 1 WHERE id = :id")
    suspend fun toggleCompletion(id: Long, updatedAt: String)

    @Query("UPDATE todos SET categoryId = NULL, updatedAt = :updatedAt, syncDirty = 1 WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: Long, updatedAt: String)
}
