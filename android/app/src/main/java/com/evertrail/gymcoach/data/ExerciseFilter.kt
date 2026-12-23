package com.evertrail.gymcoach.data

import java.util.Locale

/**
 * Pure filtering/slug logic for the exercise library (Batch 1). Kept free of
 * Android/Room dependencies so it is unit-testable on the JVM.
 */
object ExerciseFilter {

    /**
     * Filters and ranks [exercises] for the library/picker.
     *
     * - [query] is tokenized: every token must appear in the exercise's
     *   name, aliases, primary muscle, or equipment, so "db bench",
     *   "barbell row" and "flat bench" all work mid-workout. Matching is
     *   case-insensitive and ignores hyphens/apostrophes.
     * - [muscle], [equipment], and [difficulty] are exact matches when
     *   non-null (null = no constraint).
     * - [favoritesOnly] keeps only favorites.
     * - [priorityIds] (recent/frequent picks, most relevant first) float
     *   to the top on a blank query and break ties while searching.
     *
     * Ranking while searching is relevance first (exact name, name
     * prefix, exact alias, name match, alias match, muscle/equipment
     * match), then priority, favorites, and name. A blank query keeps
     * the library order: priority, favorites, then name.
     */
    fun filter(
        exercises: List<ExerciseEntity>,
        query: String,
        muscle: String?,
        equipment: String?,
        difficulty: String?,
        favoritesOnly: Boolean,
        priorityIds: List<String> = emptyList()
    ): List<ExerciseEntity> {
        val needle = normalize(query)
        val tokens = needle.split(' ').filter { it.isNotEmpty() }
        val priorityRank = priorityIds.withIndex()
            .associate { (index, id) -> id to index }

        fun relevance(exercise: ExerciseEntity): Int {
            if (tokens.isEmpty()) return 0
            val name = normalize(exercise.name)
            val aliases = exercise.aliases.split(',')
                .map { normalize(it) }.filter { it.isNotEmpty() }
            return when {
                name == needle -> 0
                name.startsWith(needle) -> 1
                aliases.any { it == needle } -> 2
                name.contains(needle) -> 3
                aliases.any { it.contains(needle) } -> 4
                tokens.all { token -> token in name } -> 5
                tokens.all { token -> aliases.any { token in it } } -> 6
                else -> 7
            }
        }

        return exercises
            .filter { exercise ->
                (tokens.isEmpty() || tokens.all { token ->
                    token in normalize(exercise.name) ||
                        token in normalize(exercise.aliases) ||
                        token in normalize(exercise.primaryMuscle) ||
                        token in normalize(exercise.equipment)
                }) &&
                    (muscle == null || exercise.primaryMuscle == muscle) &&
                    (equipment == null || exercise.equipment == equipment) &&
                    (difficulty == null || exercise.difficulty == difficulty) &&
                    (!favoritesOnly || exercise.isFavorite)
            }
            .sortedWith(
                compareBy<ExerciseEntity> { relevance(it) }
                    .thenBy { priorityRank[it.id] ?: Int.MAX_VALUE }
                    .thenByDescending { it.isFavorite }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
    }

    /**
     * Picker priority order: most recently picked first, then most
     * frequently picked (ties keep recent order), each id once.
     */
    fun priorityIds(
        recentIds: List<String>,
        pickCounts: Map<String, Int>
    ): List<String> {
        val recent = recentIds.distinct()
        val frequent = pickCounts.entries
            .filter { it.value > 0 && it.key !in recent }
            .sortedByDescending { it.value }
            .map { it.key }
        return recent + frequent
    }

    /** Lowercase, hyphens/apostrophes removed, whitespace collapsed. */
    private fun normalize(raw: String): String = raw
        .lowercase(Locale.US)
        .replace("'", "")
        .replace('-', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()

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
