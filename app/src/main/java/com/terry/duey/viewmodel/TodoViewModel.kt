package com.terry.duey.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.terry.duey.ai.ParsedScheduleDraft
import com.terry.duey.ai.ScheduleVoiceParser
import com.terry.duey.auth.AuthApiClient
import com.terry.duey.auth.AuthSession
import com.terry.duey.data.AppDatabase
import com.terry.duey.data.normalizedWeeklyDays
import com.terry.duey.data.syncRecurringTemplate
import com.terry.duey.model.AppDate
import com.terry.duey.model.Category
import com.terry.duey.model.ScheduleType
import com.terry.duey.model.ScheduleStatus
import com.terry.duey.model.ReminderRule
import com.terry.duey.model.RecurrenceRule
import com.terry.duey.model.Priority
import com.terry.duey.model.CompletionMode
import com.terry.duey.model.RecurrenceTypes
import com.terry.duey.model.RecurringTemplate
import com.terry.duey.model.TodoItem
import com.terry.duey.sync.RemoteCategory
import com.terry.duey.sync.RemoteRecurringTemplate
import com.terry.duey.sync.RemoteTodo
import com.terry.duey.sync.SyncApiClient
import com.terry.duey.sync.SyncPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import com.terry.duey.data.syncRecurringSchedules as syncRecurringSchedulesForDatabase

private data class TodoImportKey(
    val title: String,
    val description: String,
    val categoryName: String,
    val startDate: AppDate,
    val endDate: AppDate,
    val isCompleted: Boolean,
)

private data class RecurringTemplateImportKey(
    val title: String,
    val description: String,
    val categoryName: String,
    val repeatStartDate: AppDate,
    val repeatEndDate: AppDate,
    val repeatType: String,
    val weeklyDays: String,
    val monthlyDay: Int,
    val periodLengthDays: Int,
)

private val todoListComparator =
    compareBy<TodoItem>({ it.startDate }, { it.endDate }, { it.title }, { it.id })

private val recurringTemplateComparator =
    compareBy<RecurringTemplate>({ it.repeatStartDate }, { it.title }, { it.id })

private val categoryComparator =
    compareBy<Category>({ it.sortOrder }, { it.name })

private const val SYNC_PREFS = "duey_sync"
private const val KEY_LAST_SYNC_CURSOR = "last_sync_cursor"

class TodoViewModel(application: Application) : AndroidViewModel(application) {
    sealed interface VoiceInputUiState {
        data object Idle : VoiceInputUiState
        data object Processing : VoiceInputUiState
        data class DraftReady(val draft: ParsedScheduleDraft) : VoiceInputUiState
        data class Error(val message: String) : VoiceInputUiState
    }

    private val database = AppDatabase.getDatabase(application)
    private val todoDao = database.todoDao()
    private val categoryDao = database.categoryDao()
    private val recurringTemplateDao = database.recurringTemplateDao()
    private val voiceParser = ScheduleVoiceParser()
    private val authApiClient = AuthApiClient()
    private val authSession = AuthSession(application)
    private val syncPreferences = application.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
    private val syncApiClient = SyncApiClient()
    private val _voiceInputState = MutableStateFlow<VoiceInputUiState>(VoiceInputUiState.Idle)
    val voiceInputState: StateFlow<VoiceInputUiState> = _voiceInputState
    val isLoggedIn: StateFlow<Boolean> = authSession.isLoggedIn

