package com.lumio.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.lumio.tv.account.Account
import com.lumio.tv.account.AccountRow
import com.lumio.tv.account.AccountScreen
import com.lumio.tv.account.AccountSession
import com.lumio.tv.account.AccountsScreen
import com.lumio.tv.account.label
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.live.formatBytes
import androidx.compose.runtime.key
import com.lumio.tv.account.M3uAccount
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.account.expiryLabel
import com.lumio.tv.catalog.CatalogCategory
import com.lumio.tv.catalog.CatalogTexts
import com.lumio.tv.catalog.PosterCatalogScreen
import com.lumio.tv.catalog.PosterCatalogUiState
import com.lumio.tv.catalog.PosterItem
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.MovieEntity
import com.lumio.tv.data.FavoriteEntity
import com.lumio.tv.data.KIND_CHANNEL
import com.lumio.tv.data.KIND_MOVIE
import com.lumio.tv.favorites.Favorites
import com.lumio.tv.favorites.FavoritesScreen
import com.lumio.tv.refresh.RefreshLog
import com.lumio.tv.refresh.RefreshWorker
import com.lumio.tv.refresh.STALE_AFTER_MS
import com.lumio.tv.refresh.cacheAgeMs
import com.lumio.tv.search.SearchIndex
import com.lumio.tv.search.SearchScreen
import com.lumio.tv.search.SearchUiState
import com.lumio.tv.data.KIND_SERIES
import com.lumio.tv.favorites.movieFavoriteKey
import com.lumio.tv.favorites.seriesFavoriteKey
import com.lumio.tv.favorites.toMovie
import com.lumio.tv.favorites.toSeries
import com.lumio.tv.favorites.toggleAndTell
import androidx.compose.ui.platform.LocalContext
import com.lumio.tv.data.PlaybackPositionEntity
import com.lumio.tv.data.SeriesEntity
import com.lumio.tv.resume.PlaybackPositions
import com.lumio.tv.resume.movieKey
import com.lumio.tv.diagnostic.DiagnosticScreen
import com.lumio.tv.home.HomeScreen
import com.lumio.tv.home.SPACE_CONTINUE
import com.lumio.tv.home.SPACE_FAVORITES
import com.lumio.tv.home.SPACE_LIVE
import com.lumio.tv.home.SPACE_MOVIES
import com.lumio.tv.home.SPACE_SERIES
import com.lumio.tv.language.LanguagesScreen
import com.lumio.tv.live.LivePlayerScreen
import com.lumio.tv.live.LiveScreen
import com.lumio.tv.live.LiveUiState
import com.lumio.tv.m3u.liveUrlResolver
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
        // Étape 17 : rafraîchissement quotidien, et tout de suite si le cache a plus de 24 h.
        // L'accueil s'affiche depuis le cache sans attendre : le travail se fait en arrière-plan.
        RefreshWorker.scheduleDaily(this)
        if (savedInstanceState == null) RefreshWorker.checkNow(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val session by app.session.collectAsState()
                val current = session
                if (current == null) {
                    FirstAccount(app)
                } else {
                    // Un autre compte : tout l'écran repart de zéro avec ses données à lui.
                    key(current.accountId) { LumioApp(app, current) }
                }
            }
        }
    }
}

/** Flux HLS public utilisé par « Test lecture » (vidéo H.264 + son AAC). */
private const val TEST_STREAM_URL = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

private const val ROUTE_ACCOUNT = "account"
private const val ROUTE_ACCOUNTS = "accounts"
private const val ROUTE_LANGUAGES = "languages"
private const val ROUTE_HOME = "home"
private const val ROUTE_LIVE = "live"
private const val ROUTE_DIAGNOSTIC = "diagnostic"
private const val ROUTE_MOVIES = "movies"
private const val ROUTE_SERIES = "series"
private const val ROUTE_FAVORITES = "favorites"
private const val ROUTE_SEARCH = "search"

