package com.lumio.tv.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class VodDao {

    @Query("SELECT * FROM vod_categories ORDER BY position")
    abstract fun categories(): Flow<List<VodCategoryEntity>>

    @Query("SELECT * FROM movies WHERE categoryId = :categoryId ORDER BY position")
    abstract fun movies(categoryId: String): Flow<List<MovieEntity>>

    @Query("SELECT * FROM sync_state WHERE id = 1") // SYNC_ID_VOD
    abstract fun syncState(): Flow<SyncStateEntity?>

    @Query("SELECT * FROM request_log WHERE scope = 'vod' ORDER BY position")
    abstract fun requests(): Flow<List<RequestLogEntity>>

    /** Remplace tout le catalogue de films d'un coup : l'ancien reste visible jusqu'à la fin. */
    @Transaction
    open suspend fun replaceCatalog(
        categories: List<VodCategoryEntity>,
        movies: List<MovieEntity>,
        requests: List<RequestLogEntity>,
        state: SyncStateEntity,
    ) {
        deleteMovies()
        deleteCategories()
        insertCategories(categories)
        insertMovies(movies)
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
        deleteMovies()
        deleteCategories()
        deleteRequests()
        deleteSyncState()
    }

    @Insert protected abstract suspend fun insertCategories(items: List<VodCategoryEntity>)
    @Insert protected abstract suspend fun insertMovies(items: List<MovieEntity>)
    @Insert protected abstract suspend fun insertRequests(items: List<RequestLogEntity>)
    @Upsert protected abstract suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM movies") protected abstract suspend fun deleteMovies()
    @Query("DELETE FROM vod_categories") protected abstract suspend fun deleteCategories()
    @Query("DELETE FROM request_log WHERE scope = 'vod'") protected abstract suspend fun deleteRequests()
    @Query("DELETE FROM sync_state WHERE id = 1") protected abstract suspend fun deleteSyncState()
}