    val todos: StateFlow<List<TodoItem>> =
        todoDao.getAllTodos()
            .map { items -> items.sortedWith(todoListComparator) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    val categories: StateFlow<List<Category>> =
        categoryDao.getAllCategories()
            .map { items -> items.sortedWith(categoryComparator) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    val recurringTemplates: StateFlow<List<RecurringTemplate>> =
        recurringTemplateDao.getAllTemplates()
            .map { items -> items.sortedWith(recurringTemplateComparator) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    init {
        syncRecurringSchedules()
        syncFromServer()
    }

    fun addTodo(item: TodoItem) {
        viewModelScope.launch {
            todoDao.insertTodo(item.normalized().withSyncMetadata())
            uploadDirtyChanges()
        }
    }

    fun submitVoiceAudio(audioBytes: ByteArray, mimeType: String) {
        if (audioBytes.isEmpty()) {
            _voiceInputState.value = VoiceInputUiState.Error("음성 데이터가 비어 있습니다.")
            return
        }
        _voiceInputState.value = VoiceInputUiState.Processing
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                voiceParser.parseAudio(audioBytes, mimeType, authSession.accessToken())
            }
            _voiceInputState.value = result.fold(
                onSuccess = { VoiceInputUiState.DraftReady(it) },
                onFailure = { VoiceInputUiState.Error(it.message ?: "음성 일정 변환에 실패했습니다.") },
            )
        }
    }

    fun signInWithGoogle(idToken: String?) {
        if (idToken.isNullOrBlank()) {
            _voiceInputState.value = VoiceInputUiState.Error("Google 로그인 토큰을 가져오지 못했습니다.")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { authApiClient.loginWithGoogle(idToken) }
            result.fold(
                onSuccess = {
                    authSession.save(it.accessToken, it.refreshToken)
                    importFreshInstallData(it.accessToken)
                },
                onFailure = { _voiceInputState.value = VoiceInputUiState.Error(it.message ?: "로그인에 실패했습니다.") },
            )
        }
    }

    private suspend fun importFreshInstallData(accessToken: String) {
        if (todos.value.isNotEmpty() || categories.value.isNotEmpty() || recurringTemplates.value.isNotEmpty()) return

        val payload = withContext(Dispatchers.IO) {
            syncApiClient.getChanges(accessToken).getOrNull()
        } ?: return

        importSyncPayload(payload.payload)
        saveSyncCursor(payload.serverCursor)
    }

    private suspend fun importSyncPayload(payload: SyncPayload) {
        database.withTransaction {
            val categoryIdByRemoteId = mutableMapOf<String, Long>()
            categoryDao.getAllCategoriesSnapshot()
                .filter { it.remoteId.isNotBlank() }
                .forEach { categoryIdByRemoteId[it.remoteId] = it.id }
            payload.categories
                .forEach { remote ->
                    if (remote.id.isBlank()) return@forEach
                    val existing = categoryDao.getCategoryByRemoteId(remote.id)
                    if (remote.deletedAt.isNotBlank()) {
                        existing?.let { categoryDao.updateCategory(it.copy(deletedAt = remote.deletedAt, syncDirty = false)) }
                        return@forEach
                    }
                    if (remote.name.isBlank()) return@forEach
                    val category = Category(
                        id = existing?.id ?: 0,
                        name = remote.name,
                        sortOrder = remote.sortOrder,
                        remoteId = remote.id,
                        createdAt = remote.createdAt,
                        updatedAt = remote.updatedAt,
                        deletedAt = null,
                        syncDirty = false,
                    )
                    val localId = if (existing != null) {
                        categoryDao.updateCategory(category)
                        existing.id
                    } else {
                        categoryDao.insertCategory(category)
                    }
                    if (localId > 0L) categoryIdByRemoteId[remote.id] = localId
                }

            val templateIdByRemoteId = mutableMapOf<String, Long>()
            recurringTemplateDao.getAllTemplatesSnapshot()
                .filter { it.remoteId.isNotBlank() }
                .forEach { templateIdByRemoteId[it.remoteId] = it.id }
            payload.recurringTemplates
                .forEach { remote ->
                    if (remote.id.isBlank()) return@forEach
                    val existing = recurringTemplateDao.getTemplateByRemoteId(remote.id)
                    if (remote.deletedAt.isNotBlank()) {
                        existing?.let { recurringTemplateDao.updateTemplate(it.copy(deletedAt = remote.deletedAt, syncDirty = false)) }
                        return@forEach
                    }
                    if (remote.title.isBlank()) return@forEach
                    val template =
                        RecurringTemplate(
                            id = existing?.id ?: 0,
                            title = remote.title,
                            description = remote.description,
                            categoryId = categoryIdByRemoteId[remote.categoryId],
                            repeatStartDate = AppDate.fromStorageString(remote.repeatStartDate),
                            repeatEndDate = AppDate.fromStorageString(remote.repeatEndDate),
                            repeatType = remote.repeatType,
                            weeklyDays = remote.weeklyDays,
                            monthlyDay = remote.monthlyDay,
                            periodLengthDays = remote.periodLengthDays,
                            lastGeneratedUntil = remote.lastGeneratedUntil
                                .takeIf(String::isNotBlank)
                                ?.let(AppDate::fromStorageString),
                            remoteId = remote.id,
                            createdAt = remote.createdAt,
                            updatedAt = remote.updatedAt,
                            deletedAt = null,
                            syncDirty = false,
                        ).normalized()
                    val localId = if (existing != null) {
                        recurringTemplateDao.updateTemplate(template)
                        existing.id
                    } else {
                        recurringTemplateDao.insertTemplate(template)
                    }
                    templateIdByRemoteId[remote.id] = localId
                }

            payload.todos
                .forEach { remote ->
                    if (remote.id.isBlank()) return@forEach
                    val existing = todoDao.getTodoByRemoteId(remote.id)
                    if (remote.deletedAt.isNotBlank()) {
                        existing?.let { todoDao.updateTodo(it.copy(deletedAt = remote.deletedAt, syncDirty = false)) }
                        return@forEach
                    }
                    if (remote.title.isBlank()) return@forEach
                    val todo =
                        TodoItem(
                            id = existing?.id ?: 0,
                            title = remote.title,
                            description = remote.description,
                            categoryId = categoryIdByRemoteId[remote.categoryId],
                            startDate = AppDate.fromStorageString(remote.startDate),
                            endDate = AppDate.fromStorageString(remote.endDate),
                            isCompleted = remote.completed,
                            recurringTemplateId = templateIdByRemoteId[remote.recurringTemplateId],
                            recurringOccurrenceDate = remote.recurringOccurrenceDate
                                .takeIf(String::isNotBlank)
                                ?.let(AppDate::fromStorageString),
                            remoteId = remote.id,
                            createdAt = remote.createdAt,
                            updatedAt = remote.updatedAt,
                            deletedAt = null,
                            syncDirty = false,
                        ).normalized()
                    if (existing != null) {
                        todoDao.updateTodo(todo)
                    } else {
                        todoDao.insertTodo(todo)
                    }
                }
        }
    }

    fun syncFromServer() {
        viewModelScope.launch {
            val cursor = syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null)
            val payload = withContext(Dispatchers.IO) {
                syncApiClient.getChanges(authSession.accessToken(), cursor).getOrNull()
            } ?: return@launch
            importSyncPayload(payload.payload)
            saveSyncCursor(payload.serverCursor)
        }
    }