/** Épisode en cours de lecture, avec la liste complète pour « Épisode suivant ». */
private data class EpisodePlayback(
    /** URL jouable d'un épisode (Xtream ou M3U). Jamais sauvegardée ni journalisée. */
    val urlFor: (Episode) -> String,
    val series: SeriesEntity,
    val episodes: List<Episode>,
    val index: Int,
    /** Reprise : position de départ de l'épisode [index] (les suivants partent du début). */
    val startPositionMs: Long = 0,
) {
    val seriesName: String get() = series.name
}

/** Film dont la fiche est ouverte. */
private class OpenMovie(val movie: MovieEntity, val categoryName: String)

/**
 * Film en cours de lecture. L'URL contient les identifiants : jamais sauvegardée ni journalisée.
 * [position] décrit le film pour l'enregistrement de la position (sans identifiants).
 */
private class MoviePlayback(val url: String, val title: String, val startPositionMs: Long, val position: PlaybackPositionEntity)

/** Chaîne du Direct en cours de lecture, avec sa catégorie pour le zapping. */
private class LivePlayback(
    /** URL jouable d'une chaîne (contient les identifiants : jamais sauvegardée ni journalisée). */
    val urlFor: (ChannelEntity) -> String,
    val channels: List<ChannelEntity>,
    val startIndex: Int,
    val categoryName: String,
    /** Lancée depuis l'espace Favoris : l'écran Direct ne retient pas la chaîne. */
    val fromHome: Boolean = false,
)

/** Premier lancement (ou dernier compte supprimé) : « Ajouter un compte », puis il devient actif. */
@Composable
private fun FirstAccount(app: LumioApplication) {
    var newId by remember { mutableStateOf<String?>(null) }
    AccountScreen(
        existingCount = 0,
        onSave = { account -> newId = app.accountStore.add(account) },
        onDone = { newId?.let(app::switchTo) },
    )
}

