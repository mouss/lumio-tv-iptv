package com.lumio.tv.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.lumio.tv.data.ChannelEntity
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Accent = Color(0xFFFFB32E)
private val Muted = Color(0xFFB0B8CC)
private val Track = Color(0x33FFFFFF)

sealed interface EpgState {
    data object Loading : EpgState
    data object Unavailable : EpgState
    data class Available(val nowNext: EpgNowNext) : EpgState
}

/**
 * EPG d'une chaîne, chargé en arrière-plan (jamais bloquant pour la liste).
 * [settleMs] : attente avant la requête, pour ne pas interroger chaque chaîne survolée.
 * Redemandé à la fin du programme en cours.
 */
@Composable
fun rememberEpgState(epg: EpgRepository, channel: ChannelEntity, settleMs: Long): EpgState {
    // Compte M3U : pas d'EPG, et aucune requête.
    val noEpg = !EpgRepository.hasEpg(channel)
    val state by produceState<EpgState>(if (noEpg) EpgState.Unavailable else EpgState.Loading, channel.streamId) {
        if (noEpg) return@produceState
        delay(settleMs)
        while (true) {
            val waitMs = when (val result = epg.nowNext(channel)) {
                is EpgRepository.Result.Available -> {
                    value = EpgState.Available(result.nowNext)
                    // Nouvelle demande à la fin du programme en cours (ou au début du suivant).
                    val change = result.nowNext.current?.stop ?: result.nowNext.next?.start
                    change?.let { it * 1000 - System.currentTimeMillis() + 1_000 } ?: (5 * 60_000L)
                }
                EpgRepository.Result.Empty -> {
                    value = EpgState.Unavailable
                    5 * 60_000L
                }
                EpgRepository.Result.Failed -> {
                    // Pas de message d'erreur à l'écran : on garde ce qui est affiché et on retente.
                    if (value == EpgState.Loading) value = EpgState.Unavailable
                    30_000L
                }
            }
            delay(waitMs.coerceIn(30_000L, 30 * 60_000L))
        }
    }
    return state
}

/** « En cours : … (20:45 - 22:30) », barre de progression, « Ensuite : … ». */
@Composable
fun EpgSummary(state: EpgState, fontSize: TextUnit = 16.sp, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (state) {
            EpgState.Loading -> Text("Chargement du programme…", color = Muted, fontSize = fontSize)
            EpgState.Unavailable -> Text("Programme indisponible", color = Muted, fontSize = fontSize)
            is EpgState.Available -> {
                val current = state.nowNext.current
                val next = state.nowNext.next
                if (current != null) {
                    ProgrammeLine("En cours", current, Color.White, fontSize)
                    Progress(current)
                }
                if (next != null) ProgrammeLine("Ensuite", next, Muted, fontSize)
            }
        }
    }
}

@Composable
private fun ProgrammeLine(label: String, programme: EpgProgramme, color: Color, fontSize: TextUnit) {
    // Les horaires restent toujours visibles : seul le titre est raccourci s'il est trop long.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "$label : ${programme.title}",
            color = color,
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text("(${hour(programme.start)} - ${hour(programme.stop)})", color = color, fontSize = fontSize, maxLines = 1)
    }
}

@Composable
private fun Progress(programme: EpgProgramme) {
    // Rafraîchie toutes les 30 s.
    val now by produceState(System.currentTimeMillis() / 1000, programme) {
        while (true) {
            value = System.currentTimeMillis() / 1000
            delay(30_000)
        }
    }
    val fraction = ((now - programme.start).toFloat() / (programme.stop - programme.start)).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(4.dp)
            .background(Track, RoundedCornerShape(2.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(Accent, RoundedCornerShape(2.dp)),
        )
    }
}

private fun hour(epochSec: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(epochSec * 1000))
