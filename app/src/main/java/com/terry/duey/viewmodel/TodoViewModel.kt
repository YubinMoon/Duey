package com.terry.duey.viewmodel

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.terry.duey.ai.ParsedScheduleDraft
import com.terry.duey.ai.ScheduleVoiceParser
import com.terry.duey.auth.AuthApiClient
import com.terry.duey.auth.AuthSession
import com.terry.duey.auth.AuthenticationExpiredException
import com.terry.duey.data.AppDatabase
import com.terry.duey.data.normalizedWeeklyDays
import com.terry.duey.data.syncRecurringTemplate
import com.terry.duey.model.AppDate
import com.terry.duey.model.Category
import com.terry.duey.model.CompletionMode
import com.terry.duey.model.DisplayPolicy
import com.terry.duey.model.Priority
import com.terry.duey.model.RecurrenceRule
import com.terry.duey.model.RecurrenceTypes
import com.terry.duey.model.RecurringTemplate
import com.terry.duey.model.ReminderRule
import com.terry.duey.model.ScheduleStatus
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import com.terry.duey.data.syncRecurringSchedules as syncRecurringSchedulesForDatabase

private val todoListComparator =
    compareBy<TodoItem>({ it.startDate }, { it.endDate }, { it.title }, { it.id })

private val recurringTemplateComparator =
    compareBy<RecurringTemplate>({ it.repeatStartDate }, { it.title }, { it.id })

private val categoryComparator =
    compareBy<Category>({ it.sortOrder }, { it.name })

private const val SYNC_PREFS = "duey_sync"
private const val KEY_LAST_SYNC_CURSOR = "last_sync_cursor"
private const val KEY_LAST_SYNCED_AT = "last_synced_at"
private const val KEY_LAST_SYNC_ATTEMPTED_AT = "last_sync_attempted_at"
private const val SYNC_LOG_TAG = "DueySync"

class TodoViewModel(application: Application) : AndroidViewModel(application) {
    sealed interface VoiceInputUiState {
        data object Idle : VoiceInputUiState
        data object Processing : VoiceInputUiState
        data class DraftReady(val draft: ParsedScheduleDraft) : VoiceInputUiState
        data class Error(val message: String) : VoiceInputUiState
    }

