package com.lumio.tv.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class LiveDao {

    @Query("SELECT * FROM categories ORDER BY position")
    abstract fun categories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM channels WHERE categoryId = :categoryId ORDER BY position")
    abstract fun channels(categoryId: String): Flow<List<ChannelEntity>>

    /** Recherche : toutes les chaînes, dans l'ordre des catégories puis du serveur. */
    @Query(
        "SELECT c.categoryId, c.streamId AS id, c.name, c.logoUrl AS imageUrl FROM channels c " +
            "JOIN categories k ON k.id = c.categoryId ORDER BY k.position, c.position",
    )
    abstract suspend fun searchRows(): List<SearchRow>

    @Query("SELECT * FROM channels WHERE streamId IN (:ids)")
    abstract suspend fun channelsByIds(ids: List<Long>): List<ChannelEntity>

    /** Debug (Diagnostic, étape 17) : vieillit les trois synchronisations (Direct, Films, Séries). */
    @Query("UPDATE sync_state SET startedAt = startedAt - :ms")
    abstract suspend fun ageSyncStates(ms: Long)

    @Query("SELECT * FROM sync_state WHERE id = 0") // SYNC_ID_LIVE
    abstract fun syncState(): Flow<SyncStateEntity?>

    @Query("SELECT * FROM request_log WHERE scope = 'live' ORDER BY position")
    abstract fun requests(): Flow<List<RequestLogEntity>>

    /** Remplace tout le catalogue du Direct d'un coup : l'ancien reste visible jusqu'à la fin. */
    @Transaction
    open suspend fun replaceCatalog(
        categories: List<CategoryEntity>,
        channels: List<ChannelEntity>,
        requests: List<RequestLogEntity>,
        state: SyncStateEntity,
    ) {
        deleteChannels()
        deleteCategories()
        insertCategories(categories)
        insertChannels(channels)
        replaceSyncReport(requests, state)
    }

    /** Synchronisation échouée : le catalogue existant est gardé, seul le rapport change. */
    @Transaction
    open suspend fun replaceSyncReport(requests: List<RequestLogEntity>, state: SyncStateEntity) {
        deleteRequests()
        insertRequests(requests)
        upsertSyncState(state)
    }

    /** Après un changement de langues : on repart de zéro. */
    @Transaction
    open suspend fun clearAll() {
        deleteChannels()
        deleteCategories()
        deleteRequests()
        deleteSyncState()
    }

    @Insert protected abstract suspend fun insertCategories(items: List<CategoryEntity>)
    @Insert protected abstract suspend fun insertChannels(items: List<ChannelEntity>)
    @Insert protected abstract suspend fun insertRequests(items: List<RequestLogEntity>)
    @Upsert protected abstract suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM channels") protected abstract suspend fun deleteChannels()
    @Query("DELETE FROM categories") protected abstract suspend fun deleteCategories()
    @Query("DELETE FROM request_log WHERE scope = 'live'") protected abstract suspend fun deleteRequests()
    @Query("DELETE FROM sync_state WHERE id = 0") protected abstract suspend fun deleteSyncState()
}
