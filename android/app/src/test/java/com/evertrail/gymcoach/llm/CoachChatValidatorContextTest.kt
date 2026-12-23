package com.evertrail.gymcoach.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachChatValidatorContextTest {

    // --- Numeric-claim detection ------------------------------------------

    @Test
    fun claimsPresentInContextPass() {
        val context = "[Data] Most recent form check: Squat, score 85/100. " +
            "User asked about 100 kg for 5 reps."
        val reply = "Your 85/100 squat at 100 kg for 5 reps looked solid."
        assertEquals(
            emptyList<String>(),
            CoachValidator.unverifiedNumericClaims(reply, context)
        )
    }

    @Test
    fun inventedNumbersAreFlagged() {
        val context = "[Data] Logged workouts: 12. Score 85/100."
        val reply = "Add 20 kg and aim for 14 reps; you're at 92% of " +
            "your potential, score of 78 soon."
        val claims = CoachValidator.unverifiedNumericClaims(reply, context)
        assertTrue(claims.any { it.contains("20") && it.contains("kg") })
        assertTrue(claims.any { it.contains("14") && it.contains("reps") })
        assertTrue(claims.any { it.contains("92") })
        assertTrue(claims.any { it.contains("78") })
    }

    @Test
    fun genericAdviceNumbersFlaggedAsUnverified() {
        // Intended: programming guidance is not a measurement of the user.
        val claims = CoachValidator.unverifiedNumericClaims(
            "Try 3 sets of 10 reps at 60% effort.",
            contextSent = "How should I train?"
        )
        assertTrue(claims.any { it.contains("10") })
        assertTrue(claims.any { it.contains("60") })
    }

    @Test
    fun noNumbersNoClaimsAndDuplicatesCollapse() {
        assertEquals(
            emptyList<String>(),
            CoachValidator.unverifiedNumericClaims("Brace, then descend slowly.", "")
        )
        val claims = CoachValidator.unverifiedNumericClaims(
            "Add 20 kg. Really, 20 kg more.", ""
        )
        assertEquals(1, claims.size)
    }

    @Test
    fun closeValuesWithinTolerancePass() {
        // Same tolerance as structured-evidence validation (3% + 0.05).
        assertEquals(
            emptyList<String>(),
            CoachValidator.unverifiedNumericClaims(
                "About 102 kg total.", "logged 100"
            )
        )
    }

    // --- Context / offline summary ----------------------------------------

    @Test
    fun contextMessageOnlyFromRealFacts() {
        assertNull(buildCoachContextMessage(CoachChatFacts()))
        val msg = buildCoachContextMessage(
            CoachChatFacts(
                loggedWorkoutCount = 12,
                formCheckCount = 4,
                lastFormExerciseLabel = "Squat",
                lastFormScore = 85,
                lastFormFixFirst = "Knees out",
                goalLabel = "strength",
                unitsLabel = "kg"
            )
        )!!
        assertTrue(msg.contains("Logged workouts in the app: 12"))
        assertTrue(msg.contains("Squat, score 85/100"))
        assertTrue(msg.contains("Knees out"))
        assertTrue(msg.contains("do not invent"))
    }

    @Test
    fun offlineSummaryIsDeterministicAndHonest() {
        assertTrue(
            buildOfflineCoachSummary(CoachChatFacts())
                .contains("No form checks yet")
        )
        val s = buildOfflineCoachSummary(
            CoachChatFacts(
                formCheckCount = 4,
                lastFormExerciseLabel = "Squat",
                lastFormScore = 85,
                lastFormFixFirst = "Knees out"
            )
        )
        assertTrue(s.contains("Last form check: Squat, score 85/100"))
        assertTrue(s.contains("Fix first: Knees out"))
    }
}
