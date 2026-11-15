package com.lumio.tv.language

import android.content.Context

/** Langues retenues par Moussa. Seul le choix est enregistré, jamais la liste des catégories. */
class LanguagePrefs(context: Context) {

    private val prefs = context.getSharedPreferences("lumio_prefs", Context.MODE_PRIVATE)

    fun hasSelection(): Boolean = prefs.contains(KEY_LANGUAGES)

    fun selected(): Set<String> = prefs.getStringSet(KEY_LANGUAGES, null)?.toSet().orEmpty()

    fun save(languages: Set<String>) {
        prefs.edit().putStringSet(KEY_LANGUAGES, languages.toSet()).commit()
    }

    private companion object {
        const val KEY_LANGUAGES = "languages"
    }
}
