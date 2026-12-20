package com.lumio.tv.xtream

import com.lumio.tv.account.XtreamAccount
import com.lumio.tv.epg.EpgLogic
import com.lumio.tv.epg.EpgProgramme
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class LiveCategory(val id: String, val name: String)

data class LiveStream(val streamId: Long, val name: String, val logoUrl: String?, val number: Int)

data class VodStream(
    val streamId: Long,
    val name: String,
    val posterUrl: String?,
    val rating: String,
    val containerExtension: String,
)

/** Une série du catalogue (`get_series`). */
data class SeriesItem(val seriesId: Long, val name: String, val coverUrl: String?, val rating: String)

/** Un épisode d'une saison (`get_series_info`). */
data class Episode(
    val id: Long,
    val season: Int,
    val number: Int,
    val title: String,
    val containerExtension: String,
    val durationLabel: String,
    val plot: String,
    /** Compte M3U : URL sans identifiants. Null pour Xtream (URL construite à partir de [id]). */
    val streamUrl: String? = null,
)

/** Fiche d'une série : informations et épisodes rangés par saison (saisons triées). */
data class SeriesInfo(
    val plot: String,
    val year: String,
    val genre: String,
    val rating: String,
    val cast: String,
    val coverUrl: String?,
    val seasons: List<Pair<Int, List<Episode>>>,
)

/** Fiche d'un film (`get_vod_info`). Les champs absents restent vides. */
data class VodInfo(
    val plot: String,
    val durationLabel: String,
    val year: String,
    val genre: String,
    val director: String,
    val cast: String,
    val rating: String,
    val posterUrl: String?,
    val containerExtension: String?,
)

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data object Refused : ApiResult<Nothing>
    data object Unreachable : ApiResult<Nothing>
    data class BadResponse(val httpCode: Int? = null) : ApiResult<Nothing>
}

/** Appels de catalogue Xtream (hors authentification). */
object XtreamApi {

    /** La liste des catégories peut compter des milliers d'entrées. */
    private const val MAX_CATEGORIES_CHARS = 4 * 1024 * 1024
    private const val MAX_EPG_CHARS = 256 * 1024

