package com.evertrail.gymcoach.tracker

import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.trainer.TrainingStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Ported fusion engines combining algorithms from GymMane (RPE e1RM table, fuzzy matcher,
 * multi-format CSV importer, offline AI plan bridge) and openGym (quarter-unit DP plate solver,
 * grid-aware addStep, auto-warmup ramp, pure history-derived progression, exponential half-life
 * + ACWR muscle fatigue, auto-deload, structural balance) with GymCoach's live biomechanics.
 */

// ---------------------------------------------------------------------------
// 1. RPE-Adjusted e1RM Table (GymMane workout.dart) + Epley fallback (openGym)
// ---------------------------------------------------------------------------
object RpeE1rm {
    // Rows: reps 1..12. Cols: RPE 6.0, 6.5, 7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0
    private val RPE_TABLE: Array<DoubleArray> = arrayOf(
        doubleArrayOf(0.863, 0.878, 0.892, 0.907, 0.922, 0.939, 0.955, 0.978, 1.000), // 1 rep
        doubleArrayOf(0.837, 0.850, 0.863, 0.878, 0.892, 0.907, 0.922, 0.939, 0.955), // 2 reps
        doubleArrayOf(0.811, 0.824, 0.837, 0.850, 0.863, 0.878, 0.892, 0.907, 0.922), // 3 reps
        doubleArrayOf(0.786, 0.799, 0.811, 0.824, 0.837, 0.850, 0.863, 0.878, 0.892), // 4 reps
        doubleArrayOf(0.762, 0.774, 0.786, 0.799, 0.811, 0.824, 0.837, 0.850, 0.863), // 5 reps
        doubleArrayOf(0.739, 0.751, 0.762, 0.774, 0.786, 0.799, 0.811, 0.824, 0.837), // 6 reps
        doubleArrayOf(0.707, 0.723, 0.739, 0.751, 0.762, 0.774, 0.786, 0.799, 0.811), // 7 reps
        doubleArrayOf(0.680, 0.694, 0.707, 0.723, 0.739, 0.751, 0.762, 0.774, 0.786), // 8 reps
        doubleArrayOf(0.653, 0.667, 0.680, 0.694, 0.707, 0.723, 0.739, 0.751, 0.762), // 9 reps
        doubleArrayOf(0.626, 0.640, 0.653, 0.667, 0.680, 0.694, 0.707, 0.723, 0.739), // 10 reps
        doubleArrayOf(0.599, 0.613, 0.626, 0.640, 0.653, 0.667, 0.680, 0.694, 0.707), // 11 reps
        doubleArrayOf(0.574, 0.587, 0.599, 0.613, 0.626, 0.640, 0.653, 0.667, 0.680)  // 12 reps
    )

    fun pctFor(reps: Int, rpe: Double): Double? {
        if (reps !in 1..12 || !rpe.isFinite() || rpe < 6.0 || rpe > 10.0) return null
        val snapped = (round(rpe * 2.0) / 2.0).coerceIn(6.0, 10.0)
        val col = ((snapped - 6.0) * 2.0).roundToInt().coerceIn(0, 8)
        return RPE_TABLE[reps - 1][col]
    }

    fun epley(weightKg: Double, reps: Int): Double? {
        if (!weightKg.isFinite() || weightKg <= 0.0 || reps < 1) return null
        val est = if (reps == 1) weightKg else weightKg * (1.0 + reps / 30.0)
        return (round(est * 10.0) / 10.0)
    }

    /**
     * Estimates 1RM using RPE table when RPE/RIR is available and reps in 1..12; falls back to Epley.
     * Unilateral lifts always pass single-side reps (weaker side).
     */
    fun estimate1Rm(
        weightKg: Double,
        reps: Int,
        rpe: Double? = null,
        rir: Double? = null,
        isUnilateral: Boolean = false,
        leftReps: Int? = null,
        rightReps: Int? = null
    ): Double? {
        if (!weightKg.isFinite() || weightKg <= 0.0) return null
        val singleSideReps = if (isUnilateral && leftReps != null && rightReps != null) {
            min(leftReps, rightReps)
        } else {
            reps
        }
        if (singleSideReps < 1) return null
        val resolvedRpe = rpe ?: rir?.let { (10.0 - it).coerceIn(5.0, 10.0) }
        if (resolvedRpe != null) {
            val pct = pctFor(singleSideReps, resolvedRpe)
            if (pct != null && pct > 0.0) {
                return round((weightKg / pct) * 10.0) / 10.0
            }
        }
        return epley(weightKg, singleSideReps)
    }
}

// ---------------------------------------------------------------------------
// 2. Camera-Assisted Velocity-Loss RIR Estimator (GymCoach Biomechanics)
// ---------------------------------------------------------------------------
object VelocityRirEstimator {
    fun estimateRir(velocityLossPct: Double, style: TrainingStyle = TrainingStyle.BALANCED): Double {
        if (!velocityLossPct.isFinite()) return 3.0
        // Explosive reps tolerate slightly more velocity drop before failure than slow hypertrophy reps.
        val shift = when (style) {
            TrainingStyle.CONTROLLED -> -3.0
            TrainingStyle.BALANCED -> 0.0
            TrainingStyle.EXPLOSIVE -> 4.0
        }
        val adj = velocityLossPct - shift
        return when {
            adj < 10.0 -> 4.0
            adj < 18.0 -> 3.0
            adj < 26.0 -> 2.0
            adj < 35.0 -> 1.0
            else -> 0.0
        }
    }

    fun discrepancyNote(
        loggedRir: Double?,
        velocityLossPct: Double?,
        style: TrainingStyle = TrainingStyle.BALANCED
    ): String? {
        if (loggedRir == null || velocityLossPct == null || !velocityLossPct.isFinite()) return null
        val est = estimateRir(velocityLossPct, style)
        val diff = abs(loggedRir - est)
        if (diff < 1.5) return null
        return if (loggedRir > est) {
            "Bar speed dropped ${velocityLossPct.roundToInt()}% (≈ ${est.toInt()} RIR) — closer to failure than logged (${loggedRir.toInt()} RIR)."
        } else {
            "Velocity held steady (${velocityLossPct.roundToInt()}% drop, ≈ ${est.toInt()} RIR) — you likely had more reps in reserve than logged."
        }
    }
}

