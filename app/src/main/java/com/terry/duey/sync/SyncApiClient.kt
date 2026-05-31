package com.terry.duey.sync

import android.util.Log
import com.terry.duey.BuildConfig
import com.terry.duey.auth.AuthenticationExpiredException
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class SyncPayload(
    val categories: List<RemoteCategory>,
    val todos: List<RemoteTodo>,
    val recurringTemplates: List<RemoteRecurringTemplate>,
)

data class SyncResponse(
    val serverCursor: String,
    val payload: SyncPayload,
)

data class RemoteCategory(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String,
)

data class RemoteTodo(
    val id: String,
    val title: String,
    val description: String,
    val categoryId: String,
    val startDate: String,
    val endDate: String,
    val completed: Boolean,
    val recurringTemplateId: String,
    val recurringOccurrenceDate: String,
    val displayPolicy: String,
    val status: String,
    val priority: String,
    val originalText: String,
    val recurrenceRule: String,
    val reminderRule: String,
    val completionMode: String,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String,
)

data class RemoteRecurringTemplate(
    val id: String,
    val title: String,
    val description: String,
    val categoryId: String,
    val repeatStartDate: String,
    val repeatEndDate: String,
    val repeatType: String,
    val weeklyDays: String,
    val monthlyDay: Int,
    val periodLengthDays: Int,
    val lastGeneratedUntil: String,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String,
)

class SyncApiClient {
    fun getChanges(accessToken: String?, since: String? = null): Result<SyncResponse> = runCatching {
        val sinceQuery = since
            ?.takeIf(String::isNotBlank)
            ?.let { "?since=${URLEncoder.encode(it, StandardCharsets.UTF_8.name())}" }
            .orEmpty()
        Log.d(TAG, "GET /api/sync/v1/changes start since=${since.orEmpty()}")
        val connection =
            (URL("${BuildConfig.SERVER_BASE_URL.trimEnd('/')}/api/sync/v1/changes$sinceQuery").openConnection() as HttpURLConnection)
                .apply {
                    requestMethod = "GET"
                    if (!accessToken.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                    connectTimeout = 10_000
                    readTimeout = 15_000
                }
        val responseCode = connection.responseCode
        val responseText = if (responseCode in 200..299) {
            Log.d(TAG, "GET /api/sync/v1/changes success status=$responseCode")
            BufferedReader(connection.inputStream.reader()).use { it.readText() }
        } else {
            val errorText = connection.errorStream?.reader()?.use { it.readText() }.orEmpty()
            Log.w(TAG, "GET /api/sync/v1/changes failed status=$responseCode")
            if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
                throw AuthenticationExpiredException()
            }
            throw IllegalStateException(errorText.ifBlank { "Sync failed." })
        }
        JSONObject(responseText).toSyncResponse().also { response ->
            Log.d(TAG, "GET /api/sync/v1/changes parsed cursor=${response.serverCursor} ${response.payload.summary()}")
        }
    }.onFailure { Log.w(TAG, "GET /api/sync/v1/changes error", it) }

    fun postChanges(accessToken: String?, payload: SyncPayload, baseCursor: String? = null): Result<SyncResponse> = postSync(accessToken, "changes", payload, baseCursor)

    fun fullSync(accessToken: String?, payload: SyncPayload, baseCursor: String? = null): Result<SyncResponse> = postSync(accessToken, "full", payload, baseCursor)