    data class SyncStatusUiState(
        val isSyncing: Boolean = false,
        val lastSyncedAt: String? = null,
        val lastAttemptedAt: String? = null,
        val lastServerCursor: String? = null,
        val lastErrorMessage: String? = null,
        val pendingCategories: Int = 0,
        val pendingTodos: Int = 0,
        val pendingRecurringTemplates: Int = 0,
    ) {
        val pendingChanges: Int
            get() = pendingCategories + pendingTodos + pendingRecurringTemplates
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
    private val _syncStatus = MutableStateFlow(initialSyncStatus())
    val voiceInputState: StateFlow<VoiceInputUiState> = _voiceInputState
    val syncStatus: StateFlow<SyncStatusUiState> = _syncStatus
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
        viewModelScope.launch {
            updatePendingChangeCounts()
        }
        runInitialSync()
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
            handleAuthFailure(result.exceptionOrNull())
            _voiceInputState.value = result.fold(
                onSuccess = { VoiceInputUiState.DraftReady(it) },
                onFailure = { VoiceInputUiState.Error(it.message ?: "음성 일정 변환에 실패했습니다.") },
            )
        }
    }

    fun signInWithGoogle(idToken: String?) {
        Log.d(SYNC_LOG_TAG, "signInWithGoogle called tokenPresent=${!idToken.isNullOrBlank()}")
        if (idToken.isNullOrBlank()) {
            Log.w(SYNC_LOG_TAG, "signInWithGoogle aborted: token is blank")
            _voiceInputState.value = VoiceInputUiState.Error("Google 로그인 토큰을 가져오지 못했습니다.")
            return
        }
        viewModelScope.launch {
            Log.d(SYNC_LOG_TAG, "signInWithGoogle requesting server JWT")
            val result = withContext(Dispatchers.IO) { authApiClient.loginWithGoogle(idToken) }
            result.fold(
                onSuccess = {
                    Log.d(SYNC_LOG_TAG, "signInWithGoogle success: saving tokens")
                    authSession.save(it.accessToken, it.refreshToken)
                    importFreshInstallData(it.accessToken)
                },
                onFailure = {
                    Log.w(SYNC_LOG_TAG, "signInWithGoogle failed", it)
                    _voiceInputState.value = VoiceInputUiState.Error(it.message ?: "로그인에 실패했습니다.")
                },
            )
        }
    }

    private suspend fun importFreshInstallData(accessToken: String) {
        if (todos.value.isNotEmpty() || categories.value.isNotEmpty() || recurringTemplates.value.isNotEmpty()) return

        markSyncAttemptStarted()
        val result = withContext(Dispatchers.IO) {
            syncApiClient.getChanges(accessToken)
        }
        val payload = result.getOrNull() ?: run {
            handleAuthFailure(result.exceptionOrNull())
            markSyncFailed(result.exceptionOrNull(), "초기 데이터 가져오기에 실패했습니다.")
            return
        }

        importSyncPayload(payload.payload)
        saveSyncCursor(payload.serverCursor)
        markSyncSucceeded(payload.serverCursor)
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
                        val insertedId = categoryDao.insertCategory(category)
                        if (insertedId > 0L) {
                            insertedId
                        } else {
                            categoryDao.getCategoryByName(remote.name)?.id ?: -1L
                        }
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
                            displayPolicy = DisplayPolicy.entries.firstOrNull { it.name == remote.displayPolicy } ?: DisplayPolicy.DATE_RANGE,
                            status = ScheduleStatus.entries.firstOrNull { it.name == remote.status } ?: ScheduleStatus.ACTIVE,
                            priority = Priority.entries.firstOrNull { it.name == remote.priority } ?: Priority.NORMAL,
                            originalText = remote.originalText.takeIf(String::isNotBlank),
                            recurrenceRule = remote.recurrenceRule.takeIf(String::isNotBlank)?.let(::RecurrenceRule),
                            reminderRule = remote.reminderRule.takeIf(String::isNotBlank)?.let(::ReminderRule),
                            completionMode = CompletionMode.entries.firstOrNull { it.name == remote.completionMode } ?: CompletionMode.CHECK,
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
            pullServerChanges()
        }
    }

    private fun runInitialSync() {
        viewModelScope.launch {
            Log.i(SYNC_LOG_TAG, "Initial sync start")
            syncRecurringSchedulesForDatabase(database)
            ensureSyncMetadata()
            uploadDirtyChanges()
            pullServerChanges()
            Log.i(SYNC_LOG_TAG, "Initial sync finished")
        }
    }

    private suspend fun pullServerChanges() {
        val cursor = syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null)
        if (!canAttemptRemoteSync()) {
            updatePendingChangeCounts()
            Log.d(SYNC_LOG_TAG, "Pull changes skipped: not logged in")
            return
        }
        markSyncAttemptStarted()
        Log.i(SYNC_LOG_TAG, "Pull changes start cursor=${cursor.orEmpty()}")
        val result = withContext(Dispatchers.IO) {
            syncApiClient.getChanges(authSession.accessToken(), cursor)
        }
        val payload = result.getOrNull() ?: run {
            handleAuthFailure(result.exceptionOrNull())
            Log.w(SYNC_LOG_TAG, "Pull changes failed")
            markSyncFailed(result.exceptionOrNull(), "서버 변경사항을 가져오지 못했습니다.")
            return
        }
        importSyncPayload(payload.payload)
        saveSyncCursor(payload.serverCursor)
        markSyncSucceeded(payload.serverCursor)
        Log.i(SYNC_LOG_TAG, "Pull changes success cursor=${payload.serverCursor} ${payload.payload.summary()}")
    }

    private suspend fun ensureSyncMetadata() {
        val categories = categoryDao.getCategoriesMissingSyncMetadata()
        val templates = recurringTemplateDao.getTemplatesMissingSyncMetadata()
        val todos = todoDao.getTodosMissingSyncMetadata()
        if (categories.isEmpty() && templates.isEmpty() && todos.isEmpty()) return

        Log.i(
            SYNC_LOG_TAG,
            "Backfill sync metadata categories=${categories.size}, todos=${todos.size}, recurringTemplates=${templates.size}",
        )
        database.withTransaction {
            categoryDao.updateCategories(categories.map { it.withMissingSyncMetadata() })
            recurringTemplateDao.updateTemplates(templates.map { it.withMissingSyncMetadata() })
            todoDao.updateTodos(todos.map { it.withMissingSyncMetadata() })
        }
    }

    fun fullSync(onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            ensureSyncMetadata()
            val payload = dirtySyncPayload()
            if (!canAttemptRemoteSync()) {
                _syncStatus.update {
                    it.copy(
                        isSyncing = false,
                        lastErrorMessage = "로그인이 필요합니다.",
                    )
                }
                updatePendingChangeCounts(payload)
                onComplete(false)
                return@launch
            }
            markSyncAttemptStarted()
            Log.i(SYNC_LOG_TAG, "Full sync start ${payload.summary()}")
            val result = withContext(Dispatchers.IO) {
                syncApiClient.fullSync(authSession.accessToken(), payload, syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null))
            }
            result.getOrNull()?.let {
                importSyncPayload(it.payload)
                clearDirty(payload)
                saveSyncCursor(it.serverCursor)
                markSyncSucceeded(it.serverCursor)
                Log.i(SYNC_LOG_TAG, "Full sync success cursor=${it.serverCursor} ${it.payload.summary()}")
            } ?: run {
                handleAuthFailure(result.exceptionOrNull())
                Log.w(SYNC_LOG_TAG, "Full sync failed", result.exceptionOrNull())
                markSyncFailed(result.exceptionOrNull(), "전체 동기화에 실패했습니다.")
            }
            if (result.isSuccess) {
                Log.i(SYNC_LOG_TAG, "Full sync finished")
            }
            onComplete(result.isSuccess)
        }
    }

    private suspend fun uploadDirtyChanges() {
        val payload = dirtySyncPayload()
        if (payload.isEmpty()) {
            Log.d(SYNC_LOG_TAG, "Upload skipped: no dirty changes")
            updatePendingChangeCounts(payload)
            return
        }
        if (!canAttemptRemoteSync()) {
            Log.d(SYNC_LOG_TAG, "Upload skipped: not logged in")
            updatePendingChangeCounts(payload)
            return
        }
        markSyncAttemptStarted()
        Log.i(SYNC_LOG_TAG, "Upload dirty changes start ${payload.summary()}")
        val result = withContext(Dispatchers.IO) {
            syncApiClient.postChanges(authSession.accessToken(), payload, syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null))
        }
        if (result.isSuccess) {
            result.getOrNull()?.let {
                importSyncPayload(it.payload)
                saveSyncCursor(it.serverCursor)
                Log.i(SYNC_LOG_TAG, "Upload dirty changes success cursor=${it.serverCursor} ${it.payload.summary()}")
            }
            clearDirty(payload)
            markSyncSucceeded(result.getOrNull()?.serverCursor)
        } else {
            handleAuthFailure(result.exceptionOrNull())
            Log.w(SYNC_LOG_TAG, "Upload dirty changes failed", result.exceptionOrNull())
            markSyncFailed(result.exceptionOrNull(), "로컬 변경사항을 업로드하지 못했습니다.")
        }
    }

    fun logout() {
        authSession.clear()
        clearSyncCursor()
        _syncStatus.update {
            it.copy(
                isSyncing = false,
                lastServerCursor = null,
                lastErrorMessage = null,
            )
        }
        viewModelScope.launch {
            updatePendingChangeCounts()
        }
    }

    private fun handleAuthFailure(throwable: Throwable?) {
        if (throwable is AuthenticationExpiredException) {
            logout()
        }
    }

    private fun initialSyncStatus(): SyncStatusUiState = SyncStatusUiState(
        lastSyncedAt = syncPreferences.getString(KEY_LAST_SYNCED_AT, null),
        lastAttemptedAt = syncPreferences.getString(KEY_LAST_SYNC_ATTEMPTED_AT, null),
        lastServerCursor = syncPreferences.getString(KEY_LAST_SYNC_CURSOR, null),
    )

    private fun markSyncAttemptStarted() {
        val now = nowIso()
        syncPreferences.edit().putString(KEY_LAST_SYNC_ATTEMPTED_AT, now).apply()
        _syncStatus.update {
            it.copy(
                isSyncing = true,
                lastAttemptedAt = now,
                lastErrorMessage = null,
            )
        }
    }

    private suspend fun markSyncSucceeded(serverCursor: String?) {
        val now = nowIso()
        syncPreferences.edit().putString(KEY_LAST_SYNCED_AT, now).apply()
        _syncStatus.update {
            it.copy(
                isSyncing = false,
                lastSyncedAt = now,
                lastServerCursor = serverCursor?.takeIf(String::isNotBlank) ?: it.lastServerCursor,
                lastErrorMessage = null,
            )
        }
        updatePendingChangeCounts()
    }

    private suspend fun markSyncFailed(throwable: Throwable?, fallbackMessage: String) {
        _syncStatus.update {
            it.copy(
                isSyncing = false,
                lastErrorMessage = syncFailureMessage(throwable, fallbackMessage),
            )
        }
        updatePendingChangeCounts()
    }

    private suspend fun updatePendingChangeCounts(payload: SyncPayload? = null) {
        val pendingPayload = payload ?: dirtySyncPayload()
        _syncStatus.update {
            it.copy(
                pendingCategories = pendingPayload.categories.size,
                pendingTodos = pendingPayload.todos.size,
                pendingRecurringTemplates = pendingPayload.recurringTemplates.size,
            )
        }
    }

    private fun syncFailureMessage(throwable: Throwable?, fallbackMessage: String): String = throwable?.message?.takeIf(String::isNotBlank) ?: fallbackMessage

    private fun canAttemptRemoteSync(): Boolean = !authSession.accessToken().isNullOrBlank() || isLoggedIn.value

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
            _syncStatus.update { it.copy(lastServerCursor = serverCursor) }
            Log.d(SYNC_LOG_TAG, "Saved sync cursor=$serverCursor")
        }
    }

    private fun clearSyncCursor() {
        syncPreferences.edit().remove(KEY_LAST_SYNC_CURSOR).apply()
        _syncStatus.update { it.copy(lastServerCursor = null) }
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
            todoDao.toggleCompletion(id, nowIso())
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
            ensureSyncMetadata()
            uploadDirtyChanges()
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
            val now = nowIso()
            database.withTransaction {
                todoDao.detachCompletedTodosByTemplateId(templateId, now)
                todoDao.markIncompleteTodosDeletedByTemplateId(templateId, now)
                recurringTemplateDao.markDeleted(templateId, now)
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
            val now = nowIso()
            database.withTransaction {
                todoDao.clearCategory(categoryId, now)
                recurringTemplateDao.clearCategory(categoryId, now)
                categoryDao.markDeleted(categoryId, now)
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
}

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

private fun TodoItem.withMissingSyncMetadata(): TodoItem {
    val now = nowIso()
    return copy(
        remoteId = remoteId.ifBlank { UUID.randomUUID().toString() },
        createdAt = createdAt.ifBlank { now },
        updatedAt = updatedAt.ifBlank { now },
        syncDirty = true,
    )
}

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

private fun Category.withMissingSyncMetadata(): Category {
    val now = nowIso()
    return copy(
        remoteId = remoteId.ifBlank { UUID.randomUUID().toString() },
        createdAt = createdAt.ifBlank { now },
        updatedAt = updatedAt.ifBlank { now },
        syncDirty = true,
    )
}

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

private fun RecurringTemplate.withMissingSyncMetadata(): RecurringTemplate {
    val now = nowIso()
    return copy(
        remoteId = remoteId.ifBlank { UUID.randomUUID().toString() },
        createdAt = createdAt.ifBlank { now },
        updatedAt = updatedAt.ifBlank { now },
        syncDirty = true,
    )
}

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
    displayPolicy = displayPolicy.name,
    status = status.name,
    priority = priority.name,
    originalText = originalText.orEmpty(),
    recurrenceRule = recurrenceRule?.expression.orEmpty(),
    reminderRule = reminderRule?.expression.orEmpty(),
    completionMode = completionMode.name,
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

private fun SyncPayload.isEmpty(): Boolean = categories.isEmpty() && todos.isEmpty() && recurringTemplates.isEmpty()

private fun SyncPayload.summary(): String = "categories=${categories.size}, todos=${todos.size}, recurringTemplates=${recurringTemplates.size}"

private fun nowIso(): String = Instant.now().toString()
