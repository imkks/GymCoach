package com.evertrail.gymcoach.domain.workout

import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.PlateSolver
import com.evertrail.gymcoach.tracker.RoutineExerciseSlot
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure Kotlin gym-floor engines for Milestone M1:
 * - SupersetFlowEngine: auto-advances across superset/giant-set partners; fires rest only at end of round.
 * - WeightTypoGuard: catches suspicious load jumps (e.g., 1000 instead of 100).
 * - ForgottenWorkoutGuard: detects sessions left running for hours and suggests trimming to the last logged set.
 * - RoutineTemplateDiffEngine: detects swaps/adds/set-count edits and offers saving back to the routine template.
 * - EquipmentLoadSnapper: multi-bar defaults + custom machine weight stack snapping & stepping.
 * - AssistedBodyweightMath: unified load math for weighted/assisted bodyweight movements.
 */

// ---------------------------------------------------------------------------
// 1. Smart Superset Auto-Advance & End-of-Round Rest
// ---------------------------------------------------------------------------
data class SupersetNextStep(
    val shouldFireRest: Boolean,
    val restSeconds: Int,
    val nextExerciseIndex: Int,
    val roundCompleted: Boolean,
    val groupLabel: String?
)

object SupersetFlowEngine {
    fun onSetCompleted(
        exercises: List<WorkoutExercise>,
        completedExIdx: Int,
        completedSet: WorkoutSet
    ): SupersetNextStep {
        val current = exercises.getOrNull(completedExIdx)
            ?: return SupersetNextStep(false, 0, completedExIdx, false, null)

        // Warm-ups never trigger working rest or superset rotation.
        if (completedSet.setType.isWarmup) {
            return SupersetNextStep(false, 0, completedExIdx, false, current.supersetGroupId)
        }

        val groupId = current.supersetGroupId?.takeIf { it.isNotBlank() }
            ?: return SupersetNextStep(
                shouldFireRest = true,
                restSeconds = current.restSeconds,
                nextExerciseIndex = completedExIdx,
                roundCompleted = true,
                groupLabel = null
            )

        val groupIndices = exercises.indices.filter { exercises[it].supersetGroupId == groupId }
        if (groupIndices.size <= 1) {
            return SupersetNextStep(true, current.restSeconds, completedExIdx, true, groupId)
        }

        val currentDoneCount = current.completedWorkingSets().size
        val posInGroup = groupIndices.indexOf(completedExIdx).coerceAtLeast(0)

        // Find the next partner in circular order that is behind on completed working sets and still has open sets.
        for (offset in 1 until groupIndices.size) {
            val partnerIdx = groupIndices[(posInGroup + offset) % groupIndices.size]
            val partner = exercises[partnerIdx]
            if (partner.completedWorkingSets().size < currentDoneCount && partner.openWorkingSets().isNotEmpty()) {
                return SupersetNextStep(
                    shouldFireRest = false,
                    restSeconds = 0,
                    nextExerciseIndex = partnerIdx,
                    roundCompleted = false,
                    groupLabel = groupId
                )
            }
        }

        // All partners caught up for this round -> fire the longest rest in the group and cycle back to lead exercise.
        val groupRest = groupIndices.maxOf { exercises[it].restSeconds }
        return SupersetNextStep(
            shouldFireRest = true,
            restSeconds = groupRest,
            nextExerciseIndex = groupIndices.first(),
            roundCompleted = true,
            groupLabel = groupId
        )
    }
}

// ---------------------------------------------------------------------------
// 2. Weight Typo Guard
// ---------------------------------------------------------------------------
data class TypoWarning(
    val enteredKg: Double,
    val suggestedKg: Double?,
    val message: String
)

