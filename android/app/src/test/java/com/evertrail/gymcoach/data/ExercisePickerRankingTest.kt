package com.evertrail.gymcoach.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ExercisePickerRankingTest {

    private fun exercise(
        id: String,
        name: String,
        muscle: String = "Chest",
        aliases: String = "",
        equipment: String = "",
        isFavorite: Boolean = false
    ) = ExerciseEntity(
        id = id,
        slug = id,
        name = name,
        aliases = aliases,
        primaryMuscle = muscle,
        equipment = equipment,
        isFavorite = isFavorite,
        createdAt = 0L,
        updatedAt = 0L
    )

    private val bench = exercise(
        "bench", "Barbell Bench Press", aliases = "bench, flat bench",
        equipment = "Barbell"
    )
    private val dbBench = exercise(
        "db-bench", "Dumbbell Bench Press", aliases = "db bench",
        equipment = "Dumbbell"
    )
    private val incline = exercise(
        "incline", "Incline Dumbbell Press", aliases = "incline db press",
        equipment = "Dumbbell", isFavorite = true
    )
    private val row = exercise(
        "row", "Barbell Row", muscle = "Back", equipment = "Barbell"
    )
    private val all = listOf(bench, dbBench, incline, row)

    private fun search(
        query: String,
        priorityIds: List<String> = emptyList()
    ) = ExerciseFilter.filter(
        all, query, null, null, null, false, priorityIds
    ).map { it.id }

    @Test
    fun multiTokenSearchMatchesAcrossFields() {
        // Equipment + movement, in any order.
        assertEquals(listOf("row"), search("barbell row"))
        assertEquals(listOf("row"), search("row barbell"))
        assertEquals(listOf("db-bench"), search("dumbbell bench"))
    }

    @Test
    fun aliasExactMatchRanksFirst() {
        // "db bench" is db-bench's exact alias.
        assertEquals("db-bench", search("db bench").first())
        // "bench" is bench's exact alias, ahead of name matches.
        assertEquals("bench", search("bench").first())
    }

    @Test
    fun relevanceBeatsFavorite() {
        // Incline is favorite but only matches via alias tokens;
        // the bench presses match by name.
        val results = search("bench press")
        assertEquals(listOf("bench", "db-bench"), results.take(2))
    }

    @Test
    fun blankQueryPutsPriorityBeforeFavorites() {
        val results = search("", priorityIds = listOf("row", "bench"))
        assertEquals(listOf("row", "bench", "incline", "db-bench"), results)
    }

    @Test
    fun priorityBreaksSearchTies() {
        // Both match "press" by name; recent pick wins over favorite.
        val results = search("press", priorityIds = listOf("db-bench"))
        assertEquals("db-bench", results.first())
    }

    @Test
    fun priorityIdsMergesRecentThenFrequent() {
        assertEquals(
            listOf("b", "a", "d", "c"),
            ExerciseFilter.priorityIds(
                recentIds = listOf("b", "a", "b"),
                pickCounts = mapOf("a" to 10, "c" to 5, "d" to 9, "e" to 0)
            )
        )
    }
}
