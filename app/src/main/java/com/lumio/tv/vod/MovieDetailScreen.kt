package com.lumio.tv.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.account.AccountStore
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.data.MovieEntity
import com.lumio.tv.xtream.ApiResult
import com.lumio.tv.xtream.VodInfo
import com.lumio.tv.xtream.XtreamApi
import com.lumio.tv.xtream.XtreamUrls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Background = Color(0xFF101424)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

private sealed interface InfoState {
    data object Loading : InfoState
    data object Failed : InfoState
    data class Loaded(val info: VodInfo) : InfoState
}

/** Fiche d'un film : `get_vod_info` demandé à l'ouverture, jamais stocké. */
@Composable
fun MovieDetailScreen(
    movie: MovieEntity,
    categoryName: String,
    accountStore: AccountStore,
    onPlay: (account: XtreamAccount, extension: String) -> Unit,
) {
    val context = LocalContext.current
    val mxPackage = remember { ExternalPlayer.mxPlayerPackage(context) }
    var mxError by remember { mutableStateOf(false) }
    val account by produceState<XtreamAccount?>(null) { value = withContext(Dispatchers.IO) { accountStore.load() } }
    val info by produceState<InfoState>(InfoState.Loading, account) {
        val acc = account ?: return@produceState
        var result = XtreamApi.vodInfo(acc, movie.streamId)
        if (result !is ApiResult.Success) result = XtreamApi.vodInfo(acc, movie.streamId)
        value = (result as? ApiResult.Success)?.let { InfoState.Loaded(it.value) } ?: InfoState.Failed
    }
    val loaded = (info as? InfoState.Loaded)?.info
    // L'extension de la fiche fait foi ; à défaut, celle de la liste.
    val extension = loaded?.containerExtension ?: movie.containerExtension

    val playFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 64.dp, vertical = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 300.dp, height = 450.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1E2A4A)),
        ) {
            val poster = loaded?.posterUrl ?: movie.posterUrl
            if (poster != null) {
                AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(movie.name, color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                loaded?.year?.takeIf { it.isNotEmpty() },
                loaded?.durationLabel?.takeIf { it.isNotEmpty() },
                (loaded?.rating?.takeIf { it.isNotEmpty() } ?: movie.rating.takeIf { it.isNotEmpty() })?.let { "★ $it" },
                loaded?.genre?.takeIf { it.isNotEmpty() },
            ).joinToString("  ·  ")
            Text(meta.ifEmpty { categoryName }, color = Accent, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

            when (val state = info) {
                InfoState.Loading -> Text("Chargement de la fiche…", color = Muted, fontSize = 20.sp)
                InfoState.Failed -> Text("Fiche indisponible", color = Muted, fontSize = 20.sp)
                is InfoState.Loaded -> {
                    Text(
                        state.info.plot.ifEmpty { "Pas de résumé pour ce film." },
                        color = Color.White,
                        fontSize = 20.sp,
                        maxLines = 7,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 28.sp,
                    )
                    if (state.info.director.isNotEmpty()) Text("Réalisation : ${state.info.director}", color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (state.info.cast.isNotEmpty()) Text("Avec : ${state.info.cast}", color = Muted, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button(
                    onClick = { account?.let { onPlay(it, extension) } },
                    modifier = Modifier.focusRequester(playFocus),
                ) { Text("Lire", fontSize = 20.sp) }
                if (mxPackage != null) {
                    Button(onClick = {
                        val acc = account ?: return@Button
                        // MX Player reçoit une adresse locale sans identifiants ; Lumio TV relaie le flux.
                        val localUrl = LocalRelay.publish(XtreamUrls.movie(acc, movie.streamId, extension), extension)
                        RelayService.start(context)
                        mxError = !ExternalPlayer.openInMxPlayer(context, mxPackage, localUrl, movie.name)
                    }) { Text("Ouvrir avec MX Player", fontSize = 20.sp) }
                }
            }
            if (mxError) Text("MX Player n'a pas pu s'ouvrir", color = Accent, fontSize = 18.sp)
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { playFocus.requestFocus() }
    }
}
