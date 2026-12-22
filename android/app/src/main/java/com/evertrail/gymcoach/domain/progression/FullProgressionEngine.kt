package com.evertrail.gymcoach.domain.progression

import com.evertrail.gymcoach.domain.planning.ProgrammeWeek
import com.evertrail.gymcoach.domain.workout.EquipmentLoadSnapper
import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.LogMode
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.PlateSolver
import com.evertrail.gymcoach.tracker.PrDetector
import com.evertrail.gymcoach.tracker.ProgressionAction
import com.evertrail.gymcoach.tracker.ProgressionPolicy
import com.evertrail.gymcoach.tracker.ProgressionRecommendation
import com.evertrail.gymcoach.tracker.RoutineExerciseSlot
import com.evertrail.gymcoach.tracker.RpeE1rm
import com.evertrail.gymcoach.tracker.SetScheme
import com.evertrail.gymcoach.tracker.SetType
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Full 12+ policy progression engine with Form-Gated Overlay, RPE cap,
 * SetSchemeBuilder, PrRecomputer, and RepRangePrMatrix.
 * Pure Kotlin (no Android framework dependencies).
 */
object FullProgressionEngine {

    private data class GradedSession(
        val topWeight: Double,
        val hitAll: Boolean,
        val avgReps: Int,
        val minReps: Int,
        val totalReps: Int,
        val lastSetReps: Int,
        val minDurationSec: Int,
        val bestE1rm: Double?,
        val worstFormScore: Int?,
        val maxVelLossPct: Double?,
        val worstTrendDelta: Int?,
        val topFix: String?,
        val avgRir: Double?,
        val completedSetsCount: Int
    )

    private val LOWER_MUSCLES = setOf(
        MuscleGroup.QUADS,
        MuscleGroup.HAMSTRINGS,
        MuscleGroup.GLUTES,
        MuscleGroup.LOWER_BACK,
        MuscleGroup.ADDUCTORS
    )

    fun recommendNext(
        exerciseDef: ExerciseDef,
        config: WorkoutExercise,
        history: List<WorkoutSession>,
        place: GymPlace,
        formOverlayEnabled: Boolean = true,
        targetDurationSec: Int? = null
    ): ProgressionRecommendation {
        val inc = exerciseDef.defaultIncrementKg.coerceAtLeast(0.5)
        val requiredSets = config.targetSets.coerceAtLeast(1)

        // Exclude deload and noProg sessions so they never cause false stalls or resets.
        val relevant = history
            .filter { !it.isDeload && !it.noProg }
            .sortedBy { it.startedAtMs }
            .mapNotNull { session ->
                val ex = session.exercises.firstOrNull { it.exerciseId == config.exerciseId } ?: return@mapNotNull null
                val work = ex.workingSets().filter { it.completed }
                if (work.isEmpty()) return@mapNotNull null
                // Grade ONLY prescribed working sets (extra backoff/drop sets never trigger a stall).
                // For TRIPLE progression, allow straight/top working sets up to maxSets (targetSets + 2, capped at 6).
                val maxGradable = if (config.progressionPolicy == ProgressionPolicy.TRIPLE) {
                    (requiredSets + 2).coerceAtMost(6)
                } else {
                    requiredSets
                }
                val eligible = if (config.progressionPolicy == ProgressionPolicy.TRIPLE) {
                    work.filter { it.setType == SetType.WORKING || it.setType == SetType.TOP }.ifEmpty { work }
                } else {
                    work
                }
                val graded = eligible.take(maxGradable)
                val enough = graded.size >= requiredSets
                val topWeight = graded.maxOfOrNull { it.weightKg } ?: 0.0
                val repList = graded.map { it.effectiveReps(ex.isUnilateral) }
                val hitAll = enough && repList.all { it >= config.targetRepMax }
                val avgReps = repList.average().roundToInt()
                val minReps = repList.minOrNull() ?: 0
                val totalReps = repList.sum()
                val lastSetReps = repList.lastOrNull() ?: 0
                val minDur = graded.map { it.durationSec ?: it.effectiveReps(ex.isUnilateral) }.minOrNull() ?: 0
                val bestE1rm = graded.mapNotNull {
                    RpeE1rm.estimate1Rm(it.weightKg, it.reps, it.rpe, it.rir, ex.isUnilateral, it.leftReps, it.rightReps)
                }.maxOrNull()
                val forms = graded.mapNotNull { it.linkedForm }
                val worstScore = forms.mapNotNull { it.setScore }.minOrNull()
                val maxVelLoss = forms.mapNotNull { it.velocityLossPct }.maxOrNull()
                val worstTrend = forms.mapNotNull { it.scoreTrendDelta }.minOrNull()
                val topFix = forms.firstOrNull { !it.topFix.isNullOrBlank() }?.topFix
                val rirs = graded.mapNotNull { it.rir ?: it.rpe?.let { rpe -> 10.0 - rpe } }
                val avgRir = if (rirs.isNotEmpty()) rirs.average() else null
                GradedSession(
                    topWeight = topWeight,
                    hitAll = hitAll,
                    avgReps = avgReps,
                    minReps = minReps,
                    totalReps = totalReps,
                    lastSetReps = lastSetReps,
                    minDurationSec = minDur,
                    bestE1rm = bestE1rm,
                    worstFormScore = worstScore,
                    maxVelLossPct = maxVelLoss,
                    worstTrendDelta = worstTrend,
                    topFix = topFix,
                    avgRir = avgRir,
                    completedSetsCount = graded.size
                )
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
                why = "Manual progression active — repeat ${fmtW(last.topWeight)} kg x ${config.targetRepMin}-${config.targetRepMax}."
            )
        }

