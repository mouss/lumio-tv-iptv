package com.lumio.tv.player.tracks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

private val PanelBackground = Color(0xF2101424)
private val RowBackground = Color(0xFF1E2A4A)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/** Une ligne du panneau : libellé, sélection, action. */
class TrackChoice(val key: String, val label: String, val selected: Boolean, val onClick: () -> Unit)

/** Choix proposés pour un type de piste, construits à partir des pistes lisibles du fichier. */
fun trackChoices(
    tracks: Tracks,
    type: Int,
    onSelect: (Tracks.Group, Int) -> Unit,
): List<TrackChoice> {
    val choices = ArrayList<TrackChoice>()
    var position = 0
    tracks.groups.forEachIndexed { groupIndex, group ->
        if (group.type != type) return@forEachIndexed
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val label = if (type == C.TRACK_TYPE_AUDIO) {
                TrackLabels.audio(format.language, format.label, format.sampleMimeType, format.channelCount, position)
            } else {
                TrackLabels.text(format.language, format.label, format.selectionFlags and C.SELECTION_FLAG_FORCED != 0, position)
            }
            choices += TrackChoice("$type-$groupIndex-$i", label, group.isTrackSelected(i)) { onSelect(group, i) }
            position++
        }
    }
    return choices
}

/**
 * Panneau « Son et sous-titres », à droite de l'image.
 * Le focus arrive sur la piste audio en cours ; Retour ferme le panneau (géré par le lecteur).
 */
@Composable
fun TrackPanel(
    audio: List<TrackChoice>,
    text: List<TrackChoice>,
    textDisabled: Boolean,
    onDisableText: () -> Unit,
    /** Retour : ferme le panneau dès le premier appui. */
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val focusKey = audio.firstOrNull { it.selected }?.key ?: audio.firstOrNull()?.key ?: "text-off"

    Box(
        modifier = modifier
            .width(560.dp)
            .fillMaxHeight()
            .background(PanelBackground)
            // Sans cela, le premier Retour ne fait que sortir le focus de la liste (comportement de Compose sur TV).
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Back) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) onClose()
                true
            },
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 40.dp),
        ) {
            item(key = "title-audio") { Section("Son") }
            if (audio.isEmpty()) {
                item(key = "audio-empty") { Text("Aucune piste audio", color = Muted, fontSize = 18.sp) }
            }
            items(audio, key = { it.key }) { choice ->
                ChoiceRow(choice.label, choice.selected, choice.onClick, if (choice.key == focusKey) Modifier.focusRequester(firstFocus) else Modifier)
            }
            item(key = "title-text") { Section("Sous-titres") }
            item(key = "text-off") {
                ChoiceRow("Désactivés", textDisabled, onDisableText, if (focusKey == "text-off") Modifier.focusRequester(firstFocus) else Modifier)
            }
            if (text.isEmpty()) {
                item(key = "text-empty") { Text("Aucun sous-titre dans ce fichier", color = Muted, fontSize = 18.sp) }
            }
            items(text, key = { it.key }) { choice ->
                ChoiceRow(choice.label, choice.selected && !textDisabled, choice.onClick, Modifier)
            }
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { firstFocus.requestFocus() }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = RowBackground,
            contentColor = Color.White,
            focusedContainerColor = Color(0xFF2B3A63),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val markShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .then(
                        if (selected) Modifier.background(Accent, markShape)
                        else Modifier.border(BorderStroke(2.dp, Muted), markShape),
                    ),
            )
            Text(
                label,
                fontSize = 20.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
