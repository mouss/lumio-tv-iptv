package com.lumio.tv.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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

const val SPACE_LIVE = "live"
const val SPACE_MOVIES = "movies"
const val SPACE_SERIES = "series"

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val Tile = Color(0xFF1E2A4A)

/**
 * Accueil : trois espaces (Direct, Films, Séries),
 * puis les réglages. [focusedSpace] : espace qui reprend le focus au retour.
 */
@Composable
fun HomeScreen(
    accountLabel: String?,
    languagesLabel: String,
    focusedSpace: String,
    onLive: () -> Unit,
    onMovies: () -> Unit,
    onSeries: () -> Unit,
    onLanguages: () -> Unit,
    onDiagnostic: () -> Unit,
    onTestPlayback: () -> Unit,
) {
    val liveFocus = remember { FocusRequester() }
    val moviesFocus = remember { FocusRequester() }
    val seriesFocus = remember { FocusRequester() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101424)),
        verticalArrangement = Arrangement.spacedBy(36.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "Lumio TV", color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            SpaceTile("Direct", "Chaînes en direct", enabled = true, onClick = onLive, modifier = Modifier.focusRequester(liveFocus))
            SpaceTile("Films", "Films à la demande", enabled = true, onClick = onMovies, modifier = Modifier.focusRequester(moviesFocus))
            SpaceTile("Séries", "Séries et épisodes", enabled = true, onClick = onSeries, modifier = Modifier.focusRequester(seriesFocus))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = accountLabel ?: " ", color = Muted, fontSize = 18.sp)
            Text(text = languagesLabel, color = Muted, fontSize = 18.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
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
        when (focusedSpace) {
            SPACE_MOVIES -> moviesFocus
            SPACE_SERIES -> seriesFocus
            else -> liveFocus
        }.requestFocus()
    }
}

@Composable
private fun SpaceTile(title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(width = 260.dp, height = 160.dp),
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