// ---------------------------------------------------------------------------
// 3. Quarter-Unit Exact Plate Solver + Grid-Aware addStep (openGym plates.ts)
// ---------------------------------------------------------------------------
data class PlateSolution(
    val barWeightKg: Double,
    val targetTotalKg: Double,
    val achievedTotalKg: Double,
    val platesPerSide: List<Double>,
    val exact: Boolean,
    val usedDp: Boolean
) {
    val remainderKg: Double get() = round((targetTotalKg - achievedTotalKg) * 100.0) / 100.0
}

object PlateSolver {
    private const val Q = 4 // quarter-units keep 0.25, 0.5, 1.25, 2.5 exact integers

    fun toQuarterUnits(w: Double): Int = round(w * Q).toInt()
    fun fromQuarterUnits(q: Int): Double = q.toDouble() / Q

    fun solve(
        targetWeightKg: Double,
        barWeightKg: Double = 20.0,
        inventory: Map<Double, Int> = GymPlace.COMMERCIAL_DEFAULT.plateInventory
    ): PlateSolution {
        val barQ = toQuarterUnits(barWeightKg)
        val targetQ = toQuarterUnits(targetWeightKg)
        if (targetQ <= barQ) {
            return PlateSolution(barWeightKg, targetWeightKg, barWeightKg, emptyList(), exact = targetQ == barQ, usedDp = false)
        }
        val perSideQ = (targetQ - barQ) / 2
        // Expand inventory into available single plates per side (pairCount = count / 2)
        val expandedPlates = mutableListOf<Int>()
        val sortedEntries = inventory.entries.sortedByDescending { it.key }
        for ((w, totalCount) in sortedEntries) {
            val plateQ = toQuarterUnits(w)
            val perSideCount = (totalCount / 2).coerceAtLeast(0)
            if (plateQ > 0) repeat(perSideCount) { expandedPlates.add(plateQ) }
        }

        // Fast greedy pass
        var rem = perSideQ
        val greedy = mutableListOf<Int>()
        for (p in expandedPlates) {
            if (p <= rem) {
                greedy.add(p)
                rem -= p
            }
        }
        if (rem == 0) {
            val plates = greedy.map(::fromQuarterUnits)
            val achieved = barWeightKg + 2.0 * plates.sum()
            return PlateSolution(barWeightKg, targetWeightKg, achieved, plates, exact = true, usedDp = false)
        }

        // Dynamic programming fallback (minimum total plates per side for best load <= perSideQ)
        // dp[s] = min plates to hit sum s, parentPlate[s] = plateQ used
        val maxS = perSideQ
        val dp = IntArray(maxS + 1) { Int.MAX_VALUE }
        val parentSum = IntArray(maxS + 1) { -1 }
        val parentPlate = IntArray(maxS + 1) { -1 }
        dp[0] = 0
        for (p in expandedPlates) {
            for (s in maxS downTo p) {
                if (dp[s - p] != Int.MAX_VALUE && dp[s - p] + 1 < dp[s]) {
                    dp[s] = dp[s - p] + 1
                    parentSum[s] = s - p
                    parentPlate[s] = p
                }
            }
        }

        var bestS = 0
        for (s in maxS downTo 0) {
            if (dp[s] != Int.MAX_VALUE) {
                bestS = s
                break
            }
        }
        val dpPlatesQ = mutableListOf<Int>()
        var cur = bestS
        while (cur > 0 && parentPlate[cur] > 0) {
            dpPlatesQ.add(parentPlate[cur])
            cur = parentSum[cur]
        }
        dpPlatesQ.sortDescending()

        // Prefer DP whenever it gets strictly closer, or ties with fewer plates
        val greedyAchievedQ = perSideQ - rem
        val pickDp = bestS > greedyAchievedQ || (bestS == greedyAchievedQ && dpPlatesQ.size < greedy.size)
        val chosenQ = if (pickDp) dpPlatesQ else greedy
        val plates = chosenQ.map(::fromQuarterUnits)
        val achieved = barWeightKg + 2.0 * plates.sum()
        val exact = abs(achieved - targetWeightKg) < 0.01
        return PlateSolution(barWeightKg, targetWeightKg, achieved, plates, exact = exact, usedDp = pickDp)
    }

    /**
     * Grid-aware load stepping (openGym progression.ts addStep):
     * If currentKg sits on the gridStepKg grid, snap the result cleanly;
     * otherwise add deltaKg raw so odd machine/sled weights (e.g. 397 + 10 = 407) stay honest.
     */
    fun addStep(currentKg: Double, deltaKg: Double, gridStepKg: Double): Double {
        if (gridStepKg <= 0.0) return max(0.0, round((currentKg + deltaKg) * 100.0) / 100.0)
        val nearest = round(currentKg / gridStepKg) * gridStepKg
        val tol = min(0.1, gridStepKg / 4.0) + 1e-9
        val onGrid = abs(currentKg - nearest) <= tol
        val raw = currentKg + deltaKg
        val result = if (onGrid) round(raw / gridStepKg) * gridStepKg else raw
        return max(0.0, round(result * 100.0) / 100.0)
    }

    fun snapDownToLoadable(targetKg: Double, barWeightKg: Double, inventory: Map<Double, Int>): Double {
        val sol = solve(targetKg, barWeightKg, inventory)
        return sol.achievedTotalKg
    }

    fun snapDownDumbbell(targetKg: Double, ownedDumbbells: List<Double>): Double {
        if (ownedDumbbells.isEmpty()) return max(0.0, floor(targetKg / 2.5) * 2.5)
        return ownedDumbbells.filter { it <= targetKg + 0.01 }.maxOrNull() ?: ownedDumbbells.first()
    }
}

// ---------------------------------------------------------------------------
// 4. Smart Auto-Warmup Ramp Engine (openGym warmup-ramp.js)
// ---------------------------------------------------------------------------
data class WarmupRung(
    val weightKg: Double,
    val reps: Int,
    val pct: Int?,
    val isBareBar: Boolean
)

