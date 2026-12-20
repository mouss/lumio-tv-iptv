package com.lumio.tv.m3u

import android.os.SystemClock
import com.lumio.tv.account.M3uAccount
import com.lumio.tv.data.LiveDao
import com.lumio.tv.data.RequestLogEntity
import com.lumio.tv.data.SCOPE_LIVE
import com.lumio.tv.data.SCOPE_SERIES
import com.lumio.tv.data.SCOPE_VOD
import com.lumio.tv.data.SYNC_ID_LIVE
import com.lumio.tv.data.SYNC_ID_SERIES
import com.lumio.tv.data.SYNC_ID_VOD
import com.lumio.tv.data.SeriesDao
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.data.VodDao
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.live.SyncStatus
import com.lumio.tv.live.formatBytes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Synchronisation d'un compte M3U : une seule lecture du fichier remplit le Direct, les Films et les Séries.
 * Si l'un des trois espaces la demande pendant qu'elle tourne, il attend la même lecture.
 */
class M3uCatalogSync(
    private val liveDao: LiveDao,
    private val vodDao: VodDao,
    private val seriesDao: SeriesDao,
    private val languagePrefs: LanguagePrefs,
    private val scope: CoroutineScope,
) {
    private val lock = Any()
    private var current: Deferred<SyncStatus.Finished>? = null

    private val _progress = MutableStateFlow<String?>(null)
    /** Progression rédigée (« Lecture du fichier M3U… 52,3 Mo »), null hors lecture. */
    val progress: StateFlow<String?> = _progress.asStateFlow()

    /** Lance la lecture (ou rejoint celle en cours) et attend son résultat. */
    suspend fun run(account: M3uAccount): SyncStatus.Finished {
        val deferred = synchronized(lock) {
            current?.takeIf { it.isActive } ?: scope.async { import(account) }.also { current = it }
        }
        return deferred.await()
    }

    /** Pour un espace : lit le M3U en recopiant la progression dans [status]. */
    suspend fun runFor(account: M3uAccount, status: MutableStateFlow<SyncStatus>): SyncStatus.Finished = coroutineScope {
        val mirror = launch {
            progress.collect { label -> if (label != null) status.value = SyncStatus.Running(0, 0, label) }
        }
        try {
            run(account)
        } finally {
            mirror.cancel()
        }
    }

    /** Changement de compte ou de langues : la lecture en cours est arrêtée avant de vider les caches. */
    suspend fun cancel() {
        val running = synchronized(lock) { current.also { current = null } }
        running?.cancelAndJoin()
        _progress.value = null
    }

    private suspend fun import(account: M3uAccount): SyncStatus.Finished {
        val startedAt = System.currentTimeMillis()
        val clockStart = SystemClock.elapsedRealtime()
        val languages = languagePrefs.selected()
        val languagesLabel = languages.sorted().joinToString(", ")
        _progress.value = "Lecture du fichier M3U…"
        val outcome = try {
            M3uLive.importAll(account, languages) { bytes, kept ->
                _progress.value = "Lecture du fichier M3U… ${formatBytes(bytes)} · $kept éléments gardés"
            }
        } finally {
            _progress.value = null
        }
        val durationMs = SystemClock.elapsedRealtime() - clockStart

        fun request(scope: String, label: String?, count: Int?, error: String?) = RequestLogEntity(
            scope = scope, position = 0, action = ACTION, label = label, itemCount = count,
            durationMs = durationMs, ok = error == null, error = error,
        )

        fun state(id: Int, success: Boolean, message: String?, categories: Int, items: Int, bytes: Long?, read: Int?) =
            SyncStateEntity(
                id = id, startedAt = startedAt, durationMs = durationMs, success = success, message = message,
                categoryCount = categories, channelCount = items, languages = languagesLabel,
                fileBytes = bytes, entriesRead = read,
            )

        when (outcome) {
            is M3uOutcome.Failed -> {
                val message = outcome.message
                liveDao.replaceSyncReport(listOf(request(SCOPE_LIVE, null, null, message)), state(SYNC_ID_LIVE, false, message, 0, 0, null, null))
                vodDao.replaceSyncReport(listOf(request(SCOPE_VOD, null, null, message)), state(SYNC_ID_VOD, false, message, 0, 0, null, null))
                seriesDao.replaceSyncReport(listOf(request(SCOPE_SERIES, null, null, message)), state(SYNC_ID_SERIES, false, message, 0, 0, null, null))
                return SyncStatus.Finished(false, message)
            }
            is M3uOutcome.Ok -> {
                val r = outcome.value
                val file = "Fichier M3U · ${formatBytes(r.bytes)} · ${r.entriesRead} entrées lues"
                liveDao.replaceCatalog(
                    categories = r.liveCategories,
                    channels = r.channels,
                    requests = listOf(request(SCOPE_LIVE, file, r.channels.size, null)),
                    state = state(SYNC_ID_LIVE, true, null, r.liveCategories.size, r.channels.size, r.bytes, r.entriesRead),
                )
                vodDao.replaceCatalog(
                    categories = r.movieCategories,
                    movies = r.movies,
                    requests = listOf(request(SCOPE_VOD, file, r.movies.size, null)),
                    state = state(SYNC_ID_VOD, true, null, r.movieCategories.size, r.movies.size, r.bytes, r.entriesRead),
                )
                seriesDao.replaceCatalog(
                    categories = r.seriesCategories,
                    series = r.series,
                    requests = listOf(request(SCOPE_SERIES, "$file · ${r.episodes.size} épisodes", r.series.size, null)),
                    state = state(SYNC_ID_SERIES, true, null, r.seriesCategories.size, r.series.size, r.bytes, r.entriesRead),
                    episodes = r.episodes,
                )
                return SyncStatus.Finished(true, null)
            }
        }
    }

    private companion object {
        const val ACTION = "téléchargement et lecture en flux"
    }
}
