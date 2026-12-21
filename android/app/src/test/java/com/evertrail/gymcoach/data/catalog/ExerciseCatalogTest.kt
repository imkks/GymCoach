package com.evertrail.gymcoach.data.catalog

import com.evertrail.gymcoach.data.ExerciseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseCatalogTest {

    private val now = 1_700_000_000_000L
    private val catalog: List<ExerciseEntity> = ExerciseCatalog.seedEntities(now)

    @Test
    fun catalogHasExactly60Exercises() {
        assertEquals(60, catalog.size)
    }

    @Test
    fun slugsAndIdsAreUniqueAndIdEqualsSlug() {
        assertEquals(60, catalog.map { it.slug }.toSet().size)
        assertEquals(60, catalog.map { it.id }.toSet().size)
        catalog.forEach { assertEquals(it.slug, it.id) }
    }

    @Test
    fun slugsAreKebabCase() {
        val kebab = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
        catalog.forEach { assertTrue("slug not kebab-case: ${it.slug}", kebab.matches(it.slug)) }
    }

    @Test
    fun tierCountsAre10A36B14C() {
        assertEquals(10, catalog.count { it.formTier == "A" })
        assertEquals(36, catalog.count { it.formTier == "B" })
        assertEquals(14, catalog.count { it.formTier == "C" })
    }

    @Test
    fun tierAPresetKeysAreExactlyTheExpectedSet() {
        val tierA = catalog.filter { it.formTier == "A" }
        tierA.forEach { assertNotNull("Tier A without preset: ${it.slug}", it.formPresetKey) }
        // "deadlift" is shared by Romanian + Conventional Deadlift, so 10
        // Tier A rows map to 9 distinct preset keys.
        assertEquals(
            setOf(
                "squat", "lunge", "deadlift", "pushup", "pullup",
                "row", "press", "lateral_raise", "curl"
            ),
            tierA.map { it.formPresetKey }.toSet()
        )
        assertEquals(
            mapOf(
                "barbell-back-squat" to "squat",
                "walking-lunge" to "lunge",
                "romanian-deadlift" to "deadlift",
                "conventional-deadlift" to "deadlift",
                "push-up" to "pushup",
                "pull-up" to "pullup",
                "barbell-bent-over-row" to "row",
                "overhead-press" to "press",
                "lateral-raise" to "lateral_raise",
                "dumbbell-curl" to "curl"
            ),
            tierA.associate { it.slug to it.formPresetKey }
        )
    }

    @Test
    fun tierBAndCPresetKeysAreNull() {
        catalog.filter { it.formTier != "A" }.forEach {
            assertNull("Tier ${it.formTier} with preset: ${it.slug}", it.formPresetKey)
        }
    }

    @Test
    fun alternativesAllResolveToCatalogSlugs() {
        val slugs = catalog.map { it.slug }.toSet()
        catalog.forEach { exercise ->
            val alternatives = exercise.alternatives.split(",").map { it.trim() }
            assertEquals("alternatives count for ${exercise.slug}", 2, alternatives.size)
            alternatives.forEach { alt ->
                assertTrue("unknown alternative $alt for ${exercise.slug}", alt in slugs)
                assertFalse("self alternative for ${exercise.slug}", alt == exercise.slug)
            }
        }
    }

    @Test
    fun everyEntryHasAliasesCuesAndMistakes() {
        catalog.forEach { exercise ->
            val aliases = exercise.aliases.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            assertTrue("aliases for ${exercise.slug}: $aliases", aliases.size in 1..3)
            val cues = exercise.cues.split("\n").filter { it.isNotBlank() }
            assertEquals("cue count for ${exercise.slug}", 3, cues.size)
            val mistakes = exercise.commonMistakes.split("\n").filter { it.isNotBlank() }
            assertTrue("mistake count for ${exercise.slug}", mistakes.size in 2..3)
        }
    }

    @Test
    fun fieldsUseAllowedVocabularyAndSensibleDefaults() {
        val muscles = setOf(
            "Quads", "Hamstrings", "Glutes", "Calves", "Chest", "Back",
            "Shoulders", "Biceps", "Triceps", "Traps", "Core", "Full Body"
        )
        val equipment = setOf(
            "Barbell", "Dumbbell", "Cable", "Machine",
            "Bodyweight", "Smith Machine", "Trap Bar"
        )
        val difficulties = setOf("Beginner", "Intermediate", "Advanced")
        val patterns = setOf(
            "Squat", "Hinge", "Lunge", "Push", "Pull", "Carry", "Core", "Isolation"
        )
        val loggingTypes = setOf("weight_reps", "reps", "time", "distance")
        catalog.forEach { exercise ->
            assertTrue(exercise.slug, exercise.primaryMuscle in muscles)
            exercise.secondaryMuscles.split(",").map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { assertTrue("${exercise.slug} secondary $it", it in muscles) }
            assertTrue(exercise.slug, exercise.equipment in equipment)
            assertTrue(exercise.slug, exercise.difficulty in difficulties)
            assertTrue(exercise.slug, exercise.movementPattern in patterns)
            assertTrue(exercise.slug, exercise.loggingType in loggingTypes)
            assertTrue(exercise.slug, exercise.defaultRestSec in 60..180)
            assertTrue(exercise.slug, exercise.incrementKg in setOf(1.25, 2.5, 5.0))
            assertEquals(ExerciseCatalog.VERSION, exercise.catalogVersion)
            assertFalse(exercise.isCustom)
            assertFalse(exercise.isFavorite)
            assertEquals(now, exercise.createdAt)
            assertEquals(now, exercise.updatedAt)
            assertNull(exercise.deletedAt)
        }
    }

    @Test
    fun loggingTypesForBodyweightAndTimedExercises() {
        val bySlug = catalog.associateBy { it.slug }
        listOf("push-up", "pull-up", "parallel-bar-dips", "crunch", "hanging-leg-raise")
            .forEach { assertEquals(it, "reps", bySlug.getValue(it).loggingType) }
        listOf("plank", "farmers-carry")
            .forEach { assertEquals(it, "time", bySlug.getValue(it).loggingType) }
        assertEquals(
            53,
            catalog.count { it.loggingType == "weight_reps" }
        )
    }

    // ---- CatalogSeeder.mergeSeed ----

    @Test
    fun mergeSeedWithNoExistingReturnsSeed() {
        val seed = catalog.first()
        assertSame(seed, CatalogSeeder.mergeSeed(seed, null))
    }

    @Test
    fun mergeSeedIsNoOpWhenExistingIsCurrent() {
        val seed = catalog.first()
        val existing = seed.copy(
            name = "User Renamed Squat",
            isFavorite = true,
            createdAt = now - 10_000,
            updatedAt = now - 5_000
        )
        val merged = CatalogSeeder.mergeSeed(seed, existing)
        assertSame(existing, merged)
        assertEquals("User Renamed Squat", merged.name)
    }

    @Test
    fun mergeSeedUpdatesStaleVersionPreservingUserState() {
        val seed = catalog.first()
        val existing = seed.copy(
            name = "Old Squat Name",
            cues = "old cue",
            catalogVersion = ExerciseCatalog.VERSION - 1,
            isFavorite = true,
            createdAt = now - 10_000,
            updatedAt = now - 5_000,
            deletedAt = now - 1_000
        )
        val merged = CatalogSeeder.mergeSeed(seed, existing)
        // Catalog fields refreshed from seed...
        assertEquals(seed.name, merged.name)
        assertEquals(seed.cues, merged.cues)
        assertEquals(ExerciseCatalog.VERSION, merged.catalogVersion)
        assertEquals(now, merged.updatedAt)
        // ...user state preserved.
        assertTrue(merged.isFavorite)
        assertEquals(now - 10_000, merged.createdAt)
        assertEquals(now - 1_000, merged.deletedAt)
        assertFalse(merged.isCustom)
    }

    @Test
    fun mergeSeedReclaimsCustomRowOnCatalogId() {
        val seed = catalog.first()
        val existing = seed.copy(
            name = "My Custom Squat",
            catalogVersion = 0,
            isCustom = true,
            isFavorite = true,
            createdAt = now - 10_000
        )
        val merged = CatalogSeeder.mergeSeed(seed, existing)
        assertEquals(seed.name, merged.name)
        assertFalse(merged.isCustom)
        assertTrue(merged.isFavorite)
        assertEquals(now - 10_000, merged.createdAt)
    }
}
