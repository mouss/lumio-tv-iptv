package com.lumio.tv.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.lumio.tv.data.PlaybackPositionEntity
import com.lumio.tv.resume.ContinueRow

const val SPACE_LIVE = "live"
const val SPACE_MOVIES = "movies"
const val SPACE_SERIES = "series"
/** Retour depuis une carte de « Continuer ». */
const val SPACE_CONTINUE = "continue"
/** Espace « Favoris » (quatrième tuile). */
const val SPACE_FAVORITES = "favorites"

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val Tile = Color(0xFF1E2A4A)
/** Quatre tuiles sur la largeur de l'écran (960 dp sur la Mi Box). */
private val TILE_WIDTH = 200.dp
private val TILES_WIDTH = TILE_WIDTH * 4 + 24.dp * 3

/**
 * Accueil : trois espaces (Direct, Films, Séries),
 * puis les réglages. [focusedSpace] : espace qui reprend le focus au retour.
 */
@Composable
fun HomeScreen(
    accountLabel: String?,
    languagesLabel: String,
    focusedSpace: String,
    /** Films et épisodes commencés ; rangée masquée si vide. */
    continueItems: List<PlaybackPositionEntity>,
    /** Carte de « Continuer » d'où l'on revient. */
    continueFocusKey: String?,
    onContinue: (PlaybackPositionEntity) -> Unit,
    onFavorites: () -> Unit,
    onSearch: () -> Unit,
    onLive: () -> Unit,
    onMovies: () -> Unit,
    onSeries: () -> Unit,
    onAccount: () -> Unit,
    onLanguages: () -> Unit,
    onDiagnostic: () -> Unit,
    onTestPlayback: () -> Unit,
) {
    val liveFocus = remember { FocusRequester() }
    val moviesFocus = remember { FocusRequester() }
    val seriesFocus = remember { FocusRequester() }
    val continueFocus = remember { FocusRequester() }
    val favoritesFocus = remember { FocusRequester() }
    val hasContinue = continueItems.isNotEmpty()
    val compact = hasContinue

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101424))
            // Avec les deux rangées, l'accueil dépasse l'écran : il défile avec le focus.
            .verticalScroll(rememberScrollState())
            .padding(vertical = if (compact) 24.dp else 0.dp),
        // Avec une rangée, tout se resserre pour tenir sur l'écran.
        verticalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 36.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!compact) Spacer(Modifier.height(80.dp))
        Text(text = "Lumio TV", color = Color.White, fontSize = if (compact) 40.sp else 56.sp, fontWeight = FontWeight.Bold)

        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            SpaceTile("Direct", "Chaînes en direct", enabled = true, onClick = onLive, modifier = Modifier.focusRequester(liveFocus))
            SpaceTile("Films", "Films à la demande", enabled = true, onClick = onMovies, modifier = Modifier.focusRequester(moviesFocus))
            SpaceTile("Séries", "Séries et épisodes", enabled = true, onClick = onSeries, modifier = Modifier.focusRequester(seriesFocus))
            SpaceTile("Favoris", "Tous tes raccourcis", enabled = true, onClick = onFavorites, modifier = Modifier.focusRequester(favoritesFocus))
        }
        if (hasContinue) {
            Box(Modifier.width(TILES_WIDTH)) {
                ContinueRow(continueItems, continueFocusKey, continueFocus, onContinue)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = accountLabel ?: " ", color = Muted, fontSize = 18.sp)
            Text(text = languagesLabel, color = Muted, fontSize = 18.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Button(onClick = onSearch) { Text(text = "Rechercher", fontSize = 18.sp) }
            Button(onClick = onAccount) { Text(text = "Comptes", fontSize = 18.sp) }
            Button(onClick = onLanguages) { Text(text = "Mes langues", fontSize = 18.sp) }
            Button(onClick = onDiagnostic) { Text(text = "Diagnostic", fontSize = 18.sp) }
            Button(onClick = onTestPlayback) { Text(text = "Test lecture", fontSize = 18.sp) }
        }
    }

    // Focus sur l'espace d'où l'on revient (Direct par défaut).
    // Au retour, Compose redonne le focus avant que le style ne l'écoute : on le retire puis on le remet.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        when {
            focusedSpace == SPACE_CONTINUE && hasContinue -> continueFocus
            focusedSpace == SPACE_FAVORITES -> favoritesFocus
            focusedSpace == SPACE_MOVIES -> moviesFocus
            focusedSpace == SPACE_SERIES -> seriesFocus
            else -> liveFocus
        }.let { runCatching { it.requestFocus() } }
    }
}

@Composable
private fun SpaceTile(title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(width = TILE_WIDTH, height = 160.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Tile,
            contentColor = Color.White,
            focusedContainerColor = Color(0xFF2B3A63),
            focusedContentColor = Color.White,
            disabledContainerColor = Color(0xFF161C30),
            disabledContentColor = Color(0xFF5A6380),
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Text(title, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, fontSize = 16.sp, color = if (enabled) Muted else Color(0xFF5A6380))
        }
    }
}
