package com.lumio.tv.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumio.tv.data.SearchRow

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val RowBackground = Color(0xFF1E2A4A)
private val SelectedBackground = Color(0xFF2B3A63)

/** État gardé pendant qu'une fiche ou une chaîne est ouverte depuis la recherche. */
class SearchUiState {
    var query by mutableStateOf("")
    /** Résultat ouvert en dernier (« live:12 », « movie:34 »…) : il reprend le focus au retour. */
    var lastKey by mutableStateOf<String?>(null)
    /** Index construit à l'entrée dans l'espace, gardé au retour d'une fiche. */
    var index by mutableStateOf<SearchIndex?>(null)
    /** Saisie ouverte (clavier affiché). */
    var editing by mutableStateOf(true)
}

/**
 * Recherche dans la base locale (langues retenues), insensible aux accents et à la casse.
 * Résultats en trois colonnes : Direct, Films, Séries. Mis à jour à chaque lettre.
 */
@Composable
fun SearchScreen(
    ui: SearchUiState,
    loadIndex: suspend () -> SearchIndex,
    onChannel: (rows: List<SearchRow>, index: Int) -> Unit,
    onMovie: (SearchRow) -> Unit,
    onSeries: (SearchRow) -> Unit,
) {
    LaunchedEffect(Unit) {
        if (ui.index == null) ui.index = loadIndex()
    }
    val index = ui.index
    val results = remember(index, ui.query) { index?.search(ui.query) ?: SearchResults.EMPTY }
    val fieldRowFocus = remember { FocusRequester() }
    val resultFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val hasResults = results.live.total + results.movies.total + results.series.total > 0
    // Clé du résultat qui reçoit le focus : celui ouvert en dernier, sinon le premier de la première colonne non vide.
    val targetKey = ui.lastKey?.takeIf { key -> allKeys(results).contains(key) }
        ?: firstKey(results)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101424))
            .padding(horizontal = 48.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Text("Recherche", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f)) {
                QueryField(
                    ui = ui,
                    rowFocus = fieldRowFocus,
                    onSubmit = {
                        // « Rechercher » sur le clavier : le focus descend sur le premier résultat.
                        ui.lastKey = null
                    },
                )
            }
        }
        Text(
            when {
                index == null -> "Préparation de la recherche…"
                ui.query.isBlank() -> "Tape le nom d'une chaîne, d'un film ou d'une série (${index.size} titres de tes langues)"
                !hasResults -> "Aucun résultat pour « ${ui.query.trim()} »"
                else -> "Résultats pour « ${ui.query.trim()} »"
            },
            color = Muted,
            fontSize = 17.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.fillMaxSize()) {
            listOf(
                Triple("Direct", "live", results.live),
                Triple("Films", "movie", results.movies),
                Triple("Séries", "series", results.series),
            ).forEach { (title, prefix, group) ->
                ResultColumn(
                    title = title,
                    prefix = prefix,
                    group = group,
                    targetKey = targetKey,
                    focusRequester = resultFocus,
                    onClick = { i ->
                        ui.lastKey = "$prefix:${group.rows[i].id}"
                        when (prefix) {
                            "live" -> onChannel(group.rows, i)
                            "movie" -> onMovie(group.rows[i])
                            else -> onSeries(group.rows[i])
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }

    // Saisie fermée (ou retour d'une fiche) : focus sur le résultat retenu, sinon sur le champ.
    LaunchedEffect(ui.editing, index != null) {
        if (ui.editing || index == null) return@LaunchedEffect
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        val moved = hasResults && runCatching { resultFocus.requestFocus() }.isSuccess
        if (!moved) runCatching { fieldRowFocus.requestFocus() }
    }
}

private fun allKeys(r: SearchResults): Set<String> =
    r.live.rows.map { "live:${it.id}" }.toSet() + r.movies.rows.map { "movie:${it.id}" } + r.series.rows.map { "series:${it.id}" }

private fun firstKey(r: SearchResults): String? =
    r.live.rows.firstOrNull()?.let { "live:${it.id}" }
        ?: r.movies.rows.firstOrNull()?.let { "movie:${it.id}" }
        ?: r.series.rows.firstOrNull()?.let { "series:${it.id}" }

/**
 * Champ de recherche : une ligne qui ouvre la saisie sur OK (le clavier ne s'ouvre pas au simple passage
 * du D-pad). La touche loupe du clavier, Retour ou la flèche Bas referme la saisie.
 */
@Composable
private fun QueryField(ui: SearchUiState, rowFocus: FocusRequester, onSubmit: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (ui.editing) {
        BackHandler { ui.editing = false }
        var hadFocus by remember { mutableStateOf(false) }
        BasicTextField(
            value = ui.query,
            onValueChange = { ui.query = it },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 22.sp),
            cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Search,
                autoCorrectEnabled = false,
                capitalization = KeyboardCapitalization.None,
            ),
            keyboardActions = KeyboardActions(onSearch = {
                onSubmit()
                ui.editing = false
            }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldFocus)
                // Clavier fermé par Retour : la flèche Bas descend directement dans les résultats.
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown) {
                        keyboard?.hide()
                        ui.editing = false
                        true
                    } else {
                        false
                    }
                }
                .onFocusChanged {
                    if (it.isFocused) hadFocus = true
                    else if (hadFocus && ui.editing) ui.editing = false
                },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(RowBackground, shape)
                        .border(BorderStroke(3.dp, Accent), shape)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) { inner() }
            },
        )
        LaunchedEffect(Unit) {
            fieldFocus.requestFocus()
            keyboard?.show()
        }
    } else {
        Surface(
            onClick = { ui.editing = true },
            modifier = Modifier.fillMaxWidth().focusRequester(rowFocus),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = RowBackground,
                contentColor = Color.White,
                focusedContainerColor = SelectedBackground,
                focusedContentColor = Color.White,
            ),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
        ) {
            Text(
                ui.query.ifBlank { "Rechercher une chaîne, un film, une série…" },
                color = if (ui.query.isBlank()) Muted else Color.White,
                fontSize = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun ResultColumn(
    title: String,
    prefix: String,
    group: SearchGroup,
    targetKey: String?,
    focusRequester: FocusRequester,
    onClick: (Int) -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val count = when {
            group.total == 0 -> ""
            group.total > group.rows.size -> " (${group.rows.size} sur ${group.total})"
            else -> " (${group.total})"
        }
        Text("$title$count", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (group.rows.isEmpty()) {
            Text("—", color = Muted, fontSize = 18.sp)
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
            itemsIndexed(group.rows, key = { _, row -> row.id }) { i, row ->
                val shape = RoundedCornerShape(10.dp)
                Surface(
                    onClick = { onClick(i) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if ("$prefix:${row.id}" == targetKey) Modifier.focusRequester(focusRequester) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(shape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = RowBackground,
                        contentColor = Color.White,
                        focusedContainerColor = SelectedBackground,
                        focusedContentColor = Color.White,
                    ),
                    border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(width = if (prefix == "live") 56.dp else 32.dp, height = 44.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF2A3657)),
                        ) {
                            if (row.imageUrl != null) {
                                // Coil décode l'image à la taille de la vignette.
                                AsyncImage(
                                    model = row.imageUrl,
                                    contentDescription = null,
                                    contentScale = if (prefix == "live") ContentScale.Fit else ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().padding(if (prefix == "live") 4.dp else 0.dp),
                                )
                            }
                        }
                        Text(row.name, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
                    }
                }
            }
        }
    }
}
