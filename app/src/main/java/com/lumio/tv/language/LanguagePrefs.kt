package com.lumio.tv.language

import android.content.Context

/**
 * Langues retenues pour un compte (étape 16 : chaque compte a les siennes).
 * Seul le choix est enregistré, jamais la liste des catégories.
 */
class LanguagePrefs(context: Context, accountId: String) {

    private val prefs = context.getSharedPreferences(fileName(accountId), Context.MODE_PRIVATE)

    fun hasSelection(): Boolean = prefs.contains(KEY_LANGUAGES)

    fun selected(): Set<String> = prefs.getStringSet(KEY_LANGUAGES, null)?.toSet().orEmpty()

    fun save(languages: Set<String>) {
        prefs.edit().putStringSet(KEY_LANGUAGES, languages.toSet()).commit()
    }

    companion object {
        private const val KEY_LANGUAGES = "languages"

        fun fileName(accountId: String) = "lumio_prefs_$accountId"

        /** Avant l'étape 16 : un seul fichier de langues, repris par le compte migré. */
        fun migrateSingleAccount(context: Context, accountId: String) {
            val legacy = context.getSharedPreferences("lumio_prefs", Context.MODE_PRIVATE)
            val languages = legacy.getStringSet(KEY_LANGUAGES, null) ?: return
            context.getSharedPreferences(fileName(accountId), Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_LANGUAGES, languages.toSet()).commit()
            legacy.edit().clear().commit()
        }
    }
}
