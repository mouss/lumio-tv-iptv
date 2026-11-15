package com.lumio.tv.series

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.account.AccountStore
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.data.SeriesEntity
import com.lumio.tv.vod.ExternalPlayer
import com.lumio.tv.vod.LocalRelay
import com.lumio.tv.vod.RelayService
import com.lumio.tv.xtream.ApiResult
import com.lumio.tv.xtream.Episode
import com.lumio.tv.xtream.SeriesInfo
import com.lumio.tv.xtream.XtreamApi
import com.lumio.tv.xtream.XtreamUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Background = Color(0xFF101424)
private val RowBackground = Color(0xFF1E2A4A)
private val SelectedBackground = Color(0xFF2B3A63)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/** État gardé pendant la lecture : retour sur la même saison et le même épisode. */
class SeriesDetailUiState {
    var selectedSeason by mutableStateOf<Int?>(null)
    var lastEpisodeId by mutableStateOf<Long?>(null)
}

private sealed interface InfoState {
    data object Loading : InfoState
    data object Failed : InfoState
    data class Loaded(val info: SeriesInfo) : InfoState
}

/**
 * Fiche d'une série : `get_series_info` demandé à l'ouverture (jamais stocké),
 * saisons en haut, épisodes de la saison choisie en dessous.
 */
