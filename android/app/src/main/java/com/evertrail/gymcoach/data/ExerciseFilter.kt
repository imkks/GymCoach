package com.evertrail.gymcoach.data

import java.util.Locale

/**
 * Pure filtering/slug logic for the exercise library (Batch 1). Kept free of
 * Android/Room dependencies so it is unit-testable on the JVM.
 */
object ExerciseFilter {

    /**
     * Filters [exercises] for the library screen.
     *
     * - [query] is trimmed; blank matches everything. Otherwise it is a
     *   case-insensitive substring match against name, aliases, or
     *   primary muscle.
     * - [muscle], [equipment], and [difficulty] are exact matches when
     *   non-null (null = no constraint).
     * - [favoritesOnly] keeps only favorites.
     *
     * The result is sorted favorites first, then by name (case-insensitive).
     */
    fun filter(
        exercises: List<ExerciseEntity>,
        query: String,
        muscle: String?,
        equipment: String?,
        difficulty: String?,
        favoritesOnly: Boolean
    ): List<ExerciseEntity> {
        val needle = query.trim().lowercase(Locale.US)
        return exercises
            .filter { exercise ->
                (needle.isEmpty() ||
                    exercise.name.lowercase(Locale.US).contains(needle) ||
                    exercise.aliases.lowercase(Locale.US).contains(needle) ||
                    exercise.primaryMuscle.lowercase(Locale.US).contains(needle)) &&
                    (muscle == null || exercise.primaryMuscle == muscle) &&
                    (equipment == null || exercise.equipment == equipment) &&
                    (difficulty == null || exercise.difficulty == difficulty) &&
                    (!favoritesOnly || exercise.isFavorite)
            }
            .sortedWith(
                compareByDescending<ExerciseEntity> { it.isFavorite }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
    }

    /**
     * Lowercase hyphenated slug, e.g. "Farmer's Carry" -> "farmers-carry".
     * Falls back to "custom-exercise" when nothing slug-able remains.
     */
    fun slugify(name: String): String {
        val slug = name.trim()
            .lowercase(Locale.US)
            .replace("'", "")
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return slug.ifBlank { "custom-exercise" }
    }
}
