package com.lumio.tv.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Catégorie de séries d'une langue retenue. Les autres ne sont jamais enregistrées. */
@Entity(tableName = "series_categories")
data class SeriesCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val language: String,
    val position: Int,
    val seriesCount: Int,
)

/** Une série du catalogue. Saisons et épisodes sont demandés à l'ouverture de la fiche. */
@Entity(
    tableName = "series",
    primaryKeys = ["categoryId", "seriesId"],
    indices = [Index("categoryId")],
)
data class SeriesEntity(
    val categoryId: String,
    val seriesId: Long,
    val name: String,
    val coverUrl: String?,
    val rating: String,
    val position: Int,
)
