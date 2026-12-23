package com.evertrail.gymcoach.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Routine repository (Batch 2): seeded starter templates plus user routines.
 * Soft-delete via `deletedAt`; `updatedAt` bumped on every mutation.
 */
class RoutineRepository(private val db: GymCoachDatabase) {

    private val routineDao = db.routineDao()
    private val routineExerciseDao = db.routineExerciseDao()

    /** All non-deleted routines (templates first, then by name). */
    val routines: Flow<List<RoutineEntity>> = routineDao.observeAll()

    fun observeRoutineExercises(routineId: String): Flow<List<RoutineExerciseEntity>> =
        routineExerciseDao.observeForRoutine(routineId)

    /**
     * Seeds the [RoutineTemplates] starter routines on first run only.
     * Idempotent: once any template row exists — including a
     * soft-deleted one — this is a no-op, so deleting every starter
     * routine is respected forever instead of resurrecting them (with
     * their original contents, overwriting the user's edits) on the
     * next launch. Safe to call on every start, after the exercise
     * catalog has been seeded.
     */
    suspend fun ensureTemplatesSeeded() {
        db.withTransaction {
            val anyTemplateEver = routineDao.getAllIncludingDeleted()
                .any { it.isTemplate }
            if (anyTemplateEver) return@withTransaction
            val now = System.currentTimeMillis()
            RoutineTemplates.routineEntities(now).forEach { routineDao.upsert(it) }
            routineExerciseDao.upsertAll(RoutineTemplates.routineExerciseEntities(now))
        }
    }

    /**
     * Creates an empty user routine after the existing ones. A blank name
     * becomes "Untitled Routine".
     */
    suspend fun createRoutine(name: String): RoutineEntity {
        val now = System.currentTimeMillis()
        val routine = RoutineEntity(
            id = Ids.newId(),
            name = name.trim().ifBlank { "Untitled Routine" },
            notes = "",
            isTemplate = false,
            orderIndex = nextOrderIndex(),
            createdAt = now,
            updatedAt = now
        )
        routineDao.upsert(routine)
        return routine
    }

    /** Renames a routine; no-op if it does not exist. Blank names are ignored.
     *  Read-modify-write runs in one transaction so a concurrent edit
     *  (notes/order) is never overwritten by a stale copy. */
    suspend fun renameRoutine(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        db.withTransaction {
            val routine = routineDao.getById(id) ?: return@withTransaction
            routineDao.upsert(
                routine.copy(name = trimmed, updatedAt = System.currentTimeMillis())
            )
        }
    }

    /**
     * Duplicates a routine with its exercises: name + " copy", never a
     * template, superset groups re-keyed so the copy's groups are
     * independent. Throws [NoSuchElementException] if the source routine
     * does not exist or was deleted.
     */
    suspend fun duplicateRoutine(id: String): RoutineEntity {
        // Computed before the transaction: nextOrderIndex collects a Flow,
        // which must not run inside withTransaction.
        val orderIndex = nextOrderIndex()
        return db.withTransaction {
            val source = routineDao.getById(id)
                ?: throw NoSuchElementException("Routine not found: $id")
            val now = System.currentTimeMillis()
            val copy = RoutineEntity(
                id = Ids.newId(),
                name = "${source.name} copy",
                notes = source.notes,
                isTemplate = false,
                orderIndex = orderIndex,
                createdAt = now,
                updatedAt = now
            )
            routineDao.upsert(copy)
            val groupIds = mutableMapOf<String, String>()
            val items = routineExerciseDao.getForRoutine(source.id).map { item ->
                item.copy(
                    id = Ids.newId(),
                    routineId = copy.id,
                    supersetGroupId = item.supersetGroupId?.let { groupId ->
                        groupIds.getOrPut(groupId) { Ids.newId() }
                    },
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null
                )
            }
            routineExerciseDao.upsertAll(items)
            copy
        }
    }

    /** Soft-deletes a routine and all of its exercises. */
    suspend fun deleteRoutine(id: String) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            routineExerciseDao.softDeleteForRoutine(id, now)
            routineDao.softDelete(id, now)
        }
    }

    /**
     * Appends an exercise to a routine with default targets (3 sets, no rep
     * range or rest override — edit via [updateRoutineExercise]).
     */
    suspend fun addExercise(
        routineId: String,
        exerciseId: String
    ): RoutineExerciseEntity = db.withTransaction {
        // Refuse to attach to a deleted/missing routine or exercise:
        // the row would be invisible in every flow (silent data loss)
        // or fail the foreign key with an opaque SQLite error.
        routineDao.getById(routineId)
            ?: throw NoSuchElementException("Routine not found: $routineId")
        db.exerciseDao().getById(exerciseId)
            ?: throw NoSuchElementException("Exercise not found: $exerciseId")
        val now = System.currentTimeMillis()
        val existing = routineExerciseDao.getForRoutine(routineId)
        val item = RoutineExerciseEntity(
            id = Ids.newId(),
            routineId = routineId,
            exerciseId = exerciseId,
            orderIndex = (existing.maxOfOrNull { it.orderIndex } ?: -1) + 1,
            targetSets = 3,
            targetRepsMin = null,
            targetRepsMax = null,
            restSec = null,
            createdAt = now,
            updatedAt = now
        )
        routineExerciseDao.upsert(item)
        item
    }

    /**
     * Persists target edits to a routine exercise, bumping `updatedAt`.
     * Only the editable target fields are taken from [item]: identity
     * fields (routine, exercise, order, creation, deletion) come from
     * the stored row, so a stale UI copy can neither resurrect a
     * removed item, move it to another routine, nor create a row that
     * never existed. No-op if the item is gone or deleted. Targets are
     * clamped to the ranges the steppers offer, and a reps range is
     * kept ordered. Routine edits never touch workout history, which
     * holds its own copies.
     */
    suspend fun updateRoutineExercise(item: RoutineExerciseEntity) {
        db.withTransaction {
            val stored = routineExerciseDao.getAllIncludingDeleted()
                .firstOrNull { it.id == item.id && it.deletedAt == null }
                ?: return@withTransaction
            val repsMin = item.targetRepsMin?.coerceIn(1, 100)
            val repsMax = item.targetRepsMax?.coerceIn(1, 100)
            routineExerciseDao.upsert(
                stored.copy(
                    targetSets = item.targetSets.coerceIn(1, 20),
                    targetRepsMin = repsMin,
                    targetRepsMax = if (repsMin != null && repsMax != null) {
                        maxOf(repsMin, repsMax)
                    } else {
                        repsMax
                    },
                    restSec = item.restSec?.coerceIn(0, 600),
                    supersetGroupId = item.supersetGroupId,
                    notes = item.notes,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** Soft-deletes a routine exercise. */
    suspend fun removeRoutineExercise(id: String) {
        routineExerciseDao.softDelete(id, System.currentTimeMillis())
    }

    private suspend fun nextOrderIndex(): Int =
        (routineDao.observeAll().first().maxOfOrNull { it.orderIndex } ?: -1) + 1

    companion object {
        fun create(context: Context): RoutineRepository =
            RoutineRepository(GymCoachDatabase.get(context))
    }
}
