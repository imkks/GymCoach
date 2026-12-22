package com.evertrail.gymcoach

import com.evertrail.gymcoach.core.modules.AppModule
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.modules.ModulePreset
import com.evertrail.gymcoach.core.units.LengthUnit
import com.evertrail.gymcoach.core.units.UnitConverter
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.data.db.FormAnalysisMapper
import com.evertrail.gymcoach.llm.CoachEvidence
import com.evertrail.gymcoach.llm.CoachFix
import com.evertrail.gymcoach.llm.CoachReport
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.tracker.ExerciseCatalog
import com.evertrail.gymcoach.tracker.MultiFormatCsvImporter
import com.evertrail.gymcoach.trainer.Calibration
import com.evertrail.gymcoach.trainer.NotMeasuredItem
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.Rep
import com.evertrail.gymcoach.trainer.RepeatedMistake
import com.evertrail.gymcoach.trainer.ScoredItem
import com.evertrail.gymcoach.trainer.ScoredRep
import com.evertrail.gymcoach.trainer.SetSummary
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutResult
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.WorkoutRunOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class M0FoundationTest {

    @Test
    fun moduleRegistry_presetsTogglesAndJsonRoundTrip() {
        // Missing keys default to ON
        val empty = ModuleConfig()
        assertTrue(empty.isOn(AppModule.AI_COACH))
        assertEquals(ModulePreset.FULL_STUDIO, empty.activePreset())

        // Just Lifting preset turns off extras while keeping core effort + plates
        val minimal = ModuleConfig.fromPreset(ModulePreset.JUST_LIFTING)
        assertEquals(ModulePreset.JUST_LIFTING, minimal.activePreset())
        assertTrue(minimal.isOn(AppModule.EFFORT))
        assertTrue(minimal.isOn(AppModule.PLATES_WARMUPS))
        assertFalse(minimal.isOn(AppModule.AI_COACH))
        assertFalse(minimal.isOn(AppModule.BODY_METRICS))

        // Flipping one toggle switches preset to CUSTOM
        val custom = minimal.withToggle(AppModule.BODY_METRICS, true)
        assertEquals(ModulePreset.CUSTOM, custom.activePreset())

        // JSON round-trip preserves toggles identically
        val decoded = ModuleConfig.fromJson(custom.toJson())
        assertEquals(custom.activePreset(), decoded.activePreset())
        assertTrue(decoded.isOn(AppModule.BODY_METRICS))
        assertFalse(decoded.isOn(AppModule.CIRCUITS))
    }

    @Test
    fun unitConverter_handlesKgLbCmInAndFormatting() {
        val lb = UnitConverter.kgToDisplay(100.0, WeightUnit.LB)
        assertEquals(220.46, lb, 0.05)
        assertEquals(100.0, UnitConverter.displayToKg(lb, WeightUnit.LB), 0.05)
        assertEquals("100 kg", UnitConverter.formatWeight(100.0, WeightUnit.KG))
        assertEquals("220.5 lb", UnitConverter.formatWeight(100.0, WeightUnit.LB))
        assertEquals("62.5 kg", UnitConverter.formatWeight(62.5, WeightUnit.KG))

        val inches = UnitConverter.cmToDisplay(178.0, LengthUnit.IN)
        assertEquals(70.08, inches, 0.05)
        assertEquals(178.0, UnitConverter.displayToCm(inches, LengthUnit.IN), 0.05)
        assertEquals("178 cm", UnitConverter.formatLength(178.0, LengthUnit.CM))
        assertEquals(5.0, UnitConverter.defaultStep(WeightUnit.LB), 0.001)
    }

    @Test
    fun csvImporter_parsesRealDatesAndSortsChronologically() {
        val isoMs = MultiFormatCsvImporter.parseDateToEpochMs("2026-11-15")
        val strongMs = MultiFormatCsvImporter.parseDateToEpochMs("2026-12-01 14:30:00")
        val hevyMs = MultiFormatCsvImporter.parseDateToEpochMs("28 Nov 2026, 09:15")
        val slashMs = MultiFormatCsvImporter.parseDateToEpochMs("12/05/2026")
        assertNotNull(isoMs)
        assertNotNull(strongMs)
        assertNotNull(hevyMs)
        assertNotNull(slashMs)
        assertTrue(isoMs!! < hevyMs!!)
        assertTrue(hevyMs < strongMs!!)

        // Out-of-order CSV rows are sorted chronologically using actual timestamps
        val csv = """
            title,start_time,exercise_title,weight_kg,reps,rpe
            Push B,"05 Dec 2026, 18:00",Barbell Bench Press,85,8,8
            Legs A,"01 Dec 2026, 07:30",Barbell Back Squat,100,5,8
        """.trimIndent()
        val parsed = MultiFormatCsvImporter.parseCsv(csv, ExerciseCatalog.ALL)
        assertEquals("Hevy", parsed.formatDetected)
        assertEquals(2, parsed.sessions.size)
        val firstDate = Instant.ofEpochMilli(parsed.sessions[0].startedAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
        val secondDate = Instant.ofEpochMilli(parsed.sessions[1].startedAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals("2026-12-01", firstDate.toString())
        assertEquals("2026-12-05", secondDate.toString())
    }

    @Test
    fun formAnalysisMapper_roundTripsReportLlmAndBenchmark() {
        val emptyTrack = PoseTrack(VideoMeta("clip.mp4", 30.0, 720, 1280, 90), emptyArray(), emptyArray(), emptyArray(), BooleanArray(0))
        val rep = ScoredRep(
            rep = Rep(t0 = 10, tMid = 45, t1 = 80, start = "bottom", holdLo = 40, holdHi = 50, e0 = 10, e1 = 80),
            metrics = mapOf("depth_cm" to 62.5, "tempo_s" to 2.33),
            items = listOf(
                ScoredItem("depth", "Depth", "mid", 62.5, 0.9, true, 1.0, null),
                ScoredItem("torso", "Torso Lean", "mid", 42.0, 0.6, false, 1.0, "Keep chest proud")
            ),
            score = 81,
            topFix = "Keep chest proud",
            topItem = "torso"
        )
        val result = WorkoutResult(
            exercise = "squat",
            label = "Squat",
            view = "side",
            side = "left",
            calibration = Calibration(0.21, 100.0, 800.0, 178.0, 90, "height"),
            reps = listOf(rep),
            summary = SetSummary(
                score = 81,
                repeated = RepeatedMistake("torso", "Torso Lean", 1, 1, "Keep chest proud"),
                nReps = 1,
                bestRep = 1,
                worstRep = 1,
                fixFirst = "Keep chest proud",
                velocityLossPct = 22.4,
                scoreTrendDelta = -4
            ),
            warnings = listOf("Slight angle drift"),
            fps = 30.0,
            track = emptyTrack,
            notMeasured = listOf(NotMeasuredItem("back", "Rounded back", "2D camera")),
            angleMode = "3D",
            cameraYawErrorDeg = 8.5,
            profileUsed = true,
            sanitizedOutliers = 2,
            anatomyAdjustments = listOf("Femur ratio +3° lean allowance")
        )
        val bench = BenchmarkMetrics("MediaPipe Full", "CPU", 90, 720, 1280, 120, 900, 15, 1035)
        val llm = LlmCoachResponse(
            report = CoachReport(
                summary = "Solid squat rep",
                fixes = listOf(CoachFix("Torso", "Slight lean", "Chest up", "Tempo pause", listOf(CoachEvidence("torso", 42.0)))),
                goodNews = "Great depth",
                notMeasuredNote = "Rounded back not measured",
                safetyNote = "Stop if pain occurs."
            ),
            validationProblems = emptyList(),
            latencyMs = 450L,
            payloadBytes = 1800,
            usedFallback = false
        )
        val record = AnalyzedSetRecord(
            id = 42L,
            output = WorkoutRunOutput(bench, result, result.toJson().toString(), emptyList()),
            llmResp = llm,
            sourceLabel = "Video"
        )

        val entity = FormAnalysisMapper.toEntity(record, "CONTROLLED", "BALANCED", createdAtMs = 123456L)
        val restored = FormAnalysisMapper.toRecord(entity)
        assertNotNull(restored)
        assertEquals(42L, restored!!.id)
        assertEquals("Video", restored.sourceLabel)
        assertEquals(81, restored.output.result.summary.score)
        assertEquals(22.4, restored.output.result.summary.velocityLossPct!!, 0.05)
        assertEquals(-4, restored.output.result.summary.scoreTrendDelta)
        assertEquals("3D", restored.output.result.angleMode)
        assertEquals(8.5, restored.output.result.cameraYawErrorDeg!!, 0.05)
        assertEquals(1, restored.output.result.reps.size)
        assertEquals(62.5, restored.output.result.reps[0].metrics["depth_cm"]!!, 0.05)
        assertEquals("MediaPipe Full", restored.output.benchmark.backendLabel)
        assertEquals("Solid squat rep", restored.llmResp!!.report.summary)
        assertEquals(42.0, restored.llmResp!!.report.fixes[0].evidence[0].value!!, 0.01)
    }
}
