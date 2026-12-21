package com.evertrail.gymcoach.data.catalog

import com.evertrail.gymcoach.data.ExerciseDao
import com.evertrail.gymcoach.data.ExerciseEntity

/**
 * Seeds / refreshes the built-in [ExerciseCatalog] rows in the database.
 *
 * Idempotent and version-aware: safe to call on every app start. Rows that
 * are already at [ExerciseCatalog.VERSION] are left untouched; rows from an
 * older catalog version get their catalog fields refreshed while user state
 * (favorite flag, original createdAt, soft-delete) is preserved. Only new or
 * changed rows are upserted.
 */
object CatalogSeeder {

    suspend fun seedIfNeeded(dao: ExerciseDao, now: Long = System.currentTimeMillis()) {
        val seeds = ExerciseCatalog.seedEntities(now)
        // Catalog rows use slug as id, so each seed can be looked up directly.
        // 60 point queries on startup is fine and avoids pulling custom rows.
        //
        // Limitation (v1, accepted): ExerciseDao.getById hides soft-deleted
        // rows (deletedAt IS NULL), so a catalog exercise the user deleted
        // looks "missing" here and will be re-seeded as a fresh row. Fixing
        // this needs a DAO query that includes soft-deleted rows; deferred
        // until delete/hide for catalog exercises is a real feature.
        val changed = seeds.mapNotNull { seed ->
            val existing = dao.getById(seed.id)
            val merged = mergeSeed(seed, existing)
            // mergeSeed returns the existing row by reference when it is
            // already current; only new/changed rows need a write.
            merged.takeIf { it !== existing }
        }
        if (changed.isNotEmpty()) {
            dao.upsertAll(changed)
        }
    }

    /**
     * Pure merge of a fresh catalog [seed] row with the [existing] row in the
     * database (null if absent):
     * - No existing row -> the seed row as-is.
     * - Existing row already at (or ahead of) the current catalog version and
     *   not custom -> existing row unchanged (returned by reference, so the
     *   caller can skip the write).
     * - Otherwise (stale version, or a custom row squatting on a catalog id)
     *   -> catalog fields from the seed, preserving isFavorite, createdAt and
     *   deletedAt from the existing row, with isCustom forced to false.
     */
    fun mergeSeed(seed: ExerciseEntity, existing: ExerciseEntity?): ExerciseEntity {
        if (existing == null) return seed
        if (!existing.isCustom && existing.catalogVersion >= ExerciseCatalog.VERSION) {
            return existing
        }
        return seed.copy(
            isFavorite = existing.isFavorite,
            createdAt = existing.createdAt,
            deletedAt = existing.deletedAt,
            isCustom = false
        )
    }
}
