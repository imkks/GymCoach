package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.data.catalog.ExerciseCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExerciseCapabilityTest {

    private val standards: List<BundledStandard> by lazy {
        val candidates = listOf(
            File("src/main/assets/standards_slim.json"),
            File("android/app/src/main/assets/standards_slim.json"),
            File("app/src/main/assets/standards_slim.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("standards_slim.json not found from ${File(".").absolutePath}")
        BundledStandards.parse(file.readText())
    }

    @Test
    fun `precomputed gate map matches shipped standards asset`() {
        assertEquals(
            ExerciseCapabilities.bestGateByCatalogSlug(standards),
            ExerciseCapabilities.BEST_GATE_BY_CATALOG_SLUG
        )
        assertEquals(58, ExerciseCapabilities.BEST_GATE_BY_CATALOG_SLUG.size)
    }

    @Test
    fun `catalog capability counts reflect preset plus standards evidence`() {
        val catalog = ExerciseCatalog.seedEntities(0L)
        assertEquals(60, catalog.size)
        val counts = catalog
            .map { ExerciseCapabilities.forCatalogExercise(it.slug, it.formPresetKey) }
            .groupingBy { it }
            .eachCount()
        // Before this fix the UI showed 10 Form AI / 36 "rep count coming" /
        // 14 log only from the stale catalog tier. Now 58 of 60 exercises
        // have a camera capability; only the two without any linked
        // standard stay log-only.
        assertEquals(10, counts[ExerciseCapability.FULL_FORM_AI])
        assertEquals(2, counts[ExerciseCapability.FULL_FORM_CHECK])
        assertEquals(19, counts[ExerciseCapability.GUIDED_COMPARISON])
        assertEquals(27, counts[ExerciseCapability.BASIC_ROM])
        assertEquals(2, counts[ExerciseCapability.LOG_ONLY])

        val logOnly = catalog
            .filter {
                ExerciseCapabilities.forCatalogExercise(it.slug, it.formPresetKey) ==
                    ExerciseCapability.LOG_ONLY
            }
            .map { it.slug }
            .toSet()
        assertEquals(setOf("machine-chest-press", "t-bar-row"), logOnly)
    }

    @Test
    fun `preset wins over standard gate and neither means log only`() {
        assertEquals(
            ExerciseCapability.FULL_FORM_AI,
            ExerciseCapabilities.derive("squat", StandardGate.C_LIMITED)
        )
        assertEquals(
            ExerciseCapability.FULL_FORM_CHECK,
            ExerciseCapabilities.derive(null, StandardGate.A_CUE_READY)
        )
        assertEquals(
            ExerciseCapability.GUIDED_COMPARISON,
            ExerciseCapabilities.derive("", StandardGate.B_LIMITED)
        )
        assertEquals(
            ExerciseCapability.BASIC_ROM,
            ExerciseCapabilities.derive(null, StandardGate.C_LIMITED)
        )
        assertEquals(
            ExerciseCapability.LOG_ONLY,
            ExerciseCapabilities.derive(null, null)
        )
        // Custom exercises have no catalog slug mapping and no preset.
        assertEquals(
            ExerciseCapability.LOG_ONLY,
            ExerciseCapabilities.forCatalogExercise("my-custom-move", null)
        )
    }

    @Test
    fun `known exercises land on expected capability`() {
        assertEquals(
            ExerciseCapability.FULL_FORM_CHECK,
            ExerciseCapabilities.forCatalogExercise("leg-extension", null)
        )
        assertEquals(
            ExerciseCapability.FULL_FORM_CHECK,
            ExerciseCapabilities.forCatalogExercise("parallel-bar-dips", null)
        )
        assertEquals(
            ExerciseCapability.GUIDED_COMPARISON,
            ExerciseCapabilities.forCatalogExercise("lat-pulldown", null)
        )
        assertEquals(
            ExerciseCapability.BASIC_ROM,
            ExerciseCapabilities.forCatalogExercise("plank", null)
        )
        assertEquals("leg_extension", ExerciseCapabilities.standardBaseIdForSlug("leg-extension"))
        assertNull(ExerciseCapabilities.standardBaseIdForSlug("machine-chest-press"))
        assertTrue(ExerciseCapability.entries.all { it.label.isNotBlank() })
    }
}