object WeightTypoGuard {
    fun check(
        exerciseId: String,
        enteredKg: Double,
        history: List<WorkoutSession>
    ): TypoWarning? {
        if (!enteredKg.isFinite() || enteredKg <= 0.0) return null

        val maxHistorical = history.flatMap { s ->
            s.exercises.filter { it.exerciseId == exerciseId }
                .flatMap { it.completedWorkingSets() }
                .map { it.weightKg }
        }.maxOrNull() ?: 0.0

        if (maxHistorical > 0.0 && enteredKg > maxHistorical * 1.35 && (enteredKg - maxHistorical) >= 15.0) {
            val tenth = enteredKg / 10.0
            val suggested = if (tenth in (maxHistorical * 0.5)..(maxHistorical * 1.25)) tenth else maxHistorical
            return TypoWarning(
                enteredKg = enteredKg,
                suggestedKg = (suggested * 10.0).roundToInt() / 10.0,
                message = "Logged ${fmt(enteredKg)} kg vs previous max ${fmt(maxHistorical)} kg. Did you mean ${fmt(suggested)} kg?"
            )
        }

        if (maxHistorical == 0.0 && enteredKg >= 400.0) {
            val tenth = (enteredKg / 10.0 * 10.0).roundToInt() / 10.0
            return TypoWarning(
                enteredKg = enteredKg,
                suggestedKg = tenth,
                message = "${fmt(enteredKg)} kg looks unusually high for a first log. Did you mean ${fmt(tenth)} kg?"
            )
        }

        return null
    }

    private fun fmt(v: Double): String =
        if (abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString()
        else String.format(java.util.Locale.US, "%.1f", v)
}

// ---------------------------------------------------------------------------
// 3. Forgotten-Workout Overnight Guard
// ---------------------------------------------------------------------------
data class ForgottenWorkoutAlert(
    val elapsedMinutes: Int,
    val suggestedFinishAtMs: Long,
    val reason: String
)

object ForgottenWorkoutGuard {
    private const val MS_PER_HOUR = 3_600_000L

    fun check(
        session: WorkoutSession,
        nowMs: Long = System.currentTimeMillis()
    ): ForgottenWorkoutAlert? {
        if (session.finishedAtMs != null) return null
        val wallMs = (nowMs - session.startedAtMs).coerceAtLeast(0L)
        if (session.isPaused && wallMs < 6 * MS_PER_HOUR) return null

        val lastSetMs = session.exercises
            .flatMap { it.sets }
            .mapNotNull { it.completedAtMs }
            .maxOrNull()

        val staleStart = wallMs >= 3 * MS_PER_HOUR
        val staleIdle = lastSetMs != null && (nowMs - lastSetMs) >= 2 * MS_PER_HOUR
        if (!staleStart && !staleIdle) return null

        val suggested = (lastSetMs ?: (session.startedAtMs + MS_PER_HOUR)).coerceAtMost(nowMs)
        val mins = (wallMs / 60_000L).toInt().coerceAtLeast(1)
        val reason = if (staleIdle) {
            val idleMin = ((nowMs - (lastSetMs ?: nowMs)) / 60_000L).toInt()
            "No sets logged in ${idleMin / 60}h ${idleMin % 60}m — trim end time to your last completed set?"
        } else {
            "Workout has been open for ${mins / 60}h ${mins % 60}m — finish at your last set or keep going?"
        }
        return ForgottenWorkoutAlert(elapsedMinutes = mins, suggestedFinishAtMs = suggested, reason = reason)
    }
}

// ---------------------------------------------------------------------------
// 4. Post-Workout Routine Template Diff Offer
// ---------------------------------------------------------------------------
data class RoutineUpdateOffer(
    val summary: String,
    val updatedRoutine: RoutineTemplate
)

object RoutineTemplateDiffEngine {
    fun computeOffer(session: WorkoutSession, savedRoutine: RoutineTemplate?): RoutineUpdateOffer? {
        if (savedRoutine == null || session.exercises.isEmpty()) return null

        val oldIds = savedRoutine.slots.map { it.exerciseId }
        val newIds = session.exercises.map { it.exerciseId }
        val oldSetCounts = savedRoutine.slots.map { it.targetSets }
        val newSetCounts = session.exercises.map { it.workingSets().size.coerceAtLeast(1) }
        val oldSs = savedRoutine.slots.map { it.supersetGroupId }
        val newSs = session.exercises.map { it.supersetGroupId }

        val idsChanged = oldIds != newIds
        val setsChanged = oldSetCounts != newSetCounts
        val ssChanged = oldSs != newSs
        if (!idsChanged && !setsChanged && !ssChanged) return null

        val oldById = savedRoutine.slots.associateBy { it.exerciseId }
        val updatedSlots = session.exercises.map { ex ->
            val prevSlot = oldById[ex.exerciseId]
            val workCount = ex.workingSets().size.coerceAtLeast(1)
            RoutineExerciseSlot(
                exerciseId = ex.exerciseId,
                targetSets = workCount,
                targetRepMin = prevSlot?.targetRepMin ?: ex.targetRepMin,
                targetRepMax = prevSlot?.targetRepMax ?: ex.targetRepMax,
                targetRir = prevSlot?.targetRir ?: ex.targetRir,
                restSeconds = ex.restSeconds,
                progressionPolicy = ex.progressionPolicy,
                supersetGroupId = ex.supersetGroupId,
                backupExerciseIds = ex.backupExerciseIds.ifEmpty { prevSlot?.backupExerciseIds.orEmpty() },
                setScheme = ex.setScheme,
                targetDurationSec = prevSlot?.targetDurationSec
            )
        }

        val parts = buildList {
            if (idsChanged) {
                val swapped = session.exercises.count { it.swappedFromExerciseId != null }
                if (swapped > 0) add("$swapped swap${if (swapped == 1) "" else "s"}")
                else add("exercise order/list")
            }
            if (setsChanged) add("set counts")
            if (ssChanged) add("supersets")
        }
        return RoutineUpdateOffer(
            summary = "Update \"${savedRoutine.name}\" with today's ${parts.joinToString(", ")}?",
            updatedRoutine = savedRoutine.copy(slots = updatedSlots)
        )
    }
}

// ---------------------------------------------------------------------------
// 5. Multi-Bar & Custom Machine Stack Snapper
// ---------------------------------------------------------------------------
object EquipmentLoadSnapper {
    fun barWeightFor(def: ExerciseDef, place: GymPlace): Double = when (def.equipment) {
        EquipmentKind.EZ_BAR -> place.barDefaults["ez_bar"] ?: 10.0
        EquipmentKind.BARBELL -> place.barDefaults["barbell"] ?: place.barWeightKg
        else -> place.barDefaults["barbell"] ?: place.barWeightKg
    }

