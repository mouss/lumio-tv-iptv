package com.lumio.tv.refresh

import android.content.Context
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lumio.tv.LumioApplication
import com.lumio.tv.account.AccountSession
import com.lumio.tv.data.SyncStateEntity
import com.lumio.tv.language.LanguagePrefs
import com.lumio.tv.live.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** Au-delà, le cache est jugé vieux : rafraîchi au lancement. */
const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

/** Le passage quotidien ne refait rien si une synchronisation a réussi depuis moins longtemps. */
private const val DAILY_SKIP_IF_YOUNGER_MS = 20L * 60 * 60 * 1000

const val TRIGGER_LAUNCH = "au lancement"
const val TRIGGER_DAILY = "quotidien"

/**
 * Âge du cache : celui de la plus ancienne des synchronisations (Direct, Films, Séries) déjà faites.
 * Une synchronisation en échec compte comme vieille : on retentera. Null si rien n'a jamais été synchronisé
 * (les écrans s'en chargent à la première ouverture).
 */
fun cacheAgeMs(states: List<SyncStateEntity?>, now: Long): Long? {
    val done = states.filterNotNull()
    if (done.isEmpty()) return null
    if (done.any { !it.success }) return Long.MAX_VALUE
    return now - done.minOf { it.startedAt }
}

/** Dernier rafraîchissement automatique d'un compte, rangé avec ses langues (effacé avec lui). */
class RefreshLog(context: Context, accountId: String) {
    private val prefs = context.getSharedPreferences(LanguagePrefs.fileName(accountId), Context.MODE_PRIVATE)

    data class Entry(val at: Long, val trigger: String, val success: Boolean, val message: String?, val durationMs: Long)

    fun last(): Entry? {
        if (!prefs.contains(KEY_AT)) return null
        return Entry(
            at = prefs.getLong(KEY_AT, 0),
            trigger = prefs.getString(KEY_TRIGGER, null).orEmpty(),
            success = prefs.getBoolean(KEY_OK, false),
            message = prefs.getString(KEY_MESSAGE, null),
            durationMs = prefs.getLong(KEY_DURATION, 0),
        )
    }

    fun save(entry: Entry) {
        prefs.edit()
            .putLong(KEY_AT, entry.at)
            .putString(KEY_TRIGGER, entry.trigger)
            .putBoolean(KEY_OK, entry.success)
            .putString(KEY_MESSAGE, entry.message)
            .putLong(KEY_DURATION, entry.durationMs)
            .commit()
    }

    private companion object {
        const val KEY_AT = "refresh_at"
        const val KEY_TRIGGER = "refresh_trigger"
        const val KEY_OK = "refresh_ok"
        const val KEY_MESSAGE = "refresh_message"
        const val KEY_DURATION = "refresh_duration"
    }
}

/** Âge actuel du cache du compte de [session]. */
suspend fun AccountSession.cacheAgeMs(): Long? {
    val db = database
    val states = listOf(db.liveDao().syncState().first(), db.vodDao().syncState().first(), db.seriesDao().syncState().first())
    return cacheAgeMs(states, System.currentTimeMillis())
}

/**
 * Rafraîchit le Direct, les Films et les Séries du compte actif, en parallèle (compte M3U : une seule lecture
 * du fichier). Un échec laisse l'ancien cache en place. Le résultat est noté pour le Diagnostic.
 */
suspend fun AccountSession.refreshAll(context: Context, trigger: String): Boolean {
    val start = SystemClock.elapsedRealtime()
    val results = coroutineScope {
        listOf(
            async { liveSync.refresh() },
            async { vodSync.refresh() },
            async { seriesSync.refresh() },
        ).map { it.await() }
    }
    val failure = results.firstOrNull { !it.success }
    RefreshLog(context, accountId).save(
        RefreshLog.Entry(
            at = System.currentTimeMillis(),
            trigger = trigger,
            success = failure == null,
            message = failure?.message,
            durationMs = SystemClock.elapsedRealtime() - start,
        ),
    )
    return failure == null
}

/**
 * Tâche WorkManager : rafraîchit le compte actif (celui de la session en cours de l'application).
 * Réussit toujours vis-à-vis de WorkManager : un échec est noté et retenté au prochain lancement ou le lendemain.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LumioApplication
        // Lancement à froid par WorkManager : la session du compte actif s'ouvre dans Application.onCreate.
        val session = app.session.value
            ?: withTimeoutOrNull(10_000) { app.session.filterNotNull().first() }
            ?: return Result.success()
        if (!session.languagePrefs.hasSelection()) return Result.success()
        val trigger = inputData.getString(KEY_TRIGGER) ?: TRIGGER_DAILY
        val age = session.cacheAgeMs()
        val needed = when (trigger) {
            TRIGGER_LAUNCH -> age != null && age >= STALE_AFTER_MS
            else -> age == null || age >= DAILY_SKIP_IF_YOUNGER_MS
        }
        if (!needed) return Result.success()
        try {
            session.refreshAll(app, trigger)
        } catch (e: CancellationException) {
            // Compte changé ou tâche arrêtée par le système : rien à noter.
            throw e
        }
        return Result.success()
    }

    companion object {
        const val KEY_TRIGGER = "trigger"
        private const val DAILY = "lumio-refresh-daily"
        private const val LAUNCH = "lumio-refresh-launch"

        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Une fois par jour, tant que l'application est installée. */
        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.DAYS)
                .setConstraints(network)
                .setInitialDelay(1, TimeUnit.DAYS)
                .setInputData(workDataOf(KEY_TRIGGER to TRIGGER_DAILY))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Au lancement (ou en changeant de compte) : ne fait quelque chose que si le cache a plus de 24 h. */
        fun checkNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(network)
                .setInputData(workDataOf(KEY_TRIGGER to TRIGGER_LAUNCH))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(LAUNCH, ExistingWorkPolicy.KEEP, request)
        }
    }
}
