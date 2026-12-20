package com.lumio.tv.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CategoryEntity::class, ChannelEntity::class, SyncStateEntity::class, RequestLogEntity::class,
        VodCategoryEntity::class, MovieEntity::class,
        SeriesCategoryEntity::class, SeriesEntity::class, M3uEpisodeEntity::class,
    ],
    // v2 (étape 8) : films ; v3 (étape 9) : séries ; v4 (étape 11) : URL des chaînes M3U ; v5 (étape 12) : films et épisodes M3U. Le cache est reconstruit depuis le serveur après une mise à jour.
    version = 5,
    exportSchema = false,
)
abstract class LumioDatabase : RoomDatabase() {
    abstract fun liveDao(): LiveDao
    abstract fun vodDao(): VodDao
    abstract fun seriesDao(): SeriesDao

    companion object {
        /** Étape 16 : un fichier de cache par compte. */
        fun fileName(accountId: String) = "lumio_$accountId.db"

        fun create(context: Context, accountId: String): LumioDatabase =
            Room.databaseBuilder(context, LumioDatabase::class.java, fileName(accountId))
                // Le cache se reconstruit depuis le serveur : pas de migration à maintenir.
                .fallbackToDestructiveMigration()
                .build()
    }
}
