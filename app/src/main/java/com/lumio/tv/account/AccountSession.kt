package com.lumio.tv.account

import android.content.Context
import com.lumio.tv.catalog.CatalogSync
import com.lumio.tv.catalog.MovieStore
import com.lumio.tv.catalog.SeriesStore
import com.lumio.tv.data.LumioDatabase
import com.lumio.tv.data.SCOPE_SERIES
import com.lumio.tv.data.SCOPE_VOD
import com.lumio.tv.data.SYNC_ID_SERIES
import com.lumio.tv.data.SYNC_ID_VOD
import com.lumio.tv.data.UserDatabase
import com.lumio.tv.epg.EpgRepository
import com.lumio.tv.favorites.Favorites
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.live.LiveSync
import com.lumio.tv.m3u.M3uCatalogSync
import com.lumio.tv.resume.PlaybackPositions
import com.lumio.tv.xtream.XtreamApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Tout ce qui appartient au compte actif : cache (catalogue), favoris, reprises, langues, EPG.
 * Chaque compte a ses propres fichiers ; changer de compte ferme cette session et en ouvre une autre,
 * si bien qu'aucune donnée d'un compte ne peut s'afficher dans l'autre.
 */
class AccountSession(context: Context, val accountId: String, accountStore: AccountStore) {

    /** Synchronisations du compte : annulées dès qu'on quitte le compte. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val languagePrefs = LanguagePrefs(context, accountId)
    val database = LumioDatabase.create(context, accountId)
    private val userDatabase = UserDatabase.create(context, accountId)

    val m3uSync = M3uCatalogSync(database.liveDao(), database.vodDao(), database.seriesDao(), languagePrefs, scope)
    val liveSync = LiveSync(database.liveDao(), accountStore, languagePrefs, scope, m3uSync)
    val vodSync = CatalogSync(
        SCOPE_VOD, SYNC_ID_VOD, "get_vod_categories", "get_vod_streams",
        accountStore, languagePrefs, scope,
        XtreamApi::vodCategories, XtreamApi::vodStreams, MovieStore(database.vodDao()), m3uSync,
    )
    val seriesSync = CatalogSync(
        SCOPE_SERIES, SYNC_ID_SERIES, "get_series_categories", "get_series",
        accountStore, languagePrefs, scope,
        XtreamApi::seriesCategories, XtreamApi::seriesList, SeriesStore(database.seriesDao()), m3uSync,
    )
    val epg = EpgRepository(accountStore)

    /** Positions de lecture : base à part, jamais effacée avec le cache. */
    val positions = PlaybackPositions(userDatabase.playbackDao(), scope)

    /** Favoris : même base que les positions, gardés après « Actualiser ». */
    val favorites = Favorites(userDatabase.favoriteDao(), scope)

    /** Arrête les synchronisations en cours (le compte n'est plus actif). */
    fun stop() = scope.cancel()

    /** Ferme les bases : à faire une fois l'écran du compte disparu. */
    fun close() {
        database.close()
        userDatabase.close()
    }
}