        // Universal Form-Gated Overlay (active for FORM_GATED or any policy with recorded form scores).
        val overlayActive = config.progressionPolicy == ProgressionPolicy.FORM_GATED ||
            (formOverlayEnabled && last.worstFormScore != null)
        val formBroken = (last.worstFormScore != null && last.worstFormScore < 65) ||
            ((last.maxVelLossPct ?: 0.0) > 38.0 && (last.worstTrendDelta ?: 0) <= -10)
        if (overlayActive && formBroken) {
            val reduced = snapLoad(last.topWeight * 0.95, inc, exerciseDef, place)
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
                why = "$detail -> drop 5% to ${fmtW(reduced)} kg.$cue"
            )
        }

        // Check form hold (score 65..79 when reps were hit).
        val formHold = overlayActive && last.hitAll && last.worstFormScore != null && last.worstFormScore in 65..79
        if (formHold) {
            val cue = last.topFix?.let { " Focus: $it" } ?: " Clean up tempo before adding weight."
            return ProgressionRecommendation(
                nextWeightKg = last.topWeight,
                nextRepTarget = config.targetRepMax,
                action = ProgressionAction.HOLD_FORM,
                why = "Hit ${config.targetRepMax} reps, but Form ${last.worstFormScore}/100 (<80) -> hold ${fmtW(last.topWeight)} kg.$cue"
            )
        }

        // RPE cap check (config.rpeCap overrides default 9.5 on RPE_CEILING).
        val effectiveRpeCap = config.rpeCap ?: if (config.progressionPolicy == ProgressionPolicy.RPE_CEILING) 9.5 else null
        if (effectiveRpeCap != null && last.hitAll && last.avgRir != null) {
            val actualRpe = 10.0 - last.avgRir
            if (actualRpe > effectiveRpeCap + 0.01) {
                return ProgressionRecommendation(
                    nextWeightKg = last.topWeight,
                    nextRepTarget = config.targetRepMax,
                    action = ProgressionAction.KEEP,
                    why = "Hit target reps at RPE ${fmtW(actualRpe)} (above cap ${fmtW(effectiveRpeCap)}) — hold ${fmtW(last.topWeight)} kg to consolidate."
                )
            }
        }

        val consecutiveMisses = relevant.asReversed().takeWhile { !it.hitAll }.size

        return when (config.progressionPolicy) {
            ProgressionPolicy.OFF -> error("handled above")

            ProgressionPolicy.LINEAR -> recommendLinear(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.GREYSKULL -> recommendGreyskull(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.DOUBLE,
            ProgressionPolicy.FORM_GATED,
            ProgressionPolicy.RPE_CEILING -> recommendDouble(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.STEADY -> recommendSteady(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.TRIPLE -> recommendTriple(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.UNDULATING -> recommendUndulating(relevant, config, inc, exerciseDef, place)

            ProgressionPolicy.DENSITY -> recommendDensity(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.LADDER -> recommendLadder(last, consecutiveMisses, config, inc, exerciseDef, place)

            ProgressionPolicy.TIME -> recommendTime(last, config, inc, exerciseDef, targetDurationSec)

            ProgressionPolicy.WENDLER -> recommendWendler(relevant, config, exerciseDef, place)

            ProgressionPolicy.ACCUMULATION -> recommendAccumulation(relevant, config, inc)
        }
    }

    private fun recommendLinear(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        if (last.hitAll) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMax,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Clean ${cfg.targetSets}x${cfg.targetRepMax} -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg."
            )
        }
        if (misses >= 3) {
            val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "$misses consecutive misses -> reset -10% to ${fmtW(reset)} kg and rebuild."
            )
        }
        val targetReps = (last.avgReps + 1).coerceIn(cfg.targetRepMin, cfg.targetRepMax)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = targetReps,
            action = ProgressionAction.ADD_REPS,
            why = "Hold ${fmtW(last.topWeight)} kg and aim for $targetReps reps across ${cfg.targetSets} sets."
        )
    }

    private fun recommendGreyskull(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        if (last.hitAll && last.lastSetReps >= cfg.targetRepMax * 2) {
            val jump = inc * 2.0
            val nextW = PlateSolver.addStep(last.topWeight, jump, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMax,
                action = ProgressionAction.ADD_WEIGHT,
                why = "AMRAP crushed (${last.lastSetReps} reps >= ${cfg.targetRepMax * 2}) -> double jump +${fmtW(jump)} kg to ${fmtW(nextW)} kg."
            )
        }
        if (last.hitAll) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMax,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Hit Greyskull target -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg."
            )
        }
        // Greyskull LP resets on a single missed session.
        val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
        return ProgressionRecommendation(
            nextWeightKg = reset,
            nextRepTarget = cfg.targetRepMin,
            action = ProgressionAction.DELOAD_STALL,
            why = "$misses missed session -> Greyskull -10% reset to ${fmtW(reset)} kg (AMRAP last set)."
        )
    }

    private fun recommendDouble(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        if (last.hitAll) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            val formNote = last.worstFormScore?.let { " + Form $it/100" } ?: ""
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Clean ${cfg.targetSets}x${cfg.targetRepMax}$formNote -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg."
            )
        }
        if (misses >= 3) {
            val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "$misses consecutive misses -> reset -10% to ${fmtW(reset)} kg and rebuild."
            )
        }
        val targetReps = (last.avgReps + 1).coerceIn(cfg.targetRepMin, cfg.targetRepMax)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = targetReps,
            action = ProgressionAction.ADD_REPS,
            why = "Hold ${fmtW(last.topWeight)} kg and aim for $targetReps reps across ${cfg.targetSets} sets."
        )
    }

    private fun recommendSteady(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        if (last.hitAll) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.ADD_WEIGHT,
                why = "All sets hit ${cfg.targetRepMax} -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg."
            )
        }
        if (misses >= 3) {
            val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "$misses consecutive misses -> reset -10% to ${fmtW(reset)} kg."
            )
        }
        val nextAllSetsRep = (last.minReps + 1).coerceIn(cfg.targetRepMin, cfg.targetRepMax)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = nextAllSetsRep,
            action = ProgressionAction.ADD_REPS,
            why = "Steady build: bring every set up to $nextAllSetsRep reps at ${fmtW(last.topWeight)} kg."
        )
    }

    private fun recommendTriple(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        val maxSets = (cfg.targetSets + 2).coerceAtMost(6)
        if (last.hitAll) {
            if (last.completedSetsCount < maxSets) {
                val nextSets = last.completedSetsCount + 1
                return ProgressionRecommendation(
                    nextWeightKg = last.topWeight,
                    nextRepTarget = cfg.targetRepMax,
                    action = ProgressionAction.ADD_REPS,
                    why = "Triple progression: add 1 set -> ${nextSets}x${cfg.targetRepMax} at ${fmtW(last.topWeight)} kg.",
                    nextSetTarget = nextSets
                )
            }
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Maxed ${maxSets}x${cfg.targetRepMax} -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg, reset to ${cfg.targetSets}x${cfg.targetRepMin}.",
                nextSetTarget = cfg.targetSets
            )
        }
        if (misses >= 3) {
            val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "$misses consecutive misses -> reset -10% to ${fmtW(reset)} kg.",
                nextSetTarget = cfg.targetSets
            )
        }
        val nextReps = (last.avgReps + 1).coerceIn(cfg.targetRepMin, cfg.targetRepMax)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = nextReps,
            action = ProgressionAction.ADD_REPS,
            why = "Triple progression: build reps toward ${cfg.targetRepMax} (${nextReps} next) before adding a set.",
            nextSetTarget = last.completedSetsCount.coerceAtLeast(cfg.targetSets)
        )
    }

    private fun recommendUndulating(
        relevant: List<GradedSession>,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        val last = relevant.last()
        val lastHeavy = relevant.filterIndexed { idx, _ -> idx % 3 == 0 }.lastOrNull()
        val baseWeight = if (lastHeavy != null && lastHeavy.hitAll) {
            PlateSolver.addStep(lastHeavy.topWeight, inc, inc)
        } else {
            lastHeavy?.topWeight ?: last.topWeight
        }
        val phase = relevant.size % 3
        val midReps = ((cfg.targetRepMin + cfg.targetRepMax) / 2.0).roundToInt()
        return when (phase) {
            0 -> ProgressionRecommendation(
                nextWeightKg = baseWeight,
                nextRepTarget = cfg.targetRepMin,
                action = if (baseWeight > (lastHeavy?.topWeight ?: 0.0)) ProgressionAction.ADD_WEIGHT else ProgressionAction.KEEP,
                why = "DUP Heavy day: ${fmtW(baseWeight)} kg x ${cfg.targetRepMin} reps."
            )
            1 -> {
                val modW = snapLoad(baseWeight * 0.90, inc, def, place)
                ProgressionRecommendation(
                    nextWeightKg = modW,
                    nextRepTarget = midReps,
                    action = ProgressionAction.KEEP,
                    why = "DUP Moderate day: ${fmtW(modW)} kg (90%) x $midReps reps."
                )
            }
            else -> {
                val lightW = snapLoad(baseWeight * 0.825, inc, def, place)
                ProgressionRecommendation(
                    nextWeightKg = lightW,
                    nextRepTarget = cfg.targetRepMax,
                    action = ProgressionAction.KEEP,
                    why = "DUP Light/Volume day: ${fmtW(lightW)} kg (82.5%) x ${cfg.targetRepMax} reps."
                )
            }
        }
    }

    private fun recommendDensity(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        val goalTotal = cfg.targetSets.coerceAtLeast(1) * cfg.targetRepMax
        if (last.totalReps >= goalTotal) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Hit ${last.totalReps}/$goalTotal total reps -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg."
            )
        }
        if (misses >= 3) {
            val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "$misses misses on density goal -> reset -10% to ${fmtW(reset)} kg."
            )
        }
        val nextTotal = (last.totalReps + 2).coerceAtMost(goalTotal)
        val perSet = (nextTotal.toDouble() / cfg.targetSets.coerceAtLeast(1)).roundToInt()
            .coerceIn(cfg.targetRepMin, cfg.targetRepMax)
        val restHint = (cfg.restSeconds - 15).coerceAtLeast(45)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = perSet,
            action = ProgressionAction.ADD_REPS,
            why = "Density: hit $nextTotal total reps (trim rest toward ${restHint}s) at ${fmtW(last.topWeight)} kg."
        )
    }

    private fun recommendLadder(
        last: GradedSession,
        misses: Int,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        if (last.hitAll) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Cleared top ladder rung (${cfg.targetRepMax}) -> +${fmtW(inc)} kg, restart rung at ${cfg.targetRepMin}."
            )
        }
        if (misses >= 3) {
            val reset = snapLoad(last.topWeight * 0.90, inc, def, place)
            return ProgressionRecommendation(
                nextWeightKg = reset,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.DELOAD_STALL,
                why = "Ladder stalled ($misses misses) -> reset -10% to ${fmtW(reset)} kg."
            )
        }
        val nextRung = (last.minReps + 1).coerceIn(cfg.targetRepMin, cfg.targetRepMax)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = nextRung,
            action = ProgressionAction.ADD_REPS,
            why = "Ladder climb: reach rung $nextRung (goal ${cfg.targetRepMax}) at ${fmtW(last.topWeight)} kg."
        )
    }

    private fun recommendTime(
        last: GradedSession,
        cfg: WorkoutExercise,
        inc: Double,
        def: ExerciseDef,
        targetDurationSec: Int?
    ): ProgressionRecommendation {
        val goalSec = (targetDurationSec ?: cfg.targetRepMax).coerceAtLeast(10)
        if (last.minDurationSec >= goalSec) {
            if (def.isBodyweight) {
                val nextSec = goalSec + 5
                return ProgressionRecommendation(
                    nextWeightKg = last.topWeight,
                    nextRepTarget = nextSec,
                    action = ProgressionAction.ADD_REPS,
                    why = "Held all sets >= ${goalSec}s -> progress to ${nextSec}s holds.",
                    nextDurationSec = nextSec
                )
            }
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = goalSec,
                action = ProgressionAction.ADD_WEIGHT,
                why = "Held all sets >= ${goalSec}s -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg.",
                nextDurationSec = goalSec
            )
        }
        val nextSec = (last.minDurationSec + 5).coerceAtMost(goalSec)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = nextSec,
            action = ProgressionAction.ADD_REPS,
            why = "Build hold duration: aim for ${nextSec}s (goal ${goalSec}s).",
            nextDurationSec = nextSec
        )
    }

    private fun recommendWendler(
        relevant: List<GradedSession>,
        cfg: WorkoutExercise,
        def: ExerciseDef,
        place: GymPlace
    ): ProgressionRecommendation {
        val completedCycles = relevant.size / 4
        val week = (relevant.size % 4) + 1
        val isLower = def.primaryMuscle in LOWER_MUSCLES
        val cycleBump = if (isLower) 5.0 else 2.5
        val bestEst = relevant.mapNotNull { it.bestE1rm }.maxOrNull()
        val baseTm = cfg.trainingMaxKg ?: ((bestEst ?: relevant.last().topWeight) * 0.90)
        val effectiveTm = baseTm + completedCycles * cycleBump

        val (pct, reps, label) = when (week) {
            1 -> Triple(0.85, 5, "5s week (85% TM x 5+)")
            2 -> Triple(0.90, 3, "3s week (90% TM x 3+)")
            3 -> Triple(0.95, 1, "5/3/1 week (95% TM x 1+)")
            else -> Triple(0.60, 5, "Deload week (60% TM x 5)")
        }
        val prescribed = snapLoad(effectiveTm * pct, def.defaultIncrementKg.coerceAtLeast(0.5), def, place)
        return ProgressionRecommendation(
            nextWeightKg = prescribed,
            nextRepTarget = reps,
            action = if (week == 4) ProgressionAction.KEEP else ProgressionAction.ADD_WEIGHT,
            why = "5/3/1 Cycle ${completedCycles + 1} $label -> ${fmtW(prescribed)} kg (TM ${fmtW(effectiveTm)} kg)."
        )
    }

    private fun recommendAccumulation(
        relevant: List<GradedSession>,
        cfg: WorkoutExercise,
        inc: Double
    ): ProgressionRecommendation {
        val last = relevant.last()
        val weekIndex = relevant.size % 4
        val baseSets = cfg.targetSets.coerceAtLeast(1)
        if (weekIndex == 0 && last.hitAll) {
            val nextW = PlateSolver.addStep(last.topWeight, inc, inc)
            return ProgressionRecommendation(
                nextWeightKg = nextW,
                nextRepTarget = cfg.targetRepMin,
                action = ProgressionAction.ADD_WEIGHT,
                why = "4-week accumulation complete -> +${fmtW(inc)} kg to ${fmtW(nextW)} kg, reset to $baseSets sets.",
                nextSetTarget = baseSets
            )
        }
        val targetSets = (baseSets + weekIndex).coerceAtMost(8)
        return ProgressionRecommendation(
            nextWeightKg = last.topWeight,
            nextRepTarget = cfg.targetRepMin,
            action = ProgressionAction.ADD_REPS,
            why = "Accumulation W${weekIndex + 1}/4: ramp volume to $targetSets sets at ${fmtW(last.topWeight)} kg.",
            nextSetTarget = targetSets
        )
    }

    fun snapLoad(rawKg: Double, inc: Double, def: ExerciseDef, place: GymPlace): Double {
        if (rawKg <= 0.0) return 0.0
        val customStack = place.stackWeights[def.id]
        if (!customStack.isNullOrEmpty()) {
            return EquipmentLoadSnapper.snapWeight(rawKg, def, place)
        }
        return when (def.equipment) {
            EquipmentKind.BARBELL, EquipmentKind.EZ_BAR ->
                PlateSolver.snapDownToLoadable(rawKg, EquipmentLoadSnapper.barWeightFor(def, place), place.plateInventory)
            EquipmentKind.DUMBBELL ->
                PlateSolver.snapDownDumbbell(rawKg, place.ownedDumbbells)
            else -> max(inc, floor(rawKg / inc) * inc)
        }
    }

    private fun fmtW(v: Double): String =
        if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString()
        else String.format(java.util.Locale.US, "%.1f", v)
}

