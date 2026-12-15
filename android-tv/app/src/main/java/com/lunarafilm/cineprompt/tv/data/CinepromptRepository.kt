package com.lunarafilm.cineprompt.tv.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

/**
 * Single source of truth for Cineprompt TV:
 * - Instant startup from disk cache / bundled offline seed (`seed_core.json`).
 * - Two-way D1 state sync via Cloudflare Access Service Token (newest write wins).
 * - Automatic LAN/remote Plex library availability lookup for visible films.
 */
class CinepromptRepository(
    val secrets: SecretStore,
    val api: CinepromptApi,
    val plex: PlexClient,
    private val onStateChanged: suspend () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val pushSeq = AtomicLong(0L)

    private val _core = MutableStateFlow(CorePayload())
    val core: StateFlow<CorePayload> = _core.asStateFlow()

    private val _stateMap = MutableStateFlow<Map<Int, FilmStateEntry>>(emptyMap())
    val stateMap: StateFlow<Map<Int, FilmStateEntry>> = _stateMap.asStateFlow()

    private val _syncState = MutableStateFlow(SyncState.CHECKING)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    private val _plexMatches = MutableStateFlow<Map<Int, PlexMatch?>>(emptyMap())
    val plexMatches: StateFlow<Map<Int, PlexMatch?>> = _plexMatches.asStateFlow()

    @Volatile
    private var initialized = false

    suspend fun ensureLoaded() {
        if (initialized) return
        val cachedCore = api.loadCachedOrSeedCore()
        val cachedState = api.loadLocalState()
        _core.value = cachedCore
        _stateMap.value = cachedState
        initialized = true
    }

    suspend fun syncAll(forceCore: Boolean = false): SyncState = syncMutex.withLock {
        ensureLoaded()
        _syncState.value = SyncState.CHECKING

        var authBlocked = false
        var hadError = false
        var note: String? = null

        when (val coreRes = api.fetchRemoteCore(forceRefresh = forceCore)) {
            is FetchCoreResult.Updated -> {
                _core.value = coreRes.payload
                note = "Refreshed picks (${coreRes.payload.generatedAt.take(10)})"
            }
            is FetchCoreResult.NotModified -> {
                note = "Picks up to date"
            }
            is FetchCoreResult.AuthRequired -> {
                authBlocked = true
                note = coreRes.reason
            }
            is FetchCoreResult.Failed -> {
                hadError = true
                note = coreRes.reason
            }
        }

        if (!authBlocked) {
            val remoteStateRes = api.fetchRemoteState()
            if (remoteStateRes.isSuccess) {
                val remote = remoteStateRes.getOrThrow()
                val local = _stateMap.value.toMutableMap()
                val merged = LinkedHashMap(local)
                val toPush = mutableListOf<Int>()

                for ((id, remoteEntry) in remote) {
                    val mine = local[id]
                    if (mine == null || mine.updatedAt <= remoteEntry.updatedAt) {
                        merged[id] = remoteEntry.copy(film = remoteEntry.film ?: mine?.film)
                    } else {
                        toPush.add(id)
                    }
                }
                for (id in local.keys) {
                    if (!remote.containsKey(id)) toPush.add(id)
                }

                _stateMap.value = merged
                api.saveLocalState(merged)

                var allPushed = true
                for (id in toPush) {
                    val entry = merged[id] ?: continue
                    if (entry.isEmpty()) continue
                    when (val pushRes = api.pushState(id, entry)) {
                        is StatePushResult.Ok -> Unit
                        is StatePushResult.Stale -> adoptRemote(id, pushRes.serverEntry)
                        is StatePushResult.AuthRequired -> {
                            authBlocked = true
                            allPushed = false
                        }
                        is StatePushResult.Failed -> allPushed = false
                    }
                }
                if (!allPushed) hadError = true
            } else {
                val ex = remoteStateRes.exceptionOrNull()
                if (ex is CinepromptApi.AuthException) {
                    authBlocked = true
                    note = ex.message
                } else {
                    hadError = true
                    note = ex?.message ?: "Offline"
                }
            }
        }

        val finalState = when {
            authBlocked -> SyncState.AUTH_NEEDED
            hadError -> SyncState.OFFLINE
            else -> SyncState.SYNCED
        }
        _syncState.value = finalState
        _syncMessage.value = note
        runCatching { onStateChanged() }
        finalState
    }

    fun refreshAsync(forceCore: Boolean = false) {
        scope.launch {
            syncAll(forceCore = forceCore)
            probeVisiblePlex()
        }
    }

    fun probeVisiblePlex() {
        if (!plex.isConnected) return
        scope.launch {
            val sel = FilmEngine.selectTonight(_core.value, _stateMap.value)
            val targets = buildList {
                sel.tonight?.let(::add)
                addAll(sel.focus.take(4))
                sel.wildcard?.let(::add)
            }.distinctBy { it.tmdbId }
            checkPlexAvailability(targets)
        }
    }

    fun checkPlexAvailability(films: List<QueueFilm>) {
        if (!plex.isConnected || films.isEmpty()) return
        scope.launch {
            val missing = films.filter { it.tmdbId > 0 && !_plexMatches.value.containsKey(it.tmdbId) }
            if (missing.isEmpty()) return@launch
            val results = missing.take(8).map { film ->
                async(Dispatchers.IO) {
                    film.tmdbId to plex.lookupMovie(film)
                }
            }.awaitAll()
            _plexMatches.update { current ->
                val next = LinkedHashMap(current)
                for ((id, match) in results) next[id] = match
                next
            }
        }
    }

    fun clearPlexCache() {
        _plexMatches.value = emptyMap()
    }

    // ---- Film choice mutations (local-first + async Cloudflare D1 sync) ----

    fun snoozeNotTonight(film: QueueFilm) {
        val tomorrow = FilmEngine.tomorrowIso(LocalDate.now())
        patchFilm(film.tmdbId, film) { cur ->
            cur.copy(snoozeUntil = tomorrow)
        }
    }

    fun toggleShortlist(film: QueueFilm) {
        patchFilm(film.tmdbId, film) { cur ->
            val nextStatus = if (cur.status == "shortlist") null else "shortlist"
            cur.copy(status = nextStatus)
        }
    }

    fun markWatched(film: QueueFilm) {
        patchFilm(film.tmdbId, film) { cur ->
            cur.copy(status = "watched", snoozeUntil = null)
        }
    }

    fun dismissFilm(film: QueueFilm) {
        patchFilm(film.tmdbId, film) { cur ->
            cur.copy(status = "dismissed", snoozeUntil = null)
        }
    }

    fun clearFilmState(tmdbId: Int) {
        patchFilm(tmdbId, null) {
            FilmStateEntry(status = null, snoozeUntil = null, notes = null, rating = null)
        }
    }

    private fun patchFilm(
        tmdbId: Int,
        film: QueueFilm?,
        transform: (FilmStateEntry) -> FilmStateEntry,
    ) {
        if (tmdbId <= 0) return
        val current = _stateMap.value[tmdbId] ?: FilmStateEntry()
        val rev = max(System.currentTimeMillis(), current.updatedAt + 1L)
        val snap = film?.toSnapshot() ?: current.film
        var updated = transform(current).copy(updatedAt = rev, film = snap)
        if (updated.isEmpty()) updated = updated.copy(film = null)

        val next = LinkedHashMap(_stateMap.value)
        if (updated.isEmpty()) next.remove(tmdbId) else next[tmdbId] = updated
        _stateMap.value = next

        val ticket = pushSeq.incrementAndGet()
        scope.launch {
            api.saveLocalState(next)
            runCatching { onStateChanged() }
            when (val res = api.pushState(tmdbId, updated)) {
                is StatePushResult.Ok -> {
                    if (ticket == pushSeq.get()) _syncState.value = SyncState.SYNCED
                }
                is StatePushResult.Stale -> {
                    adoptRemote(tmdbId, res.serverEntry)
                    if (ticket == pushSeq.get()) _syncState.value = SyncState.SYNCED
                }
                is StatePushResult.AuthRequired -> {
                    if (ticket == pushSeq.get()) _syncState.value = SyncState.AUTH_NEEDED
                }
                is StatePushResult.Failed -> {
                    if (ticket == pushSeq.get()) _syncState.value = SyncState.OFFLINE
                }
            }
        }
    }

    private suspend fun adoptRemote(tmdbId: Int, remote: FilmStateEntry) {
        val next = LinkedHashMap(_stateMap.value)
        val mine = next[tmdbId]
        if (remote.isEmpty()) {
            next.remove(tmdbId)
        } else {
            next[tmdbId] = remote.copy(film = remote.film ?: mine?.film)
        }
        _stateMap.value = next
        api.saveLocalState(next)
        runCatching { onStateChanged() }
    }
}
