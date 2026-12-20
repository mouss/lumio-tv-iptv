package com.lumio.tv.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Catégorie de films d'une langue retenue. Les autres ne sont jamais enregistrées. */
@Entity(tableName = "vod_categories")
data class VodCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val language: String,
    val position: Int,
    val movieCount: Int,
)

@Entity(
    tableName = "movies",
    primaryKeys = ["categoryId", "streamId"],
    indices = [Index("categoryId")],
)
data class MovieEntity(
    val categoryId: String,
    val streamId: Long,
    val name: String,
    val posterUrl: String?,
    /** Note du serveur (ex. « 7.4 »), vide si absente. */
    val rating: String,
    /** Extension du fichier (mkv, mp4…), nécessaire pour construire l'URL. */
    val containerExtension: String,
    /** Ordre du serveur dans la catégorie. */
    val position: Int,
    /** Compte M3U : URL du film sans identifiants (voir M3uCredentials). Null pour Xtream. */
    val streamUrl: String? = null,
)
