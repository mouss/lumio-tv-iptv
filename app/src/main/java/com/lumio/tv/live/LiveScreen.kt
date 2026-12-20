package com.lumio.tv.live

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.data.CategoryEntity
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.LiveDao
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.epg.EpgRepository
import com.lumio.tv.epg.EpgSummary
import com.lumio.tv.epg.rememberEpgState
import com.lumio.tv.favorites.FAVORITES_CATEGORY_ID
import com.lumio.tv.favorites.channelFavoriteKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Background = Color(0xFF101424)
private val RowBackground = Color(0xFF1E2A4A)
private val SelectedBackground = Color(0xFF2B3A63)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/**
 * État de l'écran Direct gardé pendant la lecture : en revenant du lecteur,
 * on retrouve la même catégorie, la même position et le focus sur la chaîne lancée.
 */
class LiveUiState {
    var selectedCategoryId by mutableStateOf<String?>(null)
    var lastChannelStreamId by mutableStateOf<Long?>(null)
    /** Faux tant que le focus de retour n'est pas posé (voir PosterCatalogUiState). */
    var acceptCategoryFocus = false
    val categoryListState = LazyListState()
    val channelListState = LazyListState()
}

/** Valeur chargée depuis Room, distincte de « pas encore chargée ». */
private class Loaded<T>(val value: T)