object WarmupRampEngine {
    fun buildRamp(
        workingWeightKg: Double,
        isCompound: Boolean,
        equipment: EquipmentKind,
        place: GymPlace
    ): List<WarmupRung> {
        if (workingWeightKg <= 0.0 || equipment == EquipmentKind.BODYWEIGHT) return emptyList()
        val rawRungs: List<Triple<Double, Int, Pair<Int?, Boolean>>> = when {
            equipment == EquipmentKind.BARBELL && isCompound && workingWeightKg >= 60.0 -> listOf(
                Triple(place.barWeightKg, 10, null to true),
                Triple(workingWeightKg * 0.40, 5, 40 to false),
                Triple(workingWeightKg * 0.60, 3, 60 to false),
                Triple(workingWeightKg * 0.80, 1, 80 to false)
            )
            equipment == EquipmentKind.BARBELL && isCompound && workingWeightKg > place.barWeightKg + 5.0 -> listOf(
                Triple(place.barWeightKg, 8, null to true),
                Triple(workingWeightKg * 0.60, 4, 60 to false)
            )
            isCompound && workingWeightKg >= 20.0 -> listOf(
                Triple(workingWeightKg * 0.50, 8, 50 to false),
                Triple(workingWeightKg * 0.75, 3, 75 to false)
            )
            workingWeightKg >= 15.0 -> listOf(
                Triple(workingWeightKg * 0.55, 8, 55 to false)
            )
            else -> emptyList()
        }

        val out = mutableListOf<WarmupRung>()
        for ((rawW, reps, meta) in rawRungs) {
            val snapped = when (equipment) {
                EquipmentKind.BARBELL -> PlateSolver.snapDownToLoadable(rawW, place.barWeightKg, place.plateInventory)
                EquipmentKind.DUMBBELL -> PlateSolver.snapDownDumbbell(rawW, place.ownedDumbbells)
                else -> (floor(rawW / 2.5) * 2.5).coerceAtLeast(2.5)
            }
            if (snapped >= workingWeightKg - 0.01) continue
            if (out.any { abs(it.weightKg - snapped) < 0.01 }) continue
            out.add(WarmupRung(weightKg = snapped, reps = reps, pct = meta.first, isBareBar = meta.second))
        }
        return out
    }

    /** Re-ramps existing warmup sets whenever working weight changes using stored pct / bareBar tags. */
    fun rerampWarmups(
        sets: List<WorkoutSet>,
        newWorkingWeightKg: Double,
        equipment: EquipmentKind,
        place: GymPlace
    ): List<WorkoutSet> = sets.map { s ->
        if (!s.setType.isWarmup || s.completed) return@map s
        val targetRaw = when {
            s.isBareBar -> place.barWeightKg
            s.warmupPct != null -> newWorkingWeightKg * (s.warmupPct / 100.0)
            else -> return@map s
        }
        val snapped = when (equipment) {
            EquipmentKind.BARBELL -> PlateSolver.snapDownToLoadable(targetRaw, place.barWeightKg, place.plateInventory)
            EquipmentKind.DUMBBELL -> PlateSolver.snapDownDumbbell(targetRaw, place.ownedDumbbells)
            else -> (floor(targetRaw / 2.5) * 2.5).coerceAtLeast(2.5)
        }
        s.copy(weightKg = snapped.coerceAtMost(newWorkingWeightKg))
    }
}

// ---------------------------------------------------------------------------
// 5. Pure History-Derived Form-Gated Progression Engine
// ---------------------------------------------------------------------------
enum class ProgressionAction(val label: String) {
    ADD_WEIGHT("Increase Load"),
    ADD_REPS("Add Reps"),
    HOLD_FORM("Hold & Fix Form"),
    REDUCE_FORM("Drop 5% (Form)"),
    DELOAD_STALL("Reset -10%"),
    BASELINE("Establish Baseline"),
    KEEP("Maintain")
}

data class ProgressionRecommendation(
    val nextWeightKg: Double?,
    val nextRepTarget: Int,
    val action: ProgressionAction,
    val why: String
)

object FormGatedProgressionEngine {

    private data class GradedSession(
        val topWeight: Double,
        val hitAll: Boolean,
        val avgReps: Int,
        val worstFormScore: Int?,
        val maxVelLossPct: Double?,
        val worstTrendDelta: Int?,
        val topFix: String?,
        val avgRir: Double?
    )

    fun recommendNext(
        exerciseDef: ExerciseDef,
        config: WorkoutExercise,
        history: List<WorkoutSession>,
        place: GymPlace
    ): ProgressionRecommendation {
        val inc = exerciseDef.defaultIncrementKg.coerceAtLeast(0.5)
        // Filter out deload / noProg sessions so deloads never cause false stalls or resets
        val relevant = history
            .filter { !it.isDeload && !it.noProg }
            .sortedBy { it.startedAtMs }
            .mapNotNull { session ->
                val ex = session.exercises.firstOrNull { it.exerciseId == config.exerciseId } ?: return@mapNotNull null
                val work = ex.workingSets().filter { it.completed }
                if (work.isEmpty()) return@mapNotNull null
                // Grade ONLY prescribed working sets (extra back-off/drop sets never trigger a stall)
                val graded = work.take(config.targetSets.coerceAtLeast(1))
                val enough = graded.size >= config.targetSets.coerceAtLeast(1)
                val topWeight = graded.maxOfOrNull { it.weightKg } ?: 0.0
                val hitAll = enough && graded.all { it.effectiveReps(ex.isUnilateral) >= config.targetRepMax }
                val avgReps = graded.map { it.effectiveReps(ex.isUnilateral) }.average().roundToInt()
                val forms = graded.mapNotNull { it.linkedForm }
                val worstScore = forms.mapNotNull { it.setScore }.minOrNull()
                val maxVelLoss = forms.mapNotNull { it.velocityLossPct }.maxOrNull()
                val worstTrend = forms.mapNotNull { it.scoreTrendDelta }.minOrNull()
                val topFix = forms.firstOrNull { !it.topFix.isNullOrBlank() }?.topFix
                val rirs = graded.mapNotNull { it.rir ?: it.rpe?.let { rpe -> 10.0 - rpe } }
                val avgRir = if (rirs.isNotEmpty()) rirs.average() else null
                GradedSession(topWeight, hitAll, avgReps, worstScore, maxVelLoss, worstTrend, topFix, avgRir)
            }

        val last = relevant.lastOrNull()
            ?: return ProgressionRecommendation(
                nextWeightKg = null,
                nextRepTarget = config.targetRepMin,
                action = ProgressionAction.BASELINE,
                why = "First logged session — pick a crisp weight leaving ~${config.targetRir.toInt()} RIR."
            )

        if (config.progressionPolicy == ProgressionPolicy.OFF) {
            return ProgressionRecommendation(
                nextWeightKg = last.topWeight,
                nextRepTarget = config.targetRepMax,
                action = ProgressionAction.KEEP,
                why = "Manual progression active — repeat ${fmtW(last.topWeight)} kg × ${config.targetRepMin}-${config.targetRepMax}."
            )
        }

        val consecutiveMisses = relevant.asReversed().takeWhile { !it.hitAll }.size

        // Form-Gated Overlay (GymCoach signature differentiator)
        val formBroken = (last.worstFormScore != null && last.worstFormScore < 65) ||
            ((last.maxVelLossPct ?: 0.0) > 38.0 && (last.worstTrendDelta ?: 0) <= -10)
        if (config.progressionPolicy == ProgressionPolicy.FORM_GATED && formBroken) {
            val reduced = snapBackoff(last.topWeight * 0.95, inc, exerciseDef, place)
            val detail = buildString {
                if (last.worstFormScore != null) append("Form ${last.worstFormScore}/100")
                if (last.maxVelLossPct != null) {
                    if (isNotEmpty()) append(", ")
                    append("vel drop ${last.maxVelLossPct.roundToInt()}%")
                }
            }
            val cue = last.topFix?.let { " Cue: $it" } ?: " Add a 2s eccentric pause."
            return ProgressionRecommendation(
                nextWeightKg = reduced,
                nextRepTarget = config.targetRepMin,
                action = ProgressionAction.REDUCE_FORM,
                why = "$detail → drop 5% to ${fmtW(reduced)} kg.$cue"
            )
        }

        if (last.hitAll) {
            val formHold = config.progressionPolicy == ProgressionPolicy.FORM_GATED &&
                last.worstFormScore != null && last.worstFormScore in 65..79
            if (formHold) {
                val cue = last.topFix?.let { " Focus: $it" } ?: " Clean up tempo before adding weight."
                return ProgressionRecommendation(
                    nextWeightKg = last.topWeight,
                    nextRepTarget = config.targetRepMax,
                    action = ProgressionAction.HOLD_FORM,
                    why = "Hit ${config.targetRepMax} reps, but Form ${last.worstFormScore}/100 (<80) → hold ${fmtW(last.topWeight)} kg.$cue"
                )
            }

            if (config.progressionPolicy == ProgressionPolicy.RPE_CEILING && (last.avgRir ?: 2.0) < 0.5) {
                return ProgressionRecommendation(
                    nextWeightKg = last.topWeight,
                    nextRepTarget = config.targetRepMax,
                    action = ProgressionAction.KEEP,
                    why = "Hit target reps near failure (RIR ${fmtW(last.avgRir ?: 0.0)}) — hold ${fmtW(last.topWeight)} kg to consolidate."
                )
            }

            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            val nextReps = when (config.progressionPolicy) {
                ProgressionPolicy.LINEAR, ProgressionPolicy.GREYSKULL -> config.targetRepMax
                else -> config.targetRepMin
            }
            val formNote = last.worstFormScore?.let { " + Form $it/100" } ?: ""
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = nextReps,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Clean ${config.targetSets}×${config.targetRepMax}$formNote → +${fmtW(inc)} kg to ${fmtW(nextW)} kg."
            )
        }

