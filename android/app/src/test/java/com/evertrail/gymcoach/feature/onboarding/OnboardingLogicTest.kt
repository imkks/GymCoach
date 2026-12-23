package com.evertrail.gymcoach.feature.onboarding

import com.evertrail.gymcoach.data.EquipmentAccess
import com.evertrail.gymcoach.data.ExperienceLevel
import com.evertrail.gymcoach.data.RoutineTemplates
import com.evertrail.gymcoach.data.TrainingGoal
import com.evertrail.gymcoach.data.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingLogicTest {

    private val fullDraft = OnboardingDraft(
        goal = TrainingGoal.MUSCLE,
        experience = ExperienceLevel.INTERMEDIATE,
        equipment = EquipmentAccess.FULL_GYM,
        units = UnitSystem.KG,
        bodyweightText = "80",
        heightText = "178",
        routineId = "template-push"
    )

    @Test
    fun stepOrderAndNavigation() {
        // 6 steps: welcome folded into GOAL's header, units into BODY.
        assertEquals(
            listOf(
                OnboardingStep.GOAL,
                OnboardingStep.EXPERIENCE,
                OnboardingStep.EQUIPMENT,
                OnboardingStep.BODY,
                OnboardingStep.ROUTINE,
                OnboardingStep.CAMERA
            ),
            OnboardingStep.entries.toList()
        )
        assertEquals(OnboardingStep.GOAL, OnboardingStep.first)
        assertEquals(6, OnboardingStep.total)
        assertEquals(1, OnboardingStep.GOAL.number)
        assertEquals(6, OnboardingStep.CAMERA.number)
        assertNull(OnboardingStep.GOAL.previous())
        assertNull(OnboardingStep.CAMERA.next())
        assertTrue(OnboardingStep.CAMERA.isLast)
        assertEquals(OnboardingStep.EXPERIENCE, OnboardingStep.GOAL.next())
        // No standalone units step between equipment and body any more.
        assertEquals(OnboardingStep.BODY, OnboardingStep.EQUIPMENT.next())
        assertEquals(OnboardingStep.EQUIPMENT, OnboardingStep.BODY.previous())
        assertEquals(OnboardingStep.ROUTINE, OnboardingStep.CAMERA.previous())
    }

    @Test
    fun backNavigationNeverTraps() {
        // Every step's next/previous round-trips.
        for (step in OnboardingStep.entries) {
            step.next()?.let { assertEquals(step, it.previous()) }
            step.previous()?.let { assertEquals(step, it.next()) }
        }
        // Walking forward with a valid draft visits each step exactly
        // once and ends at the finish step.
        val visited = mutableListOf<OnboardingStep>()
        var step: OnboardingStep? = OnboardingStep.first
        while (step != null) {
            visited += step
            if (OnboardingLogic.isFinishStep(step, fullDraft)) break
            step = OnboardingLogic.advance(step, fullDraft)
        }
        assertEquals(OnboardingStep.entries.toList(), visited)
        // Walking back from the last step reaches the first, then stops
        // (previous() == null is what disables Back there, not a trap).
        val walkedBack = mutableListOf<OnboardingStep>()
        var back: OnboardingStep? = OnboardingStep.CAMERA
        while (back != null) {
            walkedBack += back
            back = back.previous()
        }
        assertEquals(OnboardingStep.entries.reversed(), walkedBack)
        assertNull(OnboardingStep.first.previous())
    }

    @Test
    fun choiceStepsRequireAPick() {
        val empty = OnboardingDraft()
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.GOAL, empty))
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.EXPERIENCE, empty))
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.EQUIPMENT, empty))
        // Optional steps never block; the units toggle folded into BODY
        // always has a value, so it cannot block that step by itself.
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.BODY, empty))
        assertTrue(
            OnboardingLogic.canContinue(
                OnboardingStep.BODY,
                empty.copy(units = UnitSystem.LB)
            )
        )
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.ROUTINE, empty))
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.CAMERA, empty))

        assertTrue(OnboardingLogic.canContinue(OnboardingStep.GOAL, fullDraft))
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.EXPERIENCE, fullDraft))
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.EQUIPMENT, fullDraft))
    }

    @Test
    fun advanceStaysPutWhenInvalidAndFinishesOnLastStep() {
        val empty = OnboardingDraft()
        assertEquals(
            OnboardingStep.GOAL,
            OnboardingLogic.advance(OnboardingStep.GOAL, empty)
        )
        assertEquals(
            OnboardingStep.EXPERIENCE,
            OnboardingLogic.advance(OnboardingStep.GOAL, fullDraft)
        )
        // Merged body step: invalid non-blank input holds the step,
        // valid or blank input advances to the routine step.
        assertEquals(
            OnboardingStep.BODY,
            OnboardingLogic.advance(
                OnboardingStep.BODY,
                fullDraft.copy(bodyweightText = "900")
            )
        )
        assertEquals(
            OnboardingStep.ROUTINE,
            OnboardingLogic.advance(OnboardingStep.BODY, fullDraft)
        )
        assertEquals(
            OnboardingStep.ROUTINE,
            OnboardingLogic.advance(OnboardingStep.BODY, empty)
        )
        assertNull(OnboardingLogic.advance(OnboardingStep.CAMERA, fullDraft))
        assertTrue(OnboardingLogic.isFinishStep(OnboardingStep.CAMERA, fullDraft))
        // Finish is the camera step only, never an earlier Continue.
        for (step in OnboardingStep.entries.dropLast(1)) {
            assertFalse(
                "unexpected finish step: $step",
                OnboardingLogic.isFinishStep(step, fullDraft)
            )
        }
        // Camera priming is optional: finishing with no picks at all
        // (the skip-equivalent result) is still allowed from there.
        assertTrue(OnboardingLogic.isFinishStep(OnboardingStep.CAMERA, empty))
        assertNull(OnboardingLogic.advance(OnboardingStep.CAMERA, empty))
    }

    @Test
    fun switchingUnitsOnBodyStepConvertsEnteredValues() {
        val imperial = OnboardingLogic.withUnits(fullDraft, UnitSystem.LB)
        assertEquals(UnitSystem.LB, imperial.units)
        assertEquals("176.4", imperial.bodyweightText)
        assertEquals("70.1", imperial.heightText)
        // Same body, same persisted canonical values (within rounding).
        assertEquals(80.0, OnboardingLogic.parseBodyweightKg(imperial)!!, 0.1)
        assertEquals(178, OnboardingLogic.parseHeightCm(imperial))
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.BODY, imperial))
        val imperialResult = OnboardingLogic.toResult(imperial)
        assertEquals(UnitSystem.LB, imperialResult.units)
        assertEquals(80.0, imperialResult.bodyweightKg!!, 0.1)
        assertEquals(178, imperialResult.heightCm)

        // Toggling back restores the metric entry.
        val metricAgain = OnboardingLogic.withUnits(imperial, UnitSystem.KG)
        assertEquals("80", metricAgain.bodyweightText)
        assertEquals("178", metricAgain.heightText)
        assertEquals(80.0, OnboardingLogic.parseBodyweightKg(metricAgain)!!, 0.1)
        assertEquals(178, OnboardingLogic.parseHeightCm(metricAgain))

        // Blank stays blank (still skippable), same-unit is a no-op.
        val blank = OnboardingLogic.withUnits(OnboardingDraft(), UnitSystem.LB)
        assertEquals("", blank.bodyweightText)
        assertEquals("", blank.heightText)
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.BODY, blank))
        assertEquals(fullDraft, OnboardingLogic.withUnits(fullDraft, UnitSystem.KG))

        // Unparseable text is carried over and re-judged in the new
        // units: it blocks Continue until fixed or cleared.
        val garbage = OnboardingLogic.withUnits(
            fullDraft.copy(bodyweightText = "abc"),
            UnitSystem.LB
        )
        assertEquals("abc", garbage.bodyweightText)
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.BODY, garbage))
        assertTrue(
            OnboardingLogic.canContinue(
                OnboardingStep.BODY,
                garbage.copy(bodyweightText = "")
            )
        )
    }

    @Test
    fun bodyweightParsesMetricAndImperial() {
        assertEquals(
            80.0,
            OnboardingLogic.parseBodyweightKg(fullDraft)!!,
            0.001
        )
        assertEquals(
            80.5,
            OnboardingLogic.parseBodyweightKg(
                fullDraft.copy(bodyweightText = "80,5")
            )!!,
            0.001
        )
        val imperial = fullDraft.copy(units = UnitSystem.LB, bodyweightText = "176")
        assertEquals(79.83, OnboardingLogic.parseBodyweightKg(imperial)!!, 0.01)
    }

    @Test
    fun bodyweightRejectsBlankGarbageAndImplausible() {
        for (text in listOf("", "  ", "abc", "0", "-5", "10", "900")) {
            assertNull(
                "expected null for '$text'",
                OnboardingLogic.parseBodyweightKg(fullDraft.copy(bodyweightText = text))
            )
        }
        // Blank is "skipped", not an error; garbage/implausible is.
        assertNull(OnboardingLogic.bodyweightError(fullDraft.copy(bodyweightText = "")))
        assertTrue(
            OnboardingLogic.bodyweightError(fullDraft.copy(bodyweightText = "900")) != null
        )
        assertFalse(
            OnboardingLogic.canContinue(
                OnboardingStep.BODY,
                fullDraft.copy(bodyweightText = "900")
            )
        )
        assertTrue(
            OnboardingLogic.canContinue(
                OnboardingStep.BODY,
                fullDraft.copy(bodyweightText = "", heightText = "")
            )
        )
    }

    @Test
    fun heightParsesMetricAndImperial() {
        assertEquals(178, OnboardingLogic.parseHeightCm(fullDraft))
        val imperial = fullDraft.copy(units = UnitSystem.LB, heightText = "70")
        assertEquals(178, OnboardingLogic.parseHeightCm(imperial))
        for (text in listOf("", "abc", "0", "60", "300")) {
            assertNull(
                "expected null for '$text'",
                OnboardingLogic.parseHeightCm(fullDraft.copy(heightText = text))
            )
        }
        assertNull(OnboardingLogic.heightError(fullDraft.copy(heightText = "")))
        assertTrue(OnboardingLogic.heightError(fullDraft.copy(heightText = "300")) != null)
    }

    @Test
    fun recommendationFollowsExperienceEquipmentGoal() {
        assertEquals(
            "template-full-body",
            OnboardingLogic.recommendedRoutineId(
                fullDraft.copy(experience = ExperienceLevel.BEGINNER)
            )
        )
        assertEquals(
            "template-full-body",
            OnboardingLogic.recommendedRoutineId(
                fullDraft.copy(equipment = EquipmentAccess.BODYWEIGHT)
            )
        )
        assertEquals(
            "template-full-body",
            OnboardingLogic.recommendedRoutineId(
                fullDraft.copy(equipment = EquipmentAccess.DUMBBELLS)
            )
        )
        assertEquals(
            "template-upper",
            OnboardingLogic.recommendedRoutineId(
                fullDraft.copy(
                    goal = TrainingGoal.STRENGTH,
                    experience = ExperienceLevel.ADVANCED
                )
            )
        )
        assertEquals(
            "template-push",
            OnboardingLogic.recommendedRoutineId(fullDraft)
        )
        assertEquals(
            "template-full-body",
            OnboardingLogic.recommendedRoutineId(
                fullDraft.copy(goal = TrainingGoal.FAT_LOSS)
            )
        )
        // Every recommendation is a real seeded template.
        val ids = RoutineTemplates.all.map { it.id }.toSet()
        for (goal in TrainingGoal.entries) {
            for (experience in ExperienceLevel.entries) {
                for (equipment in EquipmentAccess.entries) {
                    val draft = OnboardingDraft(
                        goal = goal,
                        experience = experience,
                        equipment = equipment
                    )
                    assertTrue(OnboardingLogic.recommendedRoutineId(draft) in ids)
                }
            }
        }
    }

    @Test
    fun toResultCarriesPicksAndRoutineName() {
        val result = OnboardingLogic.toResult(fullDraft)
        assertEquals(TrainingGoal.MUSCLE, result.goal)
        assertEquals(ExperienceLevel.INTERMEDIATE, result.experience)
        assertEquals(EquipmentAccess.FULL_GYM, result.equipment)
        assertEquals(UnitSystem.KG, result.units)
        assertEquals(80.0, result.bodyweightKg!!, 0.001)
        assertEquals(178, result.heightCm)
        assertEquals("template-push", result.routineId)
        assertEquals("Push", result.routineName)
    }

    @Test
    fun toResultDropsInvalidOptionalsAndUnknownRoutine() {
        // Skip from the first step: everything optional stays null,
        // units keep their KG default — persisted fields unchanged.
        val skipped = OnboardingLogic.toResult(OnboardingDraft())
        assertNull(skipped.goal)
        assertNull(skipped.experience)
        assertNull(skipped.equipment)
        assertEquals(UnitSystem.KG, skipped.units)
        assertNull(skipped.bodyweightKg)
        assertNull(skipped.heightCm)
        assertNull(skipped.routineId)
        assertNull(skipped.routineName)

        val bogus = OnboardingLogic.toResult(
            fullDraft.copy(
                bodyweightText = "9999",
                heightText = "12",
                routineId = "template-does-not-exist"
            )
        )
        assertNull(bogus.bodyweightKg)
        assertNull(bogus.heightCm)
        assertNull(bogus.routineId)
        assertNull(bogus.routineName)
    }
}