    fun fullSync(onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val payload = dirtySyncPayload()
            val result = withContext(Dispatchers.IO) {
                syncApiClient.fullSync(authSession.accessToken(), payload, syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null))
            }
            result.getOrNull()?.let {
                importSyncPayload(it.payload)
                clearDirty(payload)
                saveSyncCursor(it.serverCursor)
            }
            onComplete(result.isSuccess)
        }
    }

    private suspend fun uploadDirtyChanges() {
        val payload = dirtySyncPayload()
        if (payload.categories.isEmpty() && payload.todos.isEmpty() && payload.recurringTemplates.isEmpty()) return
        val result = withContext(Dispatchers.IO) {
            syncApiClient.postChanges(authSession.accessToken(), payload, syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null))
        }
        if (result.isSuccess) {
            result.getOrNull()?.let {
                importSyncPayload(it.payload)
                saveSyncCursor(it.serverCursor)
            }
            clearDirty(payload)
        }
    }

    private suspend fun dirtySyncPayload(): SyncPayload {
        val categories = categoryDao.getDirtyCategories()
        val categoryRemoteIdsByLocalId = categoryDao.getAllCategoriesSnapshot().associate { it.id to it.remoteId }
        val templates = recurringTemplateDao.getDirtyTemplates()
        val templateRemoteIdsByLocalId = recurringTemplateDao.getAllTemplatesSnapshot().associate { it.id to it.remoteId }
        return SyncPayload(
            categories = categories.map { it.toRemoteCategory() },
            todos = todoDao.getDirtyTodos().map { todo ->
                todo.toRemoteTodo(categoryRemoteIdsByLocalId, templateRemoteIdsByLocalId)
            },
            recurringTemplates = templates.map { template ->
                template.toRemoteRecurringTemplate(categoryRemoteIdsByLocalId)
            },
        )
    }

    private suspend fun clearDirty(payload: SyncPayload) {
        payload.categories.map(RemoteCategory::id).takeIf(List<String>::isNotEmpty)?.let {
            categoryDao.clearDirtyByRemoteIds(it)
        }
        payload.todos.map(RemoteTodo::id).takeIf(List<String>::isNotEmpty)?.let {
            todoDao.clearDirtyByRemoteIds(it)
        }
        payload.recurringTemplates.map(RemoteRecurringTemplate::id).takeIf(List<String>::isNotEmpty)?.let {
            recurringTemplateDao.clearDirtyByRemoteIds(it)
        }
    }

    private fun saveSyncCursor(serverCursor: String) {
        if (serverCursor.isNotBlank()) {
            syncPreferences.edit().putString(KEY_LAST_SYNC_CURSOR, serverCursor).apply()
        }
    }

    fun clearVoiceInputState() {
        _voiceInputState.value = VoiceInputUiState.Idle
    }

    fun updateTodo(updatedItem: TodoItem) {
        viewModelScope.launch {
            todoDao.updateTodo(
                updatedItem
                    .normalized()
                    .copy(recurringTemplateId = null, recurringOccurrenceDate = null)
                    .withUpdatedSyncMetadata(),
            )
            uploadDirtyChanges()
        }
    }

    fun removeTodosByIds(idsToRemove: Set<Long>) {
        if (idsToRemove.isEmpty()) return

        viewModelScope.launch {
            todoDao.markDeletedByIds(idsToRemove.toList(), nowIso())
            uploadDirtyChanges()
        }
    }

    fun toggleTodoCompletion(id: Long) {
        viewModelScope.launch {
            todoDao.toggleCompletion(id)
            todos.value.firstOrNull { it.id == id }?.let { todo ->
                todoDao.updateTodo(todo.copy(isCompleted = !todo.isCompleted).withUpdatedSyncMetadata())
            }
            uploadDirtyChanges()
        }
    }

    fun deleteTodo(id: Long) {
        viewModelScope.launch {
            todoDao.markDeleted(id, nowIso())
            uploadDirtyChanges()
        }
    }

    fun syncRecurringSchedules() {
        viewModelScope.launch {
            syncRecurringSchedulesForDatabase(database)
        }
    }

    fun addRecurringTemplate(template: RecurringTemplate) {
        viewModelScope.launch {
            database.withTransaction {
                val normalizedTemplate = template.normalized().copy(id = 0, lastGeneratedUntil = null).withSyncMetadata()
                val id = recurringTemplateDao.insertTemplate(normalizedTemplate)
                syncRecurringTemplate(database, normalizedTemplate.copy(id = id))
            }
            uploadDirtyChanges()
        }
    }

    fun deleteRecurringTemplate(templateId: Long) {
        viewModelScope.launch {
            database.withTransaction {
                todoDao.detachCompletedTodosByTemplateId(templateId)
                todoDao.deleteIncompleteTodosByTemplateId(templateId)
                recurringTemplateDao.markDeleted(templateId, nowIso())
            }
            uploadDirtyChanges()
        }
    }

    fun categoryName(categoryId: Long?): String = categoryId?.let { id ->
        categories.value.firstOrNull { it.id == id }?.name
    }.orEmpty()

    fun categoryIdForName(name: String): Long? = categories.value.firstOrNull { it.name == name.trim() }?.id

    fun addCategory(name: String, onAdded: (Category) -> Unit = {}) {
        val normalizedName = name.trim()
        if (normalizedName.isBlank()) return

        viewModelScope.launch {
            if (categories.value.any { it.name == normalizedName }) return@launch

            val nextSortOrder = (categories.value.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val category = Category(name = normalizedName, sortOrder = nextSortOrder).withSyncMetadata()
            val id = categoryDao.insertCategory(category)
            if (id > 0L) {
                onAdded(category.copy(id = id))
                uploadDirtyChanges()
            }
        }
    }

    fun updateCategory(categoryId: Long, newName: String) {
        val normalizedName = newName.trim()
        if (normalizedName.isBlank()) return

        viewModelScope.launch {
            if (categories.value.any { it.id != categoryId && it.name == normalizedName }) return@launch

            categories.value.firstOrNull { it.id == categoryId }?.let { category ->
                categoryDao.updateCategory(category.copy(name = normalizedName).withUpdatedSyncMetadata())
                uploadDirtyChanges()
            }
        }
    }

    fun deleteCategory(categoryId: Long) {
        if (categories.value.none { it.id == categoryId }) return

        viewModelScope.launch {
            database.withTransaction {
                todoDao.clearCategory(categoryId)
                recurringTemplateDao.clearCategory(categoryId)
                categoryDao.markDeleted(categoryId, nowIso())
            }
            uploadDirtyChanges()
        }
    }

    fun reorderCategories(orderedCategories: List<Category>) {
        viewModelScope.launch {
            categoryDao.updateCategories(
                orderedCategories.mapIndexed { index, category ->
                    category.copy(sortOrder = index).withUpdatedSyncMetadata()
                },
            )
            uploadDirtyChanges()
        }
    }

    fun exportToJson(): String {
        val root =
            JSONObject().apply {
                put(
                    "categories",
                    JSONArray().apply {
                        categories.value.forEach { category ->
                            put(
                                JSONObject().apply {
                                    put("name", category.name)
                                    put("sortOrder", category.sortOrder)
                                },
                            )
                        }
                    },
                )
                put(
                    "todos",
                    JSONArray().apply {
                        todos.value.forEach { todo ->
                            put(
                                JSONObject().apply {
                                    put("title", todo.title)
                                    put("description", todo.description)
                                    put("category", categoryName(todo.categoryId))
                                    put("startDate", todo.startDate.toStorageString())
                                    put("endDate", todo.endDate.toStorageString())
                                    put("isCompleted", todo.isCompleted)
                                    put("scheduleType", todo.scheduleType.name)
                                    put("status", todo.status.name)
                                    put("priority", todo.priority.name)
                                    put("completionMode", todo.completionMode.name)
                                    if (!todo.originalText.isNullOrBlank()) put("originalText", todo.originalText)
                                    if (!todo.recurrenceRule?.expression.isNullOrBlank()) put("recurrenceRule", todo.recurrenceRule?.expression)
                                    if (!todo.reminderRule?.expression.isNullOrBlank()) put("reminderRule", todo.reminderRule?.expression)
                                    if (todo.recurringTemplateId != null) {
                                        put("recurringTemplateId", todo.recurringTemplateId)
                                    }
                                    if (todo.recurringOccurrenceDate != null) {
                                        put("recurringOccurrenceDate", todo.recurringOccurrenceDate.toStorageString())
                                    }
                                },
                            )
                        }
                    },
                )
                put(
                    "recurringTemplates",
                    JSONArray().apply {
                        recurringTemplates.value.forEach { template ->
                            put(
                                JSONObject().apply {
                                    put("id", template.id)
                                    put("title", template.title)
                                    put("description", template.description)
                                    put("category", categoryName(template.categoryId))
                                    put("repeatStartDate", template.repeatStartDate.toStorageString())
                                    put("repeatEndDate", template.repeatEndDate.toStorageString())
                                    put("repeatType", template.repeatType)
                                    put("weeklyDays", template.weeklyDays)
                                    put("monthlyDay", template.monthlyDay)
                                    put("periodLengthDays", template.periodLengthDays)
                                    if (template.lastGeneratedUntil != null) {
                                        put("lastGeneratedUntil", template.lastGeneratedUntil.toStorageString())
                                    }
                                },
                            )
                        }
                    },
                )
            }

        return root.toString(4)
    }

    suspend fun importFromJson(jsonString: String): Int = try {
        val root = JSONObject(jsonString)
        val importedCategories = root.optJSONArray("categories")
        val importedTemplates = root.optJSONArray("recurringTemplates")
        val importedTodos = root.optJSONArray("todos")
        val existingKeys = todos.value.mapTo(linkedSetOf()) { todo -> todo.toImportKey(::categoryName) }
        val templateIdMap = mutableMapOf<Long, Long>()
        var addedCount = 0

        database.withTransaction {
            if (importedCategories != null) {
                val existingCategoryNames = categoryDao.getCategoriesSnapshot().mapTo(mutableSetOf(), Category::name)
                var nextSortOrder = (categoryDao.getCategoriesSnapshot().maxOfOrNull { it.sortOrder } ?: -1) + 1
                for (index in 0 until importedCategories.length()) {
                    val raw = importedCategories.get(index)
                    val name = when (raw) {
                        is JSONObject -> raw.optString("name", "")
                        else -> raw.toString()
                    }.trim()
                    if (name.isNotBlank() && existingCategoryNames.add(name)) {
                        val sortOrder = (raw as? JSONObject)?.optInt("sortOrder", nextSortOrder) ?: nextSortOrder
                        categoryDao.insertCategory(Category(name = name, sortOrder = sortOrder).withSyncMetadata())
                        nextSortOrder = maxOf(nextSortOrder, sortOrder + 1)
                    }
                }
            }

            val categoryIdsByName = categoryDao.getCategoriesSnapshot().associate { it.name to it.id }

            if (importedTemplates != null) {
                val existingTemplates = recurringTemplateDao.getTemplatesSnapshot()
                val existingTemplateIdsByKey =
                    existingTemplates.associate { template -> template.toImportKey(::categoryName) to template.id }

                for (index in 0 until importedTemplates.length()) {
                    val source = importedTemplates.getJSONObject(index)
                    val originalId = source.optLong("id", 0L)
                    val template = source.toRecurringTemplate(categoryIdsByName).normalized()
                    val existingId = existingTemplateIdsByKey[template.toImportKey(::categoryName)]
                    val mappedId = existingId ?: recurringTemplateDao.insertTemplate(template.copy(id = 0).withSyncMetadata())
                    if (originalId > 0L) {
                        templateIdMap[originalId] = mappedId
                    }
                }
            }

            if (importedTodos != null) {
                for (index in 0 until importedTodos.length()) {
                    val item = importedTodos.getJSONObject(index).toTodoItem(templateIdMap, categoryIdsByName).normalized()
                    val key = item.toImportKey(::categoryName)
                    if (existingKeys.add(key)) {
                        todoDao.insertTodo(item.withSyncMetadata())
                        addedCount++
                    }
                }
            }
        }

        syncRecurringSchedulesForDatabase(database)
        uploadDirtyChanges()

        addedCount
    } catch (_: Exception) {
        -1
    }
}

