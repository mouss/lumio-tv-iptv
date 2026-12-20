package com.lumio.tv.favorites

import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.FavoriteDao
import com.lumio.tv.data.FavoriteEntity
import com.lumio.tv.data.KIND_CHANNEL
import com.lumio.tv.data.KIND_MOVIE
import com.lumio.tv.data.KIND_SERIES
import com.lumio.tv.data.MovieEntity
import com.lumio.tv.data.SeriesEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Identifiant de la catégorie « Favoris » en tête du Direct (jamais celui d'une vraie catégorie). */
const val FAVORITES_CATEGORY_ID = "lumio:favorites"

fun channelFavoriteKey(streamId: Long) = "channel:$streamId"
fun movieFavoriteKey(streamId: Long) = "movie:$streamId"
fun seriesFavoriteKey(seriesId: Long) = "series:$seriesId"

/** Favoris : écritures en arrière-plan ; les écrans suivent les flux. */
class Favorites(private val dao: FavoriteDao, private val scope: CoroutineScope) {

    val all: Flow<List<FavoriteEntity>> = dao.all()

    val keys: Flow<Set<String>> = all.map { list -> list.mapTo(HashSet()) { it.key } }

    /** Chaînes favorites, dans l'ordre d'ajout, prêtes pour la liste et le zapping. */
    val channels: Flow<List<ChannelEntity>> = all.map { list -> list.filter { it.kind == KIND_CHANNEL }.map { it.toChannel() } }

    /** Ajoute le favori s'il n'y est pas, le retire sinon. */
    fun toggle(favorite: FavoriteEntity) {
        scope.launch {
            if (dao.count(favorite.key) > 0) dao.delete(favorite.key)
            else dao.insert(favorite.copy(addedAt = System.currentTimeMillis()))
        }
    }

    /** Nouveau compte : les favoris de l'ancien ne correspondent plus. */
    fun clear() {
        scope.launch { dao.clearAll() }
    }

    companion object {
        fun of(channel: ChannelEntity, categoryName: String) = FavoriteEntity(
            key = channelFavoriteKey(channel.streamId), kind = KIND_CHANNEL, title = channel.name,
            imageUrl = channel.logoUrl, categoryId = channel.categoryId, categoryName = categoryName,
            contentId = channel.streamId, number = channel.number, containerExtension = "",
            streamUrl = channel.streamUrl, addedAt = 0,
        )

        fun of(movie: MovieEntity, categoryName: String) = FavoriteEntity(
            key = movieFavoriteKey(movie.streamId), kind = KIND_MOVIE, title = movie.name,
            imageUrl = movie.posterUrl, categoryId = movie.categoryId, categoryName = categoryName,
            contentId = movie.streamId, number = 0, containerExtension = movie.containerExtension,
            streamUrl = movie.streamUrl, addedAt = 0,
        )

        fun of(series: SeriesEntity) = FavoriteEntity(
            key = seriesFavoriteKey(series.seriesId), kind = KIND_SERIES, title = series.name,
            imageUrl = series.coverUrl, categoryId = series.categoryId, categoryName = "",
            contentId = series.seriesId, number = 0, containerExtension = "",
            streamUrl = null, addedAt = 0,
        )
    }
}

fun FavoriteEntity.toChannel() = ChannelEntity(
    categoryId = categoryId, streamId = contentId, name = title, logoUrl = imageUrl,
    number = number, position = 0, streamUrl = streamUrl,
)

fun FavoriteEntity.toMovie() = MovieEntity(
    categoryId = categoryId, streamId = contentId, name = title, posterUrl = imageUrl, rating = "",
    containerExtension = containerExtension, position = 0, streamUrl = streamUrl,
)

fun FavoriteEntity.toSeries() = SeriesEntity(
    categoryId = categoryId, seriesId = contentId, name = title, coverUrl = imageUrl, rating = "", position = 0,
)

/** Ajoute ou retire, puis le dit à l'écran (la touche n'a pas d'autre retour visible dans une longue liste). */
fun Favorites.toggleAndTell(context: android.content.Context, favorite: FavoriteEntity, isFavorite: Boolean) {
    toggle(favorite)
    val text = if (isFavorite) "« ${favorite.title} » retiré des favoris" else "« ${favorite.title} » ajouté aux favoris"
    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
}
