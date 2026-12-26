package com.example.domain

import android.content.SharedPreferences
import com.example.data.Category
import java.util.Locale

/** Stored in the book's encrypted preferences, which travel with a full backup. */
internal class LocalCategoryPreferences(private val prefs: SharedPreferences) {
    private val separators = Regex("""[^\p{L}\p{N}]+""")
    private fun normalize(value: String) = value.lowercase(Locale.ROOT).replace(separators, " ").trim()
    private fun words(id: String) = "local_category_keywords:$id"
    private fun corrections(id: String) = "local_category_choices:$id"

    fun keywords(id: String): String = prefs.getString(words(id), "").orEmpty()

    fun setKeywords(id: String, input: String) {
        val phrases = input.split(',', ';', '\n').map { it.trim() }
            .filter { normalize(it).isNotEmpty() }.distinctBy(::normalize)
        val edit = prefs.edit()
        if (phrases.isEmpty()) edit.remove(words(id))
        else edit.putString(words(id), phrases.joinToString(", "))
        edit.apply()
    }

    fun forget(id: String) {
        prefs.edit().remove(words(id)).remove(corrections(id)).apply()
    }

    private fun learned(id: String) = prefs.getStringSet(corrections(id), emptySet()).orEmpty()

    fun learn(categories: List<Category>, chosen: Category, description: String) {
        val key = normalize(description)
        if (key.isBlank() || chosen.isDeleted || chosen !in categories) return
        val editor = prefs.edit()
        for (category in categories.filter { it.type == chosen.type }) {
            val previous = learned(category.id)
            if (category.id == chosen.id) editor.putStringSet(corrections(category.id), previous + key)
            else if (key in previous) editor.putStringSet(corrections(category.id), previous - key)
        }
        editor.apply()
    }

    fun suggest(categories: List<Category>, type: String, description: String, message: String): String? {
        val active = categories.filter { it.type == type && !it.isDeleted }
        val key = normalize(description)
        val text = " " + normalize(message) + " "
        fun strongest(phrases: (Category) -> List<String>): String? {
            val matches = active.mapNotNull { category ->
                val score = phrases(category).map(::normalize)
                    .filter { it.isNotEmpty() && " $it " in text }
                    .maxOfOrNull { it.length } ?: return@mapNotNull null
                category.name to score
            }
            val best = matches.maxOfOrNull { it.second } ?: return null
            return matches.singleOrNull { it.second == best }?.first
        }
        return strongest { keywords(it.id).split(',') }
            ?: active.singleOrNull { key.isNotBlank() && key in learned(it.id) }?.name
            ?: strongest { listOf(it.name) }
    }
}
