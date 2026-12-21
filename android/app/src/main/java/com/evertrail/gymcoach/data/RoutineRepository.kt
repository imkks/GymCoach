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
     * Seeds the [RoutineTemplates] starter routines if none exist yet.
     * Idempotent: once any template row is present this is a no-op, so user
     * edits/deletions of individual templates are respected. (Deleting
     * every template and relaunching re-seeds them — the fixed template ids
     * make that an upsert of the same rows, never duplicates.) Safe to call
     * on every start, after the exercise catalog has been seeded.
     */
    suspend fun ensureTemplatesSeeded() {
        db.withTransaction {
            if (routineDao.templateCount() > 0) return@withTransaction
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

    /** Renames a routine; no-op if it does not exist. Blank names are ignored. */
    suspend fun renameRoutine(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val routine = routineDao.getById(id) ?: return
        routineDao.upsert(
            routine.copy(name = trimmed, updatedAt = System.currentTimeMillis())
        )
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
    ): RoutineExerciseEntity {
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
        return item
    }

    /** Persists edits to a routine exercise, bumping `updatedAt`. */
    suspend fun updateRoutineExercise(item: RoutineExerciseEntity) {
        routineExerciseDao.upsert(
            item.copy(
                targetSets = item.targetSets.coerceAtLeast(1),
                updatedAt = System.currentTimeMillis()
            )
        )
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