private fun JSONObject.toTodoItem(
    templateIdMap: Map<Long, Long> = emptyMap(),
    categoryIdsByName: Map<String, Long> = emptyMap(),
): TodoItem {
    val importedTemplateId = if (has("recurringTemplateId")) optLong("recurringTemplateId", 0L) else 0L
    val mappedTemplateId = templateIdMap[importedTemplateId]
    val occurrenceDate = optString("recurringOccurrenceDate", "")

    return TodoItem(
        title = getString("title"),
        description = optString("description", ""),
        categoryId = categoryIdsByName[optString("category", "").trim()],
        startDate = AppDate.fromStorageString(getString("startDate")),
        endDate = AppDate.fromStorageString(getString("endDate")),
        isCompleted = optBoolean("isCompleted", false),
        recurringTemplateId = mappedTemplateId,
        recurringOccurrenceDate = occurrenceDate.takeIf(String::isNotBlank)?.let(AppDate::fromStorageString),
        scheduleType = ScheduleType.entries.firstOrNull { it.name == optString("scheduleType", ScheduleType.PERIODIC_TASK.name) } ?: ScheduleType.PERIODIC_TASK,
        status = ScheduleStatus.entries.firstOrNull { it.name == optString("status", ScheduleStatus.ACTIVE.name) } ?: ScheduleStatus.ACTIVE,
        priority = Priority.entries.firstOrNull { it.name == optString("priority", Priority.NORMAL.name) } ?: Priority.NORMAL,
        originalText = optString("originalText", "").takeIf(String::isNotBlank),
        recurrenceRule = optString("recurrenceRule", "").takeIf(String::isNotBlank)?.let(::RecurrenceRule),
        reminderRule = optString("reminderRule", "").takeIf(String::isNotBlank)?.let(::ReminderRule),
        completionMode = CompletionMode.entries.firstOrNull { it.name == optString("completionMode", CompletionMode.CHECK.name) } ?: CompletionMode.CHECK,
    )
}

