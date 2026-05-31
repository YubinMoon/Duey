package com.terry.duey.ai

import com.terry.duey.BuildConfig
import com.terry.duey.auth.AuthenticationExpiredException
import com.terry.duey.model.AppDate
import com.terry.duey.model.CompletionMode
import com.terry.duey.model.DisplayPolicy
import com.terry.duey.model.Priority
import com.terry.duey.model.RecurrenceRule
import com.terry.duey.model.ReminderRule
import com.terry.duey.model.ScheduleStatus
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

data class ParsedScheduleDraft(
    val title: String,
    val description: String,
    val category: String,
    val startDate: AppDate,
    val endDate: AppDate,
    val displayPolicy: DisplayPolicy,
    val status: ScheduleStatus,
    val priority: Priority,
    val completionMode: CompletionMode,
    val originalText: String?,
    val recurrenceRule: RecurrenceRule?,
    val reminderRule: ReminderRule?,
)

class ScheduleVoiceParser {
    fun parseAudio(audioBytes: ByteArray, mimeType: String, accessToken: String?): Result<ParsedScheduleDraft> {
        val canUseDebugAuth = BuildConfig.APP_ENV == "debug" && BuildConfig.DEBUG_IMPLICIT_AUTH_ENABLED
        if (accessToken.isNullOrBlank() && !canUseDebugAuth) {
            return Result.failure(IllegalStateException("Login is required."))
        }
        if (audioBytes.isEmpty()) {
            return Result.failure(IllegalStateException("Voice data is empty."))
        }

        return runCatching {
            val boundary = "DueyBoundary${UUID.randomUUID()}"
            val connection =
                (URL("${BuildConfig.SERVER_BASE_URL.trimEnd('/')}/api/ai/schedule/voice").openConnection() as HttpURLConnection)
                    .apply {
                        requestMethod = "POST"
                        if (!accessToken.isNullOrBlank()) {
                            setRequestProperty("Authorization", "Bearer $accessToken")
                        }
                        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                        doOutput = true
                        connectTimeout = 10_000
                        readTimeout = 20_000
                    }

            connection.outputStream.use { output ->
                OutputStreamWriter(output).use { writer ->
                    writer.write("--$boundary\r\n")
                    writer.write("Content-Disposition: form-data; name=\"mimeType\"\r\n\r\n")
                    writer.write(mimeType)
                    writer.write("\r\n")
                    writer.write("--$boundary\r\n")
                    writer.write("Content-Disposition: form-data; name=\"audio\"; filename=\"voice.m4a\"\r\n")
                    writer.write("Content-Type: $mimeType\r\n\r\n")
                    writer.flush()
                    output.write(audioBytes)
                    output.flush()
                    writer.write("\r\n--$boundary--\r\n")
                }
            }

            val responseCode = connection.responseCode
            val responseText = if (responseCode in 200..299) {
                BufferedReader(connection.inputStream.reader()).use { it.readText() }
            } else {
                val errorText = connection.errorStream?.reader()?.use { it.readText() }.orEmpty()
                if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    throw AuthenticationExpiredException()
                }
                throw IllegalStateException(errorText.ifBlank { "Failed to parse voice schedule." })
            }
            val json = JSONObject(responseText)
            val title = json.getString("title").trim()
            require(title.isNotBlank()) { "Title could not be parsed." }

            val today = AppDate.today()
            val start = parseDateOrToday(
                json.optString("startDate", json.optString("start_date", "")),
                today,
            )
            ParsedScheduleDraft(
                title = title,
                description = json.optString("description", "").trim(),
                category = json.optString("category", "").trim(),
                startDate = start,
                endDate = parseDateOrToday(
                    json.optString("endDate", json.optString("end_date", "")),
                    start,
                ).let { if (it < start) start else it },
                displayPolicy = parseDisplayPolicy(
                    json.optString("displayPolicy", json.optString("display_policy", "")),
                ),
                status = parseScheduleStatus(
                    json.optString("status", json.optString("schedule_status", "")),
                ),
                priority = parsePriority(json.optString("priority")),
                completionMode = parseCompletionMode(
                    json.optString("completionMode", json.optString("completion_mode", "")),
                ),
                originalText = json.optString("originalText", json.optString("original_text", "")).trim()
                    .ifBlank { null },
                recurrenceRule = json.optString(
                    "recurrenceRule",
                    json.optString("recurrence_rule", ""),
                ).trim().ifBlank { null }?.let(::RecurrenceRule),
                reminderRule = json.optString("reminderRule", json.optString("reminder_rule", ""))
                    .trim().ifBlank { null }?.let(::ReminderRule),
            )
        }
    }

    private fun parseDisplayPolicy(raw: String): DisplayPolicy = runCatching {
        DisplayPolicy.valueOf(raw.trim().uppercase())
    }.getOrDefault(DisplayPolicy.DATE_RANGE)

    private fun parseScheduleStatus(raw: String): ScheduleStatus = runCatching {
        ScheduleStatus.valueOf(raw.trim().uppercase())
    }.getOrDefault(ScheduleStatus.ACTIVE)

    private fun parsePriority(raw: String): Priority = runCatching {
        Priority.valueOf(raw.trim().uppercase())
    }.getOrDefault(Priority.NORMAL)

    private fun parseCompletionMode(raw: String): CompletionMode = runCatching {
        CompletionMode.valueOf(raw.trim().uppercase())
    }.getOrDefault(CompletionMode.CHECK)

    private fun parseDateOrToday(raw: String, fallback: AppDate): AppDate = runCatching {
        val parsed = LocalDate.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_DATE)
        AppDate(parsed.year, parsed.monthValue, parsed.dayOfMonth)
    }.getOrDefault(fallback)
}
