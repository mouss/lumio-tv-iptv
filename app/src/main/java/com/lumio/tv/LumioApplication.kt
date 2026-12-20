package com.lumio.tv

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lumio.tv.account.AccountSession
import com.lumio.tv.account.AccountStore
import com.lumio.tv.data.LumioDatabase
import com.lumio.tv.data.UserDatabase
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.player.tracks.TrackPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class LumioApplication : Application(), ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val accountStore by lazy { AccountStore(this) }
    val trackPrefs by lazy { TrackPrefs(this) }

    private val _session = MutableStateFlow<AccountSession?>(null)

    /** Session du compte actif (cache, favoris, reprises, langues) ; null tant qu'aucun compte n'existe. */
    val session: StateFlow<AccountSession?> = _session.asStateFlow()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // Media3 écrit l'URL du flux dans logcat en cas d'erreur : or elle contient les identifiants.
        Log.setLogLevel(Log.LOG_LEVEL_OFF)
        migrateSingleAccount()
        _session.value = accountStore.activeId()?.let { AccountSession(this, it, accountStore) }
    }

    /** Rend un compte actif : la session de l'ancien est arrêtée, ses bases fermées. */
    @Synchronized
    fun switchTo(id: String) {
        val old = _session.value
        if (old?.accountId == id) return
        old?.stop()
        accountStore.setActive(id)
        _session.value = AccountSession(this, id, accountStore)
        old?.let { closeLater(it) }
        // Le compte retrouvé a peut-être un vieux cache (étape 17).
        com.lumio.tv.refresh.RefreshWorker.checkNow(this)
    }

    /**
     * Supprime un compte et toutes ses données sur la box : cache, favoris, reprises, langues.
     * Si c'était le compte actif, le premier compte restant le devient (ou aucun).
     */
    @Synchronized
    fun removeAccount(id: String) {
        val old = _session.value
        accountStore.remove(id)
        if (old?.accountId == id) {
            old.stop()
            val next = accountStore.accounts().firstOrNull()?.id
            if (next != null) accountStore.setActive(next)
            _session.value = next?.let { AccountSession(this, it, accountStore) }
            closeLater(old) { deleteAccountFiles(id) }
        } else {
            deleteAccountFiles(id)
        }
    }

    /** Fichiers d'un compte sur la box, pour le Diagnostic : nom → taille en octets. */
    fun accountFiles(): List<Pair<String, Long>> =
        (databaseList().filter { it.startsWith("lumio_") && it.endsWith(".db") }
            .map { it to dbSize(it) }) +
            (File(applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
                .filter { it.name.startsWith("lumio_prefs_") }
                .map { it.name to it.length() })

    private fun dbSize(name: String): Long {
        val db = getDatabasePath(name)
        return listOf("", "-wal", "-shm", "-journal").sumOf { File(db.path + it).length() }
    }

    /** Laisse à l'écran le temps de quitter l'ancien compte avant de fermer ses bases. */
    private fun closeLater(old: AccountSession, then: () -> Unit = {}) {
        appScope.launch {
            delay(3_000)
            runCatching { old.close() }
            then()
        }
    }

    private fun deleteAccountFiles(id: String) {
        deleteDatabase(LumioDatabase.fileName(id))
        deleteDatabase(UserDatabase.fileName(id))
        deleteSharedPreferences(LanguagePrefs.fileName(id))
    }

    /** Avant l'étape 16 : un seul compte. Il devient le compte « 1 » et garde ses fichiers. */
    private fun migrateSingleAccount() {
        val id = accountStore.migrateSingleAccount() ?: run {
            // Plus de compte unique : les anciens fichiers éventuels n'appartiennent à personne.
            deleteDatabase("lumio.db")
            deleteDatabase("lumio_user.db")
            return
        }
        renameDatabase("lumio.db", LumioDatabase.fileName(id))
        renameDatabase("lumio_user.db", UserDatabase.fileName(id))
        LanguagePrefs.migrateSingleAccount(this, id)
    }

    private fun renameDatabase(from: String, to: String) {
        val source = getDatabasePath(from)
        if (!source.exists()) return
        val target = getDatabasePath(to)
        for (suffix in listOf("", "-wal", "-shm", "-journal")) {
            val f = File(source.path + suffix)
            if (f.exists()) f.renameTo(File(target.path + suffix))
        }
    }

    /** Logos : petit cache mémoire (la Mi Box a peu de RAM), cache disque pour les relances. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("logos"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
}