@Composable
private fun LumioApp(app: LumioApplication, session: AccountSession) {
    val accountStore = app.accountStore
    val languagePrefs = session.languagePrefs
    val dao = remember { session.database.liveDao() }
    val scope = rememberCoroutineScope()

    // Sans langues choisies pour ce compte : « Mes langues ». Sinon l'accueil.
    var route by rememberSaveable {
        mutableStateOf(if (!languagePrefs.hasSelection()) ROUTE_LANGUAGES else ROUTE_HOME)
    }
    // Lecture en cours, affichée à la place de l'écran courant.
    // Volontairement pas rememberSaveable : le compte et l'URL contiennent les identifiants.
    var playingUrl by remember { mutableStateOf<String?>(null) }
    var livePlayback by remember { mutableStateOf<LivePlayback?>(null) }
    val liveUi = remember { LiveUiState() }
    // Films : fiche ouverte, puis lecture par-dessus la fiche.
    val vodDao = remember { session.database.vodDao() }
    val moviesUi = remember { PosterCatalogUiState() }
    var openMovie by remember { mutableStateOf<OpenMovie?>(null) }
    var moviePlayback by remember { mutableStateOf<MoviePlayback?>(null) }
    // Séries : fiche ouverte, puis lecture d'un épisode par-dessus la fiche.
    val seriesDao = remember { session.database.seriesDao() }
    val seriesUi = remember { PosterCatalogUiState() }
    val seriesDetailUi = remember { SeriesDetailUiState() }
    var openSeries by remember { mutableStateOf<SeriesEntity?>(null) }
    var episodePlayback by remember { mutableStateOf<EpisodePlayback?>(null) }
    // Espace qui reprend le focus sur l'accueil.
    var lastSpace by rememberSaveable { mutableStateOf(SPACE_LIVE) }
    // « Continuer » : lu ici pour être prêt dès le retour à l'accueil (focus sur la carte d'où l'on vient).
    val positions = session.positions
    val continueItems by positions.continueWatching.collectAsState(initial = emptyList())
    var continueFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Favoris : lus ici, partagés par l'accueil, le Direct, les catalogues et les fiches.
    val context = LocalContext.current
    val favorites = session.favorites
    val favoriteItems by favorites.all.collectAsState(initial = emptyList())
    val favoriteKeys by favorites.keys.collectAsState(initial = emptySet())
    val favoriteChannels by favorites.channels.collectAsState(initial = emptyList())
    var favoriteFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    val searchUi = remember { SearchUiState() }
    fun toggleFavorite(favorite: FavoriteEntity) = favorites.toggleAndTell(context, favorite, favorite.key in favoriteKeys)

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
                urlFor = live.urlFor,
                channels = live.channels,
                startIndex = live.startIndex,
                categoryName = live.categoryName,
                epg = session.epg,
                onChannelChanged = { if (!live.fromHome) liveUi.lastChannelStreamId = it.streamId },
            )
        }
        url != null -> {
            BackHandler { playingUrl = null }
            PlayerScreen(url = url)
        }
        moviePlaying != null -> {
            BackHandler { moviePlayback = null }
            VodPlayerScreen(
                url = moviePlaying.url,
                title = moviePlaying.title,
                startPositionMs = moviePlaying.startPositionMs,
                onPosition = { position, duration, ended -> positions.save(moviePlaying.position, position, duration, ended) },
            )
        }
        episode != null -> {
            BackHandler { episodePlayback = null }
            val current = episode.episodes[episode.index]
            val following = episode.episodes.getOrNull(episode.index + 1)
            val template = PlaybackPositions.episodeTemplate(
                episodeId = current.id,
                title = "${episode.seriesName} · S${current.season} E${current.number}",
                posterUrl = episode.series.coverUrl,
                categoryId = episode.series.categoryId,
                containerExtension = current.containerExtension,
                streamUrl = current.streamUrl,
                seriesId = episode.series.seriesId,
                seriesName = episode.seriesName,
                season = current.season,
            )
            VodPlayerScreen(
                url = episode.urlFor(current),
                startPositionMs = episode.startPositionMs,
                onPosition = { position, duration, ended -> positions.save(template, position, duration, ended) },
                title = "${episode.seriesName} · S${current.season} E${current.number} · ${current.displayTitle(episode.seriesName)}",
                next = following?.let { nextEpisode ->
                    NextEpisode("S${nextEpisode.season} E${nextEpisode.number} · ${nextEpisode.displayTitle(episode.seriesName)}") {
                        seriesDetailUi.lastEpisodeId = nextEpisode.id
                        seriesDetailUi.selectedSeason = nextEpisode.season
                        episodePlayback = episode.copy(index = episode.index + 1, startPositionMs = 0)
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
            val episodePositions by remember(series.seriesId) { positions.seriesPositions(series.seriesId) }
                .collectAsState(initial = emptyMap())
            SeriesDetailScreen(
                series = series,
                accountStore = accountStore,
                seriesDao = seriesDao,
                ui = seriesDetailUi,
                positions = episodePositions,
                isFavorite = seriesFavoriteKey(series.seriesId) in favoriteKeys,
                onToggleFavorite = { toggleFavorite(Favorites.of(series)) },
                onPlay = { urlFor, episodes, index, start -> episodePlayback = EpisodePlayback(urlFor, series, episodes, index, start) },
            )
        }
        movie != null -> {
            BackHandler { openMovie = null }
            val resume by remember(movie.movie.streamId) { positions.position(movieKey(movie.movie.streamId)) }
                .collectAsState(initial = null)
            MovieDetailScreen(
                movie = movie.movie,
                categoryName = movie.categoryName,
                accountStore = accountStore,
                resume = resume,
                isFavorite = movieFavoriteKey(movie.movie.streamId) in favoriteKeys,
                onToggleFavorite = { toggleFavorite(Favorites.of(movie.movie, movie.categoryName)) },
                onPlay = { url, extension, start ->
                    val m = movie.movie
                    moviePlayback = MoviePlayback(
                        url, m.name, start,
                        PlaybackPositions.movieTemplate(m.streamId, m.name, m.posterUrl, m.categoryId, movie.categoryName, extension, m.streamUrl),
                    )
                },
            )
        }
        route == ROUTE_ACCOUNTS -> {
            BackHandler { route = ROUTE_HOME }
            var refresh by remember { mutableStateOf(0) }
            val rows by produceState<List<AccountRow>?>(null, refresh) {
                value = withContext(Dispatchers.IO) { accountRows(context, accountStore, session.accountId) }
            }
            rows?.let { list ->
                AccountsScreen(
                    rows = list,
                    onUse = { id ->
                        // Le compte actif : retour à l'accueil. Un autre : tout l'écran passe sur lui.
                        if (id == session.accountId) route = ROUTE_HOME else app.switchTo(id)
                    },
                    onAdd = { route = ROUTE_ACCOUNT },
                    onDelete = { id ->
                        scope.launch {
                            withContext(Dispatchers.IO) { app.removeAccount(id) }
                            refresh++
                        }
                    },
                )
            }
        }
        route == ROUTE_ACCOUNT -> {
            // Le nouveau compte devient actif sur « Continuer » ; ses langues sont demandées ensuite.
            BackHandler { route = ROUTE_ACCOUNTS }
            var newId by remember { mutableStateOf<String?>(null) }
            val count = remember { accountStore.accounts().size }
            AccountScreen(
                existingCount = count,
                onSave = { account -> newId = accountStore.add(account) },
                onDone = { newId?.let(app::switchTo) },
            )
        }
        route == ROUTE_LANGUAGES -> {
            // Au premier choix, Retour quitte l'application ; ensuite il ramène à l'accueil.
            BackHandler(enabled = languagePrefs.hasSelection()) { route = ROUTE_HOME }
            LanguagesScreen(
                accountStore = accountStore,
                languagePrefs = languagePrefs,
                onDone = { changed ->
                    if (changed) {
                        session.liveSync.clearCache()
                        session.vodSync.clearCache()
                        session.seriesSync.clearCache()
                    }
                    route = ROUTE_HOME
                },
            )
        }
        route == ROUTE_LIVE -> {
            BackHandler { route = ROUTE_HOME }
            LiveScreen(
                dao = dao,
                sync = session.liveSync,
                ui = liveUi,
                epg = session.epg,
                favoriteChannels = favoriteChannels,
                favoriteKeys = favoriteKeys,
                onToggleFavorite = { channel, categoryName -> toggleFavorite(Favorites.of(channel, categoryName)) },
                onPlay = { channels, index, categoryName ->
                    scope.launch {
                        val account = withContext(Dispatchers.IO) { accountStore.loadAccount() } ?: return@launch
                        livePlayback = LivePlayback(liveUrlResolver(account), channels, index, categoryName)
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
                sync = session.vodSync,
                ui = moviesUi,
                onOpen = { m, categoryName ->
                    // Depuis « Favoris », la fiche montre la vraie catégorie du film.
                    val realName = favoriteItems.firstOrNull { it.key == movieFavoriteKey(m.streamId) }?.categoryName
                    openMovie = OpenMovie(m, if (categoryName == FAVORITES_LABEL) realName ?: "" else categoryName)
                },
                favorites = favoriteItems.filter { it.kind == KIND_MOVIE }.map { f -> f.toMovie().let { PosterItem(it.streamId, it.name, it.posterUrl, it) } },
                favoriteIds = favoriteIds(favoriteKeys, "movie:"),
                onLongPress = { m, categoryName ->
                    if (categoryName == FAVORITES_LABEL) {
                        favoriteItems.firstOrNull { it.key == movieFavoriteKey(m.streamId) }?.let(::toggleFavorite)
                    } else {
                        toggleFavorite(Favorites.of(m, categoryName))
                    }
                },
            )
        }
        route == ROUTE_SERIES -> {
            BackHandler { route = ROUTE_HOME }
            PosterCatalogScreen(
                texts = CatalogTexts("Séries", "séries", "Chargement des séries de tes langues…", "Aucune catégorie de séries pour tes langues"),
                categoriesFlow = remember { seriesDao.categories().map { list -> list.map { CatalogCategory(it.id, it.name, it.seriesCount) } } },
                syncStateFlow = remember { seriesDao.syncState() },
                itemsFlow = { id -> seriesDao.series(id).map { list -> list.map { PosterItem(it.seriesId, it.name, it.coverUrl, it) } } },
                sync = session.seriesSync,
                ui = seriesUi,
                onOpen = { s, _ -> openSeries = s },
                favorites = favoriteItems.filter { it.kind == KIND_SERIES }.map { f -> f.toSeries().let { PosterItem(it.seriesId, it.name, it.coverUrl, it) } },
                favoriteIds = favoriteIds(favoriteKeys, "series:"),
                onLongPress = { s, _ -> toggleFavorite(Favorites.of(s)) },
            )
        }
        route == ROUTE_SEARCH -> {
            BackHandler { route = ROUTE_HOME }
            SearchScreen(
                ui = searchUi,
                loadIndex = {
                    withContext(Dispatchers.IO) {
                        val live = dao.searchRows()
                        val movies = vodDao.searchRows()
                        val seriesRows = seriesDao.searchRows()
                        withContext(Dispatchers.Default) { SearchIndex(live, movies, seriesRows) }
                    }
                },
                onChannel = { rows, index ->
                    scope.launch {
                        val account = withContext(Dispatchers.IO) { accountStore.loadAccount() } ?: return@launch
                        // Zapping entre les chaînes trouvées, dans l'ordre des résultats.
                        val byId = withContext(Dispatchers.IO) { dao.channelsByIds(rows.map { it.id }) }.associateBy { it.streamId }
                        val channels = rows.mapNotNull { byId[it.id] }
                        val start = channels.indexOfFirst { it.streamId == rows[index].id }.coerceAtLeast(0)
                        if (channels.isNotEmpty()) livePlayback = LivePlayback(liveUrlResolver(account), channels, start, "Recherche", fromHome = true)
                    }
                },
                onMovie = { row ->
                    scope.launch {
                        val m = withContext(Dispatchers.IO) { vodDao.movie(row.categoryId, row.id) } ?: return@launch
                        val categoryName = withContext(Dispatchers.IO) { vodDao.categoryList() }.firstOrNull { it.id == row.categoryId }?.name.orEmpty()
                        openMovie = OpenMovie(m, categoryName)
                    }
                },
                onSeries = { row ->
                    scope.launch {
                        val s = withContext(Dispatchers.IO) { seriesDao.seriesItem(row.categoryId, row.id) } ?: return@launch
                        seriesDetailUi.selectedSeason = null
                        seriesDetailUi.lastEpisodeId = null
                        openSeries = s
                    }
                },
            )
        }
        route == ROUTE_FAVORITES -> {
            BackHandler { route = ROUTE_HOME }
            FavoritesScreen(
                items = favoriteItems,
                focusKey = favoriteFocusKey,
                onFocusKeyChange = { favoriteFocusKey = it },
                onOpen = { item ->
                    when (item.kind) {
                        KIND_CHANNEL -> scope.launch {
                            // Zapping entre les chaînes favorites, dans l'ordre d'ajout.
                            val account = withContext(Dispatchers.IO) { accountStore.loadAccount() } ?: return@launch
                            val index = favoriteChannels.indexOfFirst { it.streamId == item.contentId }.coerceAtLeast(0)
                            livePlayback = LivePlayback(liveUrlResolver(account), favoriteChannels, index, FAVORITES_LABEL, fromHome = true)
                        }
                        KIND_MOVIE -> openMovie = OpenMovie(item.toMovie(), item.categoryName)
                        else -> {
                            seriesDetailUi.selectedSeason = null
                            seriesDetailUi.lastEpisodeId = null
                            openSeries = item.toSeries()
                        }
                    }
                },
                onRemove = { item -> toggleFavorite(item) },
            )
        }
        route == ROUTE_DIAGNOSTIC -> {
            BackHandler { route = ROUTE_HOME }
            val accounts by produceState(emptyList<String>()) {
                value = withContext(Dispatchers.IO) { accountFilesSummary(app, session.accountId) }
            }
            var aged by remember { mutableStateOf(false) }
            val refreshLines by produceState(emptyList<String>(), aged) {
                while (true) {
                    value = refreshSummary(context, session)
                    kotlinx.coroutines.delay(2_000)
                }
            }
            DiagnosticScreen(
                dao = dao,
                vodDao = vodDao,
                seriesDao = seriesDao,
                epg = session.epg,
                accounts = accounts,
                refresh = refreshLines,
                agedHint = if (aged) "Cache vieilli de 25 h : quitte et relance l'application" else null,
                onAgeCache = {
                    scope.launch {
                        withContext(Dispatchers.IO) { dao.ageSyncStates(25L * 60 * 60 * 1000) }
                        aged = true
                    }
                },
            )
        }
        else -> {
            val account by produceState<Account?>(null) {
                value = withContext(Dispatchers.IO) { accountStore.loadAccount() }
            }
            val accountNumber = remember { accountStore.accounts().indexOfFirst { it.id == session.accountId } + 1 }
            HomeScreen(
                accountLabel = when (val a = account) {
                    is XtreamAccount -> "Compte $accountNumber · Xtream connecté, ${a.expiryLabel()}"
                    is M3uAccount -> "Compte $accountNumber · M3U (lien)"
                    null -> null
                },
                languagesLabel = "Langues : " + languagePrefs.selected().sorted().joinToString(", "),
                focusedSpace = lastSpace,
                continueItems = continueItems,
                continueFocusKey = continueFocusKey,
                onSearch = {
                    // Nouvelle recherche : index reconstruit (le catalogue a pu changer), champ vide, clavier ouvert.
                    searchUi.index = null
                    searchUi.query = ""
                    searchUi.lastKey = null
                    searchUi.editing = true
                    route = ROUTE_SEARCH
                },
                onFavorites = {
                    lastSpace = SPACE_FAVORITES
                    route = ROUTE_FAVORITES
                },
                onContinue = { item ->
                    lastSpace = SPACE_CONTINUE
                    continueFocusKey = item.key
                    openFromContinue(item, { openMovie = it }, { s, season, episodeId ->
                        seriesDetailUi.selectedSeason = season
                        seriesDetailUi.lastEpisodeId = episodeId
                        openSeries = s
                    })
                },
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
                onAccount = { route = ROUTE_ACCOUNTS },
                onLanguages = { route = ROUTE_LANGUAGES },
                onDiagnostic = { route = ROUTE_DIAGNOSTIC },
                onTestPlayback = { playingUrl = TEST_STREAM_URL },
            )
        }
    }
}

/**
 * Carte de « Continuer » : rouvre la fiche du film (« Reprendre » sélectionné)
 * ou celle de la série, sur la saison et l'épisode commencés.
 */
private fun openFromContinue(
    item: PlaybackPositionEntity,
    openMovie: (OpenMovie) -> Unit,
    openSeries: (SeriesEntity, season: Int?, episodeId: Long) -> Unit,
) {
    if (item.kind == KIND_MOVIE) {
        val movie = MovieEntity(
            categoryId = item.categoryId,
            streamId = item.contentId,
            name = item.title,
            posterUrl = item.posterUrl,
            rating = "",
            containerExtension = item.containerExtension,
            position = 0,
            streamUrl = item.streamUrl,
        )
        openMovie(OpenMovie(movie, item.categoryName))
    } else {
        val seriesId = item.seriesId ?: return
        val series = SeriesEntity(
            categoryId = item.categoryId,
            seriesId = seriesId,
            name = item.seriesName ?: item.title,
            coverUrl = item.posterUrl,
            rating = "",
            position = 0,
        )
        openSeries(series, item.season, item.contentId)
    }
}

/** Lignes de l'écran Comptes : nom (type et serveur), langues, expiration ; jamais d'identifiant. */
private fun accountRows(context: android.content.Context, store: com.lumio.tv.account.AccountStore, activeId: String): List<AccountRow> =
    store.accounts().mapIndexed { index, stored ->
        val languages = LanguagePrefs(context, stored.id).selected().sorted()
        val detail = listOfNotNull(
            if (languages.isEmpty()) "Langues pas encore choisies" else "Langues : " + languages.joinToString(", "),
            (stored.account as? XtreamAccount)?.expiryLabel(),
        ).joinToString(" · ")
        AccountRow(stored.id, stored.label(index + 1), detail, stored.id == activeId)
    }

/**
 * Diagnostic : les comptes enregistrés et les fichiers présents sur la box.
 * Un compte supprimé ne doit plus avoir aucun fichier.
 */
private fun accountFilesSummary(app: LumioApplication, activeId: String): List<String> {
    val accounts = app.accountStore.accounts()
    val files = app.accountFiles()
    val known = accounts.map { it.id }.toSet()
    fun ownerOf(name: String): String? = Regex("^lumio_(?:user_|prefs_)?(\\d+)(?:\\.db|\\.xml)$").find(name)?.groupValues?.get(1)
    val lines = accounts.mapIndexed { index, stored ->
        val mine = files.filter { ownerOf(it.first) == stored.id }
        val size = mine.sumOf { it.second }
        stored.label(index + 1) + (if (stored.id == activeId) " (actif)" else "") + " · ${mine.size} fichiers · ${formatBytes(size)}"
    }
    val orphans = files.filter { ownerOf(it.first) !in known }
    return lines + (if (orphans.isEmpty()) "Fichiers d'anciens comptes : aucun" else "Fichiers d'anciens comptes : " + orphans.joinToString { it.first })
}

/** Diagnostic : âge du cache et dernier rafraîchissement automatique du compte actif. */
private suspend fun refreshSummary(context: android.content.Context, session: AccountSession): List<String> =
    withContext(Dispatchers.IO) {
        val age = session.cacheAgeMs()
        val last = RefreshLog(context, session.accountId).last()
        val date = java.text.SimpleDateFormat("dd/MM à HH:mm", java.util.Locale.FRANCE)
        val running = listOf(session.liveSync.status.value, session.vodSync.status.value, session.seriesSync.status.value)
            .any { it is com.lumio.tv.live.SyncStatus.Running }
        listOfNotNull(
            when {
                age == null -> "Cache : pas encore synchronisé"
                age == Long.MAX_VALUE -> "Cache : dernière synchronisation en échec (ancien cache gardé)"
                else -> "Cache : âge ${formatAge(age)}" + if (age >= STALE_AFTER_MS) " · plus de 24 h" else ""
            },
            if (running) "Synchronisation en cours…" else null,
            last?.let {
                "Dernier : ${date.format(java.util.Date(it.at))} · ${it.trigger} · " +
                    (if (it.success) "réussi" else "échec : ${it.message ?: "erreur"} (cache gardé)") +
                    " en ${formatAge(it.durationMs)}"
            } ?: "Dernier : aucun pour l'instant",
            "Une fois par jour, et au lancement si le cache a plus de 24 h",
        )
    }

private fun formatAge(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }
}

/** Identifiants des favoris d'un type (« movie: », « series: ») pour l'étoile des affiches. */
private fun favoriteIds(keys: Set<String>, prefix: String): Set<Long> =
    keys.mapNotNullTo(HashSet()) { key -> if (key.startsWith(prefix)) key.removePrefix(prefix).toLongOrNull() else null }

/** Nom de la catégorie « Favoris » en tête du Direct, des Films et des Séries. */
private const val FAVORITES_LABEL = "★ Favoris"
