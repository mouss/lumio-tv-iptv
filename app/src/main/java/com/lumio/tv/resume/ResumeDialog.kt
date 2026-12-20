package com.lumio.tv.resume

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Text

private val Muted = Color(0xFFB0B8CC)

/**
 * Choix à la réouverture d'un contenu commencé : « Reprendre à 40:12 » (sélectionné) ou « Depuis le début ».
 * Retour ferme le choix au premier appui ; haut et bas ne quittent pas le panneau.
 */
@Composable
fun ResumeDialog(
    title: String,
    positionMs: Long,
    durationMs: Long,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onDismiss: () -> Unit,
) {
    val resumeFocus = remember { FocusRequester() }
    val restartFocus = remember { FocusRequester() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.Back -> {
                        if (event.type == KeyEventType.KeyUp) onDismiss()
                        true
                    }
                    // Le focus reste sur les deux boutons : rien derrière le panneau n'est atteint.
                    Key.DirectionUp, Key.DirectionDown -> true
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (event.type == KeyEventType.KeyDown) {
                            runCatching { (if (event.key == Key.DirectionLeft) resumeFocus else restartFocus).requestFocus() }
                        }
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .background(Color(0xFF1A2238), RoundedCornerShape(16.dp))
                .padding(horizontal = 48.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Vu jusqu'à ${formatPosition(positionMs)} sur ${formatPosition(durationMs)}", color = Muted, fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button(onClick = onResume, modifier = Modifier.focusRequester(resumeFocus)) {
                    Text("Reprendre à ${formatPosition(positionMs)}", fontSize = 20.sp)
                }
                Button(onClick = onRestart, modifier = Modifier.focusRequester(restartFocus)) { Text("Depuis le début", fontSize = 20.sp) }
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { resumeFocus.requestFocus() }
    }
}