        // Stall reset after 3 consecutive misses (1 miss for Greyskull LP)
        val stallLimit = if (config.progressionPolicy == ProgressionPolicy.GREYSKULL) 1 else 3
        if (consecutiveMisses >= stallLimit) {
            val reset = snapBackoff(last.topWeight * 0.90, inc, exerciseDef, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = config.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "$consecutiveMisses consecutive miss(es) → reset -10% to ${fmtW(reset)} kg and rebuild."
            )
        }

        val targetReps = (last.avgReps + 1).coerceIn(config.targetRepMin, config.targetRepMax)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = targetReps,
            action = ProgressionAction.ADD_REPS,
            why = "Hold ${fmtW(last.topWeight)} kg and aim for $targetReps reps across ${config.targetSets} sets."
        )
    }

    private fun snapBackoff(rawKg: Double, inc: Double, def: ExerciseDef, place: GymPlace): Double =
        when (def.equipment) {
            EquipmentKind.BARBELL -> PlateSolver.snapDownToLoadable(rawKg, place.barWeightKg, place.plateInventory)
            EquipmentKind.DUMBBELL -> PlateSolver.snapDownDumbbell(rawKg, place.ownedDumbbells)
            else -> max(inc, floor(rawKg / inc) * inc)
        }

    private fun fmtW(v: Double): String =
        if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
}

// ---------------------------------------------------------------------------
// 6. Exponential Half-Life + ACWR Muscle Fatigue & Auto-Deload (openGym)
// ---------------------------------------------------------------------------
enum class RecoveryStatus(val label: String) {
    READY("Ready"),
    RECOVERING("Recovering"),
    FATIGUED("Fatigued")
}

data class MuscleRecovery(
    val muscle: MuscleGroup,
    val fatigueScore: Double,          // 0.0 fresh .. >0.5 fatigued
    val readinessPct: Int,             // 0..100 display
    val status: RecoveryStatus,
    val weeklyEffectiveSets: Double,
    val hoursUntilReady: Int
)

data class RecoverySnapshot(
    val byMuscle: Map<MuscleGroup, MuscleRecovery>,
    val acwr: Double,
    val readyCount: Int,
    val fatiguedCount: Int
)

data class DeloadAdvice(
    val shouldDeload: Boolean,
    val reason: String,
    val recommendedSetShare: Double = 0.60
)

object MuscleFatigueEngine {
    private const val SESSION_SET_CAP = 12.0
    private const val SECONDARY_WEIGHT = 0.40
    private const val RIR_FLOOR = 0.30
    private const val NOVICE_CHRONIC_ANCHOR = 4.0
    private const val MS_PER_HOUR = 3_600_000.0
    private const val MS_PER_DAY = 86_400_000.0

