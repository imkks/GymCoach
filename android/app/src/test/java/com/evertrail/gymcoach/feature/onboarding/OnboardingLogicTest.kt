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
        assertEquals(OnboardingStep.WELCOME, OnboardingStep.first)
        assertEquals(8, OnboardingStep.total)
        assertEquals(1, OnboardingStep.WELCOME.number)
        assertEquals(8, OnboardingStep.CAMERA.number)
        assertNull(OnboardingStep.WELCOME.previous())
        assertNull(OnboardingStep.CAMERA.next())
        assertTrue(OnboardingStep.CAMERA.isLast)
        assertEquals(OnboardingStep.GOAL, OnboardingStep.WELCOME.next())
        assertEquals(OnboardingStep.ROUTINE, OnboardingStep.CAMERA.previous())
    }

    @Test
    fun choiceStepsRequireAPick() {
        val empty = OnboardingDraft()
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.WELCOME, empty))
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.GOAL, empty))
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.EXPERIENCE, empty))
        assertFalse(OnboardingLogic.canContinue(OnboardingStep.EQUIPMENT, empty))
        // Units always has a value; optional steps never block.
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.UNITS, empty))
        assertTrue(OnboardingLogic.canContinue(OnboardingStep.BODY, empty))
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
        assertNull(OnboardingLogic.advance(OnboardingStep.CAMERA, fullDraft))
        assertTrue(OnboardingLogic.isFinishStep(OnboardingStep.CAMERA, fullDraft))
        assertFalse(OnboardingLogic.isFinishStep(OnboardingStep.ROUTINE, fullDraft))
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
        // Skip-from-welcome: everything optional stays null, units default.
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
