package com.lumio.tv.player

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.lumio.tv.LumioApplication
import com.lumio.tv.player.tracks.TrackLabels
import com.lumio.tv.player.tracks.TrackPanel
import com.lumio.tv.player.tracks.trackChoices

private val Accent = Color(0xFFFFB32E)

/**
 * Lecteur plein écran. OK (ou Lecture/Pause) met en pause et reprend.
 * Le lecteur est libéré dès que l'écran quitte la composition.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    url: String,
    /** Position de départ (reprise de lecture), lue à chaque nouveau flux. */
    startPositionMs: Long = 0,
    /** Touches traitées avant celles du lecteur (zapping, avance rapide) ; renvoie true si consommée. */
    onKey: (KeyEvent, Player) -> Boolean = { _, _ -> false },
    /** OK met en pause / reprend (vidéo de test). Faux pour le Direct, où OK affiche le bandeau. */
    okTogglesPause: Boolean = true,
    errorHint: String = "Retour pour revenir à l'accueil",
    /** Appelé quand la vidéo arrive à la fin (épisode suivant). */
    onEnded: () -> Unit = {},
    /** Panneau « Son et sous-titres » ouvert ; Retour le ferme sans quitter la lecture. */
    showTracks: Boolean = false,
    onShowTracksChange: (Boolean) -> Unit = {},
    overlay: @Composable BoxScope.(Player) -> Unit = {},
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<PlaybackException?>(null) }

    // Un seul lecteur pour tout l'écran : changer de chaîne remplace le flux sans recréer le lecteur.
    val player = remember {
        ExoPlayer.Builder(context)
            .setLoadControl(zappingLoadControl())
            .build()
            .apply { playWhenReady = true }
    }

    val currentOnEnded by rememberUpdatedState(onEnded)
    val focus = remember { FocusRequester() }
    val trackPrefs = remember { (context.applicationContext as LumioApplication).trackPrefs }
    var tracks by remember { mutableStateOf(Tracks.EMPTY) }

    LaunchedEffect(url) {
        // Nouveau flux (zapping, épisode suivant) : le lecteur reprend le focus des touches.
        runCatching { focus.requestFocus() }
        // Langues retenues appliquées d'office ; sous-titres désactivés tant que rien n'est choisi.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setPreferredAudioLanguage(trackPrefs.audioLanguage)
            .setPreferredTextLanguage(trackPrefs.textLanguage)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, trackPrefs.textLanguage == null)
            .build()
        error = null
        isLoading = true
        player.setMediaItem(MediaItem.fromUri(url), startPositionMs.coerceAtLeast(0))
        player.prepare()
        player.play()
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isLoading = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) currentOnEnded()
            }

            override fun onTracksChanged(newTracks: Tracks) {
                tracks = newTracks
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(e: PlaybackException) {
                isLoading = false
                error = e
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Pause quand l'application passe en arrière-plan (touche Accueil).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                // Panneau ouvert : les touches servent à y naviguer, pas au zapping ni à l'avance rapide.
                if (showTracks) return@onKeyEvent false
                if (onKey(event.nativeKeyEvent, player)) return@onKeyEvent true
                if (event.type != KeyEventType.KeyUp) return@onKeyEvent false
                val keyCode = event.nativeKeyEvent.keyCode
                val isOk = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                    keyCode == KeyEvent.KEYCODE_ENTER ||
                    keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                if ((isOk && okTogglesPause) || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                    if (error == null) {
                        if (player.playWhenReady) player.pause() else player.play()
                    }
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    // Les touches sont gérées en Compose : la vue vidéo ne doit jamais prendre le focus,
                    // sinon il est perdu au retour à l'accueil.
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    this.player = player
                }
            },
            onRelease = { it.player = null },
        )

        when {
            error != null -> ErrorMessage(error!!, errorHint)
            isLoading -> LoadingSpinner()
            !isPlaying && !player.playWhenReady -> PausedBadge()
        }
        overlay(player)

        if (showTracks) {
            BackHandler { onShowTracksChange(false) }
            val textDisabled = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
            TrackPanel(
                audio = trackChoices(tracks, C.TRACK_TYPE_AUDIO) { group, index ->
                    selectTrack(player, group, index)
                    trackPrefs.audioLanguage = TrackLabels.normalizeLanguage(group.getTrackFormat(index).language)
                },
                text = trackChoices(tracks, C.TRACK_TYPE_TEXT) { group, index ->
                    selectTrack(player, group, index)
                    TrackLabels.normalizeLanguage(group.getTrackFormat(index).language)?.let { trackPrefs.textLanguage = it }
                },
                textDisabled = textDisabled,
                onDisableText = {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    trackPrefs.textLanguage = null
                },
                onClose = { onShowTracksChange(false) },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    // Panneau fermé : le lecteur reprend le focus des touches.
    LaunchedEffect(showTracks) {
        if (!showTracks) runCatching { focus.requestFocus() }
    }
}

/** Choisit une piste précise (audio ou sous-titres) et réactive ce type de piste. */
private fun selectTrack(player: Player, group: Tracks.Group, index: Int) {
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(group.type, false)
        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
        .build()
}

@Composable
private fun LoadingSpinner() {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "angle",
    )
    Canvas(modifier = Modifier.size(64.dp)) {
        drawArc(
            color = Accent,
            startAngle = angle,
            sweepAngle = 270f,
            useCenter = false,
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun PausedBadge() {
    Box(
        modifier = Modifier
            .background(Color(0xCC101424), RoundedCornerShape(12.dp))
            .padding(horizontal = 32.dp, vertical = 16.dp),
    ) {
        Text(text = "❚❚  Pause", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ErrorMessage(error: PlaybackException, hint: String) {
    Column(
        modifier = Modifier
            .background(Color(0xE6101424), RoundedCornerShape(12.dp))
            .padding(horizontal = 40.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "Lecture impossible", color = Accent, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        // Seul le code d'erreur est affiché : jamais l'URL, qui contiendra plus tard des identifiants.
        Text(text = errorLabel(error), color = Color.White, fontSize = 20.sp)
        Text(text = hint, color = Color(0xFFB0B8CC), fontSize = 16.sp)
    }
}

private fun errorLabel(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Pas de connexion au serveur"
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Le serveur a refusé le flux"
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Flux introuvable"
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Format de flux illisible"
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Format vidéo ou audio non pris en charge"
    else -> "Erreur ${error.errorCodeName}"
}

/**
 * Tampon réglé pour le zapping et la petite mémoire de la Mi Box :
 * la lecture démarre dès 1 s de vidéo reçue (2,5 s par défaut) et le tampon reste sous 32 Mo.
 */
@OptIn(UnstableApi::class)
private fun zappingLoadControl(): DefaultLoadControl =
    DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ 15_000,
            /* maxBufferMs = */ 30_000,
            /* bufferForPlaybackMs = */ 1_000,
            /* bufferForPlaybackAfterRebufferMs = */ 2_500,
        )
        .setTargetBufferBytes(32 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()