    fun computeRecovery(
        history: List<WorkoutSession>,
        catalog: List<ExerciseDef>,
        nowMs: Long = System.currentTimeMillis()
    ): RecoverySnapshot {
        val catMap = catalog.associateBy { it.id }
        val completed = history.filter { it.startedAtMs <= nowMs }

        var acute7dSets = 0.0
        var chronic28dSets = 0.0
        for (s in completed) {
            val ageDays = (nowMs - s.startedAtMs) / MS_PER_DAY
            val sets = s.totalCompletedWorkingSets().toDouble()
            if (ageDays <= 7.0) acute7dSets += sets
            if (ageDays <= 28.0) chronic28dSets += sets
        }
        val chronicWeekly = max(chronic28dSets / 4.0, NOVICE_CHRONIC_ANCHOR)
        val acwr = (acute7dSets / chronicWeekly).coerceIn(0.5, 2.0)

        val fatigueMap = MuscleGroup.entries.associateWith { 0.0 }.toMutableMap()
        val weeklyMap = MuscleGroup.entries.associateWith { 0.0 }.toMutableMap()

        for (session in completed) {
            val ageHours = ((nowMs - session.startedAtMs) / MS_PER_HOUR).coerceAtLeast(0.0)
            val ageDays = ageHours / 24.0
            if (ageDays > 10.0) continue

            val sessionMuscleSets = mutableMapOf<MuscleGroup, Double>()
            for (ex in session.exercises) {
                val def = catMap[ex.exerciseId] ?: continue
                for (set in ex.completedWorkingSets()) {
                    val rirVal = set.rir ?: set.rpe?.let { 10.0 - it } ?: 2.0
                    val rirFactor = (1.0 - rirVal * 0.12).coerceIn(RIR_FLOOR, 1.0)
                    // GymCoach biomechanical strain amplification
                    val velMult = if ((set.linkedForm?.velocityLossPct ?: 0.0) > 30.0) 1.15 else 1.0
                    val formMult = if ((set.linkedForm?.scoreTrendDelta ?: 0) <= -10) 1.25 else 1.0
                    val eff = rirFactor * velMult * formMult

                    sessionMuscleSets[def.primaryMuscle] = (sessionMuscleSets[def.primaryMuscle] ?: 0.0) + eff
                    for (sec in def.secondaryMuscles) {
                        sessionMuscleSets[sec] = (sessionMuscleSets[sec] ?: 0.0) + eff * SECONDARY_WEIGHT
                    }
                }
            }

            for ((m, rawSets) in sessionMuscleSets) {
                val capped = min(rawSets, SESSION_SET_CAP)
                if (ageDays <= 7.0) {
                    weeklyMap[m] = (weeklyMap[m] ?: 0.0) + capped
                }
                val decay = 0.5.pow(ageHours / m.halfLifeHours)
                // Normalize so ~6 hard sets yesterday ≈ 0.55 fatigue, decaying cleanly across half-lives
                val contrib = (capped / 10.0) * acwr * decay
                fatigueMap[m] = (fatigueMap[m] ?: 0.0) + contrib
            }
        }

        val result = MuscleGroup.entries.associateWith { m ->
            val f = (fatigueMap[m] ?: 0.0).coerceAtLeast(0.0)
            val status = when {
                f < 0.25 -> RecoveryStatus.READY
                f <= 0.50 -> RecoveryStatus.RECOVERING
                else -> RecoveryStatus.FATIGUED
            }
            val readiness = ((1.0 - (f / 0.85)).coerceIn(0.05, 1.0) * 100.0).roundToInt()
            val hoursLeft = if (f < 0.25) 0 else ceil(m.halfLifeHours * (kotlin.math.ln(f / 0.25) / kotlin.math.ln(2.0))).toInt().coerceAtLeast(1)
            MuscleRecovery(
                muscle = m,
                fatigueScore = round(f * 100.0) / 100.0,
                readinessPct = readiness,
                status = status,
                weeklyEffectiveSets = round((weeklyMap[m] ?: 0.0) * 10.0) / 10.0,
                hoursUntilReady = hoursLeft
            )
        }

        return RecoverySnapshot(
            byMuscle = result,
            acwr = round(acwr * 100.0) / 100.0,
            readyCount = result.values.count { it.status == RecoveryStatus.READY },
            fatiguedCount = result.values.count { it.status == RecoveryStatus.FATIGUED }
        )
    }

    /**
     * Reactive auto-deload trigger: checks 14d vs prior-14d e1RM dip, low wellness,
     * and multi-session biomechanical form decline (scoreTrendDelta <= -8), with 3-week cooldown.
     */
    fun evaluateDeload(
        history: List<WorkoutSession>,
        nowMs: Long = System.currentTimeMillis()
    ): DeloadAdvice {
        val lastDeload = history.filter { it.isDeload }.maxByOrNull { it.startedAtMs }
        if (lastDeload != null && (nowMs - lastDeload.startedAtMs) < 21 * MS_PER_DAY) {
            return DeloadAdvice(false, "Deloaded within the last 3 weeks — keep building.")
        }

        val recent14 = history.filter { !it.isDeload && (nowMs - it.startedAtMs) <= 14 * MS_PER_DAY }
        val prior14 = history.filter {
            val age = (nowMs - it.startedAtMs).toDouble()
            !it.isDeload && age > 14 * MS_PER_DAY && age <= 28 * MS_PER_DAY
        }

        // 1. Multi-session form decay check (GymCoach signal)
        val formDeclineCount = recent14.sortedBy { it.startedAtMs }.takeLast(4).count { s ->
            s.exercises.any { ex -> ex.sets.any { (it.linkedForm?.scoreTrendDelta ?: 0) <= -8 } }
        }
        if (formDeclineCount >= 2) {
            return DeloadAdvice(
                shouldDeload = true,
                reason = "Form dropped across $formDeclineCount recent sessions — run a 60% volume deload week (noProg)."
            )
        }

        // 2. Wellness check
        val wellness = recent14.takeLast(3).mapNotNull { it.energyScore ?: it.sleepScore }
        if (wellness.size >= 2 && wellness.average() <= 2.3) {
            return DeloadAdvice(
                shouldDeload = true,
                reason = "Low sleep/energy scores across recent workouts — recommend a 60% deload week."
            )
        }

        // 3. 14d vs prior-14d e1RM trend
        fun avgBestE1rm(sessions: List<WorkoutSession>): Double? {
            val vals = sessions.flatMap { s ->
                s.exercises.mapNotNull { ex ->
                    ex.completedWorkingSets().mapNotNull {
                        RpeE1rm.estimate1Rm(it.weightKg, it.reps, it.rpe, it.rir, ex.isUnilateral, it.leftReps, it.rightReps)
                    }.maxOrNull()
                }
            }
            return if (vals.size >= 3) vals.average() else null
        }
        val rAvg = avgBestE1rm(recent14)
        val pAvg = avgBestE1rm(prior14)
        if (rAvg != null && pAvg != null && pAvg > 0 && rAvg < pAvg * 0.96) {
            return DeloadAdvice(
                shouldDeload = true,
                reason = "14-day average e1RM dipped >4% vs prior block — cut sets to 60% for one week."
            )
        }

        return DeloadAdvice(false, "Recovery and performance look solid — stay on plan.")
    }
}

// ---------------------------------------------------------------------------
// 7. Structural Balance + BodyProfile Calibration (openGym + GymCoach)
// ---------------------------------------------------------------------------
data class BalanceRatio(
    val title: String,
    val ratio: Double,
    val idealMin: Double,
    val idealMax: Double,
    val status: String,
    val note: String
)

