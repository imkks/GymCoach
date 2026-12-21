package com.evertrail.gymcoach.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseFilterTest {

    private fun exercise(
        id: String,
        name: String,
        primaryMuscle: String,
        aliases: String = "",
        equipment: String = "",
        difficulty: String = "",
        isFavorite: Boolean = false
    ) = ExerciseEntity(
        id = id,
        slug = id,
        name = name,
        aliases = aliases,
        primaryMuscle = primaryMuscle,
        equipment = equipment,
        difficulty = difficulty,
        isFavorite = isFavorite,
        createdAt = 0L,
        updatedAt = 0L
    )

    private val benchPress = exercise(
        id = "barbell-bench-press",
        name = "Barbell Bench Press",
        primaryMuscle = "Chest",
        aliases = "bench, flat bench",
        equipment = "Barbell",
        difficulty = "Intermediate"
    )
    private val inclineDbPress = exercise(
        id = "incline-dumbbell-press",
        name = "Incline Dumbbell Press",
        primaryMuscle = "Chest",
        aliases = "incline db press",
        equipment = "Dumbbell",
        difficulty = "Beginner",
        isFavorite = true
    )
    private val squat = exercise(
        id = "barbell-back-squat",
        name = "Barbell Back Squat",
        primaryMuscle = "Quadriceps",
        aliases = "squat, back squat",
        equipment = "Barbell",
        difficulty = "Intermediate",
        isFavorite = true
    )
    private val deadlift = exercise(
        id = "deadlift",
        name = "Deadlift",
        primaryMuscle = "Glutes",
        aliases = "conventional deadlift",
        equipment = "Barbell",
        difficulty = "Advanced"
    )

    private val all = listOf(benchPress, inclineDbPress, squat, deadlift)

    private fun filter(
        query: String = "",
        muscle: String? = null,
        equipment: String? = null,
        difficulty: String? = null,
        favoritesOnly: Boolean = false
    ) = ExerciseFilter.filter(all, query, muscle, equipment, difficulty, favoritesOnly)

    @Test
    fun queryMatchesAlias() {
        assertEquals(
            listOf("barbell-bench-press"),
            filter(query = "flat bench").map { it.id }
        )
        // Case-insensitive and trimmed.
        assertEquals(
            listOf("incline-dumbbell-press"),
            filter(query = "  DB PRESS ").map { it.id }
        )
    }

    @Test
    fun queryMatchesNameAndPrimaryMuscle() {
        assertEquals(
            listOf("deadlift"),
            filter(query = "dead").map { it.id }
        )
        // "chest" only appears as primaryMuscle; favorites sort first.
        assertEquals(
            listOf("incline-dumbbell-press", "barbell-bench-press"),
            filter(query = "chest").map { it.id }
        )
    }

    @Test
    fun blankQueryMatchesAll() {
        assertEquals(all.size, filter(query = "   ").size)
        assertTrue(filter(query = "no-such-exercise").isEmpty())
    }

    @Test
    fun combinedMuscleEquipmentDifficultyFilter() {
        assertEquals(
            listOf("barbell-bench-press"),
            filter(
                muscle = "Chest",
                equipment = "Barbell",
                difficulty = "Intermediate"
            ).map { it.id }
        )
        // Exact matches: a partial muscle name does not match.
        assertTrue(filter(muscle = "Che").isEmpty())
        // All three constraints must hold together.
        assertTrue(
            filter(
                muscle = "Chest",
                equipment = "Barbell",
                difficulty = "Beginner"
            ).isEmpty()
        )
    }

    @Test
    fun favoritesOnlyKeepsFavorites() {
        val result = filter(favoritesOnly = true)
        assertEquals(
            listOf("barbell-back-squat", "incline-dumbbell-press"),
            result.map { it.id }
        )
        assertTrue(result.all { it.isFavorite })
    }

    @Test
    fun favoritesSortFirstThenName() {
        // Favorites (Back Squat, Incline) before non-favorites
        // (Bench Press, Deadlift), alphabetical within each group.
        assertEquals(
            listOf(
                "barbell-back-squat",
                "incline-dumbbell-press",
                "barbell-bench-press",
                "deadlift"
            ),
            filter().map { it.id }
        )
    }

    @Test
    fun slugifyCases() {
        assertEquals("barbell-bench-press", ExerciseFilter.slugify("Barbell Bench Press"))
        assertEquals("farmers-carry", ExerciseFilter.slugify("Farmer's Carry"))
        assertEquals("incline-db-press", ExerciseFilter.slugify("  Incline  DB -- Press! "))
        assertEquals("45-degree-hyperextension", ExerciseFilter.slugify("45 Degree Hyperextension"))
        assertEquals("custom-exercise", ExerciseFilter.slugify(""))
        assertEquals("custom-exercise", ExerciseFilter.slugify("!!!"))
    }
}
