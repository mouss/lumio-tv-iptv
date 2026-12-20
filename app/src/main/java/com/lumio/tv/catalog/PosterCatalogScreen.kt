package com.lumio.tv.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.favorites.FAVORITES_CATEGORY_ID
import com.lumio.tv.live.SyncStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Background = Color(0xFF101424)
private val RowBackground = Color(0xFF1E2A4A)
private val SelectedBackground = Color(0xFF2B3A63)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/** Catégorie affichée dans la colonne de gauche. */
data class CatalogCategory(val id: String, val name: String, val count: Int)

/** Élément affiché en affiche ; [value] est l'entité d'origine (film, série). */
data class PosterItem<T>(val id: Long, val name: String, val posterUrl: String?, val value: T)

/** Textes propres à chaque espace (Films, Séries). */
data class CatalogTexts(val title: String, val itemsLabel: String, val loading: String, val empty: String)

/** État gardé pendant la fiche et la lecture : retour sur la même catégorie et la même affiche. */
class PosterCatalogUiState {
    var selectedCategoryId by mutableStateOf<String?>(null)
    var lastItemId by mutableStateOf<Long?>(null)
    /**
     * Faux tant que le focus de retour n'est pas posé : à l'arrivée, Compose donne un instant
     * le focus à la première catégorie, ce qui changerait la catégorie choisie.
     */
    var acceptCategoryFocus = false
    val categoryListState = LazyListState()
    val gridState = LazyGridState()
}

private class Loaded<T>(val value: T)

/**
 * Écran catalogue à affiches, commun aux Films et aux Séries :
 * catégories à gauche, grille d'affiches redimensionnées à droite.
 */