/**
 * Generates initial working sets respecting SetScheme (STRAIGHT, TOPSET_BACKOFF, PYRAMID),
 * deload reductions, and active ProgrammeWeek multipliers.
 */
object SetSchemeBuilder {
    fun buildWorkingSets(
        slot: RoutineExerciseSlot,
        baseWeightKg: Double,
        def: ExerciseDef?,
        place: GymPlace,
        sessionNowMs: Long,
        exIdx: Int,
        deload: Boolean = false,
        programmeWeek: ProgrammeWeek? = null,
        ghostSets: List<WorkoutSet> = emptyList(),
        recommendedReps: Int? = null
    ): List<WorkoutSet> {
        val baseCount = when {
            deload -> (slot.targetSets * 0.6).roundToInt().coerceAtLeast(1)
            programmeWeek != null -> (slot.targetSets * programmeWeek.setMultiplier).roundToInt().coerceAtLeast(1)
            else -> slot.targetSets.coerceAtLeast(1)
        }
        val targetRir = programmeWeek?.let { (10.0 - it.targetRpe).coerceIn(0.0, 5.0) } ?: slot.targetRir
        val defaultReps = recommendedReps ?: slot.targetRepMin

        fun snap(w: Double): Double {
            if (w <= 0.0 || def == null) return w.coerceAtLeast(0.0)
            return FullProgressionEngine.snapLoad(w, def.defaultIncrementKg.coerceAtLeast(0.5), def, place)
        }

        val resolvedScheme = if (deload) SetScheme.STRAIGHT else slot.setScheme
        return (0 until baseCount).map { sIdx ->
            val ghost = ghostSets.getOrNull(sIdx)
            val useBase = if (baseWeightKg > 0.0) baseWeightKg else (ghost?.weightKg ?: 0.0)
            val (setType, rawWeight, reps) = when (resolvedScheme) {
                SetScheme.STRAIGHT -> Triple(
                    SetType.WORKING,
                    useBase,
                    ghost?.reps ?: defaultReps
                )
                SetScheme.TOPSET_BACKOFF -> if (sIdx == 0) {
                    Triple(SetType.TOP, useBase, slot.targetRepMin)
                } else {
                    Triple(SetType.BACKOFF, useBase * 0.88, slot.targetRepMax)
                }
                SetScheme.PYRAMID -> {
                    val pct = when {
                        baseCount <= 1 -> 1.0
                        sIdx == baseCount - 1 -> 1.0
                        sIdx == 0 -> 0.85
                        else -> 0.85 + 0.15 * (sIdx.toDouble() / (baseCount - 1))
                    }
                    val repLerp = (slot.targetRepMax - ((slot.targetRepMax - slot.targetRepMin) * sIdx / max(1, baseCount - 1)))
                    Triple(SetType.WORKING, useBase * pct, repLerp)
                }
            }
            WorkoutSet(
                id = "ws_${sessionNowMs}_${exIdx}_$sIdx",
                setIndex = sIdx,
                setType = setType,
                weightKg = snap(rawWeight),
                reps = reps,
                rir = targetRir,
                rpe = (10.0 - targetRir).coerceIn(5.0, 10.0),
                durationSec = if (def?.logMode == LogMode.TIME) slot.targetDurationSec ?: 30 else null
            )
        }
    }
}

