package com.lumio.tv.catalog

import android.os.SystemClock
import com.lumio.tv.account.AccountStore
import com.lumio.tv.account.M3uAccount
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.m3u.M3uCatalogSync
import com.lumio.tv.data.RequestLogEntity
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.language.LanguageDetector
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.live.SyncStatus
import com.lumio.tv.xtream.ApiResult
import com.lumio.tv.xtream.LiveCategory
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
import java.util.concurrent.atomic.AtomicInteger

/** Catégorie retenue et ses éléments (films ou séries), prête à être enregistrée. */
class KeptCategory<T>(val id: String, val name: String, val language: String, val position: Int, val items: List<T>)

/** Écriture en base d'un catalogue (Films ou Séries). */
interface CatalogStore<T> {
    suspend fun replaceCatalog(categories: List<KeptCategory<T>>, requests: List<RequestLogEntity>, state: SyncStateEntity)
    suspend fun replaceSyncReport(requests: List<RequestLogEntity>, state: SyncStateEntity)
    suspend fun clearAll()
}

/**
 * Synchronisation d'un catalogue à la demande (Films, Séries) : liste des catégories,
 * puis éléments des seules catégories des langues retenues, 6 requêtes à la fois.
 * Même principe que la synchronisation du Direct.
 */
class CatalogSync<T>(
    private val scopeName: String,
    private val syncId: Int,
    private val categoriesAction: String,
    private val itemsAction: String,
    private val accountStore: AccountStore,
    private val languagePrefs: LanguagePrefs,
    private val scope: CoroutineScope,
    private val fetchCategories: suspend (XtreamAccount) -> ApiResult<List<LiveCategory>>,
    private val fetchItems: suspend (XtreamAccount, String) -> ApiResult<List<T>>,
    private val store: CatalogStore<T>,
    /** Compte M3U : une lecture du fichier remplit les trois espaces. */
    private val m3u: M3uCatalogSync,
) {
    private var job: Deferred<SyncStatus.Finished>? = null

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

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

    /** Après un changement de langues, le cache ne correspond plus : on le vide. */
    fun clearCache() {
        val running = job
        job = null
        scope.launch {
            running?.cancelAndJoin()
            m3u.cancel()
            store.clearAll()
            _status.value = SyncStatus.Idle
        }
    }

    private suspend fun run(): SyncStatus.Finished {
        val startedAt = System.currentTimeMillis()
        val clockStart = SystemClock.elapsedRealtime()
        val languages = languagePrefs.selected()
        val languagesLabel = languages.sorted().joinToString(", ")
        val requests = mutableListOf<RequestLogEntity>()

        fun state(success: Boolean, message: String?, categories: Int, items: Int) = SyncStateEntity(
            id = syncId,
            startedAt = startedAt,
            durationMs = SystemClock.elapsedRealtime() - clockStart,
            success = success,
            message = message,
            categoryCount = categories,
            channelCount = items,
            languages = languagesLabel,
        )

        suspend fun saveFailure(message: String): SyncStatus.Finished {
            store.replaceSyncReport(requests, state(false, message, 0, 0))
            return SyncStatus.Finished(false, message)
        }

        val account: XtreamAccount = when (val stored = accountStore.loadAccount()) {
            null -> return SyncStatus.Finished(false, "Aucun compte enregistré")
            is M3uAccount -> return m3u.runFor(stored, _status)
            is XtreamAccount -> stored
        }

        val categoriesStart = SystemClock.elapsedRealtime()
        val categoriesResult = fetchCategories(account)
        val allCategories = (categoriesResult as? ApiResult.Success)?.value
        requests += RequestLogEntity(
            scope = scopeName,
            position = 0,
            action = categoriesAction,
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

        val done = AtomicInteger(0)
        val semaphore = Semaphore(PARALLEL_REQUESTS)
        val results: List<Pair<ApiResult<List<T>>, Long>> = coroutineScope {
            kept.map { (category, _) ->
                async {
                    semaphore.withPermit {
                        val start = SystemClock.elapsedRealtime()
                        var result = fetchItems(account, category.id)
                        if (result !is ApiResult.Success) result = fetchItems(account, category.id)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        _status.value = SyncStatus.Running(done.incrementAndGet(), kept.size)
                        result to elapsed
                    }
                }
            }.awaitAll()
        }

        val categories = ArrayList<KeptCategory<T>>(kept.size)
        var itemCount = 0
        var failures = 0
        kept.forEachIndexed { index, (category, language) ->
            val (result, elapsed) = results[index]
            val items = (result as? ApiResult.Success)?.value
            requests += RequestLogEntity(
                scope = scopeName,
                position = index + 1,
                action = itemsAction,
                label = category.name,
                itemCount = items?.size,
                durationMs = elapsed,
                ok = items != null,
                error = errorLabel(result),
            )
            if (items == null) {
                failures++
                return@forEachIndexed
            }
            categories += KeptCategory(category.id, category.name, language, index, items)
            itemCount += items.size
        }

        if (categories.isEmpty() && kept.isNotEmpty()) return saveFailure("Aucune catégorie n'a pu être chargée")
        val message = if (failures > 0) "$failures catégorie(s) en échec" else null
        store.replaceCatalog(categories, requests, state(true, message, categories.size, itemCount))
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
