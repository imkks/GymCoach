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
    fun `asset contains 148 standards with unique ids`() {
        assertEquals(148, standards.size)
        assertEquals(148, standards.map { it.id }.toSet().size)
    }

    @Test
    fun `every entry round-trips through ReferenceTemplate fromJson`() {
        val exercises = JSONObject(assetJson).getJSONArray("exercises")
        assertEquals(148, exercises.length())
        for (i in 0 until exercises.length()) {
            val obj = exercises.getJSONObject(i)
            val template = ReferenceTemplate.fromJson(obj)
            assertEquals(obj.getString("id"), template.id)
            assertEquals(50, template.canonicalCurve.size)
            assertTrue(template.canonicalCurve.all { it.size == template.featureNames.size })
            // Statistical spread matrices ship alongside the curve.
            for (field in listOf(
                "canonical_std", "canonical_within_std", "canonical_p10", "canonical_p90"
            )) {
                assertEquals(field, 50, obj.getJSONArray(field).length())
            }
        }
    }

    @Test
    fun `gate counts match audit plus provenance demotions A7 B25 C116`() {
        val byGate = standards.groupingBy { it.gate }.eachCount()
        // Statistical audit A8/B28/C27+85 bronze, then demotions:
        // chest_supported_row A->B; reverse_curl, incline_machine_chest_press,
        // db_ohp, hanging_leg_raise B->C.
        assertEquals(7, byGate[StandardGate.A_CUE_READY])
        assertEquals(25, byGate[StandardGate.B_LIMITED])
        assertEquals(116, byGate[StandardGate.C_LIMITED])

        val gateById = standards.associate { it.id to it.gate }
        assertEquals(StandardGate.B_LIMITED, gateById["chest_supported_row"])
        for (id in listOf(
            "reverse_curl", "incline_machine_chest_press", "db_ohp", "hanging_leg_raise"
        )) {
            assertEquals(id, StandardGate.C_LIMITED, gateById[id])
        }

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
                "bb_ohp", "leg_extension", "upright_row", "bb_rdl", "db_bicep_curl",
                "meadows_row", "machine_shoulder_press"
            ),
            cueReadyIds
        )
    }

    @Test
    fun `catalog mapping only references real catalog slugs and real standards`() {
        val catalogSlugs = ExerciseCatalog.seedEntities(0L).map { it.slug }.toSet()
        val standardIds = standards.map { it.id }.toSet()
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
            assertEquals(BundledStandards.CATALOG_SLUGS[standard.id], standard.catalogSlug)
        }
    }

    @Test
    fun `tempo suppression covers the 0_2s floor artefacts`() {
        val byId = standards.associateBy { it.id }
        for (id in listOf("overhead_tricep_ext", "cable_front_raise", "plank", "preacher_curl")) {
            assertTrue(id, byId.getValue(id).suppressTempo)
        }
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
