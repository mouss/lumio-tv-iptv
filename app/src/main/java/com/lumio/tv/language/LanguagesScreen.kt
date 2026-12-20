package com.lumio.tv.language

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.lumio.tv.account.AccountStore
import com.lumio.tv.account.M3uAccount
import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.live.formatBytes
import com.lumio.tv.m3u.M3uLive
import com.lumio.tv.m3u.M3uOutcome
import com.lumio.tv.xtream.ApiResult
import com.lumio.tv.xtream.XtreamApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Background = Color(0xFF101424)
private val RowBackground = Color(0xFF1E2A4A)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)

/** Une langue détectée et son nombre de catégories du Direct. */
private data class LanguageCount(val code: String, val categories: Int)

private sealed interface LoadState {
    data object Loading : LoadState
    data class Failed(val message: String) : LoadState
    data class Loaded(val languages: List<LanguageCount>) : LoadState
}

/**
 * Écran « Mes langues ». Télécharge uniquement la liste des catégories du Direct,
 * en déduit les langues, et enregistre les langues cochées.
 * Les catégories ne sont gardées qu'en mémoire, le temps de l'écran : rien n'est stocké.
 */
@Composable
fun LanguagesScreen(
    accountStore: AccountStore,
    languagePrefs: LanguagePrefs,
    /** changed : vrai si la sélection est différente de celle enregistrée. */
    onDone: (changed: Boolean) -> Unit,
) {
    var state by remember { mutableStateOf<LoadState>(LoadState.Loading) }
    var selected by remember { mutableStateOf(languagePrefs.selected()) }
    var warning by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // Lecture d'un M3U : quantité déjà lue (« 12,4 Mo »).
    var progress by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(attempt) {
        state = LoadState.Loading
        progress = null
        val account = when (val stored = withContext(Dispatchers.IO) { accountStore.loadAccount() }) {
            null -> {
                state = LoadState.Failed("Aucun compte enregistré")
                return@LaunchedEffect
            }
            is M3uAccount -> {
                // Le fichier est lu en entier pour connaître ses groupes ; seuls leurs noms restent en mémoire.
                state = LoadState.Loading
                state = when (val result = M3uLive.scanLiveGroups(stored) { bytes -> progress = formatBytes(bytes) }) {
                    is M3uOutcome.Ok -> LoadState.Loaded(countByLanguage(result.value))
                    is M3uOutcome.Failed -> LoadState.Failed(result.message)
                }
                return@LaunchedEffect
            }
            is XtreamAccount -> stored
        }
        state = when (val result = XtreamApi.liveCategories(account)) {
            is ApiResult.Success -> LoadState.Loaded(countByLanguage(result.value.map { it.name }))
            ApiResult.Refused -> LoadState.Failed("Identifiants refusés")
            ApiResult.Unreachable -> LoadState.Failed("Serveur injoignable")
            is ApiResult.BadResponse -> LoadState.Failed(
                "Réponse inattendue du serveur" + (result.httpCode?.let { " (HTTP $it)" } ?: ""),
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 64.dp, vertical = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
    ) {
        // Colonne gauche : titre, résumé, validation.
        Column(
            modifier = Modifier.width(360.dp).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Mes langues", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Text(
                "Seules les catégories des langues cochées seront chargées.",
                color = Muted,
                fontSize = 18.sp,
            )
            Spacer(Modifier.height(8.dp))
            val loaded = state as? LoadState.Loaded
            if (loaded != null) {
                val chosen = loaded.languages.filter { it.code in selected }
                Text(
                    text = if (chosen.isEmpty()) "Aucune langue cochée"
                    else chosen.joinToString(", ") { it.code } + " · " + chosen.sumOf { it.categories } + " catégories",
                    color = Color.White,
                    fontSize = 20.sp,
                )
                Button(onClick = {
                    if (selected.isEmpty()) {
                        warning = "Coche au moins une langue"
                    } else {
                        scope.launch {
                            val changed = withContext(Dispatchers.IO) {
                                val before = if (languagePrefs.hasSelection()) languagePrefs.selected() else null
                                languagePrefs.save(selected)
                                before != selected
                            }
                            onDone(changed)
                        }
                    }
                }) {
                    Text("Valider", fontSize = 20.sp)
                }
                warning?.let { Text(it, color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // Colonne droite : liste des langues, ou chargement / erreur.
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (val current = state) {
                LoadState.Loading -> Text(
                    progress?.let { "Lecture du fichier M3U… $it" } ?: "Chargement des catégories…",
                    color = Muted,
                    fontSize = 22.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
                is LoadState.Failed -> FailedPane(current.message, onRetry = { attempt++ })
                is LoadState.Loaded -> LanguageList(
                    languages = current.languages,
                    selected = selected,
                    onToggle = { code ->
                        warning = null
                        selected = if (code in selected) selected - code else selected + code
                    },
                )
            }
        }
    }
}

@Composable
private fun LanguageList(
    languages: List<LanguageCount>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    val firstRow = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp),
    ) {
        itemsIndexed(languages, key = { _, item -> item.code }) { index, item ->
            LanguageRow(
                item = item,
                checked = item.code in selected,
                onClick = { onToggle(item.code) },
                modifier = if (index == 0) Modifier.focusRequester(firstRow) else Modifier,
            )
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        firstRow.requestFocus()
    }
}

@Composable
private fun LanguageRow(
    item: LanguageCount,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = RowBackground,
            contentColor = Color.White,
            focusedContainerColor = RowBackground,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Accent), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CheckMark(checked)
            Text(
                text = if (item.code == LanguageDetector.OTHER) languageLabel(item.code)
                else "${item.code} — ${languageLabel(item.code)}",
                fontSize = 22.sp,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${item.categories} catégorie" + if (item.categories > 1) "s" else "",
                color = Muted,
                fontSize = 18.sp,
            )
        }
    }
}

@Composable
private fun CheckMark(checked: Boolean) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(28.dp)
            .then(
                if (checked) Modifier.background(Accent, shape)
                else Modifier.border(BorderStroke(2.dp, Muted), shape),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Text("✓", color = Background, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FailedPane(message: String, onRetry: () -> Unit) {
    val retryFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, color = Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) {
            Text("Réessayer", fontSize = 20.sp)
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        retryFocus.requestFocus()
    }
}

/** Langues triées par nombre de catégories, « Autres » toujours en dernier. */
private fun countByLanguage(names: List<String>): List<LanguageCount> =
    names.groupingBy(LanguageDetector::detect).eachCount()
        .map { (code, count) -> LanguageCount(code, count) }
        .sortedWith(
            compareBy<LanguageCount> { it.code == LanguageDetector.OTHER }
                .thenByDescending { it.categories }
                .thenBy { it.code },
        )