@Composable
fun LiveScreen(
    dao: LiveDao,
    sync: LiveSync,
    ui: LiveUiState,
    epg: EpgRepository,
    /** Chaînes favorites (catégorie « Favoris » en tête, absente s'il n'y en a pas). */
    favoriteChannels: List<ChannelEntity>,
    favoriteKeys: Set<String>,
    /** Appui long sur une chaîne : ajout ou retrait des favoris. */
    onToggleFavorite: (channel: ChannelEntity, categoryName: String) -> Unit,
    /** Chaînes de la catégorie, index de la chaîne choisie, nom de la catégorie (pour le zapping). */
    onPlay: (channels: List<ChannelEntity>, index: Int, categoryName: String) -> Unit,
) {
    remember { ui.acceptCategoryFocus = false }
    LaunchedEffect(Unit) {
        delay(1_500)
        ui.acceptCategoryFocus = true
    }
    val categories by produceState<List<CategoryEntity>?>(null) { dao.categories().collect { value = it } }
    val syncState by produceState<Loaded<SyncStateEntity?>?>(null) { dao.syncState().collect { value = Loaded(it) } }
    val status by sync.status.collectAsState()

    // Jamais synchronisé (premier passage ou langues changées) : on lance la synchronisation.
    LaunchedEffect(categories, syncState) {
        val loadedState = syncState ?: return@LaunchedEffect
        if (categories?.isEmpty() == true && loadedState.value == null && status !is SyncStatus.Running) {
            sync.start()
        }
    }

    // « Favoris » en tête de liste dès qu'une chaîne y est.
    val shownCategories = categories?.let { list ->
        if (favoriteChannels.isEmpty()) list
        else listOf(CategoryEntity(FAVORITES_CATEGORY_ID, "★ Favoris", "", -1, favoriteChannels.size)) + list
    }
    val categoryId = ui.selectedCategoryId?.takeIf { id -> shownCategories?.any { it.id == id } == true }
        ?: shownCategories?.firstOrNull()?.id
    // La catégorie affichée est retenue : l'arrivée de « Favoris » en tête ne la change pas.
    LaunchedEffect(categoryId) {
        if (ui.selectedCategoryId == null && categoryId != null) ui.selectedCategoryId = categoryId
    }
    // Dernière chaîne retirée depuis « Favoris » : la catégorie disparaît, le focus va sur la première catégorie.
    var categoryRefocus by remember { mutableIntStateOf(0) }
    LaunchedEffect(favoriteChannels.isEmpty()) {
        if (favoriteChannels.isEmpty() && ui.selectedCategoryId == FAVORITES_CATEGORY_ID) {
            ui.selectedCategoryId = categories?.firstOrNull()?.id
            ui.lastChannelStreamId = null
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
        Header(syncState?.value, status, onRefresh = sync::start)

        val list = shownCategories
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyState(status, syncState?.value, onRetry = sync::start)
            else -> Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                CategoryList(
                    categories = list,
                    selectedId = categoryId,
                    ui = ui,
                    refocus = categoryRefocus,
                    modifier = Modifier.width(360.dp).fillMaxHeight(),
                )
                if (categoryId != null) {
                    val categoryName = list.firstOrNull { it.id == categoryId }?.name.orEmpty()
                    ChannelList(
                        dao = dao,
                        categoryId = categoryId,
                        favoriteChannels = favoriteChannels,
                        favoriteKeys = favoriteKeys,
                        ui = ui,
                        epg = epg,
                        onLongPress = { channel ->
                            // Dans « Favoris », la vraie catégorie de la chaîne est gardée dans le favori.
                            onToggleFavorite(channel, if (categoryId == FAVORITES_CATEGORY_ID) "" else categoryName)
                        },
                        onPlay = { channels, index -> onPlay(channels, index, categoryName) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(state: SyncStateEntity?, status: SyncStatus, onRefresh: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Text("Direct", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Text(
            text = statusLabel(state, status),
            color = if (status is SyncStatus.Finished && !status.success) Accent else Muted,
            fontSize = 18.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Toujours actif pour garder le focus visible ; un appui pendant une synchronisation est ignoré.
        Button(onClick = onRefresh) {
            Text(if (status is SyncStatus.Running) "Actualisation…" else "Actualiser", fontSize = 18.sp)
        }
    }
}

private fun statusLabel(state: SyncStateEntity?, status: SyncStatus): String = when {
    status is SyncStatus.Running ->
        if (status.label != null) status.label
        else if (status.total == 0) "Synchronisation…" else "Synchronisation… ${status.done} / ${status.total} catégories"
    status is SyncStatus.Finished && !status.success -> "Échec : ${status.message}"
    state == null -> ""
    else -> {
        val date = SimpleDateFormat("dd/MM 'à' HH:mm", Locale.FRANCE).format(Date(state.startedAt))
        "Mis à jour le $date · ${state.categoryCount} catégories · ${state.channelCount} chaînes" +
            (state.message?.let { " · $it" } ?: "")
    }
}

@Composable
private fun EmptyState(status: SyncStatus, state: SyncStateEntity?, onRetry: () -> Unit) {
    val retryFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            status is SyncStatus.Running || (status is SyncStatus.Idle && state == null) ->
                Text("Chargement des chaînes de tes langues…", color = Muted, fontSize = 24.sp)
            else -> {
                val failed = (status as? SyncStatus.Finished)?.takeIf { !it.success }?.message
                    ?: state?.takeIf { !it.success }?.message
                Text(
                    failed ?: "Aucune catégorie pour tes langues",
                    color = Accent,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) {
                    Text("Réessayer", fontSize = 20.sp)
                }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    runCatching { retryFocus.requestFocus() }
                }
            }
        }
    }
}

@Composable
private fun CategoryList(
    categories: List<CategoryEntity>,
    selectedId: String?,
    ui: LiveUiState,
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
            ListRow(
                selected = selected,
                // OK sur une catégorie : on passe à ses chaînes.
                onClick = { focusManager.moveFocus(FocusDirection.Right) },
                modifier = Modifier
                    .then(if (selected) Modifier.focusRequester(restoreFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused && ui.acceptCategoryFocus) ui.selectedCategoryId = category.id },
            ) {
                Text(
                    category.name,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text("${category.channelCount}", color = Muted, fontSize = 16.sp)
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

    // À l'arrivée sur l'écran (sauf retour du lecteur), le focus va sur la catégorie sélectionnée.
    LaunchedEffect(refocus) {
        if (refocus == 0 && ui.lastChannelStreamId != null) return@LaunchedEffect
        val index = categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
        if (ui.categoryListState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            ui.categoryListState.scrollToItem(index)
        }
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { restoreFocus.requestFocus() }
        withFrameNanos { }
        ui.acceptCategoryFocus = true
    }
}

@Composable
private fun ChannelList(
    dao: LiveDao,
    categoryId: String,
    favoriteChannels: List<ChannelEntity>,
    favoriteKeys: Set<String>,
    ui: LiveUiState,
    epg: EpgRepository,
    onLongPress: (ChannelEntity) -> Unit,
    onPlay: (channels: List<ChannelEntity>, index: Int) -> Unit,
    modifier: Modifier,
) {
    // Chaîne qui a le focus : c'est la seule dont on affiche (et demande) l'EPG.
    var focusedStreamId by remember { mutableStateOf<Long?>(null) }
    val catalogChannels by produceState<List<ChannelEntity>?>(null, categoryId) {
        if (categoryId != FAVORITES_CATEGORY_ID) dao.channels(categoryId).collect { value = it }
    }
    val channels = if (categoryId == FAVORITES_CATEGORY_ID) favoriteChannels else catalogChannels
    val focusManager = LocalFocusManager.current
    val restoreFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    // Chaîne retirée depuis « Favoris » : le focus passe à celle qui prend sa place.
    var pendingFocusIndex by remember { mutableStateOf<Int?>(null) }
    val pendingFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    // Nouvelle catégorie : la liste repart du haut (sauf au retour du lecteur).
    var shownCategory by remember { mutableStateOf(categoryId) }
    LaunchedEffect(categoryId) {
        if (shownCategory != categoryId) {
            shownCategory = categoryId
            ui.lastChannelStreamId = null
            ui.channelListState.scrollToItem(0)
        }
    }

    val list = channels ?: return
    if (list.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Aucune chaîne dans cette catégorie", color = Muted, fontSize = 20.sp)
        }
        return
    }

    LazyColumn(
        state = ui.channelListState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        itemsIndexed(list, key = { _, channel -> channel.streamId }) { index, channel ->
            ListRow(
                selected = false,
                onClick = {
                    ui.lastChannelStreamId = channel.streamId
                    onPlay(list, index)
                },
                onLongClick = {
                    if (categoryId == FAVORITES_CATEGORY_ID) pendingFocusIndex = index
                    onLongPress(channel)
                },
                modifier = Modifier
                    .then(if (channel.streamId == ui.lastChannelStreamId) Modifier.focusRequester(restoreFocus) else Modifier)
                    .then(if (index == 0) Modifier.focusRequester(firstChannelFocus) else Modifier)
                    .then(
                        if (index == pendingFocusIndex?.coerceAtMost(list.lastIndex)) Modifier.focusRequester(pendingFocus) else Modifier,
                    )
                    .onFocusChanged { state ->
                        if (state.isFocused) focusedStreamId = channel.streamId
                        else if (focusedStreamId == channel.streamId) focusedStreamId = null
                    }
                    .then(
                        // Bas sur la dernière chaîne : retour à la première, comme dans le lecteur.
                        if (index == list.lastIndex && list.size > 1) {
                            Modifier.onPreviewKeyEvent { event ->
                                val down = event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                                if (down && event.type == KeyEventType.KeyDown) {
                                    scope.launch {
                                        ui.channelListState.scrollToItem(0)
                                        withFrameNanos { }
                                        runCatching { firstChannelFocus.requestFocus() }
                                    }
                                }
                                down
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Logo(channel.logoUrl)
                if (channel.number > 0) {
                    Text("${channel.number}", color = Muted, fontSize = 16.sp, modifier = Modifier.width(56.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        channel.name,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (channel.streamId == focusedStreamId && !channel.isSeparator()) {
                        EpgSummary(rememberEpgState(epg, channel, settleMs = 400), fontSize = 16.sp)
                    }
                }
                if (channelFavoriteKey(channel.streamId) in favoriteKeys) Text("★", color = Accent, fontSize = 22.sp)
            }
        }
    }

    LaunchedEffect(list.size) {
        if (pendingFocusIndex == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { pendingFocus.requestFocus() }
        pendingFocusIndex = null
    }

    // Retour du lecteur : focus sur la chaîne qui vient d'être regardée.
    LaunchedEffect(Unit) {
        val streamId = ui.lastChannelStreamId ?: return@LaunchedEffect
        val index = list.indexOfFirst { it.streamId == streamId }
        if (index < 0) {
            ui.acceptCategoryFocus = true
            return@LaunchedEffect
        }
        if (ui.channelListState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            scope.launch { ui.channelListState.scrollToItem(index) }.join()
        }
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { restoreFocus.requestFocus() }
        withFrameNanos { }
        ui.acceptCategoryFocus = true
    }
}

@Composable
private fun Logo(url: String?) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(width = 72.dp, height = 44.dp)
            .clip(shape)
            .background(Color(0xFF2A3657)),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            // Coil décode le logo à la taille de cette boîte : pas d'image pleine résolution en mémoire.
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        }
    }
}

@Composable
private fun ListRow(
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) SelectedBackground else RowBackground,
            contentColor = Color.White,
            focusedContainerColor = SelectedBackground,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}
