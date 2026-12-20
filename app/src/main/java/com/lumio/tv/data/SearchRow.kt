package com.lumio.tv.data

/** Ligne légère pour la recherche : de quoi afficher un résultat, pas de quoi le lire. */
data class SearchRow(
    val categoryId: String,
    val id: Long,
    val name: String,
    val imageUrl: String?,
)