    fun snapWeight(targetKg: Double, def: ExerciseDef, place: GymPlace): Double {
        if (targetKg <= 0.0) return 0.0
        val customStack = place.stackWeights[def.id]
        if (!customStack.isNullOrEmpty()) {
            val sorted = customStack.sorted()
            return sorted.filter { it <= targetKg + 0.01 }.maxOrNull() ?: sorted.first()
        }
        return when (def.equipment) {
            EquipmentKind.BARBELL, EquipmentKind.EZ_BAR ->
                PlateSolver.snapDownToLoadable(targetKg, barWeightFor(def, place), place.plateInventory)
            EquipmentKind.DUMBBELL ->
                PlateSolver.snapDownDumbbell(targetKg, place.ownedDumbbells)
            else -> (floor(targetKg / 2.5) * 2.5).coerceAtLeast(2.5)
        }
    }

    fun nextStackWeight(currentKg: Double, stack: List<Double>, stepUp: Boolean): Double {
        val sorted = stack.filter { it.isFinite() && it > 0.0 }.sorted().distinct()
        if (sorted.isEmpty()) return currentKg
        return if (stepUp) {
            sorted.firstOrNull { it > currentKg + 0.05 } ?: sorted.last()
        } else {
            sorted.lastOrNull { it < currentKg - 0.05 } ?: sorted.first()
        }
    }
}

// ---------------------------------------------------------------------------
// 6. Assisted & Weighted Bodyweight Math
// ---------------------------------------------------------------------------
object AssistedBodyweightMath {
    fun effectiveLoadKg(
        setWeightKg: Double,
        sessionBodyweightKg: Double,
        isBodyweight: Boolean,
        isAssisted: Boolean
    ): Double = when {
        isAssisted -> (sessionBodyweightKg - setWeightKg).coerceAtLeast(0.0)
        isBodyweight -> sessionBodyweightKg + setWeightKg
        else -> setWeightKg
    }
}