object StructuralBalanceEngine {
    fun evaluate(
        history: List<WorkoutSession>,
        catalog: List<ExerciseDef>,
        bodyProfile: BodyProfile? = null
    ): List<BalanceRatio> {
        val catMap = catalog.associateBy { it.id }

        fun bestE1rmFor(ids: Set<String>): Double? {
            var best: Double? = null
            for (s in history) {
                for (ex in s.exercises) {
                    if (ex.exerciseId !in ids) continue
                    val def = catMap[ex.exerciseId] ?: continue
                    for (set in ex.completedWorkingSets()) {
                        // Weighted/assisted bodyweight math using stamped session bodyweight
                        val load = com.evertrail.gymcoach.domain.workout.AssistedBodyweightMath.effectiveLoadKg(
                            setWeightKg = set.weightKg,
                            sessionBodyweightKg = s.bodyweightKg,
                            isBodyweight = def.isBodyweight,
                            isAssisted = def.isAssisted
                        )
                        val est = RpeE1rm.estimate1Rm(load, set.reps, set.rpe, set.rir, ex.isUnilateral, set.leftReps, set.rightReps) ?: continue
                        if (best == null || est > best) best = est
                    }
                }
            }
            return best
        }

        val out = mutableListOf<BalanceRatio>()
        val squat = bestE1rmFor(setOf("bb_back_squat", "bb_front_squat"))
        val dead = bestE1rmFor(setOf("bb_deadlift", "bb_rdl"))
        if (squat != null && dead != null && dead > 0) {
            val femurAdj = bodyProfile?.let { ((it.thighToTorso - 0.85) * 0.35).coerceIn(-0.10, 0.08) } ?: 0.0
            val idealMin = round((0.75 - max(0.0, femurAdj)) * 100.0) / 100.0
            val idealMax = round((0.90 - femurAdj) * 100.0) / 100.0
            val r = round((squat / dead) * 100.0) / 100.0
            val status = when {
                r < idealMin -> "Posterior Dominant"
                r > idealMax -> "Quad Dominant"
                else -> "Balanced"
            }
            val profNote = bodyProfile?.let {
                " Adjusted for femur/torso %.2f.".format(java.util.Locale.US, it.thighToTorso)
            } ?: ""
            out.add(BalanceRatio("Squat : Deadlift", r, idealMin, idealMax, status, "Ideal $idealMin–$idealMax.$profNote"))
        }

        val bench = bestE1rmFor(setOf("bb_bench_press", "db_bench_press"))
        val row = bestE1rmFor(setOf("bb_row", "chest_supported_row", "seated_cable_row"))
        if (bench != null && row != null && row > 0) {
            val r = round((bench / row) * 100.0) / 100.0
            val status = when {
                r > 1.25 -> "Push Heavy"
                r < 0.85 -> "Pull Heavy"
                else -> "Balanced"
            }
            out.add(BalanceRatio("Bench : Row", r, 0.90, 1.20, status, "Keep horizontal pulling close to pressing."))
        }

        val ohp = bestE1rmFor(setOf("bb_ohp", "db_ohp"))
        val pullup = bestE1rmFor(setOf("pull_up", "lat_pulldown"))
        if (ohp != null && pullup != null && pullup > 0) {
            val r = round((ohp / pullup) * 100.0) / 100.0
            val status = when {
                r > 0.78 -> "Press Heavy"
                r < 0.50 -> "Pull Heavy"
                else -> "Balanced"
            }
            out.add(BalanceRatio("OHP : Pull-Up", r, 0.55, 0.75, status, "Uses stamped session bodyweight for pull-ups."))
        }
        return out
    }
}

// ---------------------------------------------------------------------------
// 8. Live PR Detector (Weight, Rep, Volume, e1RM, Form Score)
// ---------------------------------------------------------------------------
object PrDetector {
    fun detectPrs(
        exerciseId: String,
        candidate: WorkoutSet,
        isUnilateral: Boolean,
        isPairedDumbbell: Boolean,
        history: List<WorkoutSession>,
        currentSessionOthers: List<WorkoutSet> = emptyList()
    ): List<PrKind> {
        if (candidate.setType.isWarmup || !candidate.completed) return emptyList()
        val prior = history.flatMap { s ->
            s.exercises.filter { it.exerciseId == exerciseId }.flatMap { it.completedWorkingSets() }
        } + currentSessionOthers.filter { it.id != candidate.id && !it.setType.isWarmup && it.completed }

        val prs = mutableListOf<PrKind>()
        val candReps = candidate.effectiveReps(isUnilateral)
        val candVol = candidate.volumeKg(isPairedDumbbell, isUnilateral)
        val candE1rm = RpeE1rm.estimate1Rm(
            candidate.weightKg, candidate.reps, candidate.rpe, candidate.rir,
            isUnilateral, candidate.leftReps, candidate.rightReps
        )
        val candForm = candidate.linkedForm?.setScore

        if (prior.isEmpty()) {
            if (candidate.weightKg > 0 && candReps > 0) prs.add(PrKind.E1RM)
            if (candForm != null) prs.add(PrKind.FORM_SCORE)
            return prs
        }

        val maxWeight = prior.maxOfOrNull { it.weightKg } ?: 0.0
        val maxReps = prior.maxOfOrNull { it.effectiveReps(isUnilateral) } ?: 0
        val maxVol = prior.maxOfOrNull { it.volumeKg(isPairedDumbbell, isUnilateral) } ?: 0.0
        val maxE1rm = prior.mapNotNull {
            RpeE1rm.estimate1Rm(it.weightKg, it.reps, it.rpe, it.rir, isUnilateral, it.leftReps, it.rightReps)
        }.maxOrNull() ?: 0.0
        val maxForm = prior.mapNotNull { it.linkedForm?.setScore }.maxOrNull()

        if (candidate.weightKg > maxWeight && candReps > 0) prs.add(PrKind.WEIGHT)
        if (candReps > maxReps && candidate.weightKg >= maxWeight * 0.99) prs.add(PrKind.REP)
        if (candVol > maxVol && candVol > 0) prs.add(PrKind.VOLUME)
        if (candE1rm != null && candE1rm > maxE1rm) prs.add(PrKind.E1RM)
        if (candForm != null && (maxForm == null || candForm > maxForm)) prs.add(PrKind.FORM_SCORE)
        return prs
    }
}

