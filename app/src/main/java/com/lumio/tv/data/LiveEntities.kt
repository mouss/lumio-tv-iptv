package com.lumio.tv.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Catégorie du Direct d'une langue retenue. Les autres ne sont jamais enregistrées. */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val language: String,
    /** Ordre du serveur. */
    val position: Int,
    val channelCount: Int,
)

@Entity(
    tableName = "channels",
    primaryKeys = ["categoryId", "streamId"],
    indices = [Index("categoryId")],
)
data class ChannelEntity(
    val categoryId: String,
    val streamId: Long,
    val name: String,
    val logoUrl: String?,
    /** Numéro donné par le serveur (`num`), 0 s'il n'y en a pas. */
    val number: Int,
    /** Ordre du serveur dans la catégorie. */
    val position: Int,
    /**
     * Compte M3U : URL du flux, identifiants remplacés par des marqueurs (voir M3uCredentials).
     * Null pour un compte Xtream, dont l'URL est construite à partir de [streamId].
     */
    val streamUrl: String? = null,
)

const val SCOPE_LIVE = "live"
const val SCOPE_VOD = "vod"
const val SCOPE_SERIES = "series"
const val SYNC_ID_LIVE = 0
const val SYNC_ID_VOD = 1
const val SYNC_ID_SERIES = 2

/** Résultat de la dernière synchronisation : une ligne par espace (0 = Direct, 1 = Films, 2 = Séries). */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = SYNC_ID_LIVE,
    val startedAt: Long,
    val durationMs: Long,
    val success: Boolean,
    val message: String?,
    val categoryCount: Int,
    val channelCount: Int,
    /** Langues synchronisées, ex. « EN, FR ». */
    val languages: String,
    /** Compte M3U : taille du fichier lu, en octets. */
    val fileBytes: Long? = null,
    /** Compte M3U : nombre d'entrées lues dans le fichier (toutes langues et tous types). */
    val entriesRead: Int? = null,
)

/**
 * Une requête faite pendant la dernière synchronisation, pour le Diagnostic.
 * On n'enregistre que l'action et le nom de la catégorie : jamais l'URL ni les identifiants.
 */
@Entity(tableName = "request_log")
data class RequestLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** [SCOPE_LIVE] ou [SCOPE_VOD] : chaque espace garde le rapport de sa dernière synchronisation. */
    val scope: String = SCOPE_LIVE,
    val position: Int,
    val action: String,
    val label: String?,
    val itemCount: Int?,
    val durationMs: Long,
    val ok: Boolean,
    val error: String?,
)
