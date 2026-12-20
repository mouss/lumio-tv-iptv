package com.lumio.tv.epg

import android.os.SystemClock
import com.lumio.tv.account.AccountStore
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.xtream.ApiResult
import com.lumio.tv.xtream.XtreamApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Requête EPG faite pendant la session, pour le Diagnostic (jamais l'URL). */
data class EpgRequestLog(
    val channelName: String,
    val ok: Boolean,
    /** Raison de l'échec (« Serveur injoignable »…), null si réussie. */
    val error: String?,
    val programmes: Int,
    val durationMs: Long,
    val at: Long,
)

/**
 * EPG « en cours / suivant » demandé chaîne par chaîne (`get_short_epg`), à la demande.
 * Cache en mémoire d'environ 30 min ; redemandé plus tôt si le programme en cours est terminé.
 */
class EpgRepository(private val accountStore: AccountStore) {

    private class Entry(val fetchedAt: Long, val programmes: List<EpgProgramme>)

    private val mutex = Mutex()
    private var account: XtreamAccount? = null
    private val cache = object : LinkedHashMap<Long, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Entry>?) = size > MAX_ENTRIES
    }

    private val _requests = MutableStateFlow<List<EpgRequestLog>>(emptyList())
    /** Dernières requêtes EPG de la session, la plus récente en premier. */
    val requests: StateFlow<List<EpgRequestLog>> = _requests.asStateFlow()
    private val _requestCount = MutableStateFlow(0)
    val requestCount: StateFlow<Int> = _requestCount.asStateFlow()

    sealed interface Result {
        data class Available(val nowNext: EpgNowNext) : Result
        /** Le serveur n'a pas de programme pour cette chaîne. */
        data object Empty : Result
        /** Requête en échec : à retenter bientôt. */
        data object Failed : Result
    }

    suspend fun nowNext(channel: ChannelEntity): Result {
        if (!hasEpg(channel)) return Result.Empty
        val nowSec = System.currentTimeMillis() / 1000
        val cached = mutex.withLock { cache[channel.streamId] }
        if (cached != null && isFresh(cached, nowSec)) {
            return toResult(EpgLogic.nowNext(cached.programmes, nowSec))
        }

        val account = currentAccount() ?: return Result.Failed
        val start = SystemClock.elapsedRealtime()
        var result = XtreamApi.shortEpg(account, channel.streamId)
        // Un échec immédiat vient souvent d'une connexion réutilisée que le serveur a fermée : on retente une fois.
        if (result !is ApiResult.Success) result = XtreamApi.shortEpg(account, channel.streamId)
        val programmes = (result as? ApiResult.Success)?.value
        log(
            EpgRequestLog(
                channelName = channel.name,
                ok = programmes != null,
                error = errorLabel(result),
                programmes = programmes?.size ?: 0,
                durationMs = SystemClock.elapsedRealtime() - start,
                at = System.currentTimeMillis(),
            ),
        )

        if (programmes == null) return Result.Failed
        mutex.withLock { cache[channel.streamId] = Entry(System.currentTimeMillis(), programmes) }
        return toResult(EpgLogic.nowNext(programmes, System.currentTimeMillis() / 1000))
    }

    /** Compte changé : l'ancien compte et ses programmes sont oubliés. */
    suspend fun reset() {
        mutex.withLock {
            account = null
            cache.clear()
        }
    }

    private fun toResult(nowNext: EpgNowNext): Result =
        if (nowNext.isEmpty) Result.Empty else Result.Available(nowNext)

    private fun errorLabel(result: ApiResult<*>): String? = when (result) {
        is ApiResult.Success -> null
        ApiResult.Refused -> "Refusée"
        ApiResult.Unreachable -> "Serveur injoignable"
        is ApiResult.BadResponse -> "Réponse inattendue" + (result.httpCode?.let { " (HTTP $it)" } ?: "")
    }

    private fun isFresh(entry: Entry, nowSec: Long): Boolean {
        if (System.currentTimeMillis() - entry.fetchedAt > CACHE_MS) return false
        // Si plus rien n'est en cours alors qu'un suivant était attendu, on redemande.
        val nowNext = EpgLogic.nowNext(entry.programmes, nowSec)
        return nowNext.current != null || entry.programmes.isEmpty()
    }

    private suspend fun currentAccount(): XtreamAccount? =
        account ?: withContext(Dispatchers.IO) { accountStore.load() }.also { account = it }

    private fun log(entry: EpgRequestLog) {
        _requestCount.value += 1
        _requests.value = (listOf(entry) + _requests.value).take(MAX_LOG)
    }

    companion object {
        /** Seules les chaînes Xtream ont un EPG (`get_short_epg`) ; pas les chaînes d'un M3U. */
        fun hasEpg(channel: ChannelEntity): Boolean = channel.streamUrl == null

        private const val CACHE_MS = 30 * 60 * 1000L
        private const val MAX_ENTRIES = 300
        private const val MAX_LOG = 100
    }
}
