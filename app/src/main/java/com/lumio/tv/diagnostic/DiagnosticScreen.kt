package com.lumio.tv.diagnostic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.lumio.tv.data.LiveDao
import com.lumio.tv.data.RequestLogEntity
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.data.SeriesDao
import com.lumio.tv.data.VodDao
import com.lumio.tv.epg.EpgRepository
import com.lumio.tv.epg.EpgRequestLog
import com.lumio.tv.live.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Background = Color(0xFF101424)
private val RowBackground = Color(0xFF1E2A4A)
private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val Error = Color(0xFFFF7A6B)

/**
 * Diagnostic : ce qui a été chargé à la dernière synchronisation, en combien de temps,
 * et la liste des requêtes faites (action et catégorie, jamais l'URL).
 */
@Composable
fun DiagnosticScreen(
    dao: LiveDao,
    vodDao: VodDao,
    seriesDao: SeriesDao,
    epg: EpgRepository,
    /** Comptes enregistrés et leurs fichiers sur la box (étape 16). */
    accounts: List<String>,
    /** Âge du cache et dernier rafraîchissement automatique (étape 17). */
    refresh: List<String>,
    agedHint: String?,
    /** Debug : vieillit le cache de 25 h pour tester le rafraîchissement au lancement. */
    onAgeCache: () -> Unit,
) {
    val liveState by produceState<SyncStateEntity?>(null) { dao.syncState().collect { value = it } }
    val liveRequests by produceState(emptyList<RequestLogEntity>()) { dao.requests().collect { value = it } }
    val vodState by produceState<SyncStateEntity?>(null) { vodDao.syncState().collect { value = it } }
    val vodRequests by produceState(emptyList<RequestLogEntity>()) { vodDao.requests().collect { value = it } }
    val seriesState by produceState<SyncStateEntity?>(null) { seriesDao.syncState().collect { value = it } }
    val seriesRequests by produceState(emptyList<RequestLogEntity>()) { seriesDao.requests().collect { value = it } }
    val epgRequests by epg.requests.collectAsState()
    val epgCount by epg.requestCount.collectAsState()

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .padding(horizontal = 48.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(
            modifier = Modifier.width(340.dp).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Diagnostic", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Fact("Comptes sur la box", accounts.joinToString("\n").ifEmpty { "—" }, valueSize = 15)
            Fact("Rafraîchissement automatique", refresh.joinToString("\n").ifEmpty { "—" }, valueSize = 15)
            androidx.tv.material3.Button(onClick = onAgeCache) { Text("Debug : vieillir le cache de 25 h", fontSize = 15.sp) }
            if (agedHint != null) Text(agedHint, color = Accent, fontSize = 15.sp)
            Fact("Langues", liveState?.languages ?: vodState?.languages ?: "—")
            SyncFact("Direct", liveState, liveRequests, "chaînes")
            // Compte M3U : la même lecture remplit les trois espaces, le fichier n'est décrit qu'une fois (Direct).
            SyncFact("Films", vodState, vodRequests, "films", showFile = false)
            SyncFact("Séries", seriesState, seriesRequests, "séries", showFile = false)
            // L'application n'appelle jamais xmltv.php : seul get_short_epg existe dans le code.
            Fact("EPG depuis le lancement", "$epgCount × get_short_epg · 0 × xmltv.php")
        }
        RequestList(
            sections = listOf(
                "Direct — dernière synchronisation" to liveRequests,
                "Films — dernière synchronisation" to vodRequests,
                "Séries — dernière synchronisation" to seriesRequests,
            ),
            epgRequests = epgRequests,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

/** Résumé d'une synchronisation : date, résultat, durée, volumes, requêtes. */
@Composable
private fun SyncFact(
    title: String,
    state: SyncStateEntity?,
    requests: List<RequestLogEntity>,
    itemLabel: String,
    showFile: Boolean = true,
) {
    val value = if (state == null) {
        "Pas encore synchronisé"
    } else {
        val date = SimpleDateFormat("dd/MM à HH:mm", Locale.FRANCE).format(Date(state.startedAt))
        val result = if (state.success) "réussie" else "échec : ${state.message}"
        val failures = requests.count { !it.ok }.let { if (it > 0) " dont $it en échec" else "" }
        val volumes = if (state.fileBytes != null) {
            // Compte M3U : une seule requête, le fichier lu en flux.
            (if (showFile) "Fichier M3U ${formatBytes(state.fileBytes)} · ${state.entriesRead ?: 0} entrées lues\n" else "") +
                "Gardé : ${state.channelCount} $itemLabel · ${state.categoryCount} catégories"
        } else {
            "${state.categoryCount} catégories · ${state.channelCount} $itemLabel · ${requests.size} requêtes$failures"
        }
        "$date · $result en ${formatDuration(state.durationMs)}\n$volumes"
    }
    Fact(title, value, valueSize = 17)
}

@Composable
private fun Fact(label: String, value: String, valueSize: Int = 22) {
    Column {
        Text(label, color = Muted, fontSize = 16.sp)
        Text(value, color = Color.White, fontSize = valueSize.sp, lineHeight = (valueSize + 6).sp)
    }
}

@Composable
private fun RequestList(
    sections: List<Pair<String, List<RequestLogEntity>>>,
    epgRequests: List<EpgRequestLog>,
    modifier: Modifier,
) {
    val firstRow = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val firstSection = sections.firstOrNull { it.second.isNotEmpty() }?.first
    val hasRows = firstSection != null || epgRequests.isNotEmpty()
    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        for ((title, requests) in sections) {
            if (requests.isEmpty()) continue
            item(key = "section-$title") { SectionTitle(title) }
            items(requests, key = { it.id }) { request ->
                LogRow(
                    title = request.label ?: request.action,
                    subtitle = if (request.label != null) request.action else null,
                    result = if (request.ok) "${request.itemCount ?: 0} élément(s)" else request.error ?: "Échec",
                    ok = request.ok,
                    durationMs = request.durationMs,
                    modifier = if (title == firstSection && request.position == 0) Modifier.focusRequester(firstRow) else Modifier,
                )
            }
        }
        if (epgRequests.isNotEmpty()) item(key = "epg") { SectionTitle("EPG de la session (les plus récentes d'abord)") }
        items(epgRequests.size, key = { "epg-${epgRequests[it].at}-$it" }) { index ->
            val request = epgRequests[index]
            LogRow(
                title = request.channelName,
                subtitle = "get_short_epg · " + SimpleDateFormat("HH:mm:ss", Locale.FRANCE).format(Date(request.at)),
                result = if (request.ok) "${request.programmes} programme(s)" else request.error ?: "Échec",
                ok = request.ok,
                durationMs = request.durationMs,
                modifier = if (firstSection == null && index == 0) Modifier.focusRequester(firstRow) else Modifier,
            )
        }
    }
    // Les listes arrivent dans le désordre : à chaque nouvelle première section,
    // on remonte en haut et le focus va sur la toute première ligne.
    LaunchedEffect(firstSection, hasRows) {
        if (!hasRows) return@LaunchedEffect
        listState.scrollToItem(0)
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        runCatching { firstRow.requestFocus() }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

/** Ligne sélectionnable, pour pouvoir faire défiler la liste à la télécommande. */
@Composable
private fun LogRow(title: String, subtitle: String?, result: String, ok: Boolean, durationMs: Long, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = {},
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = RowBackground,
            contentColor = Color.White,
            focusedContainerColor = RowBackground,
            focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Accent), shape = shape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, color = Muted, fontSize = 13.sp)
            }
            Text(result, color = if (ok) Muted else Error, fontSize = 16.sp)
            Text(formatDuration(durationMs), color = Muted, fontSize = 16.sp, modifier = Modifier.width(80.dp))
        }
    }
}

private fun formatDuration(ms: Long): String =
    if (ms < 1000) "$ms ms" else String.format(Locale.FRANCE, "%.1f s", ms / 1000.0)
