package com.lumio.tv.catalog

import com.lumio.tv.data.MovieEntity
import com.lumio.tv.data.RequestLogEntity
import com.lumio.tv.data.SeriesCategoryEntity
import com.lumio.tv.data.SeriesDao
import com.lumio.tv.data.SeriesEntity
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.data.VodCategoryEntity
import com.lumio.tv.data.VodDao
import com.lumio.tv.xtream.SeriesItem
import com.lumio.tv.xtream.VodStream

/** Films : catégories et films vers les tables Room. */
class MovieStore(private val dao: VodDao) : CatalogStore<VodStream> {
    override suspend fun replaceCatalog(categories: List<KeptCategory<VodStream>>, requests: List<RequestLogEntity>, state: SyncStateEntity) {
        dao.replaceCatalog(
            categories = categories.map { VodCategoryEntity(it.id, it.name, it.language, it.position, it.items.size) },
            movies = categories.flatMap { category ->
                category.items.mapIndexed { position, movie ->
                    MovieEntity(category.id, movie.streamId, movie.name, movie.posterUrl, movie.rating, movie.containerExtension, position)
                }
            },
            requests = requests,
            state = state,
        )
    }

    override suspend fun replaceSyncReport(requests: List<RequestLogEntity>, state: SyncStateEntity) = dao.replaceSyncReport(requests, state)
    override suspend fun clearAll() = dao.clearAll()
}

/** Séries : catégories et séries vers les tables Room (les épisodes ne sont jamais stockés). */
class SeriesStore(private val dao: SeriesDao) : CatalogStore<SeriesItem> {
    override suspend fun replaceCatalog(categories: List<KeptCategory<SeriesItem>>, requests: List<RequestLogEntity>, state: SyncStateEntity) {
        dao.replaceCatalog(
            categories = categories.map { SeriesCategoryEntity(it.id, it.name, it.language, it.position, it.items.size) },
            series = categories.flatMap { category ->
                category.items.mapIndexed { position, series ->
                    SeriesEntity(category.id, series.seriesId, series.name, series.coverUrl, series.rating, position)
                }
            },
            requests = requests,
            state = state,
        )
    }

    override suspend fun replaceSyncReport(requests: List<RequestLogEntity>, state: SyncStateEntity) = dao.replaceSyncReport(requests, state)
    override suspend fun clearAll() = dao.clearAll()
}
