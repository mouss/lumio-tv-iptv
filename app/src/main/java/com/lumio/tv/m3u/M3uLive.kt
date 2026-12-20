package com.lumio.tv.m3u

import com.lumio.tv.account.M3uAccount
import com.lumio.tv.data.CategoryEntity
import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.M3uEpisodeEntity
import com.lumio.tv.data.MovieEntity
import com.lumio.tv.data.SeriesCategoryEntity
import com.lumio.tv.data.SeriesEntity
import com.lumio.tv.data.VodCategoryEntity
import com.lumio.tv.language.LanguageDetector
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Résultat d'une lecture du M3U : Direct, Films et Séries des seules langues retenues. */
class M3uCatalogImport(
    val liveCategories: List<CategoryEntity>,
    val channels: List<ChannelEntity>,
    val movieCategories: List<VodCategoryEntity>,
    val movies: List<MovieEntity>,
    val seriesCategories: List<SeriesCategoryEntity>,
    val series: List<SeriesEntity>,
    val episodes: List<M3uEpisodeEntity>,
    /** Entrées lues dans le fichier (toutes langues et tous types). */
    val entriesRead: Int,
    val bytes: Long,
)

/** Nom affiché d'un groupe vide. */
const val M3U_NO_GROUP = "Sans catégorie"

/**
 * Lecture d'un compte M3U. Le fichier doit être lu en entier (c'est le format),
 * mais rien n'est conservé en dehors des langues retenues.
 */
object M3uLive {

    /** Intervalle entre deux mises à jour de la progression, en entrées lues. */
    private const val PROGRESS_EVERY = 2_000

    /**
     * Pour l'écran « Mes langues » : noms des groupes du Direct, dans l'ordre du fichier.
     * Seuls les noms de groupes sont gardés en mémoire, jamais les chaînes.
     */
    suspend fun scanLiveGroups(account: M3uAccount, onProgress: (bytes: Long) -> Unit): M3uOutcome<List<String>> {
        val job = coroutineContext[Job]
        return M3uHttp.read(account.url) { reader, counter ->
            val groups = LinkedHashSet<String>()
            var seen = 0
            M3uParser.parse(reader) { entry ->
                if (++seen % PROGRESS_EVERY == 0) {
                    job?.ensureActive()
                    onProgress(counter.bytes())
                }
                if (M3uParser.kind(entry.url) == M3uKind.LIVE) groups += entry.group.ifEmpty { M3U_NO_GROUP }
            }
            groups.toList()
        }
    }

    /**
     * Lit le fichier une seule fois et garde, pour les langues retenues, les chaînes du Direct,
     * les films et les épisodes (rangés par série), triés selon leur URL.
     * [onProgress] : octets lus, éléments gardés.
     */
    suspend fun importAll(
        account: M3uAccount,
        languages: Set<String>,
        onProgress: (bytes: Long, kept: Int) -> Unit,
    ): M3uOutcome<M3uCatalogImport> {
        val job = coroutineContext[Job]
        val credentials = M3uCredentials.of(account)
        return M3uHttp.read(account.url) { reader, counter ->
            // Langue de chaque groupe rencontré, calculée une seule fois par groupe.
            val groupLanguages = HashMap<String, String>()
            val live = LinkedHashMap<String, MutableList<ChannelEntity>>()
            val movies = LinkedHashMap<String, MutableList<MovieEntity>>()
            val series = SeriesCollector()
            val seenIds = HashSet<String>()
            var kept = 0
            var seen = 0
            val read = M3uParser.parse(reader) { entry ->
                if (++seen % PROGRESS_EVERY == 0) {
                    job?.ensureActive()
                    onProgress(counter.bytes(), kept)
                }
                val group = entry.group.ifEmpty { M3U_NO_GROUP }
                val language = groupLanguages.getOrPut(group) { LanguageDetector.detect(group) }
                if (language !in languages) return@parse
                val kind = M3uParser.kind(entry.url)
                val streamId = M3uParser.streamId(entry.url)
                // Une même entrée en double dans un groupe : on garde la première.
                if (!seenIds.add("${kind.ordinal}\u0000$group\u0000$streamId")) return@parse
                val parsed = entry.parse()
                val url = credentials.strip(entry.url)
                when (kind) {
                    M3uKind.LIVE -> {
                        val channels = live.getOrPut(group) { ArrayList() }
                        channels += ChannelEntity(group, streamId, parsed.name, parsed.logoUrl, parsed.number, channels.size, url)
                    }
                    M3uKind.MOVIE -> {
                        val list = movies.getOrPut(group) { ArrayList() }
                        list += MovieEntity(group, streamId, parsed.name, parsed.logoUrl, "", extensionOf(entry.url), list.size, url)
                    }
                    M3uKind.SERIES -> series.add(group, streamId, parsed.name, parsed.logoUrl, url)
                }
                kept++
            }
            onProgress(counter.bytes(), kept)
            val builtSeries = series.build(groupLanguages)
            M3uCatalogImport(
                liveCategories = live.entries.mapIndexed { index, (group, channels) ->
                    CategoryEntity(group, group, groupLanguages.getValue(group), index, channels.size)
                },
                channels = live.values.flatten(),
                movieCategories = movies.entries.mapIndexed { index, (group, list) ->
                    VodCategoryEntity(group, group, groupLanguages.getValue(group), index, list.size)
                },
                movies = movies.values.flatten(),
                seriesCategories = builtSeries.categories,
                series = builtSeries.series,
                episodes = builtSeries.episodes,
                entriesRead = read,
                bytes = counter.bytes(),
            )
        }
    }

