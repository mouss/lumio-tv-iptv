package com.lumio.tv.favorites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.data.FavoriteEntity
import com.lumio.tv.data.KIND_CHANNEL
import com.lumio.tv.data.KIND_MOVIE
import com.lumio.tv.data.KIND_SERIES

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val Tile = Color(0xFF1E2A4A)

/**
 * Espace « Favoris » : tous les raccourcis, rangés en Chaînes, Films et Séries (ordre d'ajout).
 * OK ouvre (chaîne : lecture avec zapping entre les favoris ; film ou série : fiche),
 * appui long retire. [focusKey] : carte qui reçoit le focus (celle d'où l'on revient).
 */
@Composable
fun FavoritesScreen(
    items: List<FavoriteEntity>,
    focusKey: String?,
    onFocusKeyChange: (String?) -> Unit,
    onOpen: (FavoriteEntity) -> Unit,
    onRemove: (FavoriteEntity) -> Unit,
) {
    val sections = listOf(
        "Chaînes" to items.filter { it.kind == KIND_CHANNEL },
        "Films" to items.filter { it.kind == KIND_MOVIE },
        "Séries" to items.filter { it.kind == KIND_SERIES },
    ).filter { it.second.isNotEmpty() }
    val target = items.firstOrNull { it.key == focusKey }?.key ?: sections.firstOrNull()?.second?.firstOrNull()?.key
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101424))
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Favoris", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        if (sections.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Aucun favori", color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Appui long sur OK sur une chaîne, un film ou une série pour l'ajouter.", color = Muted, fontSize = 20.sp)
                }
            }
            return@Column
        }
        Text("OK : ouvrir · appui long sur OK : retirer des favoris", color = Muted, fontSize = 16.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(22.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(sections, key = { it.first }) { (title, list) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$title (${list.size})", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)) {
                        items(list, key = { it.key }) { item ->
                            FavoriteCard(
                                item = item,
                                modifier = if (item.key == target) Modifier.focusRequester(focus) else Modifier,
                                onClick = {
                                    onFocusKeyChange(item.key)
                                    onOpen(item)
                                },
                                onLongClick = {
                                    // Le focus passe à la carte voisine (sinon la première restante).
                                    val index = list.indexOf(item)
                                    onFocusKeyChange((list.getOrNull(index + 1) ?: list.getOrNull(index - 1))?.key)
                                    onRemove(item)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // Ouverture, retour d'une fiche ou d'une chaîne, retrait : focus sur la carte retenue.
    LaunchedEffect(items.size) {
        withFrameNanos { }
        if (items.isEmpty()) return@LaunchedEffect
        focusManager.clearFocus(force = true)
        runCatching { focus.requestFocus() }
    }
}

@Composable
private fun FavoriteCard(item: FavoriteEntity, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val isChannel = item.kind == KIND_CHANNEL
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(width = 280.dp, height = 84.dp),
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
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (item.imageUrl != null) {
                Box(
                    Modifier.width(if (isChannel) 88.dp else 56.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
                        .background(Color(0xFF2A3657)),
                ) {
                    // Coil décode l'image à la taille de la vignette.
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = null,
                        contentScale = if (isChannel) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().padding(if (isChannel) 6.dp else 0.dp),
                    )
                }
            }
            Text(
                item.title,
                fontSize = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 21.sp,
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
            )
        }
    }
}
