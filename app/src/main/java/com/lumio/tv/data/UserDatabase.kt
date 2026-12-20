package com.lumio.tv.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

const val KIND_MOVIE = "movie"
const val KIND_EPISODE = "episode"

/**
 * Position de lecture d'un film ou d'un épisode. Garde de quoi rouvrir sa fiche depuis
 * « Continuer » même si le catalogue a été vidé. Jamais d'URL avec identifiants :
 * pour un compte M3U, l'URL est celle sans identifiants (voir M3uCredentials).
 */
@Entity(tableName = "playback_positions")
data class PlaybackPositionEntity(
    /** « movie:<streamId> » ou « episode:<id> ». */
    @PrimaryKey val key: String,
    val kind: String,
    /** Titre affiché dans « Continuer » (film, ou « Série · S1 E3 »). */
    val title: String,
    val posterUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    /** Vu à plus de 95 % ou jusqu'au bout. */
    val finished: Boolean,
    val updatedAt: Long,
    /** Film : catégorie, extension, URL M3U. Épisode : catégorie de la série. */
    val categoryId: String,
    val categoryName: String,
    val contentId: Long,
    val containerExtension: String,
    val streamUrl: String?,
    /** Épisode : série et saison, pour rouvrir la fiche sur le bon épisode. */
    val seriesId: Long? = null,
    val seriesName: String? = null,
    val season: Int? = null,
)

@Dao
interface PlaybackDao {
    @Query("SELECT * FROM playback_positions WHERE `key` = :key")
    fun position(key: String): Flow<PlaybackPositionEntity?>

    @Query("SELECT * FROM playback_positions WHERE `key` = :key")
    suspend fun get(key: String): PlaybackPositionEntity?

    @Query("SELECT * FROM playback_positions WHERE seriesId = :seriesId")
    fun seriesPositions(seriesId: Long): Flow<List<PlaybackPositionEntity>>

    /** Les plus récents d'abord ; « Continuer » ne garde ensuite qu'une ligne par série. */
    @Query("SELECT * FROM playback_positions ORDER BY updatedAt DESC LIMIT 200")
    fun recent(): Flow<List<PlaybackPositionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(position: PlaybackPositionEntity)

    @Query("DELETE FROM playback_positions")
    suspend fun clearAll()
}

const val KIND_CHANNEL = "channel"
const val KIND_SERIES = "series"

/**
 * Favori : chaîne, film ou série. Garde de quoi l'afficher et le lire sans le catalogue,
 * pour survivre à « Actualiser » (le catalogue est alors remplacé). Pour un compte M3U,
 * l'URL est celle sans identifiants (voir M3uCredentials).
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    /** « channel:<streamId> », « movie:<streamId> » ou « series:<seriesId> ». */
    @PrimaryKey val key: String,
    val kind: String,
    val title: String,
    /** Logo de la chaîne, affiche du film ou de la série. */
    val imageUrl: String?,
    val categoryId: String,
    val categoryName: String,
    val contentId: Long,
    /** Chaîne : numéro du serveur. */
    val number: Int,
    /** Film : extension du fichier. */
    val containerExtension: String,
    val streamUrl: String?,
    /** Ordre des favoris : celui de leur ajout. */
    val addedAt: Long,
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt")
    fun all(): Flow<List<FavoriteEntity>>

    @Query("SELECT COUNT(*) FROM favorites WHERE `key` = :key")
    suspend fun count(key: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM favorites")
    suspend fun clearAll()
}

/**
 * Données de l'utilisateur (positions de lecture, favoris). Base séparée du cache :
 * le cache peut être effacé et reconstruit, celle-ci jamais sans migration.
 */
@Database(entities = [PlaybackPositionEntity::class, FavoriteEntity::class], version = 2, exportSchema = false)
abstract class UserDatabase : RoomDatabase() {
    abstract fun playbackDao(): PlaybackDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        /** v2 (étape 14) : favoris. Les positions de lecture sont gardées. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorites` (`key` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `imageUrl` TEXT, `categoryId` TEXT NOT NULL, `categoryName` TEXT NOT NULL, " +
                        "`contentId` INTEGER NOT NULL, `number` INTEGER NOT NULL, `containerExtension` TEXT NOT NULL, " +
                        "`streamUrl` TEXT, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
                )
            }
        }

        /** Étape 16 : favoris et reprises rangés par compte, un fichier chacun. */
        fun fileName(accountId: String) = "lumio_user_$accountId.db"

        fun create(context: Context, accountId: String): UserDatabase =
            Room.databaseBuilder(context, UserDatabase::class.java, fileName(accountId))
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
