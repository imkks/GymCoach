package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.data.catalog.ExerciseCatalog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BundledStandardsTest {

    private val assetJson: String by lazy {
        val candidates = listOf(
            File("src/main/assets/standards_slim.json"),
            File("android/app/src/main/assets/standards_slim.json"),
            File("app/src/main/assets/standards_slim.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("standards_slim.json not found from ${File(".").absolutePath}")
        file.readText()
    }

    private val standards: List<BundledStandard> by lazy { BundledStandards.parse(assetJson) }

    @Test
    fun `asset contains 185 records with unique ids`() {
        // 97 V1 kept (85 bronze + 12 V2-skipped) + 88 V2 per-view records
        // covering 51 base exercises.
        assertEquals(185, standards.size)
        assertEquals(185, standards.map { it.id }.toSet().size)
        assertEquals(148, standards.map { it.baseExerciseId }.toSet().size)
        assertEquals(88, standards.count { it.sourceVersion == 2 })
        assertEquals(51, standards.filter { it.sourceVersion == 2 }
            .map { it.baseExerciseId }.toSet().size)
        assertEquals(97, standards.count { it.sourceVersion == 1 })
    }

    @Test
    fun `every entry round-trips through ReferenceTemplate fromJson`() {
        val exercises = JSONObject(assetJson).getJSONArray("exercises")
        assertEquals(185, exercises.length())
        for (i in 0 until exercises.length()) {
            val obj = exercises.getJSONObject(i)
            val template = ReferenceTemplate.fromJson(obj)
            assertEquals(obj.getString("id"), template.id)
            // V1 curves are 50 points; V2 curves are 101 phase-normalized.
            val expectedLen = if (obj.optInt("source_version", 1) == 2) 101 else 50
            assertEquals(expectedLen, template.canonicalCurve.size)
            assertTrue(template.canonicalCurve.all { it.size == template.featureNames.size })
            // Statistical spread matrices ship alongside the curve.
            for (field in listOf(
                "canonical_std", "canonical_within_std", "canonical_p10", "canonical_p90"
            )) {
                assertEquals(field, expectedLen, obj.getJSONArray(field).length())
            }
        }
    }

    @Test
    fun `gate counts match v2 audit plus demotions A5 B56 C124`() {
        val byGate = standards.groupingBy { it.gate }.eachCount()
        // V2 records: audit A6/B54/C28, then demotions chest_supported_row
        // A->B, db_ohp/hanging_leg_raise/incline_machine_chest_press B->C,
        // plank C/hold. V1 kept: 85 bronze C + 12 skipped at V1 gate
        // (4 B, 8 C) — never upgraded without new data.
        assertEquals(5, byGate[StandardGate.A_CUE_READY])
        assertEquals(56, byGate[StandardGate.B_LIMITED])
        assertEquals(124, byGate[StandardGate.C_LIMITED])

        val gateById = standards.associate { it.id to it.gate }
        assertEquals(StandardGate.B_LIMITED, gateById["chest_supported_row"])
        for (id in listOf(
            "reverse_curl", "incline_machine_chest_press", "db_ohp", "hanging_leg_raise"
        )) {
            assertEquals(id, StandardGate.C_LIMITED, gateById[id])
        }
        // Plank is a hold, never cue-ready however strong its stats.
        assertTrue(standards.filter { it.baseExerciseId == "plank" }
            .all { it.gate == StandardGate.C_LIMITED })

        val bronze = standards.filter { it.truthTier == "bronze_photo_pair" }
        assertEquals(85, bronze.size)
        assertTrue(bronze.all { it.gate == StandardGate.C_LIMITED })
        assertTrue(bronze.all { it.suppressTempo })

        val cueReadyIds = standards
            .filter { it.gate == StandardGate.A_CUE_READY }
            .map { it.id }
            .toSet()
        assertEquals(
            setOf(
                "bb_rdl", "leg_extension__front", "push_up",
                "weighted_dip", "weighted_dip__diagonal"
            ),
            cueReadyIds
        )
    }

    @Test
    fun `v2 records carry per-view identity and scalar stats`() {
        val v2 = standards.filter { it.sourceVersion == 2 }
        assertTrue(v2.all { it.scalarStats.isNotEmpty() })
        assertTrue(v2.all { it.cameraView in setOf("front", "side", "diagonal") })
        // Exactly one primary view per V2 base exercise.
        val primaries = v2.filter { it.isPrimaryView }
        assertEquals(51, primaries.size)
        assertEquals(51, primaries.map { it.baseExerciseId }.toSet().size)
        // View variants share the base exercise and catalog mapping.
        val legExt = standards.filter { it.baseExerciseId == "leg_extension" }
        assertEquals(3, legExt.size)
        assertTrue(legExt.all { it.catalogSlug == "leg-extension" })
    }

    @Test
    fun `catalog mapping only references real catalog slugs and real standards`() {
        val catalogSlugs = ExerciseCatalog.seedEntities(0L).map { it.slug }.toSet()
        val standardIds = standards.map { it.baseExerciseId }.toSet()
        for ((standardId, slug) in BundledStandards.CATALOG_SLUGS) {
            assertTrue("unknown standard $standardId", standardId in standardIds)
            assertTrue("unknown catalog slug $slug", slug in catalogSlugs)
        }
        // No two standards claim the same catalog row.
        assertEquals(
            BundledStandards.CATALOG_SLUGS.size,
            BundledStandards.CATALOG_SLUGS.values.toSet().size
        )
        // Parsed standards carry the mapping; unmapped stay null.
        for (standard in standards) {
            assertEquals(
                BundledStandards.CATALOG_SLUGS[standard.baseExerciseId],
                standard.catalogSlug
            )
        }
    }

    @Test
    fun `tempo suppression covers the 0_2s floor artefacts`() {
        val byId = standards.associateBy { it.id }
        for (id in listOf("overhead_tricep_ext", "cable_front_raise")) {
            assertTrue(id, byId.getValue(id).suppressTempo)
        }
        // V2 retraining fixed preacher_curl's tempo (was 0.2s floor in V1).
        assertTrue(!byId.getValue("preacher_curl").suppressTempo)
        assertTrue(!byId.getValue("bb_back_squat").suppressTempo)
    }

    @Test
    fun `user templates win on id collision in merge`() {
        val userTemplate = standards.first().template.copy(name = "My own reference")
        val merged = BundledStandards.mergeWithUserTemplates(standards, listOf(userTemplate))
        assertEquals(standards.size, merged.size)
        assertEquals("My own reference", merged.first { it.id == userTemplate.id }.name)
    }
}
