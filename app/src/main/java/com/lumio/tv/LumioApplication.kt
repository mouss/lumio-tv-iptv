package com.lumio.tv

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lumio.tv.account.AccountStore
import com.lumio.tv.catalog.CatalogSync
import com.lumio.tv.catalog.MovieStore
import com.lumio.tv.catalog.SeriesStore
import com.lumio.tv.data.LumioDatabase
import com.lumio.tv.data.SCOPE_SERIES
import com.lumio.tv.data.SCOPE_VOD
import com.lumio.tv.data.SYNC_ID_SERIES
import com.lumio.tv.data.SYNC_ID_VOD
import com.lumio.tv.epg.EpgRepository
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.live.LiveSync
import com.lumio.tv.player.tracks.TrackPrefs
import com.lumio.tv.xtream.XtreamApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LumioApplication : Application(), ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val accountStore by lazy { AccountStore(this) }
    val languagePrefs by lazy { LanguagePrefs(this) }
    val database by lazy { LumioDatabase.create(this) }
    val liveSync by lazy { LiveSync(database.liveDao(), accountStore, languagePrefs, appScope) }
    val vodSync by lazy {
        CatalogSync(
            SCOPE_VOD, SYNC_ID_VOD, "get_vod_categories", "get_vod_streams",
            accountStore, languagePrefs, appScope,
            XtreamApi::vodCategories, XtreamApi::vodStreams, MovieStore(database.vodDao()),
        )
    }
    val seriesSync by lazy {
        CatalogSync(
            SCOPE_SERIES, SYNC_ID_SERIES, "get_series_categories", "get_series",
            accountStore, languagePrefs, appScope,
            XtreamApi::seriesCategories, XtreamApi::seriesList, SeriesStore(database.seriesDao()),
        )
    }
    val epg by lazy { EpgRepository(accountStore) }
    val trackPrefs by lazy { TrackPrefs(this) }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // Media3 écrit l'URL du flux dans logcat en cas d'erreur : or elle contient les identifiants.
        Log.setLogLevel(Log.LOG_LEVEL_OFF)
    }

    /** Logos : petit cache mémoire (la Mi Box a peu de RAM), cache disque pour les relances. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("logos"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
}
