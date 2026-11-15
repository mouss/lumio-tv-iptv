package com.lumio.tv.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class SeriesDao {

    @Query("SELECT * FROM series_categories ORDER BY position")
    abstract fun categories(): Flow<List<SeriesCategoryEntity>>

    @Query("SELECT * FROM series WHERE categoryId = :categoryId ORDER BY position")
    abstract fun series(categoryId: String): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM sync_state WHERE id = 2") // SYNC_ID_SERIES
    abstract fun syncState(): Flow<SyncStateEntity?>

    @Query("SELECT * FROM request_log WHERE scope = 'series' ORDER BY position")
    abstract fun requests(): Flow<List<RequestLogEntity>>

    /** Remplace tout le catalogue de séries d'un coup : l'ancien reste visible jusqu'à la fin. */
    @Transaction
    open suspend fun replaceCatalog(
        categories: List<SeriesCategoryEntity>,
        series: List<SeriesEntity>,
        requests: List<RequestLogEntity>,
        state: SyncStateEntity,
    ) {
        deleteSeries()
        deleteCategories()
        insertCategories(categories)
        insertSeries(series)
        replaceSyncReport(requests, state)
    }

    @Transaction
    open suspend fun replaceSyncReport(requests: List<RequestLogEntity>, state: SyncStateEntity) {
        deleteRequests()
        insertRequests(requests)
        upsertSyncState(state)
    }

    @Transaction
    open suspend fun clearAll() {
        deleteSeries()
        deleteCategories()
        deleteRequests()
        deleteSyncState()
    }

    @Insert protected abstract suspend fun insertCategories(items: List<SeriesCategoryEntity>)
    @Insert protected abstract suspend fun insertSeries(items: List<SeriesEntity>)
    @Insert protected abstract suspend fun insertRequests(items: List<RequestLogEntity>)
    @Upsert protected abstract suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM series") protected abstract suspend fun deleteSeries()
    @Query("DELETE FROM series_categories") protected abstract suspend fun deleteCategories()
    @Query("DELETE FROM request_log WHERE scope = 'series'") protected abstract suspend fun deleteRequests()
    @Query("DELETE FROM sync_state WHERE id = 2") protected abstract suspend fun deleteSyncState()
}
