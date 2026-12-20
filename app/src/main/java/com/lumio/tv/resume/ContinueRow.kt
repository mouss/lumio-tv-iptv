package com.lumio.tv.resume

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.data.PlaybackPositionEntity

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val Tile = Color(0xFF1E2A4A)

/**
 * Rangée « Continuer » de l'accueil : films et épisodes commencés, le plus récent à gauche.
 * [focusKey] : carte qui porte [focusRequester] (celle d'où l'on revient, sinon la première).
 */
@Composable
fun ContinueRow(
    items: List<PlaybackPositionEntity>,
    focusKey: String?,
    focusRequester: FocusRequester,
    onOpen: (PlaybackPositionEntity) -> Unit,
) {
    val target = items.firstOrNull { it.key == focusKey }?.key ?: items.firstOrNull()?.key
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Continuer", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        ) {
            items(items, key = { it.key }) { item ->
                ContinueCard(item, if (item.key == target) Modifier.focusRequester(focusRequester) else Modifier) { onOpen(item) }
            }
        }
    }
}

@Composable
private fun ContinueCard(item: PlaybackPositionEntity, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 280.dp, height = 96.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Tile,
            contentColor = Color.White,
            focusedContainerColor = Color(0xFF2B3A63),
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Row(Modifier.fillMaxSize()) {
            if (item.posterUrl != null) {
                // Coil décode l'affiche à la taille de la vignette.
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(64.dp).fillMaxHeight().clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)),
                )
            }
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(item.title, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val fraction = if (item.durationMs > 0) (item.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f) else 0f
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Color(0x33FFFFFF), RoundedCornerShape(2.dp))) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Accent, RoundedCornerShape(2.dp)))
                    }
                    Text("Reprendre à ${formatPosition(item.positionMs)}", color = Muted, fontSize = 13.sp, modifier = Modifier.align(Alignment.Start))
                }
            }
        }
    }
}