    /** Extension du fichier (« mkv ») d'après l'URL ; « mp4 » à défaut. */
    internal fun extensionOf(url: String): String {
        val path = url.substringBefore('?')
        val last = path.substringAfterLast('/')
        return last.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..4 } ?: "mp4"
    }
}

/**
 * Regroupe les épisodes par série (nom lu dans le titre), dans l'ordre du fichier.
 * Une série est propre à son groupe : la même série dans deux groupes donne deux fiches.
 */
internal class SeriesCollector {
    private class Episode(val id: Long, val season: Int, val number: Int, val title: String, val url: String)
    private class Series(val id: Long, val name: String, var cover: String?) {
        val episodes = ArrayList<Episode>()
    }

    class Built(
        val categories: List<SeriesCategoryEntity>,
        val series: List<SeriesEntity>,
        val episodes: List<M3uEpisodeEntity>,
    )

    private val groups = LinkedHashMap<String, LinkedHashMap<String, Series>>()
    private var unrecognized = 0

    fun add(group: String, episodeId: Long, title: String, logoUrl: String?, url: String) {
        val ref = M3uEpisodes.parse(title) ?: M3uEpisodes.fallback(title, ++unrecognized)
        val byName = groups.getOrPut(group) { LinkedHashMap() }
        val series = byName.getOrPut(ref.seriesName) {
            Series(M3uParser.stableId("$group\u0000${ref.seriesName}"), ref.seriesName, logoUrl)
        }
        if (series.cover == null) series.cover = logoUrl
        series.episodes += Episode(episodeId, ref.season, ref.number, title, url)
    }

    fun build(groupLanguages: Map<String, String>): Built {
        val categories = ArrayList<SeriesCategoryEntity>(groups.size)
        val seriesRows = ArrayList<SeriesEntity>()
        val episodeRows = ArrayList<M3uEpisodeEntity>()
        val usedEpisodeIds = HashSet<Long>()
        groups.entries.forEachIndexed { index, (group, byName) ->
            categories += SeriesCategoryEntity(group, group, groupLanguages.getValue(group), index, byName.size)
            byName.values.forEachIndexed { position, series ->
                seriesRows += SeriesEntity(group, series.id, series.name, series.cover, "", position)
                // Un même épisode (saison, numéro) en double : on garde le premier.
                val seen = HashSet<Long>()
                series.episodes
                    .filter { seen.add(it.season * 100_000L + it.number) }
                    .sortedWith(compareBy({ it.season }, { it.number }))
                    .forEach { episode ->
                        // L'identifiant d'épisode est la clé de la table : un doublon entre séries est écarté.
                        if (usedEpisodeIds.add(episode.id)) {
                            episodeRows += M3uEpisodeEntity(episode.id, series.id, episode.season, episode.number, episode.title, episode.url)
                        }
                    }
            }
        }
        return Built(categories, seriesRows, episodeRows)
    }
}
