package com.lunarafilm.cineprompt.tv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

sealed interface FetchCoreResult {
    data class Updated(val payload: CorePayload) : FetchCoreResult
    data object NotModified : FetchCoreResult
    data class AuthRequired(val reason: String) : FetchCoreResult
    data class Failed(val reason: String) : FetchCoreResult
}

sealed interface StatePushResult {
    data object Ok : StatePushResult
    data class Stale(val serverEntry: FilmStateEntry) : StatePushResult
    data class AuthRequired(val reason: String) : StatePushResult
    data class Failed(val reason: String) : StatePushResult
}

class CinepromptApi(
    private val context: Context,
    private val secrets: SecretStore,
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false) // Detect 302 bounces to Cloudflare Access login cleanly!
        .build()

    private val cacheFile: File
        get() = File(context.filesDir, "core_cache.json")

    private val localStateFile: File
        get() = File(context.filesDir, "film_state_local.json")

    private fun buildRequest(path: String): Request.Builder {
        val base = secrets.siteUrl.trimEnd('/')
        val builder = Request.Builder()
            .url("$base$path")
            .header("Accept", "application/json")
            .header("User-Agent", "CinepromptTV/1.0 (AndroidTV; NvidiaShield)")

        val clientId = secrets.cfClientId
        val clientSecret = secrets.cfClientSecret
        if (clientId.isNotBlank() && clientSecret.isNotBlank()) {
            builder.header("CF-Access-Client-Id", clientId)
            builder.header("CF-Access-Client-Secret", clientSecret)
        }
        return builder
    }

    private fun isAccessBounce(code: Int, location: String?, contentType: String?): Boolean {
        if (code == 401 || code == 403) return true
        if (code in 300..399 && location?.contains("cloudflareaccess.com", ignoreCase = true) == true) {
            return true
        }
        if (contentType?.contains("text/html", ignoreCase = true) == true) return true
        return false
    }

    suspend fun loadCachedOrSeedCore(): CorePayload = withContext(Dispatchers.IO) {
        if (cacheFile.exists()) {
            runCatching {
                json.decodeFromString<CorePayload>(cacheFile.readText(Charsets.UTF_8))
            }.getOrNull()?.let { return@withContext it }
        }
        runCatching {
            context.assets.open("seed_core.json").bufferedReader(Charsets.UTF_8).use {
                json.decodeFromString<CorePayload>(it.readText())
            }
        }.getOrElse { CorePayload() }
    }

    suspend fun fetchRemoteCore(forceRefresh: Boolean = false): FetchCoreResult = withContext(Dispatchers.IO) {
        try {
            val reqBuilder = buildRequest("/data/core.json")
            val etag = secrets.lastCoreEtag
            if (!forceRefresh && !etag.isNullOrBlank() && cacheFile.exists()) {
                reqBuilder.header("If-None-Match", etag)
            }
            client.newCall(reqBuilder.get().build()).execute().use { resp ->
                if (resp.code == 304) return@withContext FetchCoreResult.NotModified
                val contentType = resp.header("Content-Type")
                val location = resp.header("Location")
                if (isAccessBounce(resp.code, location, contentType)) {
                    return@withContext FetchCoreResult.AuthRequired(
                        "Cloudflare Access rejected the request (HTTP ${resp.code}). Configure your Service Token in Setup."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext FetchCoreResult.Failed("HTTP ${resp.code} fetching picks")
                }
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<CorePayload>(body)
                cacheFile.writeText(body, Charsets.UTF_8)
                resp.header("ETag")?.let { secrets.lastCoreEtag = it }
                FetchCoreResult.Updated(parsed)
            }
        } catch (e: Exception) {
            FetchCoreResult.Failed(e.message ?: "Network unavailable")
        }
    }

    suspend fun checkHealth(): Result<HealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildRequest("/api/health").get().build()
            client.newCall(req).execute().use { resp ->
                val location = resp.header("Location")
                val contentType = resp.header("Content-Type")
                if (isAccessBounce(resp.code, location, contentType)) {
                    error("Cloudflare Access blocked /api/health (HTTP ${resp.code}). Verify your Service Token and Access Service Auth policy.")
                }
                if (!resp.isSuccessful) error("HTTP ${resp.code} from /api/health")
                val text = resp.body?.string().orEmpty()
                json.decodeFromString<HealthResponse>(text)
            }
        }
    }

    suspend fun fetchRemoteState(): Result<Map<Int, FilmStateEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildRequest("/api/state").get().build()
            client.newCall(req).execute().use { resp ->
                if (isAccessBounce(resp.code, resp.header("Location"), resp.header("Content-Type"))) {
                    throw AuthException("Cloudflare Access unauthorized (HTTP ${resp.code})")
                }
                if (!resp.isSuccessful) error("HTTP ${resp.code} from /api/state")
                val body = resp.body?.string().orEmpty()
                val parsed = json.decodeFromString<RemoteStateResponse>(body)
                parsed.films.associate { it.tmdbId to it.toEntry() }
            }
        }
    }

    suspend fun pushState(tmdbId: Int, entry: FilmStateEntry): StatePushResult = withContext(Dispatchers.IO) {
        try {
            val payload = StateWriteBody(
                tmdbId = tmdbId,
                status = entry.status,
                snoozeUntil = entry.snoozeUntil,
                notes = entry.notes,
                rating = entry.rating,
                updatedAt = entry.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                film = entry.film,
            )
            // Encode explicit nulls for cleared fields so /api/state matches web behavior (`'key' in body`).
            val explicitJson = Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = true
            }
            val raw = explicitJson.encodeToString(StateWriteBody.serializer(), payload)
            val req = buildRequest("/api/state")
                .post(raw.toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(req).execute().use { resp ->
                if (isAccessBounce(resp.code, resp.header("Location"), resp.header("Content-Type"))) {
                    return@withContext StatePushResult.AuthRequired("Cloudflare Access blocked state write")
                }
                if (resp.code == 409) {
                    val text = resp.body?.string().orEmpty()
                    val parsed = runCatching { json.decodeFromString<StaleStateResponse>(text) }.getOrNull()
                    val serverEntry = parsed?.film?.toEntry() ?: FilmStateEntry(status = null, updatedAt = 0L)
                    return@withContext StatePushResult.Stale(serverEntry)
                }
                if (!resp.isSuccessful) {
                    return@withContext StatePushResult.Failed("HTTP ${resp.code}")
                }
                StatePushResult.Ok
            }
        } catch (e: Exception) {
            StatePushResult.Failed(e.message ?: "Offline")
        }
    }

    suspend fun triggerRebuildSync(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildRequest("/api/sync")
                .post("{}".toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(req).execute().use { resp ->
                if (isAccessBounce(resp.code, resp.header("Location"), resp.header("Content-Type"))) {
                    error("Cloudflare Access blocked /api/sync")
                }
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Sync trigger failed (HTTP ${resp.code}): $text")
                "Rebuild workflow triggered — fresh picks deploy in ~2 minutes."
            }
        }
    }

    suspend fun loadLocalState(): Map<Int, FilmStateEntry> = withContext(Dispatchers.IO) {
        if (!localStateFile.exists()) return@withContext emptyMap()
        runCatching {
            val raw = json.decodeFromString<Map<String, FilmStateEntry>>(localStateFile.readText(Charsets.UTF_8))
            raw.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }.toMap()
        }.getOrDefault(emptyMap())
    }

    suspend fun saveLocalState(map: Map<Int, FilmStateEntry>) = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = json.encodeToString(
                kotlinx.serialization.builtins.MapSerializer(
                    kotlinx.serialization.serializer<String>(),
                    FilmStateEntry.serializer(),
                ),
                map.mapKeys { it.key.toString() },
            )
            localStateFile.writeText(encoded, Charsets.UTF_8)
        }
    }

    class AuthException(message: String) : Exception(message)

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
