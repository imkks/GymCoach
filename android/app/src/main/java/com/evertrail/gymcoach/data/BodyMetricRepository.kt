package com.evertrail.gymcoach.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * Tracked body metrics (Batch 3). [key] is the value stored in
 * [BodyMetricEntity.type]; [unit] is the canonical unit stored alongside
 * every entry (kg for weight, cm for circumferences).
 */
enum class BodyMetricType(val key: String, val label: String, val unit: String) {
    WEIGHT("weight", "Weight", "kg"),
    WAIST("waist", "Waist", "cm"),
    CHEST("chest", "Chest", "cm"),
    HIPS("hips", "Hips", "cm"),
    ARM("arm", "Arm", "cm"),
    THIGH("thigh", "Thigh", "cm"),
    NECK("neck", "Neck", "cm");

    companion object {
        /** Null for unknown/legacy keys so callers can skip those rows. */
        fun fromKey(key: String): BodyMetricType? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Repository over [BodyMetricDao] for body-metric tracking (Batch 3):
 * weight and circumference entries with soft-delete, mirroring
 * [ExerciseRepository]'s shape.
 */
class BodyMetricRepository(private val dao: BodyMetricDao) {

    /** All non-deleted entries, newest recorded first. */
    val all: Flow<List<BodyMetricEntity>> = dao.observeAll()

    /** Non-deleted entries of [type], newest recorded first. */
    fun observe(type: BodyMetricType): Flow<List<BodyMetricEntity>> =
        dao.observeForType(type.key)

    /**
     * Adds an entry recorded at [recordedAt] (epoch millis) and returns it.
     * [value] must be positive and finite, in [BodyMetricType.unit].
     */
    suspend fun add(
        type: BodyMetricType,
        value: Double,
        recordedAt: Long,
        notes: String = ""
    ): BodyMetricEntity {
        require(value.isFinite() && value > 0.0) { "Metric value must be positive: $value" }
        requireValidRecordedAt(recordedAt)
        val now = System.currentTimeMillis()
        val entry = BodyMetricEntity(
            id = Ids.newId(),
            type = type.key,
            value = value,
            unit = type.unit,
            recordedAt = recordedAt,
            notes = notes.trim(),
            createdAt = now,
            updatedAt = now
        )
        dao.upsert(entry)
        return entry
    }

    /**
     * Updates [entry]'s value, recorded date, and notes in place and
     * returns the updated row. Identity fields (type, unit, creation,
     * deletion) come from the stored row, so a stale copy can neither
     * resurrect a deleted entry nor invent a row that never existed;
     * throws [NoSuchElementException] if the entry is gone/deleted.
     */
    suspend fun update(
        entry: BodyMetricEntity,
        value: Double,
        recordedAt: Long,
        notes: String
    ): BodyMetricEntity {
        require(value.isFinite() && value > 0.0) { "Metric value must be positive: $value" }
        requireValidRecordedAt(recordedAt)
        val stored = dao.getAllIncludingDeleted()
            .firstOrNull { it.id == entry.id && it.deletedAt == null }
            ?: throw NoSuchElementException("Body metric not found: ${entry.id}")
        val updated = stored.copy(
            value = value,
            recordedAt = recordedAt,
            notes = notes.trim(),
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(updated)
        return updated
    }

    /** A measurement cannot predate the epoch or sit in the future
     *  (one day of slack for timezone/clock skew on a picked date). */
    private fun requireValidRecordedAt(recordedAt: Long) {
        require(recordedAt > 0L) { "recordedAt must be positive: $recordedAt" }
        require(recordedAt <= System.currentTimeMillis() + BodyMetricMath.DAY_MS) {
            "recordedAt is in the future: $recordedAt"
        }
    }

    /** Soft-deletes the entry with [id]; it disappears from all flows. */
    suspend fun delete(id: String) {
        dao.softDelete(id, System.currentTimeMillis())
    }

    companion object {
        fun create(context: Context): BodyMetricRepository =
            BodyMetricRepository(GymCoachDatabase.get(context).bodyMetricDao())
    }
}

/**
 * Pure derivations over body-metric entries, kept Android-free for unit
 * tests. All helpers ignore soft-deleted rows and rows whose type key is
 * not a known [BodyMetricType]. Ordering ties on [BodyMetricEntity.recordedAt]
 * break by [BodyMetricEntity.createdAt].
 */
object BodyMetricMath {

    const val DAY_MS: Long = 24L * 60L * 60L * 1000L

    /** Newest entry per type; types with no entries are absent. */
    fun latestPerType(entries: List<BodyMetricEntity>): Map<BodyMetricType, BodyMetricEntity> =
        live(entries)
            .groupBy { BodyMetricType.fromKey(it.type)!! }
            .mapValues { (_, rows) -> rows.maxWith(ENTRY_ORDER) }

    /** Entries of [type], newest recorded first (history order). */
    fun entriesForType(
        entries: List<BodyMetricEntity>,
        type: BodyMetricType
    ): List<BodyMetricEntity> =
        live(entries)
            .filter { it.type == type.key }
            .sortedWith(ENTRY_ORDER.reversed())

    /**
     * Entries of [type] oldest first, ready to plot left-to-right.
     * Defaults to weight, the charted metric.
     */
    fun trendPoints(
        entries: List<BodyMetricEntity>,
        type: BodyMetricType = BodyMetricType.WEIGHT
    ): List<BodyMetricEntity> =
        live(entries)
            .filter { it.type == type.key }
            .sortedWith(ENTRY_ORDER)

    /**
     * Latest value minus the previous entry's value for [type], or null
     * when fewer than two entries exist.
     */
    fun deltaVsPrevious(entries: List<BodyMetricEntity>, type: BodyMetricType): Double? {
        val history = entriesForType(entries, type)
        if (history.size < 2) return null
        return history[0].value - history[1].value
    }

    /**
     * Latest value minus the baseline value from [days] ago, where the
     * baseline is the newest entry recorded at or before
     * `now - days`. Null when there is no such baseline entry (including
     * when the latest entry itself is that old, i.e. nothing newer to
     * compare).
     */
    fun deltaVsDaysAgo(
        entries: List<BodyMetricEntity>,
        type: BodyMetricType,
        days: Int = 30,
        now: Long = System.currentTimeMillis()
    ): Double? {
        val history = entriesForType(entries, type)
        val latest = history.firstOrNull() ?: return null
        val cutoff = now - days * DAY_MS
        val baseline = history.firstOrNull { it.recordedAt <= cutoff } ?: return null
        if (baseline.id == latest.id) return null
        return latest.value - baseline.value
    }

    private fun live(entries: List<BodyMetricEntity>): List<BodyMetricEntity> =
        entries.filter { it.deletedAt == null && BodyMetricType.fromKey(it.type) != null }

    /** Chronological order: recorded date, then creation time. */
    private val ENTRY_ORDER: Comparator<BodyMetricEntity> =
        compareBy<BodyMetricEntity> { it.recordedAt }.thenBy { it.createdAt }
}
