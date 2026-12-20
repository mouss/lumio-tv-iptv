package com.lumio.tv.vod

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.tv.material3.Button
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.tv.material3.Text
import com.lumio.tv.player.PlayerScreen
import kotlinx.coroutines.delay

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

private const val SEEK_STEP_MS = 10_000L
private const val BAR_VISIBLE_MS = 4_000L

/** Le bouton « Recommencer » reste un peu plus longtemps que la barre seule. */
private const val RESTART_VISIBLE_MS = 6_000L

/** Position enregistrée toutes les 10 s pendant la lecture, et à la sortie du lecteur. */
private const val SAVE_EVERY_S = 10

/** Épisode à proposer à la fin de la lecture. */
class NextEpisode(val label: String, val play: () -> Unit)

/**
 * Lecture d'un film ou d'un épisode : OK pause / reprise, droite / gauche avance / recule de 10 s.
 * Une barre (titre, position, durée) s'affiche au début et à chaque action, puis disparaît.
 * À la fin d'un épisode, « Épisode suivant » est proposé (bouton déjà sélectionné).
 * Haut affiche la barre avec « Recommencer » sélectionné : OK repart de 0:00, Retour le cache.
 */
@Composable
fun VodPlayerScreen(
    url: String,
    title: String,
    next: NextEpisode? = null,
    errorHint: String = "Essaie « Ouvrir avec MX Player » sur la fiche · Retour pour la fiche",
    /** Reprise : position de départ. */
    startPositionMs: Long = 0,
    /** Position à enregistrer (position, durée, fin atteinte). Liée à [url] : jamais appelée pour un autre contenu. */
    onPosition: (positionMs: Long, durationMs: Long, ended: Boolean) -> Unit = { _, _, _ -> },
) {
    var barVisible by remember(url) { mutableStateOf(true) }
    var barToken by remember { mutableIntStateOf(0) }
    var ended by remember(url) { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var restartShown by remember(url) { mutableStateOf(false) }
    // OK n'agit que s'il a été enfoncé pendant que le bouton était affiché (pas un relâché d'avant).
    var restartArmed by remember(url) { mutableStateOf(false) }
    // Dernière position relevée ; partagée avec le suivi pour que « Recommencer » l'efface aussitôt.
    val lastPosition = remember(url) { longArrayOf(-1L, -1L) }
    fun showBar() {
        barVisible = true
        barToken++
    }
    fun hideRestart() {
        restartShown = false
        restartArmed = false
    }
    LaunchedEffect(barToken) {
        delay(if (restartShown) RESTART_VISIBLE_MS else BAR_VISIBLE_MS)
        barVisible = false
        hideRestart()
    }

    val currentOnPosition by rememberUpdatedState(onPosition)
    PlayerScreen(
        url = url,
        startPositionMs = startPositionMs,
        okTogglesPause = true,
        errorHint = errorHint,
        onEnded = {
            ended = true
            currentOnPosition(0, 1, true)
            showBar()
        },
        showTracks = showTracks,
        onShowTracksChange = { showTracks = it },
        onKey = { event, player ->
            if (restartShown) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) restartArmed = true
                        if (event.action == KeyEvent.ACTION_UP && restartArmed) {
                            hideRestart()
                            restart(player, lastPosition, currentOnPosition)
                            showBar()
                        }
                        return@PlayerScreen true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        // Retour cache le bouton sans quitter la lecture.
                        if (event.action == KeyEvent.ACTION_UP) {
                            hideRestart()
                            showBar()
                        }
                        return@PlayerScreen true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (event.action == KeyEvent.ACTION_DOWN) showBar()
                        return@PlayerScreen true
                    }
                    // Les autres touches cachent le bouton et gardent leur rôle.
                    else -> if (event.action == KeyEvent.ACTION_DOWN) hideRestart()
                }
            }
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    // Sur l'appui, répétitions comprises : garder la touche enfoncée avance par pas de 10 s.
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        seekBy(player, SEEK_STEP_MS)
                        showBar()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        seekBy(player, -SEEK_STEP_MS)
                        showBar()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    // La pause elle-même est gérée par le lecteur ; on affiche juste la barre.
                    if (event.action == KeyEvent.ACTION_UP) showBar()
                    false
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    // Bas : panneau « Son et sous-titres ».
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) showTracks = true
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    // Haut : barre avec « Recommencer » sélectionné.
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !ended) {
                        restartArmed = false
                        restartShown = true
                    }
                    if (event.action == KeyEvent.ACTION_DOWN) showBar()
                    true
                }
                else -> false
            }
        },
    ) { player ->
        PositionTracker(player, url, lastPosition, onPosition)
        if (ended) EndPanel(next, Modifier.align(Alignment.Center))
        AnimatedVisibility(
            visible = barVisible && !ended && !showTracks,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ProgressBar(player, title, restartShown)
        }
    }
}