// ---------------------------------------------------------------------------
// 9. Fuzzy Matcher, Multi-Format CSV Importer & Offline AI Plan Bridge (GymMane)
// ---------------------------------------------------------------------------
object ExerciseFuzzyMatcher {
    private val SYNONYMS = mapOf(
        "ohp" to "overhead press",
        "rdl" to "romanian deadlift",
        "dl" to "deadlift",
        "db" to "dumbbell",
        "bb" to "barbell",
        "kb" to "kettlebell",
        "bw" to "bodyweight",
        "ez" to "ez bar",
        "bss" to "bulgarian split squat",
        "bp" to "bench press",
        "pushup" to "push up",
        "pullup" to "pull up",
        "chinup" to "pull up"
    )
    private val STOP_WORDS = setOf("the", "with", "on", "of", "and", "to", "a", "an", "in")

    fun normalizeTokens(raw: String): Set<String> {
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in STOP_WORDS }
        val expanded = mutableListOf<String>()
        for (tok in cleaned) {
            val sub = SYNONYMS[tok]
            if (sub != null) expanded.addAll(sub.split(" ")) else expanded.add(tok)
        }
        return expanded.toSet()
    }

    fun match(
        rawName: String,
        catalog: List<ExerciseDef>,
        equipmentHint: EquipmentKind? = null,
        muscleHint: MuscleGroup? = null
    ): ExerciseDef? {
        val qLower = rawName.trim().lowercase()
        if (qLower.isEmpty()) return null
        // Exact ID/name/alias fast path
        catalog.firstOrNull {
            it.id.equals(qLower, true) ||
                it.name.equals(qLower, true) ||
                it.aliases.any { a -> a.equals(qLower, true) }
        }?.let { return it }

        val qToks = normalizeTokens(qLower)
        if (qToks.isEmpty()) return null

        var best: ExerciseDef? = null
        var bestScore = 0.0
        for (def in catalog) {
            val candStrings = listOf(def.name) + def.aliases
            var localBest = 0.0
            for (cs in candStrings) {
                val cToks = normalizeTokens(cs)
                if (cToks.isEmpty()) continue
                val inter = qToks.intersect(cToks).size.toDouble()
                val score = inter / max(qToks.size, cToks.size) + 0.15 * (inter / qToks.size)
                if (score > localBest) localBest = score
            }
            if (equipmentHint != null && def.equipment == equipmentHint) localBest += 0.12
            if (muscleHint != null && def.primaryMuscle == muscleHint) localBest += 0.12
            if (localBest > bestScore) {
                bestScore = localBest
                best = def
            }
        }
        return if (bestScore >= 0.45) best else null
    }
}

data class CsvImportResult(
    val formatDetected: String,
    val sessions: List<WorkoutSession>,
    val importedSets: Int,
    val unmatchedNames: Set<String>
)

object MultiFormatCsvImporter {
    private val DATE_FORMATTERS: List<java.time.format.DateTimeFormatter> = listOf(
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", java.util.Locale.US)
    )
    private val DATE_ONLY_FORMATTERS: List<java.time.format.DateTimeFormatter> = listOf(
        java.time.format.DateTimeFormatter.ISO_LOCAL_DATE,
        java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("MM/dd/yyyy", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy", java.util.Locale.US),
        java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd", java.util.Locale.US)
    )

    /** Parses ISO, Strong, Hevy, and common locale date strings into epoch ms; null if unparseable. */
    fun parseDateToEpochMs(raw: String?): Long? {
        val cleaned = raw?.trim()?.trim('"').orEmpty()
        if (cleaned.isEmpty()) return null
        val zone = java.time.ZoneId.systemDefault()
        // ISO Offset / Zoned timestamps
        runCatching { return java.time.OffsetDateTime.parse(cleaned).toInstant().toEpochMilli() }
        runCatching { return java.time.ZonedDateTime.parse(cleaned).toInstant().toEpochMilli() }
        runCatching { return java.time.LocalDateTime.parse(cleaned).atZone(zone).toInstant().toEpochMilli() }
        // Date + time patterns
        for (fmt in DATE_FORMATTERS) {
            runCatching {
                return java.time.LocalDateTime.parse(cleaned, fmt).atZone(zone).toInstant().toEpochMilli()
            }
        }
        // Date-only patterns (also test first 10 chars for ISO prefix like "2026-12-01 ...")
        val candidates = if (cleaned.length >= 10) listOf(cleaned, cleaned.take(10)) else listOf(cleaned)
        for (cand in candidates) {
            for (fmt in DATE_ONLY_FORMATTERS) {
                runCatching {
                    return java.time.LocalDate.parse(cand, fmt).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                }
            }
        }
        return null
    }

    fun parseCsv(csvText: String, catalog: List<ExerciseDef>): CsvImportResult {
        val lines = csvText.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.size < 2) return CsvImportResult("Unknown", emptyList(), 0, emptySet())
        val headers = splitCsvLine(lines.first()).map { it.lowercase().trim() }

        fun findCol(vararg candidates: String): Int {
            for (c in candidates) {
                val idx = headers.indexOfFirst { it == c || it.contains(c) }
                if (idx >= 0) return idx
            }
            return -1
        }

        val format = when {
            headers.any { it == "title" } && headers.any { it == "exercise_title" } -> "Hevy"
            headers.any { it.contains("workout name") } && headers.any { it.contains("exercise name") } -> "Strong"
            headers.any { it == "category" } && headers.any { it.contains("weight (") } -> "FitNotes"
            headers.any { it == "exercise" } && headers.any { it == "weight" } -> "Generic / openGym"
            else -> "Generic CSV"
        }

        val dateIdx = findCol("start_time", "date")
        val titleIdx = findCol("title", "workout name", "session", "routine")
        val exIdx = findCol("exercise_title", "exercise name", "exercise")
        val weightIdx = findCol("weight_kg", "weight_lbs", "weight (kgs)", "weight (lbs)", "weight")
        val repsIdx = findCol("reps")
        val rpeIdx = findCol("rpe")
        val rirIdx = findCol("rir")
        val setTypeIdx = findCol("set_type", "set type")
        val isLbs = weightIdx >= 0 && headers[weightIdx].contains("lb")

        val grouped = linkedMapOf<String, MutableList<Pair<ExerciseDef, WorkoutSet>>>()
        val parsedTimestamps = mutableMapOf<String, Long>()
        val unmatched = linkedSetOf<String>()
        var importedSets = 0

        for (line in lines.drop(1)) {
            val cols = splitCsvLine(line)
            if (exIdx < 0 || exIdx >= cols.size) continue
            val rawEx = cols[exIdx].trim()
            val matched = ExerciseFuzzyMatcher.match(rawEx, catalog)
            if (matched == null) {
                unmatched.add(rawEx)
                continue
            }
            val rawDateFull = cols.getOrNull(dateIdx).orEmpty().trim()
            val parsedMs = parseDateToEpochMs(rawDateFull)
            val rawDateKey = rawDateFull.ifBlank { "Imported" }
            val rawTitle = cols.getOrNull(titleIdx).orEmpty().ifBlank { "Imported Workout" }
            val dateBucket = if (parsedMs != null && rawDateFull.length >= 10) {
                java.time.Instant.ofEpochMilli(parsedMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            } else rawDateKey.take(10)
            val key = "$dateBucket|$rawTitle"
            if (parsedMs != null && !parsedTimestamps.containsKey(key)) {
                parsedTimestamps[key] = parsedMs
            }

            val rawW = cols.getOrNull(weightIdx)?.toDoubleOrNull() ?: 0.0
            val wKg = round((if (isLbs) rawW * 0.45359237 else rawW) * 10.0) / 10.0
            val reps = cols.getOrNull(repsIdx)?.toDoubleOrNull()?.roundToInt() ?: 0
            val rpe = cols.getOrNull(rpeIdx)?.toDoubleOrNull()
            val rir = cols.getOrNull(rirIdx)?.toDoubleOrNull()
            val typeStr = cols.getOrNull(setTypeIdx).orEmpty().lowercase()
            val setType = when {
                typeStr.contains("warm") -> SetType.WARMUP
                typeStr.contains("drop") -> SetType.DROP
                typeStr.contains("fail") -> SetType.FAILURE
                else -> SetType.WORKING
            }
            val set = WorkoutSet(
                id = "imp_${importedSets}_$key".hashCode().toString(),
                setIndex = importedSets,
                setType = setType,
                weightKg = wKg,
                reps = reps,
                rpe = rpe,
                rir = rir,
                completed = true,
                completedAtMs = parsedMs ?: System.currentTimeMillis()
            )
            grouped.getOrPut(key) { mutableListOf() }.add(matched to set)
            importedSets++
        }

        val fallbackBaseTime = System.currentTimeMillis() - grouped.size * 86_400_000L
        val sessions = grouped.entries.mapIndexed { sIdx, (key, items) ->
            val title = key.substringAfter('|')
            val startedMs = parsedTimestamps[key] ?: (fallbackBaseTime + sIdx * 86_400_000L)
            val byEx = items.groupBy { it.first.id }
            val exList = byEx.entries.mapIndexed { eIdx, (_, pairs) ->
                val def = pairs.first().first
                val sets = pairs.mapIndexed { idx, p -> p.second.copy(setIndex = idx) }
                WorkoutExercise(
                    id = "imp_ex_${sIdx}_$eIdx",
                    exerciseId = def.id,
                    orderIndex = eIdx,
                    isUnilateral = def.isUnilateral,
                    isPairedDumbbell = def.isPairedDumbbell,
                    targetSets = sets.count { !it.setType.isWarmup }.coerceAtLeast(1),
                    sets = sets
                )
            }
            WorkoutSession(
                id = "imp_sess_${startedMs}_$sIdx",
                name = title,
                startedAtMs = startedMs,
                finishedAtMs = startedMs + 3_600_000L,
                exercises = exList
            )
        }.sortedBy { it.startedAtMs }
        return CsvImportResult(format, sessions, importedSets, unmatched)
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out.add(sb.toString().trim())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
        }
        out.add(sb.toString().trim())
        return out
    }
}

