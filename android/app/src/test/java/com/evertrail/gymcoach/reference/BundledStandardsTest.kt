package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.data.catalog.ExerciseCatalog
import com.evertrail.gymcoach.trainer.AnalysisTypes
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutAnalyzer
import com.evertrail.gymcoach.ui.screens.videoAnalysisUnavailableReason
import com.evertrail.gymcoach.ui.screens.verdictText
import com.evertrail.gymcoach.video.VideoBenchmarkRunner
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

    @Test fun setupSupportsDataCollectionForEveryLiftAndFullChecksOnlyForAuditedViews() {
        val catalog = ExerciseCatalog.seedEntities(0L)
        var fullViews = 0
        for (exercise in catalog) {
            for (view in listOf("side", "front", "diagonal")) {
                fun reason(mode: String) = videoAnalysisUnavailableReason(exercise, mode, view, standards)
                val available = listOf(AnalysisTypes.COUNT_REPS, AnalysisTypes.REVIEW, AnalysisTypes.RANGE_TEMPO)
                assertTrue(exercise.slug, available.any { reason(it) == null })
                val matches = standards.filter { it.catalogSlug == exercise.slug && it.cameraView == view }
                val canScore = reason(AnalysisTypes.FULL) == null
                assertEquals("${exercise.slug}, $view", matches.any { it.gate == StandardGate.A_CUE_READY }, canScore)
                if (canScore) fullViews++
            }
        }
        assertEquals(5, fullViews)
        val bench = catalog.single { it.slug == "barbell-bench-press" }
        val reason = videoAnalysisUnavailableReason(bench, AnalysisTypes.FULL, "side", standards)!!
        assertTrue(reason.contains("5 reps") && reason.contains("20.9°") && reason.contains("16°"))
        val pushup = catalog.single { it.slug == "push-up" }
        assertTrue(videoAnalysisUnavailableReason(pushup, AnalysisTypes.FULL, "front", standards)!!.contains("side"))
    }

    /** Three presses, or three leg movements with the arms held still. */
    private fun benchTrack(pressing: Boolean, startAtChest: Boolean = false): PoseTrack {
        val n = 181
        val x = Array(n) { DoubleArray(17) { 200.0 } }
        val y = Array(n) { DoubleArray(17) { 400.0 } }
        for (t in 0 until n) {
            val cycle = 0.5 - 0.5 * cos(PI * t / 30.0)
            val bend = if (startAtChest) 1.0 - cycle else cycle
            val arm = Math.toRadians(10.0 + if (pressing) 90.0 * bend else 0.0)
            val leg = Math.toRadians(10.0 + if (pressing) 0.0 else 100.0 * bend)
            for (s in 0..1) {
                x[t][KP.L_ELB + s] = 200 + 125 * sin(arm)
                y[t][KP.L_ELB + s] = 400 - 125 * cos(arm)
                x[t][KP.L_WRI + s] = x[t][KP.L_ELB + s]
                y[t][KP.L_WRI + s] = y[t][KP.L_ELB + s] - 110
                x[t][KP.L_HIP + s] = 365.0
                x[t][KP.L_KNEE + s] = 495.0
                x[t][KP.L_ANK + s] = 495 + 125 * cos(leg)
                y[t][KP.L_ANK + s] = 400 + 125 * sin(leg)
            }
        }
        return PoseTrack(VideoMeta("bench", 30.0, 720, 600, n), x, y,
            Array(n) { DoubleArray(17) { 0.95 } }, BooleanArray(n) { true })
    }

    @Test fun personalBenchReviewWorksWithoutUpgradingTheReferenceGate() {
        val catalog = ExerciseCatalog.seedEntities(0L)
        for (slug in listOf("barbell-bench-press", "incline-barbell-bench-press",
            "dumbbell-bench-press", "incline-dumbbell-press")) {
            val row = catalog.single { it.slug == slug }
            assertEquals(null, videoAnalysisUnavailableReason(row, AnalysisTypes.REVIEW))
            assertTrue(videoAnalysisUnavailableReason(row, AnalysisTypes.FULL) != null)
            for (startBent in listOf(true, false)) {
                val result = WorkoutAnalyzer.analyze(benchTrack(true, startBent), 175.0, slug,
                    analysisType = AnalysisTypes.REVIEW, selectedView = "side")
                assertEquals(3, result.reps.size)
                assertEquals(null, result.summary.score)
                assertTrue(result.reps.all { it.score == null && it.items.all { item -> item.passed == null } })
                val metrics = result.reps.first().metrics
                assertEquals(90.0, metrics.getValue("range_deg"), 4.0)
                assertEquals(1.0, metrics.getValue("lift_s"), 0.12)
                assertEquals(0.0, metrics.getValue("wrist_tilt_deg"), 1.0)
                assertTrue(metrics.getValue("wrist_travel_pct") > 45.0)
                assertTrue("elbow_gap_deg" !in metrics && "back_outline_change_pct" !in metrics)
                assertTrue("reference" !in result.verdictText(null))
                assertTrue(result.observations.none { it.rep != null })
            }
        }
        val legsOnly = WorkoutAnalyzer.analyze(benchTrack(false), 175.0, "barbell-bench-press",
            analysisType = AnalysisTypes.REVIEW)
        assertTrue(legsOnly.reps.isEmpty())
    }

    @Test fun benchReviewComparesLaterRepsAndRequiresTwoArmsForFrontView() {
        val track = benchTrack(true)
        for (t in 120 until track.size) {
            val bend = 0.5 - 0.5 * cos(PI * t / 30.0)
            for (s in 0..1) track.y[t][KP.L_HIP + s] -= 22.0 * bend
        }
        fun review(view: String) = WorkoutAnalyzer.analyze(track, 175.0, "barbell-bench-press",
            analysisType = AnalysisTypes.REVIEW, selectedView = view)
        val side = review("side")
        for (lift in listOf("machine-chest-press", "t-bar-row")) {
            val personal = WorkoutAnalyzer.analyze(track, 175.0, lift,
                analysisType = AnalysisTypes.REVIEW, selectedView = "side")
            assertEquals(3, personal.reps.size)
            assertEquals(null, personal.summary.score)
            assertTrue(personal.reps.all { it.metrics.getValue("range_deg") > 80.0 })
        }
        assertEquals(3, side.observations.single { it.id == "hip_rise_pct" }.rep)
        for (t in 0 until track.size) {
            for (j in listOf(KP.R_SHO, KP.R_ELB, KP.R_WRI, KP.R_HIP)) track.x[t][j] += 150.0
        }
        val front = review("front")
        assertTrue(front.reps.all { "hip_rise_pct" !in it.metrics })
        assertEquals(0.0, front.reps.first().metrics.getValue("elbow_gap_deg"), 0.1)
        for (t in 20..40) track.conf[t][KP.R_WRI] = 0.0
        val missing = review("front")
        assertEquals(3, missing.reps.size)
        assertTrue("elbow_gap_deg" !in missing.reps.first().metrics)
    }

    @Test
    fun `flat and incline bench counts follow the pressing arm and ignore leg motion`() {
        val variants = standards.filter {
            it.baseExerciseId in setOf("bb_bench_press", "bb_incline_bench", "db_bench_press", "db_incline_press")
        }
        assertEquals(7, variants.size)
        for (variant in variants) {
            val template = variant.template
            for (startAtChest in listOf(false, true)) {
                val reps = StandardRepCounter.countFromTrack(benchTrack(true, startAtChest), template, "l")
                assertEquals(variant.id, "elbow_deg", reps.featureName)
                assertEquals(variant.id, 3, reps.countedReps)
            }
            val legsOnly = StandardRepCounter.countFromTrack(benchTrack(false), template, "l")
            assertEquals(variant.id, 0, legsOnly.countedReps)
        }
    }

    @Test
    fun `side bench compares lockout near the end of the 101 point curve without awarding a score`() {
        val standard = standards.single { it.id == "bb_bench_press" }
        val template = standard.template
        val dtw = DtwAligner.analyzeAgainstTemplate(benchTrack(true), template, 175.0)
        assertEquals(3, dtw.reps.size)
        val elbow = dtw.reps.first().keyDiffs.filter { it.joint == "elbow_deg" }
        val lockout = elbow.single { it.phase == "lockout" }
        assertEquals(template.canonicalCurve[96][0], lockout.refDeg, 1e-6)
        assertTrue(lockout.userDeg > elbow.single { it.phase == "turning_point" }.userDeg)
        val report = VideoBenchmarkRunner.standardResult(
            dtw, "barbell-bench-press", standard.name, standard, true, "side", AnalysisTypes.FULL, 175.0
        )
        assertEquals(AnalysisTypes.RANGE_TEMPO, report.analysisType)
        assertTrue(report.summary.score == null && report.summary.fixFirst == null)
        assertTrue(report.reps.all { it.metrics.containsKey("lift_s") && it.score == null })
    }

    @Test
    fun `incline dumbbell comparison uses wrist motion without requiring the legs`() {
        val standard = standards.single { it.id == "db_incline_press" }
        val clip = benchTrack(true)
        for (frame in clip.conf) {
            for (joint in KP.L_KNEE..KP.R_ANK) frame[joint] = 0.0
        }
        val dtw = DtwAligner.analyzeAgainstTemplate(clip, standard.template, 175.0)
        assertEquals(3, dtw.repCount?.countedReps)
        assertEquals(3, dtw.reps.size)
        val joints = dtw.reps.flatMap { it.keyDiffs }.map { it.joint }.toSet()
        assertEquals(setOf("elbow_deg", "shoulder_deg"), joints)
        val report = VideoBenchmarkRunner.standardResult(
            dtw, "incline-dumbbell-press", standard.name, standard, true, "side", AnalysisTypes.COUNT_REPS, 175.0
        )
        assertEquals(3, report.summary.nReps)
        assertTrue(report.reps.all { it.items.isEmpty() && it.score == null && it.metrics.isEmpty() })
    }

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
