package com.lunarafilm.cineprompt.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Direct Plex client for NVIDIA Shield Pro:
 * - Uses 4-character TV PIN flow (`strong=false`) for effortless `plex.tv/link` sign-in.
 * - Discovers the user's Plex Media Servers directly from the Shield, preferring **local LAN**
 *   connections first so library checks are sub-50ms and work even if PMS is LAN-only.
 * - Matches movies by IMDb GUID first (exact), then title + year.
 */
class PlexClient(
    private val secrets: SecretStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedServers: List<PlexServerInfo> = emptyList()

    @Volatile
    private var serversFetchedAt: Long = 0L

    private val lookupCache = ConcurrentHashMap<String, PlexMatch?>()

    val isConnected: Boolean
        get() = !secrets.plexToken.isNullOrBlank()

    private fun baseHeaders(token: String? = null): Request.Builder.() -> Unit = {
        header("Accept", "application/json")
        header("X-Plex-Product", "Cineprompt TV")
        header("X-Plex-Version", "1.0.0")
        header("X-Plex-Client-Identifier", secrets.plexClientId)
        header("X-Plex-Platform", "Android TV")
        header("X-Plex-Device", "NVIDIA Shield")
        if (!token.isNullOrBlank()) {
            header("X-Plex-Token", token)
        }
    }

    /** Create a 4-character TV link PIN (`plex.tv/link`). */
    suspend fun createTvPin(): Result<PlexPinState> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://plex.tv/api/v2/pins?strong=false")
                .apply(baseHeaders())
                .post("".toRequestBody(null))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Plex PIN request failed (HTTP ${resp.code})")
                val body = json.decodeFromString<PlexPinResponse>(resp.body?.string().orEmpty())
                val id = body.id ?: error("Missing Plex PIN id")
                val code = body.code ?: error("Missing Plex PIN code")
                PlexPinState(id = id, code = code)
            }
        }
    }

    /** Poll until user claims the 4-character PIN on `plex.tv/link`. Returns authToken or null. */
    suspend fun pollPin(pinId: Long): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://plex.tv/api/v2/pins/$pinId")
                .apply(baseHeaders())
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Plex PIN poll failed (HTTP ${resp.code})")
                val body = json.decodeFromString<PlexPinResponse>(resp.body?.string().orEmpty())
                val token = body.authToken?.takeIf { it.isNotBlank() }
                if (token != null) {
                    secrets.plexToken = token
                    cachedServers = emptyList()
                    serversFetchedAt = 0L
                    lookupCache.clear()
                }
                token
            }
        }
    }

    suspend fun discoverServers(forceRefresh: Boolean = false): List<PlexServerInfo> = withContext(Dispatchers.IO) {
        val token = secrets.plexToken ?: return@withContext emptyList()
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedServers.isNotEmpty() && now - serversFetchedAt < 5 * 60_000L) {
            return@withContext cachedServers
        }
        val servers = runCatching {
            val req = Request.Builder()
                .url("https://plex.tv/api/v2/resources?includeHttps=1&includeRelays=1")
                .apply(baseHeaders(token))
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val raw = json.decodeFromString<List<PlexResourceDto>>(resp.body?.string().orEmpty())
                raw.mapNotNull { res ->
                    val provides = res.provides.orEmpty().split(",")
                    if (!provides.contains("server")) return@mapNotNull null
                    val id = res.clientIdentifier?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val conns = res.connections.orEmpty()
                        .mapNotNull { c ->
                            val uri = c.uri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            PlexConnectionInfo(
                                uri = uri.trimEnd('/'),
                                local = c.local == true,
                                relay = c.relay == true,
                            )
                        }
                        // On NVIDIA Shield Pro (home LAN), prefer local direct connections first!
                        .sortedBy { c ->
                            val localScore = if (c.local) 0 else 2
                            val relayScore = if (c.relay) 4 else 0
                            val httpsBonus = if (c.uri.startsWith("https://")) 0 else 1
                            localScore + relayScore + httpsBonus
                        }
                    if (conns.isEmpty()) return@mapNotNull null
                    PlexServerInfo(
                        name = res.name ?: "Plex Server",
                        machineId = id,
                        accessToken = res.accessToken?.takeIf { it.isNotBlank() } ?: token,
                        connections = conns,
                    )
                }
            }
        }.getOrDefault(emptyList())

        if (servers.isNotEmpty()) {
            cachedServers = servers
            serversFetchedAt = now
            secrets.plexServerName = servers.joinToString(", ") { it.name }
        }
        servers
    }

    suspend fun lookupMovie(film: QueueFilm): PlexMatch? = withContext(Dispatchers.IO) {
        if (!isConnected || film.title.isBlank()) return@withContext null
        val cacheKey = "${film.imdbId.orEmpty()}|${film.title}|${film.year}"
        if (lookupCache.containsKey(cacheKey)) return@withContext lookupCache[cacheKey]

        val servers = discoverServers()
        for (server in servers) {
            val metas = searchServer(server, film.title)
            val hit = matchMeta(metas, film)
            if (hit?.ratingKey != null) {
                val match = PlexMatch(
                    machineId = server.machineId,
                    ratingKey = hit.ratingKey,
                    serverName = server.name,
                    matched = true,
                )
                lookupCache[cacheKey] = match
                return@withContext match
            }
        }
        lookupCache[cacheKey] = null
        null
    }

    fun disconnect() {
        secrets.clearPlex()
        cachedServers = emptyList()
        serversFetchedAt = 0L
        lookupCache.clear()
    }

    private fun searchServer(server: PlexServerInfo, title: String): List<PlexMetaDto> {
        val encoded = URLEncoder.encode(title, "UTF-8")
        for (conn in server.connections.take(3)) {
            val url = "${conn.uri}/hubs/search?query=$encoded&limit=8"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("X-Plex-Token", server.accessToken)
                .header("X-Plex-Product", "Cineprompt TV")
                .get()
                .build()
            val list: List<PlexMetaDto>? = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val parsed = json.decodeFromString<PlexSearchEnvelope>(resp.body?.string().orEmpty())
                    val container = parsed.mediaContainer ?: return@runCatching emptyList<PlexMetaDto>()
                    buildList<PlexMetaDto> {
                        container.hub.orEmpty().forEach { h ->
                            addAll(h.metadata.orEmpty())
                            addAll(h.directory.orEmpty())
                        }
                        addAll(container.metadata.orEmpty())
                    }
                }
            }.getOrNull()
            if (list != null) return list
        }
        return emptyList()
    }

    internal fun matchMeta(items: List<PlexMetaDto>, film: QueueFilm): PlexMetaDto? {
        val imdb = film.imdbId?.trim()?.lowercase().orEmpty()
        val year = film.year.trim()
        val wantTitle = film.title.trim().lowercase()

        fun isMovie(item: PlexMetaDto): Boolean =
            item.type.isNullOrBlank() || item.type.equals("movie", ignoreCase = true)

        if (imdb.isNotEmpty()) {
            val byImdb = items.firstOrNull { item ->
                !item.ratingKey.isNullOrBlank() && isMovie(item) && item.allGuids().any { it.contains(imdb) }
            }
            if (byImdb != null) return byImdb
        }

        return items.firstOrNull { item ->
            if (item.ratingKey.isNullOrBlank() || !isMovie(item)) return@firstOrNull false
            val names = listOfNotNull(item.title, item.originalTitle).map { it.trim().lowercase() }
            if (wantTitle !in names) return@firstOrNull false
            if (year.isNotEmpty() && item.year != null && item.year.toString() != year) return@firstOrNull false
            true
        }
    }

    @Serializable
    private data class PlexPinResponse(
        val id: Long? = null,
        val code: String? = null,
        val authToken: String? = null,
    )

    @Serializable
    private data class PlexResourceDto(
        val name: String? = null,
        val provides: String? = null,
        val clientIdentifier: String? = null,
        val accessToken: String? = null,
        val connections: List<PlexConnDto>? = null,
    )

    @Serializable
    private data class PlexConnDto(
        val uri: String? = null,
        val local: Boolean? = null,
        val relay: Boolean? = null,
    )

    @Serializable
    private data class PlexSearchEnvelope(
        @kotlinx.serialization.SerialName("MediaContainer")
        val mediaContainer: PlexMediaContainerDto? = null,
    )

    @Serializable
    private data class PlexMediaContainerDto(
        @kotlinx.serialization.SerialName("Hub")
        val hub: List<PlexHubDto>? = null,
        @kotlinx.serialization.SerialName("Metadata")
        val metadata: List<PlexMetaDto>? = null,
    )

    @Serializable
    private data class PlexHubDto(
        @kotlinx.serialization.SerialName("Metadata")
        val metadata: List<PlexMetaDto>? = null,
        @kotlinx.serialization.SerialName("Directory")
        val directory: List<PlexMetaDto>? = null,
    )

    @Serializable
    internal data class PlexMetaDto(
        val ratingKey: String? = null,
        val title: String? = null,
        val originalTitle: String? = null,
        val year: Int? = null,
        val type: String? = null,
        val guid: String? = null,
        @kotlinx.serialization.SerialName("Guid")
        val guidList: List<PlexGuidDto>? = null,
    ) {
        fun allGuids(): List<String> = buildList {
            if (!guid.isNullOrBlank()) add(guid.lowercase())
            guidList.orEmpty().forEach { g ->
                if (!g.id.isNullOrBlank()) add(g.id.lowercase())
            }
        }
    }

    @Serializable
    internal data class PlexGuidDto(val id: String? = null)
}
