package com.elfred434.loadtify.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Shared HTTP & JSON infrastructure used by [com.elfred434.loadtify.data.update.AppUpdater]
 * and all catalog, metadata, cover, and lyrics providers.
 */
object HttpClients {

    const val CHROME_DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val MOBILE_WEB_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    data class HttpTextResponse(
        val statusCode: Int,
        val body: String?,
        val retryAfterHeader: String? = null
    ) {
        val isSuccessful: Boolean get() = statusCode in 200..299
    }

    suspend fun getResponse(
        url: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = CHROME_DESKTOP_UA
    ): HttpTextResponse? = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8,en;q=0.7")
            headers.forEach { (k, v) -> builder.header(k, v) }
            okHttp.newCall(builder.build()).execute().use { resp ->
                HttpTextResponse(
                    statusCode = resp.code,
                    body = resp.body?.string(),
                    retryAfterHeader = resp.header("Retry-After")
                )
            }
        }.getOrNull()
    }

    suspend fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = CHROME_DESKTOP_UA
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8,en;q=0.7")
            headers.forEach { (k, v) -> builder.header(k, v) }
            okHttp.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    suspend fun postJson(
        url: String,
        bodyJson: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = CHROME_DESKTOP_UA
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
            headers.forEach { (k, v) -> builder.header(k, v) }
            okHttp.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    suspend fun getBytes(
        url: String,
        userAgent: String = MOBILE_WEB_UA
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .build()
            okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.bytes()?.takeIf { it.size > 512 }
            }
        }.getOrNull()
    }

    suspend fun resolveRedirectUrl(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", MOBILE_WEB_UA)
                .build()
            okHttp.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrDefault(url)
    }
}
