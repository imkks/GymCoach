package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.domain.Calculators.ActivityLevel
import com.evertrail.gymcoach.domain.Calculators.Confidence
import com.evertrail.gymcoach.domain.Calculators.Experience
import com.evertrail.gymcoach.domain.Calculators.Goal
import com.evertrail.gymcoach.domain.Calculators.Sex
import com.evertrail.gymcoach.domain.Calculators.WarmupSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorsTest {

    // ---- estimateOneRepMax ----

    @Test
    fun oneRepMaxKnownValues() {
        // 100x5: Epley 100*(1+5/30)=116.67, Brzycki 100*36/32=112.5.
        val estimate = Calculators.estimateOneRepMax(100.0, 5)!!
        assertEquals(116.667, estimate.epleyKg, 0.001)
        assertEquals(112.5, estimate.brzyckiKg, 1e-9)
        assertEquals(114.583, estimate.averageKg, 0.001)
        assertEquals(Confidence.HIGH, estimate.confidence)
    }

    @Test
    fun oneRepMaxFormulasAgreeAtTenReps() {
        // 80x10: Epley 80*(4/3)=106.67, Brzycki 80*36/27=106.67.
        val estimate = Calculators.estimateOneRepMax(80.0, 10)!!
        assertEquals(106.667, estimate.epleyKg, 0.001)
        assertEquals(106.667, estimate.brzyckiKg, 0.001)
        assertEquals(106.667, estimate.averageKg, 0.001)
    }

    @Test
    fun oneRepMaxSingleRepIsTheWeight() {
        val estimate = Calculators.estimateOneRepMax(142.5, 1)!!
        assertEquals(142.5, estimate.epleyKg, 1e-9)
        assertEquals(142.5, estimate.brzyckiKg, 1e-9)
        assertEquals(142.5, estimate.averageKg, 1e-9)
        assertEquals(Confidence.HIGH, estimate.confidence)
    }

    @Test
    fun oneRepMaxAverageLiesBetweenFormulas() {
        for (reps in 2..30) {
            val estimate = Calculators.estimateOneRepMax(60.0, reps)!!
            val low = minOf(estimate.epleyKg, estimate.brzyckiKg)
            val high = maxOf(estimate.epleyKg, estimate.brzyckiKg)
            assertTrue(estimate.averageKg in low..high)
            assertTrue(estimate.averageKg > 60.0)
        }
    }

    @Test
    fun oneRepMaxConfidenceBands() {
        assertEquals(Confidence.HIGH, Calculators.estimateOneRepMax(100.0, 5)!!.confidence)
        assertEquals(Confidence.MEDIUM, Calculators.estimateOneRepMax(100.0, 6)!!.confidence)
        assertEquals(Confidence.MEDIUM, Calculators.estimateOneRepMax(100.0, 10)!!.confidence)
        assertEquals(Confidence.LOW, Calculators.estimateOneRepMax(100.0, 11)!!.confidence)
        assertEquals(Confidence.LOW, Calculators.estimateOneRepMax(100.0, 30)!!.confidence)
    }

    @Test
    fun oneRepMaxRejectsInvalidInput() {
        assertNull(Calculators.estimateOneRepMax(0.0, 5))
        assertNull(Calculators.estimateOneRepMax(-100.0, 5))
        assertNull(Calculators.estimateOneRepMax(Double.NaN, 5))
        assertNull(Calculators.estimateOneRepMax(Double.POSITIVE_INFINITY, 5))
        assertNull(Calculators.estimateOneRepMax(100.0, 0))
        assertNull(Calculators.estimateOneRepMax(100.0, -3))
        assertNull(Calculators.estimateOneRepMax(100.0, 31))
        assertNull(Calculators.estimateOneRepMax(100.0, 37))
    }

    // ---- percentTable ----

    @Test
    fun percentTableRowsAndValues() {
        val rows = Calculators.percentTable(120.0)
        assertEquals(
            listOf(100, 95, 90, 85, 80, 75, 70, 65, 60, 55, 50),
            rows.map { it.percent }
        )
        assertEquals(120.0, rows.first().weightKg, 1e-9)
        assertEquals(114.0, rows[1].weightKg, 1e-9)
        assertEquals(60.0, rows.last().weightKg, 1e-9)
    }

    @Test
    fun percentTableIsStrictlyDecreasing() {
        val weights = Calculators.percentTable(87.5).map { it.weightKg }
        assertTrue(weights.zipWithNext().all { (a, b) -> a > b })
    }

    @Test
    fun percentTableEmptyForInvalidOneRepMax() {
        assertTrue(Calculators.percentTable(0.0).isEmpty())
        assertTrue(Calculators.percentTable(-120.0).isEmpty())
        assertTrue(Calculators.percentTable(Double.NaN).isEmpty())
    }

    // ---- repMaxTable ----

    @Test
    fun repMaxTableRowsAndValues() {
        val rows = Calculators.repMaxTable(120.0)
        assertEquals((1..12).toList(), rows.map { it.reps })
        // 1-rep row is the 1RM exactly; others invert Epley.
        assertEquals(120.0, rows[0].weightKg, 1e-9)
        assertEquals(102.857, rows[4].weightKg, 0.001) // 120/(1+5/30)
        assertEquals(85.714, rows[11].weightKg, 0.001) // 120/(1+12/30)
    }

    @Test
    fun repMaxTableIsStrictlyDecreasing() {
        val weights = Calculators.repMaxTable(200.0).map { it.weightKg }
        assertTrue(weights.zipWithNext().all { (a, b) -> a > b })
        assertTrue(weights.all { it <= 200.0 })
    }

    @Test
    fun repMaxTableEmptyForInvalidOneRepMax() {
        assertTrue(Calculators.repMaxTable(0.0).isEmpty())
        assertTrue(Calculators.repMaxTable(-120.0).isEmpty())
        assertTrue(Calculators.repMaxTable(Double.NaN).isEmpty())
    }

    // ---- plateLoading ----

    @Test
    fun plateLoadingExactTargets() {
        val hundred = Calculators.plateLoading(100.0)
        assertEquals(listOf(25.0, 15.0), hundred.perSideKg)
        assertEquals(100.0, hundred.achievedKg, 1e-9)
        assertEquals(0.0, hundred.remainderKg, 1e-9)

        val fractional = Calculators.plateLoading(102.5)
        assertEquals(listOf(25.0, 15.0, 1.25), fractional.perSideKg)
        assertEquals(102.5, fractional.achievedKg, 1e-9)
        assertEquals(0.0, fractional.remainderKg, 1e-9)

        // Unlimited pairs: 220 kg is four 25s per side.
        assertEquals(
            listOf(25.0, 25.0, 25.0, 25.0),
            Calculators.plateLoading(220.0).perSideKg
        )
    }

    @Test
    fun plateLoadingReportsRemainderWhenUnmakeable() {
        // 61 kg needs 20.5/side; smallest plate is 1.25, so 60 is loaded.
        val loading = Calculators.plateLoading(61.0)
        assertEquals(listOf(20.0), loading.perSideKg)
        assertEquals(60.0, loading.achievedKg, 1e-9)
        assertEquals(1.0, loading.remainderKg, 1e-9)
        assertTrue(loading.achievedKg < 61.0)
    }

    @Test
    fun plateLoadingAtAndBelowBar() {
        val atBar = Calculators.plateLoading(20.0)
        assertEquals(emptyList<Double>(), atBar.perSideKg)
        assertEquals(20.0, atBar.achievedKg, 1e-9)
        assertEquals(0.0, atBar.remainderKg, 1e-9)

        val belowBar = Calculators.plateLoading(15.0)
        assertEquals(emptyList<Double>(), belowBar.perSideKg)
        assertEquals(20.0, belowBar.achievedKg, 1e-9)
        assertEquals(-5.0, belowBar.remainderKg, 1e-9)
    }

    @Test
    fun plateLoadingCustomBarAndPlates() {
        val lightBar = Calculators.plateLoading(55.0, barKg = 15.0)
        assertEquals(listOf(20.0), lightBar.perSideKg)
        assertEquals(55.0, lightBar.achievedKg, 1e-9)

        val limited = Calculators.plateLoading(
            60.0,
            availablePlatesKg = listOf(10.0, 5.0)
        )
        assertEquals(listOf(10.0, 10.0), limited.perSideKg)
        assertEquals(60.0, limited.achievedKg, 1e-9)
    }

    @Test
    fun plateLoadingIgnoresUnsortedDuplicateAndInvalidPlates() {
        val loading = Calculators.plateLoading(
            100.0,
            availablePlatesKg = listOf(2.5, 25.0, 25.0, -10.0, 0.0, Double.NaN, 15.0)
        )
        assertEquals(listOf(25.0, 15.0), loading.perSideKg)
        assertEquals(100.0, loading.achievedKg, 1e-9)
    }

    @Test
    fun plateLoadingWithNoPlatesLeavesWholeRemainder() {
        val loading = Calculators.plateLoading(100.0, availablePlatesKg = emptyList())
        assertEquals(emptyList<Double>(), loading.perSideKg)
        assertEquals(20.0, loading.achievedKg, 1e-9)
        assertEquals(80.0, loading.remainderKg, 1e-9)
    }

    // ---- warmupSets ----

    @Test
    fun warmupSetsForHundredKilos() {
        assertEquals(
            listOf(
                WarmupSet(20, 20.0, 8),
                WarmupSet(40, 40.0, 5),
                WarmupSet(60, 60.0, 3),
                WarmupSet(80, 80.0, 2),
                WarmupSet(90, 90.0, 1)
            ),
            Calculators.warmupSets(100.0)
        )
    }

    @Test
    fun warmupSetsRoundToNearestTwoPointFive() {
        // 60 kg: 40%=24->25, 60%=36->35, 80%=48->47.5, 90%=54->55.
        assertEquals(
            listOf(
                WarmupSet(33, 20.0, 8),
                WarmupSet(40, 25.0, 5),
                WarmupSet(60, 35.0, 3),
                WarmupSet(80, 47.5, 2),
                WarmupSet(90, 55.0, 1)
            ),
            Calculators.warmupSets(60.0)
        )
    }

    @Test
    fun warmupSetsSkipBelowBarAndDuplicates() {
        // 40 kg: 40% rounds to 15 (below the bar) and is skipped.
        assertEquals(
            listOf(
                WarmupSet(50, 20.0, 8),
                WarmupSet(60, 25.0, 3),
                WarmupSet(80, 32.5, 2),
                WarmupSet(90, 35.0, 1)
            ),
            Calculators.warmupSets(40.0)
        )
        // 25 kg: 80% is exactly the bar (duplicate), only 90% survives.
        assertEquals(
            listOf(
                WarmupSet(80, 20.0, 8),
                WarmupSet(90, 22.5, 1)
            ),
            Calculators.warmupSets(25.0)
        )
    }

    @Test
    fun warmupSetsAreOrderedBelowWorkingAndLoadable() {
        for (working in listOf(22.5, 30.0, 47.5, 80.0, 102.5, 140.0, 200.0)) {
            val sets = Calculators.warmupSets(working)
            assertTrue("expected warmups for $working", sets.isNotEmpty())
            assertTrue(sets.all { it.weightKg < working })
            assertTrue(sets.all { it.weightKg >= 20.0 })
            assertTrue(
                sets.zipWithNext().all { (a, b) -> a.weightKg < b.weightKg }
            )
            // Every set is a multiple of 2.5 kg (bar included).
            assertTrue(sets.all { (it.weightKg / 2.5) % 1.0 == 0.0 })
        }
    }

    @Test
    fun warmupSetsEmptyAtOrBelowBarAndForInvalidInput() {
        assertTrue(Calculators.warmupSets(20.0).isEmpty())
        assertTrue(Calculators.warmupSets(15.0).isEmpty())
        assertTrue(Calculators.warmupSets(0.0).isEmpty())
        assertTrue(Calculators.warmupSets(-100.0).isEmpty())
        assertTrue(Calculators.warmupSets(Double.NaN).isEmpty())
    }

    @Test
    fun warmupSetsRespectCustomBar() {
        // 15 kg bar, 50 kg working: bar is 30%, then 40/60/80/90%.
        val sets = Calculators.warmupSets(50.0, barKg = 15.0)
        assertEquals(WarmupSet(30, 15.0, 8), sets.first())
        assertEquals(listOf(15.0, 20.0, 30.0, 40.0, 45.0), sets.map { it.weightKg })
    }

    // ---- bmi ----

    @Test
    fun bmiKnownValueAndCategory() {
        // 70 kg at 175 cm: 70 / 1.75^2 = 22.86.
        val result = Calculators.bmi(70.0, 175.0)!!
        assertEquals(22.857, result.value, 0.001)
        assertEquals("Normal weight", result.category)
    }

    @Test
    fun bmiWhoCategoryBoundaries() {
        // At 100 cm, BMI equals weight in kg, so boundaries are exact.
        assertEquals("Underweight", Calculators.bmi(18.4, 100.0)!!.category)
        assertEquals("Normal weight", Calculators.bmi(18.5, 100.0)!!.category)
        assertEquals("Normal weight", Calculators.bmi(24.9, 100.0)!!.category)
        assertEquals("Overweight", Calculators.bmi(25.0, 100.0)!!.category)
        assertEquals("Overweight", Calculators.bmi(29.9, 100.0)!!.category)
        assertEquals("Obese", Calculators.bmi(30.0, 100.0)!!.category)
        assertEquals("Obese", Calculators.bmi(42.0, 100.0)!!.category)
    }

    @Test
    fun bmiCaveatMentionsMuscleMassLimitation() {
        val caveat = Calculators.bmi(95.0, 175.0)!!.caveat
        assertTrue(caveat.contains("muscle", ignoreCase = true))
    }

    @Test
    fun bmiRejectsInvalidInput() {
        assertNull(Calculators.bmi(0.0, 175.0))
        assertNull(Calculators.bmi(70.0, 0.0))
        assertNull(Calculators.bmi(-70.0, 175.0))
        assertNull(Calculators.bmi(70.0, -175.0))
        assertNull(Calculators.bmi(Double.NaN, 175.0))
        assertNull(Calculators.bmi(70.0, Double.NaN))
    }

    // ---- bmr / tdee / calorieTarget ----

    @Test
    fun bmrMifflinStJeorKnownValues() {
        // Male 80 kg, 180 cm, 30 y: 800 + 1125 - 150 + 5 = 1780.
        assertEquals(
            1780.0,
            Calculators.bmr(Sex.MALE, 80.0, 180.0, 30)!!,
            1e-9
        )
        // Female 60 kg, 165 cm, 30 y: 600 + 1031.25 - 150 - 161 = 1320.25.
        assertEquals(
            1320.25,
            Calculators.bmr(Sex.FEMALE, 60.0, 165.0, 30)!!,
            1e-9
        )
        // Same stats: male BMR is 166 kcal above female (+5 vs -161).
        val male = Calculators.bmr(Sex.MALE, 70.0, 170.0, 40)!!
        val female = Calculators.bmr(Sex.FEMALE, 70.0, 170.0, 40)!!
        assertEquals(166.0, male - female, 1e-9)
    }

    @Test
    fun bmrRejectsInvalidInput() {
        assertNull(Calculators.bmr(Sex.MALE, 0.0, 180.0, 30))
        assertNull(Calculators.bmr(Sex.MALE, 80.0, 0.0, 30))
        assertNull(Calculators.bmr(Sex.MALE, 80.0, 180.0, 0))
        assertNull(Calculators.bmr(Sex.MALE, 80.0, 180.0, -5))
        assertNull(Calculators.bmr(Sex.FEMALE, Double.NaN, 165.0, 30))
    }

    @Test
    fun tdeeScalesByActivityMultiplier() {
        assertEquals(1.2, ActivityLevel.SEDENTARY.multiplier, 1e-9)
        assertEquals(1.375, ActivityLevel.LIGHT.multiplier, 1e-9)
        assertEquals(1.55, ActivityLevel.MODERATE.multiplier, 1e-9)
        assertEquals(1.725, ActivityLevel.ACTIVE.multiplier, 1e-9)
        assertEquals(1.9, ActivityLevel.ATHLETE.multiplier, 1e-9)

        assertEquals(2400.0, Calculators.tdee(2000.0, ActivityLevel.SEDENTARY), 1e-9)
        assertEquals(2750.0, Calculators.tdee(2000.0, ActivityLevel.LIGHT), 1e-9)
        assertEquals(3100.0, Calculators.tdee(2000.0, ActivityLevel.MODERATE), 1e-9)
        assertEquals(3450.0, Calculators.tdee(2000.0, ActivityLevel.ACTIVE), 1e-9)
        assertEquals(3800.0, Calculators.tdee(2000.0, ActivityLevel.ATHLETE), 1e-9)
    }

    @Test
    fun calorieTargetByGoal() {
        assertEquals(2000.0, Calculators.calorieTarget(2500.0, Goal.LOSE), 1e-9)
        assertEquals(2500.0, Calculators.calorieTarget(2500.0, Goal.MAINTAIN), 1e-9)
        assertEquals(2800.0, Calculators.calorieTarget(2500.0, Goal.GAIN), 1e-9)
    }

    @Test
    fun calorieTargetLoseFloorsAtTwelveHundred() {
        assertEquals(1200.0, Calculators.calorieTarget(1700.0, Goal.LOSE), 1e-9)
        assertEquals(1200.0, Calculators.calorieTarget(1600.0, Goal.LOSE), 1e-9)
        assertEquals(1200.0, Calculators.calorieTarget(1000.0, Goal.LOSE), 1e-9)
        // Just above the floor the plain -500 applies.
        assertEquals(1201.0, Calculators.calorieTarget(1701.0, Goal.LOSE), 1e-9)
    }

    // ---- proteinTarget ----

    @Test
    fun proteinTargetByGoal() {
        val lose = Calculators.proteinTarget(80.0, Goal.LOSE)
        assertEquals(160.0, lose.minGrams, 1e-9) // 2.0 g/kg
        assertEquals(192.0, lose.maxGrams, 1e-9) // 2.4 g/kg

        val maintain = Calculators.proteinTarget(80.0, Goal.MAINTAIN)
        assertEquals(128.0, maintain.minGrams, 1e-9) // 1.6 g/kg
        assertEquals(160.0, maintain.maxGrams, 1e-9) // 2.0 g/kg

        val gain = Calculators.proteinTarget(80.0, Goal.GAIN)
        assertEquals(144.0, gain.minGrams, 1e-9) // 1.8 g/kg
        assertEquals(176.0, gain.maxGrams, 1e-9) // 2.2 g/kg
    }

    @Test
    fun proteinTargetScalesAndRejectsInvalidWeight() {
        val range = Calculators.proteinTarget(62.5, Goal.MAINTAIN)
        assertEquals(100.0, range.minGrams, 1e-9)
        assertEquals(125.0, range.maxGrams, 1e-9)
        assertTrue(range.minGrams < range.maxGrams)

        for (goal in Goal.entries) {
            val invalid = Calculators.proteinTarget(0.0, goal)
            assertEquals(0.0, invalid.minGrams, 1e-9)
            assertEquals(0.0, invalid.maxGrams, 1e-9)
        }
        assertEquals(0.0, Calculators.proteinTarget(Double.NaN, Goal.LOSE).maxGrams, 1e-9)
    }

    // ---- volumeLandmark ----

    @Test
    fun volumeLandmarksByExperience() {
        val beginner = Calculators.volumeLandmark(Experience.BEGINNER)
        assertEquals(8, beginner.minSetsPerWeek)
        assertEquals(12, beginner.maxSetsPerWeek)

        val intermediate = Calculators.volumeLandmark(Experience.INTERMEDIATE)
        assertEquals(12, intermediate.minSetsPerWeek)
        assertEquals(18, intermediate.maxSetsPerWeek)

        val advanced = Calculators.volumeLandmark(Experience.ADVANCED)
        assertEquals(16, advanced.minSetsPerWeek)
        assertEquals(22, advanced.maxSetsPerWeek)
    }

    @Test
    fun volumeLandmarkNotesAreGuidanceNotPrescription() {
        for (experience in Experience.entries) {
            val landmark = Calculators.volumeLandmark(experience)
            assertTrue(landmark.minSetsPerWeek < landmark.maxSetsPerWeek)
            assertTrue(
                landmark.note.contains("not a prescription", ignoreCase = true)
            )
        }
    }

    // ---- unit conversion ----

    @Test
    fun kgLbKnownValues() {
        assertEquals(220.462, Calculators.kgToLb(100.0), 0.001)
        assertEquals(0.45359237, Calculators.lbToKg(1.0), 1e-9)
        assertEquals(100.0, Calculators.lbToKg(220.46226218487757), 1e-9)
        assertEquals(0.0, Calculators.kgToLb(0.0), 1e-9)
        assertEquals(0.0, Calculators.lbToKg(0.0), 1e-9)
    }

    @Test
    fun kgLbRoundTrip() {
        for (kg in listOf(0.5, 20.0, 60.0, 102.5, 250.0)) {
            assertEquals(kg, Calculators.lbToKg(Calculators.kgToLb(kg)), 1e-9)
        }
        for (lb in listOf(1.0, 45.0, 135.0, 225.0, 500.0)) {
            assertEquals(lb, Calculators.kgToLb(Calculators.lbToKg(lb)), 1e-9)
        }
    }
}