    private fun postSync(
        accessToken: String?,
        path: String,
        payload: SyncPayload,
        baseCursor: String?,
    ): Result<SyncResponse> = runCatching {
        Log.d(TAG, "POST /api/sync/v1/$path start baseCursor=${baseCursor.orEmpty()} ${payload.summary()}")
        val body = payload.toRequestJson(baseCursor).toString().toByteArray(StandardCharsets.UTF_8)
        val connection =
            (URL("${BuildConfig.SERVER_BASE_URL.trimEnd('/')}/api/sync/v1/$path").openConnection() as HttpURLConnection)
                .apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    if (!accessToken.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $accessToken")
                    }
                    connectTimeout = 10_000
                    readTimeout = 15_000
                }
        connection.outputStream.use { it.write(body) }
        val responseCode = connection.responseCode
        val responseText = if (responseCode in 200..299) {
            Log.d(TAG, "POST /api/sync/v1/$path success status=$responseCode")
            BufferedReader(connection.inputStream.reader()).use { it.readText() }
        } else {
            val errorText = connection.errorStream?.reader()?.use { it.readText() }.orEmpty()
            Log.w(TAG, "POST /api/sync/v1/$path failed status=$responseCode")
            if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
                throw AuthenticationExpiredException()
            }
            throw IllegalStateException(errorText.ifBlank { "Sync upload failed." })
        }
        JSONObject(responseText).toSyncResponse().also { response ->
            Log.d(TAG, "POST /api/sync/v1/$path parsed cursor=${response.serverCursor} ${response.payload.summary()}")
        }
    }.onFailure { Log.w(TAG, "POST /api/sync/v1/$path error", it) }

    private fun JSONObject.toSyncResponse(): SyncResponse = SyncResponse(
        serverCursor = optString("serverCursor"),
        payload = toSyncPayload(),
    )

    private fun JSONObject.toSyncPayload(): SyncPayload = SyncPayload(
        categories = optJSONArray("categories").orEmpty().mapObjects { json ->
            RemoteCategory(
                id = json.optString("id"),
                name = json.optString("name"),
                sortOrder = json.optInt("sortOrder"),
                createdAt = json.optString("createdAt"),
                updatedAt = json.optString("updatedAt"),
                deletedAt = json.optString("deletedAt"),
            )
        },
        todos = optJSONArray("todos").orEmpty().mapObjects { json ->
            RemoteTodo(
                id = json.optString("id"),
                title = json.optString("title"),
                description = json.optString("description"),
                categoryId = json.optString("categoryId"),
                startDate = json.optString("startDate"),
                endDate = json.optString("endDate"),
                completed = json.optBoolean("completed"),
                recurringTemplateId = json.optString("recurringTemplateId"),
                recurringOccurrenceDate = json.optString("recurringOccurrenceDate"),
                displayPolicy = json.optString("displayPolicy", "DATE_RANGE"),
                status = json.optString("status", "ACTIVE"),
                priority = json.optString("priority", "NORMAL"),
                originalText = json.optString("originalText"),
                recurrenceRule = json.optString("recurrenceRule"),
                reminderRule = json.optString("reminderRule"),
                completionMode = json.optString("completionMode", "CHECK"),
                createdAt = json.optString("createdAt"),
                updatedAt = json.optString("updatedAt"),
                deletedAt = json.optString("deletedAt"),
            )
        },
        recurringTemplates = optJSONArray("recurringTemplates").orEmpty().mapObjects { json ->
            RemoteRecurringTemplate(
                id = json.optString("id"),
                title = json.optString("title"),
                description = json.optString("description"),
                categoryId = json.optString("categoryId"),
                repeatStartDate = json.optString("repeatStartDate"),
                repeatEndDate = json.optString("repeatEndDate"),
                repeatType = json.optString("repeatType"),
                weeklyDays = json.optString("weeklyDays"),
                monthlyDay = json.optInt("monthlyDay", 1),
                periodLengthDays = json.optInt("periodLengthDays", 1),
                lastGeneratedUntil = json.optString("lastGeneratedUntil"),
                createdAt = json.optString("createdAt"),
                updatedAt = json.optString("updatedAt"),
                deletedAt = json.optString("deletedAt"),
            )
        },
    )

    private fun SyncPayload.toRequestJson(baseCursor: String?): JSONObject = JSONObject().apply {
        if (!baseCursor.isNullOrBlank()) {
            put("baseCursor", baseCursor)
        }
        put("categories", JSONArray().apply { categories.forEach { put(it.toJson()) } })
        put("todos", JSONArray().apply { todos.forEach { put(it.toJson()) } })
        put("recurringTemplates", JSONArray().apply { recurringTemplates.forEach { put(it.toJson()) } })
    }

    private fun RemoteCategory.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("sortOrder", sortOrder)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("deletedAt", deletedAt)
    }

    private fun RemoteTodo.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("description", description)
        put("categoryId", categoryId)
        put("startDate", startDate)
        put("endDate", endDate)
        put("completed", completed)
        put("recurringTemplateId", recurringTemplateId)
        put("recurringOccurrenceDate", recurringOccurrenceDate)
        put("displayPolicy", displayPolicy)
        put("status", status)
        put("priority", priority)
        put("originalText", originalText)
        put("recurrenceRule", recurrenceRule)
        put("reminderRule", reminderRule)
        put("completionMode", completionMode)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("deletedAt", deletedAt)
    }

    private fun RemoteRecurringTemplate.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("description", description)
        put("categoryId", categoryId)
        put("repeatStartDate", repeatStartDate)
        put("repeatEndDate", repeatEndDate)
        put("repeatType", repeatType)
        put("weeklyDays", weeklyDays)
        put("monthlyDay", monthlyDay)
        put("periodLengthDays", periodLengthDays)
        put("lastGeneratedUntil", lastGeneratedUntil)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("deletedAt", deletedAt)
    }

    private fun JSONArray?.orEmpty(): JSONArray = this ?: JSONArray()

    private fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> = (0 until length()).map { index -> transform(getJSONObject(index)) }

    private fun SyncPayload.summary(): String = "categories=${categories.size}, todos=${todos.size}, recurringTemplates=${recurringTemplates.size}"

    private companion object {
        const val TAG = "DueySyncApi"
    }
}
