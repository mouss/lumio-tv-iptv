package com.lumio.tv.live

import android.os.SystemClock
import com.lumio.tv.account.AccountStore
import com.lumio.tv.account.M3uAccount
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.data.CategoryEntity
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.LiveDao
import com.lumio.tv.data.RequestLogEntity
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.language.LanguageDetector
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.m3u.M3uCatalogSync
import com.lumio.tv.xtream.ApiResult
import com.lumio.tv.xtream.LiveStream
import com.lumio.tv.xtream.XtreamApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

sealed interface SyncStatus {
    data object Idle : SyncStatus
    /** [label] : progression déjà rédigée (lecture d'un M3U), à la place de « done / total catégories ». */
    data class Running(val done: Int, val total: Int, val label: String? = null) : SyncStatus
    data class Finished(val success: Boolean, val message: String?) : SyncStatus
}

/**
 * Synchronisation du Direct : liste des catégories, puis chaînes des seules catégories
 * des langues retenues. Le résultat remplace le cache Room en une transaction.
 * Tourne dans la portée de l'application : quitter l'écran ne l'interrompt pas.
 */
class LiveSync(
    private val dao: LiveDao,
    private val accountStore: AccountStore,
    private val languagePrefs: LanguagePrefs,
    private val scope: CoroutineScope,
    /** Compte M3U : une lecture du fichier remplit les trois espaces. */
    private val m3u: M3uCatalogSync,
) {
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private var job: Deferred<SyncStatus.Finished>? = null

    /** Lance une synchronisation, sauf si une autre est déjà en cours. */
    @Synchronized
    fun start() {
        if (_status.value is SyncStatus.Running) return
        _status.value = SyncStatus.Running(0, 0)
        job = scope.async {
            val result = try {
                run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Jamais le message brut : il pourrait contenir une URL avec les identifiants.
                SyncStatus.Finished(false, "Erreur inattendue (${e.javaClass.simpleName})")
            }
            result.also { _status.value = it }
        }
    }

    /**
     * Étape 17 : synchronise et attend le résultat (rejoint celle en cours s'il y en a une).
     * En cas d'échec, l'ancien cache reste en place : seul le rapport de synchronisation change.
     */
    suspend fun refresh(): SyncStatus.Finished {
        start()
        return job?.await() ?: SyncStatus.Finished(false, "Synchronisation arrêtée")
    }

    /**
     * Après un changement de langues ou de compte, le cache ne correspond plus : on le vide.
     * Une synchronisation en cours (de l'ancien compte) est d'abord arrêtée.
     */
    fun clearCache() {
        val running = job
        job = null
        scope.launch {
            running?.cancelAndJoin()
            m3u.cancel()
            dao.clearAll()
            _status.value = SyncStatus.Idle
        }
    }

    private suspend fun run(): SyncStatus.Finished {
        val startedAt = System.currentTimeMillis()
        val clockStart = SystemClock.elapsedRealtime()
        val languages = languagePrefs.selected()
        val languagesLabel = languages.sorted().joinToString(", ")
        val requests = mutableListOf<RequestLogEntity>()

        fun fail(message: String): SyncStatus.Finished {
            return SyncStatus.Finished(false, message)
        }

        suspend fun saveFailure(message: String): SyncStatus.Finished {
            dao.replaceSyncReport(
                requests,
                SyncStateEntity(
                    startedAt = startedAt,
                    durationMs = SystemClock.elapsedRealtime() - clockStart,
                    success = false,
                    message = message,
                    categoryCount = 0,
                    channelCount = 0,
                    languages = languagesLabel,
                ),
            )
            return fail(message)
        }

        val account: XtreamAccount = when (val stored = accountStore.loadAccount()) {
            null -> return fail("Aucun compte enregistré")
            is M3uAccount -> return m3u.runFor(stored, _status)
            is XtreamAccount -> stored
        }

        // 1. Liste des catégories (petite) pour savoir lesquelles appartiennent aux langues retenues.
        val categoriesStart = SystemClock.elapsedRealtime()
        val categoriesResult = XtreamApi.liveCategories(account)
        val allCategories = (categoriesResult as? ApiResult.Success)?.value
        requests += RequestLogEntity(
            position = 0,
            action = "get_live_categories",
            label = null,
            itemCount = allCategories?.size,
            durationMs = SystemClock.elapsedRealtime() - categoriesStart,
            ok = allCategories != null,
            error = errorLabel(categoriesResult),
        )
        if (allCategories == null) return saveFailure(errorLabel(categoriesResult) ?: "Erreur")

        val kept = allCategories
            .map { it to LanguageDetector.detect(it.name) }
            .filter { (_, language) -> language in languages }
        _status.value = SyncStatus.Running(0, kept.size)

        // 2. Chaînes de chaque catégorie retenue, 6 requêtes à la fois.
        val done = AtomicInteger(0)
        val semaphore = Semaphore(PARALLEL_REQUESTS)
        val results: List<Pair<ApiResult<List<LiveStream>>, Long>> = coroutineScope {
            kept.map { (category, _) ->
                async {
                    semaphore.withPermit {
                        val start = SystemClock.elapsedRealtime()
                        var result = XtreamApi.liveStreams(account, category.id)
                        if (result !is ApiResult.Success) result = XtreamApi.liveStreams(account, category.id)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        _status.value = SyncStatus.Running(done.incrementAndGet(), kept.size)
                        result to elapsed
                    }
                }
            }.awaitAll()
        }

        val categories = ArrayList<CategoryEntity>(kept.size)
        val channels = ArrayList<ChannelEntity>()
        var failures = 0
        kept.forEachIndexed { index, (category, language) ->
            val (result, elapsed) = results[index]
            val streams = (result as? ApiResult.Success)?.value
            requests += RequestLogEntity(
                position = index + 1,
                action = "get_live_streams",
                label = category.name,
                itemCount = streams?.size,
                durationMs = elapsed,
                ok = streams != null,
                error = errorLabel(result),
            )
            if (streams == null) {
                failures++
                return@forEachIndexed
            }
            categories += CategoryEntity(category.id, category.name, language, index, streams.size)
            streams.forEachIndexed { position, stream ->
                channels += ChannelEntity(category.id, stream.streamId, stream.name, stream.logoUrl, stream.number, position)
            }
        }

        if (categories.isEmpty() && kept.isNotEmpty()) {
            return saveFailure("Aucune catégorie n'a pu être chargée")
        }
        val message = if (failures > 0) "$failures catégorie(s) en échec" else null
        dao.replaceCatalog(
            categories = categories,
            channels = channels,
            requests = requests,
            state = SyncStateEntity(
                startedAt = startedAt,
                durationMs = SystemClock.elapsedRealtime() - clockStart,
                success = true,
                message = message,
                categoryCount = categories.size,
                channelCount = channels.size,
                languages = languagesLabel,
            ),
        )
        return SyncStatus.Finished(true, message)
    }

    private fun errorLabel(result: ApiResult<*>): String? = when (result) {
        is ApiResult.Success -> null
        ApiResult.Refused -> "Identifiants refusés"
        ApiResult.Unreachable -> "Serveur injoignable"
        is ApiResult.BadResponse -> "Réponse inattendue" + (result.httpCode?.let { " (HTTP $it)" } ?: "")
    }

    private companion object {
        const val PARALLEL_REQUESTS = 6
    }
}

/** « 52,3 Mo », « 840 Ko ». */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(Locale.FRANCE, "%.1f Mo", bytes / 1_000_000.0)
    else -> "${(bytes + 999) / 1000} Ko"
}