private fun JSONObject.toRecurringTemplate(categoryIdsByName: Map<String, Long> = emptyMap()): RecurringTemplate = RecurringTemplate(
    title = getString("title"),
    description = optString("description", ""),
    categoryId = categoryIdsByName[optString("category", "").trim()],
    repeatStartDate = AppDate.fromStorageString(getString("repeatStartDate")),
    repeatEndDate = AppDate.fromStorageString(getString("repeatEndDate")),
    repeatType = optString("repeatType", RecurrenceTypes.DAILY),
    weeklyDays = optString("weeklyDays", ""),
    monthlyDay = optInt("monthlyDay", 1),
    periodLengthDays = optInt("periodLengthDays", 1),
    lastGeneratedUntil = optString("lastGeneratedUntil", "")
        .takeIf(String::isNotBlank)
        ?.let(AppDate::fromStorageString),
)

private fun TodoItem.normalized(): TodoItem = copy(
    title = title.trim(),
    description = description.trim(),
)

private fun TodoItem.withSyncMetadata(): TodoItem {
    val now = nowIso()
    return copy(
        createdAt = createdAt.ifBlank { now },
        updatedAt = updatedAt.ifBlank { now },
        syncDirty = true,
    )
}

private fun TodoItem.withUpdatedSyncMetadata(): TodoItem = copy(
    updatedAt = nowIso(),
    syncDirty = true,
)