    /** `action=get_live_categories` : uniquement les catégories du Direct, sans leurs chaînes. */
    suspend fun liveCategories(account: XtreamAccount): ApiResult<List<LiveCategory>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password, "action=get_live_categories",
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseCategories(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    /** `action=get_series_categories` : uniquement la liste des catégories de séries. */
    suspend fun seriesCategories(account: XtreamAccount): ApiResult<List<LiveCategory>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password, "action=get_series_categories",
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseCategories(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    /** `action=get_vod_categories` : uniquement la liste des catégories de films. */
    suspend fun vodCategories(account: XtreamAccount): ApiResult<List<LiveCategory>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password, "action=get_vod_categories",
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseCategories(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    /** `action=get_vod_streams&category_id=…` : les films d'une seule catégorie. */
    suspend fun vodStreams(account: XtreamAccount, categoryId: String): ApiResult<List<VodStream>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password,
            "action=get_vod_streams&category_id=" + java.net.URLEncoder.encode(categoryId, "UTF-8"),
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseVodStreams(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    /** `action=get_series&category_id=…` : les séries d'une seule catégorie. */
    suspend fun seriesList(account: XtreamAccount, categoryId: String): ApiResult<List<SeriesItem>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password,
            "action=get_series&category_id=" + java.net.URLEncoder.encode(categoryId, "UTF-8"),
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseSeriesList(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    /** `action=get_series_info&series_id=…` : saisons et épisodes d'une seule série. */
    suspend fun seriesInfo(account: XtreamAccount, seriesId: Long): ApiResult<SeriesInfo> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password, "action=get_series_info&series_id=$seriesId",
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseSeriesInfo(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    private fun parseSeriesList(body: String): ApiResult<List<SeriesItem>> {
        if (body.isBlank()) return ApiResult.Success(emptyList())
        return try {
            val array = JSONArray(body)
            val list = ArrayList<SeriesItem>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optLong("series_id", -1)
                val name = item.optString("name").trim()
                if (id < 0 || name.isEmpty()) continue
                list += SeriesItem(
                    seriesId = id,
                    name = name,
                    coverUrl = item.optString("cover").trim().takeIf { it.startsWith("http") },
                    rating = item.optString("rating").trim().takeUnless { it == "0" || it == "null" }.orEmpty(),
                )
            }
            ApiResult.Success(list)
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }

    private fun parseSeriesInfo(body: String): ApiResult<SeriesInfo> {
        if (body.isBlank()) return ApiResult.BadResponse()
        return try {
            val root = JSONObject(body)
            val info = root.optJSONObject("info") ?: JSONObject()
            fun field(vararg keys: String) = keys.asSequence()
                .map { info.optString(it).trim() }
                .firstOrNull { it.isNotEmpty() && it != "null" }
                .orEmpty()

            // « episodes » : objet {"1": [...], "2": [...]} ou, selon les serveurs, tableau de tableaux.
            val episodes = ArrayList<Episode>()
            fun addAll(array: JSONArray, fallbackSeason: Int) {
                for (i in 0 until array.length()) {
                    val e = array.optJSONObject(i) ?: continue
                    val id = e.optLong("id", -1)
                    if (id < 0) continue
                    val epInfo = e.optJSONObject("info") ?: JSONObject()
                    val number = e.optInt("episode_num", i + 1)
                    episodes += Episode(
                        id = id,
                        season = e.optInt("season", fallbackSeason),
                        number = number,
                        title = e.optString("title").trim().ifEmpty { "Épisode $number" },
                        containerExtension = e.optString("container_extension").trim().ifEmpty { "mp4" },
                        durationLabel = durationLabel(epInfo.optString("duration").trim(), epInfo.optInt("duration_secs", 0)),
                        plot = epInfo.optString("plot").trim().takeUnless { it == "null" }.orEmpty(),
                    )
                }
            }
            when (val raw = root.opt("episodes")) {
                is JSONObject -> raw.keys().forEach { key -> raw.optJSONArray(key)?.let { addAll(it, key.toIntOrNull() ?: 0) } }
                is JSONArray -> for (i in 0 until raw.length()) raw.optJSONArray(i)?.let { addAll(it, i + 1) }
            }
            val seasons = episodes.groupBy { it.season }
                .toSortedMap()
                .map { (season, list) -> season to list.sortedBy { it.number } }

            ApiResult.Success(
                SeriesInfo(
                    plot = field("plot", "description"),
                    year = Regex("""\d{4}""").find(field("releaseDate", "release_date", "year"))?.value.orEmpty(),
                    genre = field("genre"),
                    rating = field("rating").takeUnless { it == "0" }.orEmpty(),
                    cast = field("cast"),
                    coverUrl = field("cover").takeIf { it.startsWith("http") },
                    seasons = seasons,
                ),
            )
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }

    /** `action=get_vod_info&vod_id=…` : résumé, durée, année… d'un seul film. */
    suspend fun vodInfo(account: XtreamAccount, vodId: Long): ApiResult<VodInfo> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password, "action=get_vod_info&vod_id=$vodId",
        )
        return when (val response = XtreamHttp.get(url, MAX_EPG_CHARS)) {
            is XtreamHttp.Response.Ok -> parseVodInfo(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    private fun parseVodStreams(body: String): ApiResult<List<VodStream>> {
        if (body.isBlank()) return ApiResult.Success(emptyList())
        return try {
            val array = JSONArray(body)
            val movies = ArrayList<VodStream>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optLong("stream_id", -1)
                val name = item.optString("name").trim()
                if (id < 0 || name.isEmpty()) continue
                movies += VodStream(
                    streamId = id,
                    name = name,
                    posterUrl = item.optString("stream_icon").trim().takeIf { it.startsWith("http") },
                    rating = item.optString("rating").trim().takeUnless { it == "0" || it == "null" }.orEmpty(),
                    containerExtension = item.optString("container_extension").trim().ifEmpty { "mp4" },
                )
            }
            ApiResult.Success(movies)
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }

    private fun parseVodInfo(body: String): ApiResult<VodInfo> {
        if (body.isBlank()) return ApiResult.BadResponse()
        return try {
            val root = JSONObject(body)
            val info = root.optJSONObject("info") ?: JSONObject()
            val data = root.optJSONObject("movie_data")
            fun field(vararg keys: String) = keys.asSequence()
                .map { info.optString(it).trim() }
                .firstOrNull { it.isNotEmpty() && it != "null" }
                .orEmpty()
            val release = field("releasedate", "release_date", "year")
            ApiResult.Success(
                VodInfo(
                    plot = field("plot", "description"),
                    durationLabel = durationLabel(field("duration"), info.optInt("duration_secs", 0)),
                    year = Regex("""\d{4}""").find(release)?.value.orEmpty(),
                    genre = field("genre"),
                    director = field("director"),
                    cast = field("cast", "actors"),
                    rating = field("rating").takeUnless { it == "0" }.orEmpty(),
                    posterUrl = field("movie_image", "cover_big").takeIf { it.startsWith("http") },
                    containerExtension = data?.optString("container_extension")?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }

    /** « 01:52:10 » ou 6730 s → « 1 h 52 ». */
    private fun durationLabel(raw: String, seconds: Int): String {
        val total = if (seconds > 0) seconds else raw.split(":").mapNotNull { it.trim().toIntOrNull() }
            .takeIf { it.size == 3 }?.let { (h, m, s) -> h * 3600 + m * 60 + s } ?: 0
        if (total <= 0) return ""
        val h = total / 3600
        val m = (total % 3600) / 60
        return if (h > 0) "$h h ${m.toString().padStart(2, '0')}" else "$m min"
    }

    /** `action=get_live_streams&category_id=…` : les chaînes d'une seule catégorie. */
    suspend fun liveStreams(account: XtreamAccount, categoryId: String): ApiResult<List<LiveStream>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password,
            "action=get_live_streams&category_id=" + java.net.URLEncoder.encode(categoryId, "UTF-8"),
        )
        return when (val response = XtreamHttp.get(url, MAX_CATEGORIES_CHARS)) {
            is XtreamHttp.Response.Ok -> parseStreams(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    /**
     * `action=get_short_epg&stream_id=…&limit=…` : quelques programmes d'une seule chaîne.
     * Jamais `xmltv.php` (EPG complet du fournisseur).
     */
    suspend fun shortEpg(account: XtreamAccount, streamId: Long, limit: Int = 4): ApiResult<List<EpgProgramme>> {
        val url = XtreamHttp.playerApiUrl(
            account.server, account.username, account.password,
            "action=get_short_epg&stream_id=$streamId&limit=$limit",
        )
        return when (val response = XtreamHttp.get(url, MAX_EPG_CHARS)) {
            is XtreamHttp.Response.Ok -> parseEpg(response.body)
            is XtreamHttp.Response.HttpError -> errorResult(response)
            XtreamHttp.Response.Unreachable, XtreamHttp.Response.InvalidUrl -> ApiResult.Unreachable
        }
    }

    private fun parseEpg(body: String): ApiResult<List<EpgProgramme>> {
        if (body.isBlank()) return ApiResult.Success(emptyList())
        return try {
            val trimmed = body.trim()
            // Selon les serveurs : {"epg_listings": [...]} ou directement [...].
            val listings = if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).optJSONArray("epg_listings") ?: JSONArray()
            val programmes = ArrayList<EpgProgramme>(listings.length())
            for (i in 0 until listings.length()) {
                val item = listings.optJSONObject(i) ?: continue
                val start = item.optString("start_timestamp").toLongOrNull() ?: parseDate(item.optString("start"))
                val stop = item.optString("stop_timestamp").toLongOrNull()
                    ?: parseDate(item.optString("end").ifEmpty { item.optString("stop") })
                val title = EpgLogic.decodeText(item.optString("title"))
                if (start != null && stop != null && title.isNotEmpty()) programmes += EpgProgramme(title, start, stop)
            }
            ApiResult.Success(programmes)
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }

    /** Format « 2026-11-15 20:45:00 », à défaut d'horodatage : heure locale de la box. */
    private fun parseDate(value: String): Long? = try {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT).parse(value)?.time?.div(1000)
    } catch (e: java.text.ParseException) {
        null
    }

    private fun errorResult(response: XtreamHttp.Response.HttpError): ApiResult<Nothing> =
        if (response.body.isBlank() && response.code != 404 && response.code !in 500..511) {
            ApiResult.Refused
        } else {
            ApiResult.BadResponse(response.code)
        }

    private fun parseStreams(body: String): ApiResult<List<LiveStream>> {
        if (body.isBlank()) return ApiResult.Success(emptyList())
        return try {
            val array = JSONArray(body)
            val streams = ArrayList<LiveStream>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optLong("stream_id", -1)
                val name = item.optString("name").trim()
                if (id < 0 || name.isEmpty()) continue
                val logo = item.optString("stream_icon").trim().takeIf { it.startsWith("http") }
                streams += LiveStream(id, name, logo, item.optInt("num", 0))
            }
            ApiResult.Success(streams)
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }

    private fun parseCategories(body: String): ApiResult<List<LiveCategory>> {
        if (body.isBlank()) return ApiResult.Refused
        return try {
            val array = JSONArray(body)
            val categories = ArrayList<LiveCategory>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("category_id")
                val name = item.optString("category_name").trim()
                if (id.isNotEmpty() && name.isNotEmpty()) categories += LiveCategory(id, name)
            }
            ApiResult.Success(categories)
        } catch (e: JSONException) {
            ApiResult.BadResponse()
        }
    }
}
