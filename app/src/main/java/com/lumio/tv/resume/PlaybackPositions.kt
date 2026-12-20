package com.lumio.tv.resume

import com.lumio.tv.data.KIND_EPISODE
import com.lumio.tv.data.KIND_MOVIE
import com.lumio.tv.data.PlaybackDao
import com.lumio.tv.data.PlaybackPositionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** En dessous, on ne considère pas le contenu comme commencé. */
const val MIN_RESUME_MS = 10_000L

/** Au-delà de cette part de la durée, le contenu est terminé. */
const val FINISHED_RATIO = 0.95

fun movieKey(streamId: Long) = "movie:$streamId"
fun episodeKey(episodeId: Long) = "episode:$episodeId"

/** Une position qui vaut une proposition « Reprendre ». */
val PlaybackPositionEntity.resumable: Boolean get() = !finished && positionMs >= MIN_RESUME_MS

/** Position du lecteur à enregistrer : terminé au-delà de 95 % ou à la fin du fichier. */
fun isFinished(positionMs: Long, durationMs: Long, ended: Boolean): Boolean =
    ended || (durationMs > 0 && positionMs >= durationMs * FINISHED_RATIO)

/** Lignes de « Continuer » : commencés, non terminés, un seul épisode par série (le plus récent). */
fun continueItems(recent: List<PlaybackPositionEntity>): List<PlaybackPositionEntity> {
    val seenSeries = HashSet<Long>()
    val result = ArrayList<PlaybackPositionEntity>()
    for (p in recent) {
        if (p.kind == KIND_EPISODE) {
            val series = p.seriesId ?: continue
            // L'épisode le plus récent de la série décide : s'il est terminé, la série n'apparaît pas.
            if (!seenSeries.add(series)) continue
        }
        if (p.resumable) result += p
        if (result.size == 20) break
    }
    return result
}

/** Positions de lecture : écritures en arrière-plan, jamais bloquantes pour le lecteur. */
class PlaybackPositions(private val dao: PlaybackDao, private val scope: CoroutineScope) {

    fun position(key: String): Flow<PlaybackPositionEntity?> = dao.position(key)

    fun seriesPositions(seriesId: Long): Flow<Map<String, PlaybackPositionEntity>> =
        dao.seriesPositions(seriesId).map { list -> list.associateBy { it.key } }

    val continueWatching: Flow<List<PlaybackPositionEntity>> = dao.recent().map(::continueItems)

    /**
     * Enregistre la position. [template] décrit le contenu ; position, durée et date sont remplacées.
     * Un contenu à peine commencé (moins de 10 s) n'est pas enregistré, sauf s'il l'était déjà
     * (relancé « Depuis le début » puis arrêté tout de suite : la position repart bien de zéro).
     */
    fun save(template: PlaybackPositionEntity, positionMs: Long, durationMs: Long, ended: Boolean) {
        if (durationMs <= 0) return
        val row = template.copy(
            positionMs = positionMs.coerceAtLeast(0),
            durationMs = durationMs,
            finished = isFinished(positionMs, durationMs, ended),
            updatedAt = System.currentTimeMillis(),
        )
        scope.launch {
            if (positionMs < MIN_RESUME_MS && !ended && dao.get(template.key) == null) return@launch
            dao.upsert(row)
        }
    }

    /** Nouveau compte : les positions de l'ancien ne correspondent plus. */
    fun clear() {
        scope.launch { dao.clearAll() }
    }

    companion object {
        fun movieTemplate(
            streamId: Long, title: String, posterUrl: String?, categoryId: String, categoryName: String,
            containerExtension: String, streamUrl: String?,
        ) = PlaybackPositionEntity(
            key = movieKey(streamId), kind = KIND_MOVIE, title = title, posterUrl = posterUrl,
            positionMs = 0, durationMs = 0, finished = false, updatedAt = 0,
            categoryId = categoryId, categoryName = categoryName, contentId = streamId,
            containerExtension = containerExtension, streamUrl = streamUrl,
        )

        fun episodeTemplate(
            episodeId: Long, title: String, posterUrl: String?, categoryId: String,
            containerExtension: String, streamUrl: String?, seriesId: Long, seriesName: String, season: Int,
        ) = PlaybackPositionEntity(
            key = episodeKey(episodeId), kind = KIND_EPISODE, title = title, posterUrl = posterUrl,
            positionMs = 0, durationMs = 0, finished = false, updatedAt = 0,
            categoryId = categoryId, categoryName = "", contentId = episodeId,
            containerExtension = containerExtension, streamUrl = streamUrl,
            seriesId = seriesId, seriesName = seriesName, season = season,
        )
    }
}

/** « 40:12 » ou « 1:05:09 ». */
fun formatPosition(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