@Composable
fun SeriesDetailScreen(
    series: SeriesEntity,
    accountStore: AccountStore,
    ui: SeriesDetailUiState,
    /** Tous les épisodes dans l'ordre (saison puis numéro) et l'index de celui à lire. */
    onPlay: (account: XtreamAccount, episodes: List<Episode>, index: Int) -> Unit,
) {
    val context = LocalContext.current
    val mxPackage = remember { ExternalPlayer.mxPlayerPackage(context) }
    val account by produceState<XtreamAccount?>(null) { value = withContext(Dispatchers.IO) { accountStore.load() } }
    val info by produceState<InfoState>(InfoState.Loading, account) {
        val acc = account ?: return@produceState
        var result = XtreamApi.seriesInfo(acc, series.seriesId)
        if (result !is ApiResult.Success) result = XtreamApi.seriesInfo(acc, series.seriesId)
        value = (result as? ApiResult.Success)?.let { InfoState.Loaded(it.value) } ?: InfoState.Failed
    }
    val loaded = (info as? InfoState.Loaded)?.info

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 56.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(modifier = Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                modifier = Modifier
                    .size(width = 260.dp, height = 390.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(RowBackground),
            ) {
                val cover = loaded?.coverUrl ?: series.coverUrl
                if (cover != null) {
                    AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            if (loaded != null && loaded.cast.isNotEmpty()) {
                Text("Avec : ${loaded.cast}", color = Muted, fontSize = 15.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(series.name, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                loaded?.year?.takeIf { it.isNotEmpty() },
                loaded?.seasons?.size?.takeIf { it > 0 }?.let { if (it > 1) "$it saisons" else "1 saison" },
                (loaded?.rating?.takeIf { it.isNotEmpty() } ?: series.rating.takeIf { it.isNotEmpty() })?.let { "★ $it" },
                loaded?.genre?.takeIf { it.isNotEmpty() },
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, color = Accent, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

            when (val state = info) {
                InfoState.Loading -> Text("Chargement des saisons…", color = Muted, fontSize = 20.sp)
                InfoState.Failed -> Text("Fiche indisponible", color = Muted, fontSize = 20.sp)
                is InfoState.Loaded -> {
                    if (state.info.plot.isNotEmpty()) {
                        Text(state.info.plot, color = Color.White, fontSize = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 24.sp)
                    }
                    if (state.info.seasons.isEmpty()) {
                        Text("Aucun épisode pour cette série", color = Muted, fontSize = 20.sp)
                    } else {
                        Seasons(
                            info = state.info,
                            seriesName = series.name,
                            ui = ui,
                            mxPackage = mxPackage,
                            onPlay = { episode ->
                                val acc = account ?: return@Seasons
                                val all = state.info.seasons.flatMap { it.second }
                                ui.lastEpisodeId = episode.id
                                onPlay(acc, all, all.indexOf(episode))
                            },
                            onMx = { episode ->
                                val acc = account ?: return@Seasons
                                // MX Player reçoit une adresse locale sans identifiants ; Lumio TV relaie le flux.
                                val localUrl = LocalRelay.publish(XtreamUrls.episode(acc, episode.id, episode.containerExtension), episode.containerExtension)
                                RelayService.start(context)
                                ExternalPlayer.openInMxPlayer(context, mxPackage ?: return@Seasons, localUrl, "${series.name} · ${episode.displayTitle(series.name)}")
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Seasons(
    info: SeriesInfo,
    seriesName: String,
    ui: SeriesDetailUiState,
    mxPackage: String?,
    onPlay: (Episode) -> Unit,
    onMx: (Episode) -> Unit,
) {
    val seasonNumbers = info.seasons.map { it.first }
    val selected = ui.selectedSeason?.takeIf { it in seasonNumbers } ?: seasonNumbers.first()
    val episodes = info.seasons.first { it.first == selected }.second
    val focusManager = LocalFocusManager.current
    val restoreFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    // Épisode qui reçoit le focus : le dernier lu s'il est dans cette saison, sinon le premier.
    val focusEpisodeId = episodes.firstOrNull { it.id == ui.lastEpisodeId }?.id ?: episodes.first().id

    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
        itemsIndexed(seasonNumbers, key = { _, n -> n }) { _, number ->
            val shape = RoundedCornerShape(22.dp)
            Surface(
                // Le focus sur une saison l'affiche ; OK descend vers ses épisodes.
                onClick = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) },
                modifier = Modifier.onFocusChanged { if (it.isFocused) ui.selectedSeason = number },
                shape = ClickableSurfaceDefaults.shape(shape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (number == selected) SelectedBackground else RowBackground,
                    contentColor = Color.White,
                    focusedContainerColor = SelectedBackground,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
            ) {
                Text(
                    if (number == 0) "Bonus" else "Saison $number",
                    fontSize = 18.sp,
                    fontWeight = if (number == selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(4.dp),
    ) {
        itemsIndexed(episodes, key = { _, e -> e.id }) { _, episode ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(10.dp)
                Surface(
                    onClick = { onPlay(episode) },
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (episode.id == focusEpisodeId) {
                                Modifier.focusRequester(restoreFocus)
                            } else {
                                Modifier
                            },
                        ),
                    shape = ClickableSurfaceDefaults.shape(shape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = RowBackground,
                        contentColor = Color.White,
                        focusedContainerColor = SelectedBackground,
                        focusedContentColor = Color.White,
                    ),
                    border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("E${episode.number}", color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp))
                        Text(episode.displayTitle(seriesName), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (episode.durationLabel.isNotEmpty()) Text(episode.durationLabel, color = Muted, fontSize = 16.sp)
                    }
                }
                if (mxPackage != null) {
                    Button(onClick = { onMx(episode) }) { Text("MX Player", fontSize = 15.sp) }
                }
            }
        }
    }

    // À l'ouverture et au retour de la lecture : focus sur le dernier épisode lu (sinon le premier).
    LaunchedEffect(Unit) {
        val index = episodes.indexOfFirst { it.id == focusEpisodeId }.coerceAtLeast(0)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { restoreFocus.requestFocus() }
    }
}

/**
 * Titre lisible d'un épisode : le fournisseur répète souvent le nom de la série et « S01E03 »
 * (« FR - Seven Seconds (2018) (US) - S01E03 »). On garde seulement le vrai titre, sinon « Épisode N ».
 */
fun Episode.displayTitle(seriesName: String): String {
    var text = title.trim()
    if (text.startsWith(seriesName, ignoreCase = true)) text = text.substring(seriesName.length)
    text = text.trim().trimStart('-', '–', ':', '|', ' ')
    text = text.replace(Regex("""^S\d{1,2}\s*E\d{1,3}\s*[-–:|]?\s*""", RegexOption.IGNORE_CASE), "").trim()
    return text.ifEmpty { "Épisode $number" }
}
