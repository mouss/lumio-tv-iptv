package com.lumio.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.lumio.tv.account.AccountScreen
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.account.expiryLabel
import com.lumio.tv.catalog.CatalogCategory
import com.lumio.tv.catalog.CatalogTexts
import com.lumio.tv.catalog.PosterCatalogScreen
import com.lumio.tv.catalog.PosterCatalogUiState
import com.lumio.tv.catalog.PosterItem
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.MovieEntity
import com.lumio.tv.data.SeriesEntity
import com.lumio.tv.diagnostic.DiagnosticScreen
import com.lumio.tv.home.HomeScreen
import com.lumio.tv.home.SPACE_LIVE
import com.lumio.tv.home.SPACE_MOVIES
import com.lumio.tv.home.SPACE_SERIES
import com.lumio.tv.language.LanguagesScreen
import com.lumio.tv.live.LivePlayerScreen
import com.lumio.tv.live.LiveScreen
import com.lumio.tv.live.LiveUiState
import com.lumio.tv.player.PlayerScreen
import com.lumio.tv.series.SeriesDetailScreen
import com.lumio.tv.series.SeriesDetailUiState
import com.lumio.tv.series.displayTitle
import com.lumio.tv.vod.MovieDetailScreen
import com.lumio.tv.vod.NextEpisode
import com.lumio.tv.vod.RelayService
import com.lumio.tv.vod.VodPlayerScreen
import com.lumio.tv.xtream.Episode
import com.lumio.tv.xtream.XtreamUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        // Retour dans Lumio TV : MX Player n'est plus au premier plan, le relais peut s'arrêter.
        RelayService.stop(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LumioApplication
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                LumioApp(app)
            }
        }
    }
}

/** Flux HLS public utilisé par « Test lecture » (vidéo H.264 + son AAC). */
private const val TEST_STREAM_URL = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

private const val ROUTE_ACCOUNT = "account"
private const val ROUTE_LANGUAGES = "languages"
private const val ROUTE_HOME = "home"
private const val ROUTE_LIVE = "live"
private const val ROUTE_DIAGNOSTIC = "diagnostic"
private const val ROUTE_MOVIES = "movies"
private const val ROUTE_SERIES = "series"

/** Épisode en cours de lecture, avec la liste complète pour « Épisode suivant ». */
private data class EpisodePlayback(
    val account: XtreamAccount,
    val seriesName: String,
    val episodes: List<Episode>,
    val index: Int,
)

/** Film dont la fiche est ouverte. */
private class OpenMovie(val movie: MovieEntity, val categoryName: String)

/** Film en cours de lecture. L'URL contient les identifiants : jamais sauvegardée ni journalisée. */
private class MoviePlayback(val url: String, val title: String)

/** Chaîne du Direct en cours de lecture, avec sa catégorie pour le zapping. */
private class LivePlayback(
    val account: XtreamAccount,
    val channels: List<ChannelEntity>,
    val startIndex: Int,
    val categoryName: String,
)