/**
 * Recomputes all PR badges chronologically across history whenever a past workout
 * is edited, deleted, merged, backfilled, or duplicate exercises are merged.
 */
object PrRecomputer {
    fun recomputeHistoryPrs(history: List<WorkoutSession>): List<WorkoutSession> {
        val sorted = history.sortedBy { it.startedAtMs }
        val accumulated = mutableListOf<WorkoutSession>()
        val result = ArrayList<WorkoutSession>(sorted.size)

        for (session in sorted) {
            val updatedExercises = session.exercises.map { ex ->
                val seenInEx = mutableListOf<WorkoutSet>()
                val updatedSets = ex.sets.map { s ->
                    if (!s.completed || s.setType.isWarmup) {
                        s.copy(prBadges = emptyList())
                    } else {
                        val badges = PrDetector.detectPrs(
                            exerciseId = ex.exerciseId,
                            candidate = s,
                            isUnilateral = ex.isUnilateral,
                            isPairedDumbbell = ex.isPairedDumbbell,
                            history = accumulated,
                            currentSessionOthers = seenInEx
                        )
                        val updated = s.copy(prBadges = badges)
                        seenInEx.add(updated)
                        updated
                    }
                }
                ex.copy(sets = updatedSets)
            }
            val updatedSession = session.copy(exercises = updatedExercises)
            accumulated.add(updatedSession)
            result.add(updatedSession)
        }
        return result
    }
}