/**
 * Relève la position chaque seconde (en mémoire) et l'enregistre toutes les 10 s pendant la lecture,
 * à la mise en arrière-plan et à la sortie. Le rappel est figé pour chaque [url] : au passage à
 * l'épisode suivant, la dernière position de l'ancien ne peut pas être écrite sur le nouveau.
 */
@Composable
private fun PositionTracker(player: Player, url: String, last: LongArray, onPosition: (Long, Long, Boolean) -> Unit) {
    val save = remember(url) { onPosition }
    fun saveLast() {
        if (last[1] > 0) save(last[0], last[1], false)
    }
    LaunchedEffect(url) {
        var seconds = 0
        while (true) {
            delay(1_000)
            val duration = player.duration
            if (duration != C.TIME_UNSET && duration > 0 && player.playbackState == Player.STATE_READY) {
                last[0] = player.currentPosition
                last[1] = duration
            }
            if (player.isPlaying && ++seconds >= SAVE_EVERY_S) {
                seconds = 0
                saveLast()
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(url, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) saveLast() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            saveLast()
        }
    }
}

@Composable
private fun EndPanel(next: NextEpisode?, modifier: Modifier) {
    val buttonFocus = remember { FocusRequester() }
    Column(
        modifier = modifier
            .background(Color(0xE6101424), RoundedCornerShape(16.dp))
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (next == null) {
            Text("Fin de la série", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Retour pour revenir à la fiche", color = Muted, fontSize = 18.sp)
        } else {
            Text("Épisode suivant", color = Accent, fontSize = 20.sp)
            Text(next.label, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button(onClick = next.play, modifier = Modifier.focusRequester(buttonFocus)) {
                Text("Lire l'épisode suivant", fontSize = 20.sp)
            }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                runCatching { buttonFocus.requestFocus() }
            }
        }
    }
}

/** Repart de 0:00 (même en pause) et enregistre tout de suite la position zéro : plus de « Reprendre à … ». */
private fun restart(player: Player, last: LongArray, onPosition: (Long, Long, Boolean) -> Unit) {
    player.seekTo(0)
    player.play()
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: last[1]
    last[0] = 0
    if (duration > 0) onPosition(0, duration, false)
}

private fun seekBy(player: Player, deltaMs: Long) {
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: Long.MAX_VALUE
    player.seekTo((player.currentPosition + deltaMs).coerceIn(0L, duration))
}

@Composable
private fun ProgressBar(player: Player, title: String, restartShown: Boolean) {
    // Position relue toutes les 500 ms tant que la barre est visible.
    val position by produceState(player.currentPosition to player.duration) {
        while (true) {
            value = player.currentPosition to player.duration
            delay(500)
        }
    }
    val (current, duration) = position
    val hasDuration = duration != C.TIME_UNSET && duration > 0
    val fraction = if (hasDuration) (current.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2101424))))
            .padding(start = 64.dp, end = 64.dp, top = 48.dp, bottom = 40.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (restartShown) RestartButton()
            Text(title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(Color(0x33FFFFFF), RoundedCornerShape(3.dp)),
            ) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Accent, RoundedCornerShape(3.dp)))
            }
            Row {
                Text(formatTime(current), color = Color.White, fontSize = 20.sp, modifier = Modifier.weight(1f))
                Text("▼ Son et sous-titres", color = Muted, fontSize = 18.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Text(if (hasDuration) formatTime(duration) else "", color = Muted, fontSize = 20.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }
    }
}

/** Bouton dessiné comme sélectionné : les touches restent au lecteur, OK le déclenche. */
@Composable
private fun RestartButton() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(
            modifier = Modifier
                .border(3.dp, Color.White, RoundedCornerShape(28.dp))
                .background(Accent, RoundedCornerShape(28.dp))
                .padding(horizontal = 28.dp, vertical = 12.dp),
        ) {
            Text("↺ Recommencer", color = Color(0xFF101424), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Text("OK pour repartir du début · Retour pour annuler", color = Muted, fontSize = 18.sp)
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
