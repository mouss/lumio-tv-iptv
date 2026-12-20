package com.lumio.tv.live

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.epg.EpgRepository
import com.lumio.tv.epg.EpgSummary
import com.lumio.tv.epg.rememberEpgState
import com.lumio.tv.player.PlayerScreen
import kotlinx.coroutines.delay

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/** Délai sans nouvel appui avant de charger la chaîne : 5 appuis rapides = 1 seul flux chargé. */
private const val ZAP_SETTLE_MS = 250L
private const val BANNER_VISIBLE_MS = 4_000L

/**
 * Lecture d'une chaîne du Direct avec zapping dans sa catégorie.
 * Haut / bas : chaîne précédente / suivante (en boucle). OK : réaffiche le bandeau.
 */
@Composable
fun LivePlayerScreen(
    /** URL jouable d'une chaîne (Xtream ou M3U). Elle contient les identifiants : jamais journalisée. */
    urlFor: (ChannelEntity) -> String,
    channels: List<ChannelEntity>,
    startIndex: Int,
    categoryName: String,
    epg: EpgRepository,
    /** Chaîne affichée, pour revenir dessus dans la liste au retour. */
    onChannelChanged: (ChannelEntity) -> Unit,
) {
    // Chaîne choisie (le bandeau la suit tout de suite) et chaîne réellement chargée.
    var selectedIndex by remember { mutableIntStateOf(startIndex) }
    var playingIndex by remember { mutableIntStateOf(startIndex) }
    var bannerVisible by remember { mutableStateOf(true) }
    var showTracks by remember { mutableStateOf(false) }
    // Appui long sur OK en cours : son relâchement ne doit pas réafficher le bandeau.
    var okLongPress by remember { mutableStateOf(false) }
    var bannerToken by remember { mutableIntStateOf(0) }

    fun showBanner() {
        bannerVisible = true
        bannerToken++
    }

    fun zap(step: Int) {
        // On saute les fausses chaînes séparatrices du fournisseur (« ##### GENERAL ##### »).
        var index = selectedIndex
        repeat(channels.size) {
            index = Math.floorMod(index + step, channels.size)
            if (!channels[index].isSeparator()) {
                selectedIndex = index
                onChannelChanged(channels[index])
                showBanner()
                return
            }
        }
    }

    // Les appuis rapprochés annulent le chargement précédent avant même qu'il commence.
    LaunchedEffect(selectedIndex) {
        if (selectedIndex != playingIndex) {
            delay(ZAP_SETTLE_MS)
            playingIndex = selectedIndex
        }
    }
    LaunchedEffect(bannerToken) {
        delay(BANNER_VISIBLE_MS)
        bannerVisible = false
    }

    val url = remember(playingIndex) { urlFor(channels[playingIndex]) }

    PlayerScreen(
        url = url,
        okTogglesPause = false,
        errorHint = "▲ ▼ pour changer de chaîne · Retour pour la liste",
        showTracks = showTracks,
        onShowTracksChange = { showTracks = it },
        onKey = { event, _ ->
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    // Sur l'appui (répétitions comprises si on garde la touche enfoncée).
                    if (event.action == KeyEvent.ACTION_DOWN) zap(+1)
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (event.action == KeyEvent.ACTION_DOWN) zap(-1)
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    // Appui court : bandeau. Appui long (touche maintenue) : son et sous-titres.
                    // Nouvel appui : on oublie un éventuel appui long précédent (son relâchement
                    // est parti vers le panneau, ouvert entre-temps).
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) okLongPress = false
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 1) {
                        okLongPress = true
                        bannerVisible = false
                        showTracks = true
                    } else if (event.action == KeyEvent.ACTION_UP) {
                        if (okLongPress) okLongPress = false else showBanner()
                    }
                    true
                }
                // Gauche / droite n'ont pas d'usage en direct : on les garde pour ne pas perdre le focus.
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
                else -> false
            }
        },
    ) {
        AnimatedVisibility(
            visible = bannerVisible && !showTracks,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ChannelBanner(
                channel = channels[selectedIndex],
                position = selectedIndex + 1,
                total = channels.size,
                categoryName = categoryName,
                epg = epg,
            )
        }
    }
}

@Composable
private fun ChannelBanner(channel: ChannelEntity, position: Int, total: Int, categoryName: String, epg: EpgRepository) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2101424))))
            .padding(start = 64.dp, end = 64.dp, top = 48.dp, bottom = 40.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Text(
                text = if (channel.number > 0) "${channel.number}" else "$position",
                color = Accent,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(
                modifier = Modifier
                    .size(width = 140.dp, height = 84.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2A3657)),
                contentAlignment = Alignment.Center,
            ) {
                if (channel.logoUrl != null) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    channel.name,
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "$categoryName · $position / $total",
                    color = Muted,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("Appui long sur OK : son et sous-titres", color = Muted, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
                if (!channel.isSeparator()) {
                    // Pendant un zapping rapide, on attend que la chaîne soit choisie avant de demander l'EPG.
                    EpgSummary(
                        rememberEpgState(epg, channel, settleMs = 400),
                        fontSize = 20.sp,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

/** Fausse chaîne servant de titre de section chez le fournisseur : « ##### LIGUE 1+ ##### ». */
fun ChannelEntity.isSeparator(): Boolean = name.trim().let { it.length > 2 && it.startsWith("#") && it.endsWith("#") }