/**
 * Rep-range PR Matrix entry for Exercise Detail (1/3/5/8/10/12RM + form quality).
 */
data class RepRangePrEntry(
    val repBucket: Int,
    val bestWeightKg: Double?,
    val achievedReps: Int?,
    val bestFormScoreAtWeight: Int?,
    val achievedAtMs: Long?
)

object RepRangePrMatrix {
    val BUCKETS = listOf(1, 3, 5, 8, 10, 12)

    fun compute(exerciseId: String, history: List<WorkoutSession>): List<RepRangePrEntry> {
        val bestByBucket = linkedMapOf<Int, RepRangePrEntry>()
        BUCKETS.forEach { b ->
            bestByBucket[b] = RepRangePrEntry(b, null, null, null, null)
        }
        for (session in history) {
            for (ex in session.exercises) {
                if (ex.exerciseId != exerciseId) continue
                for (set in ex.completedWorkingSets()) {
                    val reps = set.effectiveReps(ex.isUnilateral)
                    if (reps <= 0 || set.weightKg <= 0.0) continue
                    val formScore = set.linkedForm?.setScore
                    for (bucket in BUCKETS) {
                        if (reps >= bucket) {
                            val cur = bestByBucket[bucket]!!
                            val curW = cur.bestWeightKg ?: -1.0
                            val isBetterWeight = set.weightKg > curW
                            val isSameWeightBetterForm = abs(set.weightKg - curW) < 0.01 &&
                                (formScore != null && (cur.bestFormScoreAtWeight == null || formScore > cur.bestFormScoreAtWeight))
                            if (isBetterWeight || isSameWeightBetterForm) {
                                bestByBucket[bucket] = RepRangePrEntry(
                                    repBucket = bucket,
                                    bestWeightKg = set.weightKg,
                                    achievedReps = reps,
                                    bestFormScoreAtWeight = formScore,
                                    achievedAtMs = set.completedAtMs ?: session.startedAtMs
                                )
                            }
                        }
                    }
                }
            }
        }
        return BUCKETS.map { bestByBucket[it]!! }
    }
}
