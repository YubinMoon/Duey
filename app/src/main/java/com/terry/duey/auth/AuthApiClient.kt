package com.terry.duey.auth

import android.util.Log
import com.terry.duey.BuildConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
)

class AuthApiClient {
    fun loginWithGoogle(idToken: String): Result<AuthTokens> = runCatching {
        val url = "${BuildConfig.SERVER_BASE_URL.trimEnd('/')}/api/auth/google"
        Log.d(
            TAG,
            "POST /api/auth/google start url=$url tokenLength=${idToken.length} debugImplicitAuth=${BuildConfig.DEBUG_IMPLICIT_AUTH_ENABLED}",
        )
        val connection =
            (URL(url).openConnection() as HttpURLConnection)
                .apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 15_000
                }
        val body = JSONObject().put("idToken", idToken).toString()
        OutputStreamWriter(connection.outputStream).use { it.write(body) }
        val responseCode = connection.responseCode
        val responseText = if (responseCode in 200..299) {
            Log.d(TAG, "POST /api/auth/google success status=$responseCode")
            BufferedReader(connection.inputStream.reader()).use { it.readText() }
        } else {
            val errorText = connection.errorStream?.reader()?.use { it.readText() }.orEmpty()
            Log.w(TAG, "POST /api/auth/google failed status=$responseCode body=$errorText")
            throw IllegalStateException(errorText.ifBlank { "로그인에 실패했습니다." })
        }
        val json = JSONObject(responseText)
        AuthTokens(
            accessToken = json.getString("accessToken"),
            refreshToken = json.getString("refreshToken"),
        ).also {
            Log.d(
                TAG,
                "POST /api/auth/google parsed accessTokenLength=${it.accessToken.length}, refreshTokenLength=${it.refreshToken.length}",
            )
        }
    }.onFailure { Log.w(TAG, "POST /api/auth/google error", it) }

    private companion object {
        const val TAG = "DueyAuthApi"
    }
}
