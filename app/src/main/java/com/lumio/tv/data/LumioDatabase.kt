package com.lumio.tv.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CategoryEntity::class, ChannelEntity::class, SyncStateEntity::class, RequestLogEntity::class,
        VodCategoryEntity::class, MovieEntity::class,
        SeriesCategoryEntity::class, SeriesEntity::class,
    ],
    // v2 (étape 8) : films ; v3 (étape 9) : séries. Le cache est reconstruit depuis le serveur après une mise à jour.
    version = 3,
    exportSchema = false,
)
abstract class LumioDatabase : RoomDatabase() {
    abstract fun liveDao(): LiveDao
    abstract fun vodDao(): VodDao
    abstract fun seriesDao(): SeriesDao

    companion object {
        fun create(context: Context): LumioDatabase =
            Room.databaseBuilder(context, LumioDatabase::class.java, "lumio.db")
                // Le cache se reconstruit depuis le serveur : pas de migration à maintenir.
                .fallbackToDestructiveMigration()
                .build()
    }
}