@Composable
private fun LumioApp(app: LumioApplication) {
    val accountStore = app.accountStore
    val languagePrefs = app.languagePrefs
    val dao = remember { app.database.liveDao() }
    val scope = rememberCoroutineScope()

    // Sans compte : « Ajouter un compte ». Sans langues choisies : « Mes langues ». Sinon l'accueil.
    var route by rememberSaveable {
        mutableStateOf(
            when {
                !accountStore.hasAccount() -> ROUTE_ACCOUNT
                !languagePrefs.hasSelection() -> ROUTE_LANGUAGES
                else -> ROUTE_HOME
            },
        )
    }
    // Lecture en cours, affichée à la place de l'écran courant.
    // Volontairement pas rememberSaveable : le compte et l'URL contiennent les identifiants.
    var playingUrl by remember { mutableStateOf<String?>(null) }
    var livePlayback by remember { mutableStateOf<LivePlayback?>(null) }
    val liveUi = remember { LiveUiState() }
    // Films : fiche ouverte, puis lecture par-dessus la fiche.
    val vodDao = remember { app.database.vodDao() }
    val moviesUi = remember { PosterCatalogUiState() }
    var openMovie by remember { mutableStateOf<OpenMovie?>(null) }
    var moviePlayback by remember { mutableStateOf<MoviePlayback?>(null) }
    // Séries : fiche ouverte, puis lecture d'un épisode par-dessus la fiche.
    val seriesDao = remember { app.database.seriesDao() }
    val seriesUi = remember { PosterCatalogUiState() }
    val seriesDetailUi = remember { SeriesDetailUiState() }
    var openSeries by remember { mutableStateOf<SeriesEntity?>(null) }
    var episodePlayback by remember { mutableStateOf<EpisodePlayback?>(null) }
    // Espace qui reprend le focus sur l'accueil.
    var lastSpace by rememberSaveable { mutableStateOf(SPACE_LIVE) }

    val url = playingUrl
    val live = livePlayback
    val movie = openMovie
    val moviePlaying = moviePlayback
    val series = openSeries
    val episode = episodePlayback
    when {
        live != null -> {
            BackHandler { livePlayback = null }
            LivePlayerScreen(
                account = live.account,
                channels = live.channels,
                startIndex = live.startIndex,
                categoryName = live.categoryName,
                epg = app.epg,
                onChannelChanged = { liveUi.lastChannelStreamId = it.streamId },
            )
        }
        url != null -> {
            BackHandler { playingUrl = null }
            PlayerScreen(url = url)
        }
        moviePlaying != null -> {
            BackHandler { moviePlayback = null }
            VodPlayerScreen(url = moviePlaying.url, title = moviePlaying.title)
        }
        episode != null -> {
            BackHandler { episodePlayback = null }
            val current = episode.episodes[episode.index]
            val following = episode.episodes.getOrNull(episode.index + 1)
            VodPlayerScreen(
                url = XtreamUrls.episode(episode.account, current.id, current.containerExtension),
                title = "${episode.seriesName} · S${current.season} E${current.number} · ${current.displayTitle(episode.seriesName)}",
                next = following?.let { nextEpisode ->
                    NextEpisode("S${nextEpisode.season} E${nextEpisode.number} · ${nextEpisode.displayTitle(episode.seriesName)}") {
                        seriesDetailUi.lastEpisodeId = nextEpisode.id
                        seriesDetailUi.selectedSeason = nextEpisode.season
                        episodePlayback = episode.copy(index = episode.index + 1)
                    }
                },
                errorHint = "Essaie « MX Player » sur la fiche · Retour pour la fiche",
            )
        }
        series != null -> {
            BackHandler {
                openSeries = null
                seriesDetailUi.selectedSeason = null
                seriesDetailUi.lastEpisodeId = null
            }
            SeriesDetailScreen(
                series = series,
                accountStore = accountStore,
                ui = seriesDetailUi,
                onPlay = { account, episodes, index -> episodePlayback = EpisodePlayback(account, series.name, episodes, index) },
            )
        }
        movie != null -> {
            BackHandler { openMovie = null }
            MovieDetailScreen(
                movie = movie.movie,
                categoryName = movie.categoryName,
                accountStore = accountStore,
                onPlay = { account, extension ->
                    moviePlayback = MoviePlayback(XtreamUrls.movie(account, movie.movie.streamId, extension), movie.movie.name)
                },
            )
        }
        route == ROUTE_ACCOUNT -> AccountScreen(
            store = accountStore,
            onDone = { route = if (languagePrefs.hasSelection()) ROUTE_HOME else ROUTE_LANGUAGES },
        )
        route == ROUTE_LANGUAGES -> {
            // Au premier choix, Retour quitte l'application ; ensuite il ramène à l'accueil.
            BackHandler(enabled = languagePrefs.hasSelection()) { route = ROUTE_HOME }
            LanguagesScreen(
                accountStore = accountStore,
                languagePrefs = languagePrefs,
                onDone = { changed ->
                    if (changed) {
                        app.liveSync.clearCache()
                        app.vodSync.clearCache()
                        app.seriesSync.clearCache()
                    }
                    route = ROUTE_HOME
                },
            )
        }
        route == ROUTE_LIVE -> {
            BackHandler { route = ROUTE_HOME }
            LiveScreen(
                dao = dao,
                sync = app.liveSync,
                ui = liveUi,
                epg = app.epg,
                onPlay = { channels, index, categoryName ->
                    scope.launch {
                        val account = withContext(Dispatchers.IO) { accountStore.load() } ?: return@launch
                        livePlayback = LivePlayback(account, channels, index, categoryName)
                    }
                },
            )
        }
        route == ROUTE_MOVIES -> {
            BackHandler { route = ROUTE_HOME }
            PosterCatalogScreen(
                texts = CatalogTexts("Films", "films", "Chargement des films de tes langues…", "Aucune catégorie de films pour tes langues"),
                categoriesFlow = remember { vodDao.categories().map { list -> list.map { CatalogCategory(it.id, it.name, it.movieCount) } } },
                syncStateFlow = remember { vodDao.syncState() },
                itemsFlow = { id -> vodDao.movies(id).map { list -> list.map { PosterItem(it.streamId, it.name, it.posterUrl, it) } } },
                sync = app.vodSync,
                ui = moviesUi,
                onOpen = { m, categoryName -> openMovie = OpenMovie(m, categoryName) },
            )
        }
        route == ROUTE_SERIES -> {
            BackHandler { route = ROUTE_HOME }
            PosterCatalogScreen(
                texts = CatalogTexts("Séries", "séries", "Chargement des séries de tes langues…", "Aucune catégorie de séries pour tes langues"),
                categoriesFlow = remember { seriesDao.categories().map { list -> list.map { CatalogCategory(it.id, it.name, it.seriesCount) } } },
                syncStateFlow = remember { seriesDao.syncState() },
                itemsFlow = { id -> seriesDao.series(id).map { list -> list.map { PosterItem(it.seriesId, it.name, it.coverUrl, it) } } },
                sync = app.seriesSync,
                ui = seriesUi,
                onOpen = { s, _ -> openSeries = s },
            )
        }
        route == ROUTE_DIAGNOSTIC -> {
            BackHandler { route = ROUTE_HOME }
            DiagnosticScreen(dao = dao, vodDao = vodDao, seriesDao = seriesDao, epg = app.epg)
        }
        else -> {
            val account by produceState<XtreamAccount?>(null) {
                value = withContext(Dispatchers.IO) { accountStore.load() }
            }
            HomeScreen(
                accountLabel = account?.let { "Compte connecté, ${it.expiryLabel()}" },
                languagesLabel = "Langues : " + languagePrefs.selected().sorted().joinToString(", "),
                focusedSpace = lastSpace,
                onLive = {
                    lastSpace = SPACE_LIVE
                    route = ROUTE_LIVE
                },
                onMovies = {
                    lastSpace = SPACE_MOVIES
                    route = ROUTE_MOVIES
                },
                onSeries = {
                    lastSpace = SPACE_SERIES
                    route = ROUTE_SERIES
                },
                onLanguages = { route = ROUTE_LANGUAGES },
                onDiagnostic = { route = ROUTE_DIAGNOSTIC },
                onTestPlayback = { playingUrl = TEST_STREAM_URL },
            )
        }
    }
}
