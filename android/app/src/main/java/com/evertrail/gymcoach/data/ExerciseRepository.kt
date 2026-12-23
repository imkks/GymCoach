package com.evertrail.gymcoach.data

import android.content.Context
import com.evertrail.gymcoach.data.catalog.CatalogSeeder
import kotlinx.coroutines.flow.Flow

/**
 * Repository over [ExerciseDao] for the exercise library (Batch 1): catalog
 * seeding, favorites, and custom exercise creation.
 */
class ExerciseRepository(private val dao: ExerciseDao) {

    /** All non-deleted exercises, ordered by name (see [ExerciseDao.observeAll]). */
    val exercises: Flow<List<ExerciseEntity>> = dao.observeAll()

    /** Seeds/updates the built-in catalog if needed; safe to call on every start. */
    suspend fun ensureSeeded() {
        CatalogSeeder.seedIfNeeded(dao)
    }

    /** Flips [ExerciseEntity.isFavorite] for [id]; no-op if the row is gone. */
    suspend fun toggleFavorite(id: String) {
        val exercise = dao.getById(id) ?: return
        dao.upsert(
            exercise.copy(
                isFavorite = !exercise.isFavorite,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Creates a log-only (form tier C) custom exercise and returns it.
     * The row uses a UUID id; the slug is derived from [name]. If an
     * exercise with the same name already exists (catalog or custom),
     * that row is returned instead of minting a duplicate the picker
     * would show twice.
     */
    suspend fun createCustom(
        name: String,
        muscle: String,
        equipment: String
    ): ExerciseEntity {
        val trimmedName = name.trim().ifBlank { "Custom exercise" }
        dao.getAllIncludingDeleted()
            .firstOrNull {
                it.deletedAt == null &&
                    it.name.equals(trimmedName, ignoreCase = true)
            }
            ?.let { return it }
        val now = System.currentTimeMillis()
        val exercise = ExerciseEntity(
            id = Ids.newId(),
            slug = ExerciseFilter.slugify(trimmedName),
            name = trimmedName,
            primaryMuscle = muscle.trim().ifBlank { "Other" },
            equipment = equipment.trim(),
            formTier = "C",
            isCustom = true,
            createdAt = now,
            updatedAt = now
        )
        dao.upsert(exercise)
        return exercise
    }

    companion object {
        fun create(context: Context): ExerciseRepository =
            ExerciseRepository(GymCoachDatabase.get(context).exerciseDao())
    }
}