data class ParsedPlanResult(
    val routine: RoutineTemplate?,
    val matchedCount: Int,
    val unmatchedNames: List<String>
)

object OfflinePlanBridge {
    fun buildPrompt(place: GymPlace, catalog: List<ExerciseDef>): String {
        val eq = place.equipment.joinToString(", ") { it.label }
        val names = catalog.filter { it.equipment in place.equipment }.joinToString(", ") { it.name }
        return buildString {
            appendLine("Design a gym routine for me using ONLY my available equipment: $eq.")
            appendLine("Preferred exercises: $names")
            appendLine("Reply in plain lines like:")
            appendLine("Routine: Upper Hypertrophy")
            appendLine("- Barbell Bench Press | 3x6-10")
            appendLine("- Barbell Bent-Over Row | 3x8-12")
            appendLine("- Dumbbell Lateral Raise | 3x12-18")
        }
    }

    fun parsePastedPlan(text: String, catalog: List<ExerciseDef>): ParsedPlanResult {
        var name = "AI Imported Routine"
        val slots = mutableListOf<RoutineExerciseSlot>()
        val unmatched = mutableListOf<String>()

        val rxSetsReps = Regex("(\\d+)\\s*[xX×]\\s*(\\d+)(?:\\s*-\\s*(\\d+))?")
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            if (line.startsWith("Routine:", ignoreCase = true) || line.startsWith("#")) {
                name = line.removePrefix("Routine:").removePrefix("#").trim().ifBlank { name }
                continue
            }
            val cleaned = line.trimStart('-', '*', '•', ' ').trim()
            if (cleaned.length < 3) continue
            val exPart = cleaned.substringBefore('|').replace(rxSetsReps, "").trim().trimEnd(':', '-')
            val match = ExerciseFuzzyMatcher.match(exPart, catalog)
            if (match == null) {
                unmatched.add(exPart)
                continue
            }
            val sr = rxSetsReps.find(cleaned)
            val sets = sr?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 10) ?: 3
            val rMin = sr?.groupValues?.get(2)?.toIntOrNull()?.coerceIn(1, 50) ?: 8
            val rMax = sr?.groupValues?.get(3)?.toIntOrNull()?.coerceIn(rMin, 50) ?: (rMin + 2).coerceAtMost(20)
            if (slots.none { it.exerciseId == match.id }) {
                slots.add(
                    RoutineExerciseSlot(
                        exerciseId = match.id,
                        targetSets = sets,
                        targetRepMin = rMin,
                        targetRepMax = rMax,
                        restSeconds = if (match.isCompound) 120 else 75
                    )
                )
            }
        }
        val routine = if (slots.isNotEmpty()) {
            RoutineTemplate(
                id = "ai_${System.currentTimeMillis()}",
                name = name.take(40),
                splitTag = "AI Plan",
                slots = slots
            )
        } else null
        return ParsedPlanResult(routine, slots.size, unmatched)
    }
}