private fun RecurringTemplate.normalized(): RecurringTemplate {
    val cleanType = when (repeatType) {
        RecurrenceTypes.WEEKLY -> RecurrenceTypes.WEEKLY
        RecurrenceTypes.MONTHLY -> RecurrenceTypes.MONTHLY
        else -> RecurrenceTypes.DAILY
    }
    val cleanStart = repeatStartDate
    val cleanEnd = maxOf(repeatEndDate, cleanStart)

    return copy(
        title = title.trim(),
        description = description.trim(),
        repeatStartDate = cleanStart,
        repeatEndDate = cleanEnd,
        repeatType = cleanType,
        weeklyDays = normalizedWeeklyDays(),
        monthlyDay = monthlyDay.coerceIn(1, 31),
        periodLengthDays = periodLengthDays.coerceAtLeast(1),
    )
}

private fun Category.withSyncMetadata(): Category {
    val now = nowIso()
    return copy(
        createdAt = createdAt.ifBlank { now },
        updatedAt = updatedAt.ifBlank { now },
        syncDirty = true,
    )
}

private fun Category.withUpdatedSyncMetadata(): Category = copy(
    updatedAt = nowIso(),
    syncDirty = true,
)

private fun RecurringTemplate.withSyncMetadata(): RecurringTemplate {
    val now = nowIso()
    return copy(
        createdAt = createdAt.ifBlank { now },
        updatedAt = updatedAt.ifBlank { now },
        syncDirty = true,
    )
}