@Composable
fun <T> PosterCatalogScreen(
    texts: CatalogTexts,
    categoriesFlow: Flow<List<CatalogCategory>>,
    syncStateFlow: Flow<SyncStateEntity?>,
    itemsFlow: (categoryId: String) -> Flow<List<PosterItem<T>>>,
    sync: CatalogSync<*>,
    ui: PosterCatalogUiState,
    onOpen: (T, categoryName: String) -> Unit,
    /** Favoris de cet espace : catégorie « ★ Favoris » en tête, absente s'il n'y en a pas. */
    favorites: List<PosterItem<T>> = emptyList(),
    /** Identifiants des affiches en favoris (étoile sur l'affiche). */
    favoriteIds: Set<Long> = emptySet(),
    /** Appui long sur une affiche : ajout ou retrait des favoris. */
    onLongPress: (T, categoryName: String) -> Unit = { _, _ -> },
) {
    remember { ui.acceptCategoryFocus = false }
    LaunchedEffect(Unit) {
        // Filet de sécurité si aucune restauration de focus n'a lieu (liste vide, chargement…).
        delay(1_500)
        ui.acceptCategoryFocus = true
    }
    val categories by produceState<List<CatalogCategory>?>(null) { categoriesFlow.collect { value = it } }
    val syncState by produceState<Loaded<SyncStateEntity?>?>(null) { syncStateFlow.collect { value = Loaded(it) } }
    val status by sync.status.collectAsState()

    // Jamais synchronisé (premier passage ou langues changées) : on lance la synchronisation.
    LaunchedEffect(categories, syncState) {
        val loadedState = syncState ?: return@LaunchedEffect
        if (categories?.isEmpty() == true && loadedState.value == null && status !is SyncStatus.Running) sync.start()
    }

    // « Favoris » en tête de liste dès qu'un contenu y est.
    val shownCategories = categories?.let { list ->
        if (favorites.isEmpty()) list else listOf(CatalogCategory(FAVORITES_CATEGORY_ID, "★ Favoris", favorites.size)) + list
    }
    val categoryId = ui.selectedCategoryId?.takeIf { id -> shownCategories?.any { it.id == id } == true }
        ?: shownCategories?.firstOrNull()?.id
    // La catégorie affichée est retenue : l'arrivée de « Favoris » en tête ne la change pas.
    LaunchedEffect(categoryId) {
        if (ui.selectedCategoryId == null && categoryId != null) ui.selectedCategoryId = categoryId
    }
    // Dernier favori retiré depuis « Favoris » : la catégorie disparaît, le focus va sur la première catégorie.
    var categoryRefocus by remember { mutableIntStateOf(0) }
    LaunchedEffect(favorites.isEmpty()) {
        if (favorites.isEmpty() && ui.selectedCategoryId == FAVORITES_CATEGORY_ID) {
            ui.selectedCategoryId = categories?.firstOrNull()?.id
            ui.lastItemId = null
            categoryRefocus++
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text(texts.title, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Text(
                statusLabel(syncState?.value, status, texts.itemsLabel),
                color = if (status is SyncStatus.Finished && !(status as SyncStatus.Finished).success) Accent else Muted,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // Toujours actif pour garder le focus visible ; un appui pendant une synchronisation est ignoré.
            Button(onClick = sync::start) {
                Text(if (status is SyncStatus.Running) "Actualisation…" else "Actualiser", fontSize = 18.sp)
            }
        }

        val list = shownCategories
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyState(status, syncState?.value, texts, onRetry = sync::start)
            else -> Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                CategoryList(list, categoryId, ui, categoryRefocus, Modifier.width(340.dp).fillMaxHeight())
                if (categoryId != null) {
                    val categoryName = list.firstOrNull { it.id == categoryId }?.name.orEmpty()
                    PosterGrid(
                        itemsFlow = itemsFlow,
                        favorites = favorites,
                        categoryId = categoryId,
                        ui = ui,
                        onOpen = { onOpen(it, categoryName) },
                        favoriteIds = favoriteIds,
                        onLongPress = { onLongPress(it, categoryName) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

private fun statusLabel(state: SyncStateEntity?, status: SyncStatus, itemsLabel: String): String = when {
    status is SyncStatus.Running ->
        if (status.label != null) status.label
        else if (status.total == 0) "Synchronisation…" else "Synchronisation… ${status.done} / ${status.total} catégories"
    status is SyncStatus.Finished && !status.success -> "Échec : ${status.message}"
    state == null -> ""
    else -> {
        val date = SimpleDateFormat("dd/MM 'à' HH:mm", Locale.FRANCE).format(Date(state.startedAt))
        "Mis à jour le $date · ${state.categoryCount} catégories · ${state.channelCount} $itemsLabel" +
            (state.message?.let { " · $it" } ?: "")
    }
}

@Composable
private fun EmptyState(status: SyncStatus, state: SyncStateEntity?, texts: CatalogTexts, onRetry: () -> Unit) {
    val retryFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (status is SyncStatus.Running || (status is SyncStatus.Idle && state == null)) {
            Text(texts.loading, color = Muted, fontSize = 24.sp)
        } else {
            val failed = (status as? SyncStatus.Finished)?.takeIf { !it.success }?.message
                ?: state?.takeIf { !it.success }?.message
            Text(failed ?: texts.empty, color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) { Text("Réessayer", fontSize = 20.sp) }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                runCatching { retryFocus.requestFocus() }
            }
        }
    }
}

@Composable
private fun CategoryList(
    categories: List<CatalogCategory>,
    selectedId: String?,
    ui: PosterCatalogUiState,
    refocus: Int,
    modifier: Modifier,
) {
    val focusManager = LocalFocusManager.current
    val restoreFocus = remember { FocusRequester() }
    LazyColumn(
        state = ui.categoryListState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        items(categories, key = { it.id }) { category ->
            val selected = category.id == selectedId
            val shape = RoundedCornerShape(10.dp)
            Surface(
                // OK sur une catégorie : on passe à ses affiches.
                onClick = { focusManager.moveFocus(FocusDirection.Right) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (selected) Modifier.focusRequester(restoreFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused && ui.acceptCategoryFocus) ui.selectedCategoryId = category.id },
                shape = ClickableSurfaceDefaults.shape(shape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (selected) SelectedBackground else RowBackground,
                    contentColor = Color.White,
                    focusedContainerColor = SelectedBackground,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(category.name, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${category.count}", color = Muted, fontSize = 15.sp)
                }
            }
        }
    }
    // « Favoris » vient d'apparaître en tête alors que la liste était en haut : on la montre.
    val firstId = categories.firstOrNull()?.id
    LaunchedEffect(firstId) {
        if (firstId == FAVORITES_CATEGORY_ID && ui.categoryListState.firstVisibleItemIndex <= 1) {
            ui.categoryListState.scrollToItem(0)
        }
    }
    // À l'arrivée sur l'écran (sauf retour de la fiche), focus sur la catégorie sélectionnée.
    LaunchedEffect(refocus) {
        if (refocus == 0 && ui.lastItemId != null) return@LaunchedEffect
        val index = categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
        if (ui.categoryListState.layoutInfo.visibleItemsInfo.none { it.index == index }) ui.categoryListState.scrollToItem(index)
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { restoreFocus.requestFocus() }
        withFrameNanos { }
        ui.acceptCategoryFocus = true
    }
}

@Composable
private fun <T> PosterGrid(
    itemsFlow: (String) -> Flow<List<PosterItem<T>>>,
    favorites: List<PosterItem<T>>,
    categoryId: String,
    ui: PosterCatalogUiState,
    onOpen: (T) -> Unit,
    favoriteIds: Set<Long>,
    onLongPress: (T) -> Unit,
    modifier: Modifier,
) {
    val catalogItems by produceState<List<PosterItem<T>>?>(null, categoryId) {
        if (categoryId != FAVORITES_CATEGORY_ID) itemsFlow(categoryId).collect { value = it }
    }
    val items = if (categoryId == FAVORITES_CATEGORY_ID) favorites else catalogItems
    val focusManager = LocalFocusManager.current
    val restoreFocus = remember { FocusRequester() }
    // Affiche retirée depuis « Favoris » : le focus passe à celle qui prend sa place.
    var pendingFocusIndex by remember { mutableStateOf<Int?>(null) }
    val pendingFocus = remember { FocusRequester() }

    // Nouvelle catégorie : la grille repart du haut (sauf au retour de la fiche).
    var shownCategory by remember { mutableStateOf(categoryId) }
    LaunchedEffect(categoryId) {
        if (shownCategory != categoryId) {
            shownCategory = categoryId
            ui.lastItemId = null
            ui.gridState.scrollToItem(0)
        }
    }

    val list = items ?: return
    if (list.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("Rien dans cette catégorie", color = Muted, fontSize = 20.sp) }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(5),
        state = ui.gridState,
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(10.dp),
    ) {
        itemsIndexed(list, key = { _, item -> item.id }) { index, item ->
            PosterCard(
                name = item.name,
                posterUrl = item.posterUrl,
                onClick = {
                    ui.lastItemId = item.id
                    onOpen(item.value)
                },
                onLongClick = {
                    if (categoryId == FAVORITES_CATEGORY_ID) pendingFocusIndex = index
                    onLongPress(item.value)
                },
                favorite = item.id in favoriteIds,
                modifier = Modifier
                    .then(if (item.id == ui.lastItemId) Modifier.focusRequester(restoreFocus) else Modifier)
                    .then(if (index == pendingFocusIndex?.coerceAtMost(list.lastIndex)) Modifier.focusRequester(pendingFocus) else Modifier),
            )
        }
    }

    LaunchedEffect(list.size) {
        if (pendingFocusIndex == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { pendingFocus.requestFocus() }
        pendingFocusIndex = null
    }

    // Retour de la fiche : focus sur l'affiche ouverte.
    LaunchedEffect(Unit) {
        val id = ui.lastItemId ?: return@LaunchedEffect
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) {
            ui.acceptCategoryFocus = true
            return@LaunchedEffect
        }
        if (ui.gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) ui.gridState.scrollToItem(index)
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { restoreFocus.requestFocus() }
        withFrameNanos { }
        ui.acceptCategoryFocus = true
    }
}

@Composable
private fun PosterCard(
    name: String,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)? = null,
    favorite: Boolean = false,
) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(containerColor = RowBackground, focusedContainerColor = RowBackground),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    name,
                    color = Muted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    modifier = Modifier.padding(8.dp),
                )
                if (posterUrl != null) {
                    // Coil décode l'affiche à la taille de la carte : jamais l'image d'origine en mémoire.
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(shape),
                    )
                }
                if (favorite) {
                    Text(
                        "★",
                        color = Accent,
                        fontSize = 26.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color(0xCC101424), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp),
                    )
                }
            }
        }
        Text(name, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
