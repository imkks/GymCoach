package com.evertrail.gymcoach

import com.evertrail.gymcoach.llm.AdaptReason
import com.evertrail.gymcoach.llm.CoachConsentManifest
import com.evertrail.gymcoach.llm.CoachEvidence
import com.evertrail.gymcoach.llm.CoachFix
import com.evertrail.gymcoach.llm.CoachReport
import com.evertrail.gymcoach.llm.CoachValidator
import com.evertrail.gymcoach.llm.MidWorkoutAdaptEngine
import com.evertrail.gymcoach.llm.SessionCoachEngine
import com.evertrail.gymcoach.media.CloudflareMediaManager
import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.tracker.*
import com.evertrail.gymcoach.trainer.Exercises
import com.evertrail.gymcoach.trainer.TrainingStyle
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TrainingEnginesTest {

    @Test
    fun rpeE1rm_usesTableAndUnilateralSingleSide() {
        // 100 kg x 5 @ RPE 8 -> table pct = 0.811 -> ~123.3 kg
        val est = RpeE1rm.estimate1Rm(weightKg = 100.0, reps = 5, rpe = 8.0)
        assertNotNull(est)
        assertEquals(123.3, est!!, 0.2)

        // Fallback to Epley when RPE/RIR omitted
        val epley = RpeE1rm.estimate1Rm(weightKg = 100.0, reps = 10)
        assertEquals(133.3, epley!!, 0.2)

        // Unilateral uses weaker side (min of L=8, R=6 -> 6 reps)
        val uni = RpeE1rm.estimate1Rm(weightKg = 20.0, reps = 14, isUnilateral = true, leftReps = 8, rightReps = 6)
        assertEquals(RpeE1rm.epley(20.0, 6)!!, uni!!, 0.1)
    }

    @Test
    fun velocityRir_estimatesBandsAndFlagsDiscrepancy() {
        assertEquals(4.0, VelocityRirEstimator.estimateRir(6.0, TrainingStyle.BALANCED), 0.01)
        assertEquals(2.0, VelocityRirEstimator.estimateRir(22.0, TrainingStyle.BALANCED), 0.01)
        assertEquals(0.0, VelocityRirEstimator.estimateRir(40.0, TrainingStyle.BALANCED), 0.01)
        val note = VelocityRirEstimator.discrepancyNote(loggedRir = 4.0, velocityLossPct = 36.0)
        assertNotNull(note)
        assertNull(VelocityRirEstimator.discrepancyNote(loggedRir = 2.0, velocityLossPct = 22.0))
    }

    @Test
    fun plateSolver_dpBeatsGreedyOnOddInventoryAndAddStepRespectsGrid() {
        // Target 50 kg on 20 kg bar -> 15 kg per side.
        // Inventory per side: 1x12, 1x10, 1x5, 1x3 -> greedy picks 12+3 (2 plates) or 12+2...
        // Test classic DP case: per side target = 12 kg, plates per side = [10, 6, 6]
        // Greedy picks 10 (rem 2, stuck at 10); DP picks 6+6 = 12 exact!
        val oddInv = mapOf(10.0 to 2, 6.0 to 4)
        val sol = PlateSolver.solve(targetWeightKg = 44.0, barWeightKg = 20.0, inventory = oddInv)
        assertTrue(sol.exact)
        assertTrue(sol.usedDp)
        assertEquals(listOf(6.0, 6.0), sol.platesPerSide)
        assertEquals(44.0, sol.achievedTotalKg, 0.01)

        // addStep on-grid vs off-grid
        assertEquals(62.5, PlateSolver.addStep(60.0, 2.5, 2.5), 0.001)
        assertEquals(407.0, PlateSolver.addStep(397.0, 10.0, 10.0), 0.001)
    }

    @Test
    fun warmupRamp_snapsDownDedupsAndReramps() {
        val place = GymPlace.COMMERCIAL_DEFAULT
        val ramp = WarmupRampEngine.buildRamp(100.0, isCompound = true, equipment = EquipmentKind.BARBELL, place = place)
        assertTrue(ramp.isNotEmpty())
        assertTrue(ramp.first().isBareBar)
        assertTrue(ramp.all { it.weightKg < 100.0 })
        // Distinct weights
        assertEquals(ramp.size, ramp.map { it.weightKg }.distinct().size)

        // Reramp preserves bare bar and updates % rungs
        val sets = ramp.mapIndexed { i, r ->
            WorkoutSet("w$i", i, SetType.WARMUP, r.weightKg, r.reps, warmupPct = r.pct, isBareBar = r.isBareBar)
        }
        val reramped = WarmupRampEngine.rerampWarmups(sets, 140.0, EquipmentKind.BARBELL, place)
        assertEquals(20.0, reramped.first().weightKg, 0.01)
        assertTrue(reramped.last().weightKg > ramp.last().weightKg)
    }

    @Test
    fun formGatedProgression_advancesHoldsReducesAndIgnoresDeloadAndExtras() {
        val bench = ExerciseCatalog.findById("bb_bench_press")!!
        val place = GymPlace.COMMERCIAL_DEFAULT
        val cfg = WorkoutExercise(
            id = "e1", exerciseId = "bb_bench_press", orderIndex = 0,
            targetSets = 3, targetRepMin = 6, targetRepMax = 8, targetRir = 2.0,
            progressionPolicy = ProgressionPolicy.FORM_GATED
        )

        fun sessionWith(score: Int, reps: Int, deload: Boolean = false, extraFailSet: Boolean = false): WorkoutSession {
            val sets = mutableListOf(
                WorkoutSet("s1", 0, weightKg = 80.0, reps = reps, completed = true, linkedForm = LinkedFormMetrics(1, score, reps)),
                WorkoutSet("s2", 1, weightKg = 80.0, reps = reps, completed = true, linkedForm = LinkedFormMetrics(2, score, reps)),
                WorkoutSet("s3", 2, weightKg = 80.0, reps = reps, completed = true, linkedForm = LinkedFormMetrics(3, score, reps))
            )
            if (extraFailSet) sets.add(WorkoutSet("s4", 3, setType = SetType.DROP, weightKg = 60.0, reps = 3, completed = true))
            return WorkoutSession("sess", name = "Push", startedAtMs = 1000L, isDeload = deload, noProg = deload, exercises = listOf(cfg.copy(sets = sets)))
        }

        // Clean hit + extra short drop set still advances
        val adv = FormGatedProgressionEngine.recommendNext(bench, cfg, listOf(sessionWith(88, 8, extraFailSet = true)), place)
        assertEquals(ProgressionAction.ADD_WEIGHT, adv.action)
        assertEquals(82.5, adv.nextWeightKg!!, 0.01)

        // Form 72 holds load
        val hold = FormGatedProgressionEngine.recommendNext(bench, cfg, listOf(sessionWith(72, 8)), place)
        assertEquals(ProgressionAction.HOLD_FORM, hold.action)
        assertEquals(80.0, hold.nextWeightKg!!, 0.01)

        // Form 55 reduces load by 5%
        val drop = FormGatedProgressionEngine.recommendNext(bench, cfg, listOf(sessionWith(55, 8)), place)
        assertEquals(ProgressionAction.REDUCE_FORM, drop.action)
        assertTrue(drop.nextWeightKg!! < 80.0)

        // Deload session is ignored
        val afterDeload = FormGatedProgressionEngine.recommendNext(
            bench, cfg, listOf(sessionWith(90, 8), sessionWith(50, 4, deload = true)), place
        )
        assertEquals(ProgressionAction.ADD_WEIGHT, afterDeload.action)
    }

    @Test
    fun muscleFatigue_decaysWithHalfLifeAndTriggersFormDeload() {
        val now = 1_000_000_000_000L
        val sixHoursAgo = now - 6 * 3_600_000L
        val fiveDaysAgo = now - 5 * 86_400_000L
        val heavySquat = WorkoutSession(
            id = "sq1", name = "Legs", startedAtMs = sixHoursAgo,
            exercises = listOf(
                WorkoutExercise(
                    id = "ex1", exerciseId = "bb_back_squat", orderIndex = 0,
                    sets = (0 until 6).map {
                        WorkoutSet("s$it", it, weightKg = 100.0, reps = 8, rir = 1.0, completed = true,
                            linkedForm = LinkedFormMetrics(it.toLong(), 70, 8, velocityLossPct = 35.0, scoreTrendDelta = -12))
                    }
                )
            )
        )
        val recNow = MuscleFatigueEngine.computeRecovery(listOf(heavySquat), ExerciseCatalog.ALL, now)
        val oldSq = heavySquat.copy(id = "sqOld", startedAtMs = fiveDaysAgo)
        val recLater = MuscleFatigueEngine.computeRecovery(listOf(oldSq), ExerciseCatalog.ALL, now)
        assertTrue(recNow.byMuscle[MuscleGroup.QUADS]!!.fatigueScore > recLater.byMuscle[MuscleGroup.QUADS]!!.fatigueScore)

        // 2 recent sessions with scoreTrendDelta <= -8 trigger reactive auto-deload
        val s2 = heavySquat.copy(id = "sq2", startedAtMs = now - 2 * 86_400_000L)
        val deload = MuscleFatigueEngine.evaluateDeload(listOf(heavySquat, s2), now)
        assertTrue(deload.shouldDeload)
    }

    @Test
    fun structuralBalance_adjustsForBodyProfileFemurToTorso() {
        val sess = WorkoutSession(
            id = "sb1", name = "Full", startedAtMs = 1000L, bodyweightKg = 80.0,
            exercises = listOf(
                WorkoutExercise("a", "bb_back_squat", 0, sets = listOf(WorkoutSet("1", 0, weightKg = 100.0, reps = 5, completed = true))),
                WorkoutExercise("b", "bb_deadlift", 1, sets = listOf(WorkoutSet("2", 0, weightKg = 140.0, reps = 5, completed = true)))
            )
        )
        val longFemur = BodyProfile(185.0, 10.0, 50.0, 32.0, 27.0, 48.0, 44.0, 42.0, "full") // thigh/torso = 0.96
        val noProf = StructuralBalanceEngine.evaluate(listOf(sess), ExerciseCatalog.ALL, null).first()
        val withProf = StructuralBalanceEngine.evaluate(listOf(sess), ExerciseCatalog.ALL, longFemur).first()
        assertTrue(withProf.idealMax < noProf.idealMax)
    }

    @Test
    fun midWorkoutAdapt_enforcesImmutabilityAndStaleDetection() {
        val place = GymPlace.COMMERCIAL_DEFAULT
        val sess = WorkoutSession(
            id = "m1", name = "Push", startedAtMs = 1000L,
            exercises = listOf(
                WorkoutExercise("done_ex", "bb_bench_press", 0, sets = listOf(WorkoutSet("s1", 0, weightKg = 80.0, reps = 8, completed = true))),
                WorkoutExercise("open_ex", "bb_ohp", 1, sets = listOf(
                    WorkoutSet("s2", 0, weightKg = 50.0, reps = 8, completed = false),
                    WorkoutSet("s3", 1, weightKg = 50.0, reps = 8, completed = false)
                ))
            )
        )
        // Attempt to mutate completed entry 0 -> rejected
        val badJson = JSONObject().apply {
            put("summary", "Drop bench")
            put("changes", JSONArray().put(JSONObject().apply {
                put("type", "weight"); put("entry", 0); put("exId", "bb_bench_press"); put("pct", -10); put("why", "test")
            }))
        }
        assertFalse(MidWorkoutAdaptEngine.validateAdapt(badJson, sess, ExerciseCatalog.ALL, place).ok)

        // Valid drop on entry 1
        val goodJson = JSONObject().apply {
            put("summary", "Lighten OHP")
            put("changes", JSONArray().put(JSONObject().apply {
                put("type", "weight"); put("entry", 1); put("exId", "bb_ohp"); put("pct", -10); put("why", "form dropped")
            }))
        }
        val res = MidWorkoutAdaptEngine.validateAdapt(goodJson, sess, ExerciseCatalog.ALL, place)
        assertTrue(res.ok)
        val proposal = res.proposal!!

        // Apply cleanly leaves completed bench untouched and lowers OHP to 45 kg
        val adapted = MidWorkoutAdaptEngine.applyAdapt(sess, proposal, setOf("a0"), place, ExerciseCatalog.ALL)
        assertEquals(80.0, adapted.exercises[0].sets[0].weightKg, 0.01)
        assertEquals(45.0, adapted.exercises[1].sets[0].weightKg, 0.01)

        // Stale detection if user completes a set while waiting
        val progressed = sess.copy(exercises = listOf(sess.exercises[0], sess.exercises[1].copy(
            sets = listOf(sess.exercises[1].sets[0].copy(completed = true), sess.exercises[1].sets[1])
        )))
        val checked = MidWorkoutAdaptEngine.markAdaptStale(proposal, progressed)
        assertTrue(checked.changes.first().stale)
    }

    @Test
    fun coachValidator_whitelistsVelocityLossScoreTrendAndYaw() {
        val json = JSONObject().apply {
            put("camera_yaw_error_deg", 12.5)
            put("set", JSONObject().apply {
                put("score", 82)
                put("n_reps", 6)
                put("velocity_loss_pct", 24.3)
                put("score_trend_delta", -6)
            })
            put("reps", JSONArray())
        }
        val report = CoachReport(
            summary = "Solid set",
            fixes = listOf(
                CoachFix(
                    title = "Fatigue",
                    why = "Velocity dropped",
                    cue = "Stay tight",
                    drill = "Pause",
                    evidence = listOf(
                        CoachEvidence("velocity_loss_pct", 24.3),
                        CoachEvidence("score_trend_delta", -6.0),
                        CoachEvidence("camera_yaw_error_deg", 12.5)
                    )
                )
            ),
            goodNews = "Clean start",
            notMeasuredNote = "",
            safetyNote = "Stop if anything hurts."
        )
        assertTrue(CoachValidator.validate(report, json).isEmpty())
    }

    @Test
    fun fuzzyMatcherCsvImporterAndOfflinePlanBridge_workEndToEnd() {
        assertEquals("bb_ohp", ExerciseFuzzyMatcher.match("ohp", ExerciseCatalog.ALL)?.id)
        assertEquals("bb_rdl", ExerciseFuzzyMatcher.match("barbell rdl", ExerciseCatalog.ALL)?.id)
        assertEquals("db_bicep_curl", ExerciseFuzzyMatcher.match("db curl", ExerciseCatalog.ALL)?.id)

        val csv = """
            Date,Workout Name,Exercise Name,Weight,Reps,RPE
            2026-12-01,Push Day,Bench Press,80,8,8
            2026-12-01,Push Day,OHP,50,10,8.5
        """.trimIndent()
        val imp = MultiFormatCsvImporter.parseCsv(csv, ExerciseCatalog.ALL)
        assertEquals("Strong", imp.formatDetected)
        assertEquals(1, imp.sessions.size)
        assertEquals(2, imp.importedSets)
        assertTrue(imp.unmatchedNames.isEmpty())

        val pasted = """
            Routine: Express Upper
            - Barbell Bench Press | 3x6-10
            - RDL | 3x8-12
            - Pullup | 3x8-10
        """.trimIndent()
        val parsed = OfflinePlanBridge.parsePastedPlan(pasted, ExerciseCatalog.ALL)
        assertNotNull(parsed.routine)
        assertEquals(3, parsed.matchedCount)
        assertEquals("Express Upper", parsed.routine!!.name)
    }

    @Test
    fun cloudflareMediaManager_resolvesUrlsAndParsesBothCatalogFormats() {
        val cfg = CloudflareMediaConfig()
        assertEquals("https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev", cfg.baseUrl)
        val squat = ExerciseCatalog.findById("bb_back_squat")!!.copy(videoPath = "media/clip/0001.mp4")
        assertEquals("https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev/media/bb_back_squat.webp", CloudflareMediaManager.resolveMediaUrl(squat, cfg))
        assertEquals("https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev/media/clip/0001.mp4", CloudflareMediaManager.resolveVideoUrl(squat, cfg))
        assertEquals("https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev/catalog.json", CloudflareMediaManager.resolveCatalogUrl(cfg))

        // Absolute URL overrides baseUrl
        val absDef = squat.copy(mediaPath = "https://cdn.other.com/squat.gif")
        assertEquals("https://cdn.other.com/squat.gif", CloudflareMediaManager.resolveMediaUrl(absDef, cfg))

        // free-exercise-db JSON shape
        val freeDb = """
            [
              {
                "id": "Barbell_Curl",
                "name": "Barbell Curl",
                "equipment": "barbell",
                "mechanic": "isolation",
                "primaryMuscles": ["biceps"],
                "secondaryMuscles": ["forearms"],
                "instructions": ["Keep elbows pinned."],
                "images": ["Barbell_Curl/0.jpg"]
              }
            ]
        """.trimIndent()
        val parsedFree = CloudflareMediaManager.parseRemoteCatalogJson(freeDb)
        assertEquals(1, parsedFree.size)
        assertEquals(MuscleGroup.BICEPS, parsedFree[0].primaryMuscle)
        assertEquals(EquipmentKind.BARBELL, parsedFree[0].equipment)
        assertFalse(parsedFree[0].isCompound)
        assertEquals("media/Barbell_Curl/0.jpg", parsedFree[0].mediaPath)

        // GymCoach catalog.json shape
        val gcJson = JSONObject().put("exercises", JSONArray().put(squat.toJson())).toString()
        val parsedGc = CloudflareMediaManager.parseRemoteCatalogJson(gcJson)
        assertEquals(1, parsedGc.size)
        assertEquals("bb_back_squat", parsedGc[0].id)
    }

    @Test
    fun expandedPresetsAndSessionCoachAndTrackerV2RoundTrip() {
        // All 16 biomechanics presets present and style/profile adjustable
        assertEquals(16, Exercises.PRESETS.size)
        for (key in listOf("bench", "rdl", "hip_thrust", "lat_pulldown", "tricep_pushdown", "calf_raise")) {
            assertTrue("Missing preset: $key", key in Exercises.PRESETS)
        }
        val styled = Exercises.applyTrainingStyle(Exercises.PRESETS, TrainingStyle.CONTROLLED)
        assertEquals(16, styled.size)

        // Offline debrief, weekly review, and consent manifest
        val sess = WorkoutSession(
            id = "d1", name = "Upper", startedAtMs = System.currentTimeMillis() - 1800_000L,
            finishedAtMs = System.currentTimeMillis(), sleepScore = 4, energyScore = 5,
            exercises = listOf(WorkoutExercise("e", "bb_bench_press", 0, sets = listOf(
                WorkoutSet("s", 0, weightKg = 80.0, reps = 8, completed = true, linkedForm = LinkedFormMetrics(1, 86, 8))
            )))
        )
        val debrief = SessionCoachEngine.offlineDebrief(sess, ExerciseCatalog.ALL)
        assertTrue(debrief.usedOffline)
        assertTrue(debrief.score >= 8)
        assertTrue(SessionCoachEngine.formatShareableRecap(sess, ExerciseCatalog.ALL).contains("Barbell Bench Press"))
        assertTrue(CoachConsentManifest.CATEGORIES.any { !it.sent && it.id == "raw_media" })

        val rec = MuscleFatigueEngine.computeRecovery(listOf(sess), ExerciseCatalog.ALL)
        val weekly = SessionCoachEngine.offlineWeeklyReview(listOf(sess), rec, MuscleFatigueEngine.evaluateDeload(listOf(sess)), ExerciseCatalog.ALL)
        assertTrue(weekly.summary.isNotBlank())

        // TrackerState v2 JSON round-trip preserves Cloudflare config, LLM config, alarm mode, and sticky notes
        val st = TrackerState(
            history = listOf(sess),
            exerciseNotes = mapOf("bb_bench_press" to "Pin 4, belt on top set"),
            restAlarmMode = RestAlarmMode.VIBRATE,
            mediaConfig = CloudflareMediaConfig(baseUrl = "https://r2.example.com", cacheCapMb = 250),
            llmConfig = LlmProviderConfig.OPENROUTER,
            remoteCatalog = listOf(ExerciseDef("remote_1", "Cable Y-Raise", MuscleGroup.SIDE_DELTS, equipment = EquipmentKind.CABLE, mediaPath = "media/y_raise.webp"))
        )
        val decoded = TrackerState.fromJson(st.toJson())
        assertEquals(RestAlarmMode.VIBRATE, decoded.restAlarmMode)
        assertEquals("https://r2.example.com", decoded.mediaConfig.baseUrl)
        assertEquals("OpenRouter", decoded.llmConfig.providerName)
        assertEquals("Pin 4, belt on top set", decoded.exerciseNotes["bb_bench_press"])
        assertTrue(decoded.fullCatalog().any { it.id == "remote_1" })
    }
}