private fun RecurringTemplate.withUpdatedSyncMetadata(): RecurringTemplate = copy(
    updatedAt = nowIso(),
    syncDirty = true,
)

private fun Category.toRemoteCategory(): RemoteCategory = RemoteCategory(
    id = remoteId,
    name = name,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt.orEmpty(),
)

private fun TodoItem.toRemoteTodo(
    categoryRemoteIdsByLocalId: Map<Long, String>,
    templateRemoteIdsByLocalId: Map<Long, String>,
): RemoteTodo = RemoteTodo(
    id = remoteId,
    title = title,
    description = description,
    categoryId = categoryId?.let { categoryRemoteIdsByLocalId[it] }.orEmpty(),
    startDate = startDate.toStorageString(),
    endDate = endDate.toStorageString(),
    completed = isCompleted,
    recurringTemplateId = recurringTemplateId?.let { templateRemoteIdsByLocalId[it] }.orEmpty(),
    recurringOccurrenceDate = recurringOccurrenceDate?.toStorageString().orEmpty(),
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt.orEmpty(),
)

private fun RecurringTemplate.toRemoteRecurringTemplate(
    categoryRemoteIdsByLocalId: Map<Long, String>,
): RemoteRecurringTemplate = RemoteRecurringTemplate(
    id = remoteId,
    title = title,
    description = description,
    categoryId = categoryId?.let { categoryRemoteIdsByLocalId[it] }.orEmpty(),
    repeatStartDate = repeatStartDate.toStorageString(),
    repeatEndDate = repeatEndDate.toStorageString(),
    repeatType = repeatType,
    weeklyDays = weeklyDays,
    monthlyDay = monthlyDay,
    periodLengthDays = periodLengthDays,
    lastGeneratedUntil = lastGeneratedUntil?.toStorageString().orEmpty(),
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt.orEmpty(),
)

private fun nowIso(): String = Instant.now().toString()

private fun TodoItem.toImportKey(categoryNameForId: (Long?) -> String): TodoImportKey = TodoImportKey(
    title = title,
    description = description,
    categoryName = categoryNameForId(categoryId),
    startDate = startDate,
    endDate = endDate,
    isCompleted = isCompleted,
)

private fun RecurringTemplate.toImportKey(categoryNameForId: (Long?) -> String): RecurringTemplateImportKey = RecurringTemplateImportKey(
    title = title,
    description = description,
    categoryName = categoryNameForId(categoryId),
    repeatStartDate = repeatStartDate,
    repeatEndDate = repeatEndDate,
    repeatType = repeatType,
    weeklyDays = normalizedWeeklyDays(),
    monthlyDay = monthlyDay,
    periodLengthDays = periodLengthDays,
)
