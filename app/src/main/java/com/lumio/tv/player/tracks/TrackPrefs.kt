package com.lumio.tv.player.tracks

import android.content.Context

/**
 * Langues préférées pour le son et les sous-titres, appliquées d'office à chaque lecture
 * quand la piste existe. Sous-titres désactivés tant que rien n'a été choisi.
 */
class TrackPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("lumio_prefs", Context.MODE_PRIVATE)

    /** Langue audio préférée (code normalisé, ex. « fr »), null = celle par défaut du fichier. */
    var audioLanguage: String?
        get() = prefs.getString(KEY_AUDIO, null)
        set(value) {
            prefs.edit().putString(KEY_AUDIO, value).apply()
        }

    /** Langue des sous-titres, null = sous-titres désactivés. */
    var textLanguage: String?
        get() = prefs.getString(KEY_TEXT, null)
        set(value) {
            prefs.edit().putString(KEY_TEXT, value).apply()
        }

    private companion object {
        const val KEY_AUDIO = "audio_language"
        const val KEY_TEXT = "text_language"
    }
}
