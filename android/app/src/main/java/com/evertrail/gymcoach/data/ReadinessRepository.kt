package com.evertrail.gymcoach.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.util.Calendar

/** Batch 7 readiness check-ins: one row per local day, upserted in place. */
class ReadinessRepository(private val dao: ReadinessDao) {

    fun observeToday(now: Long = System.currentTimeMillis()): Flow<ReadinessCheckInEntity?> =
        dao.observeForDay(dayStart(now))

    fun observeRecent(limit: Int = 14): Flow<List<ReadinessCheckInEntity>> =
        dao.observeRecent(limit)

    suspend fun saveToday(
        sleep: Int,
        soreness: Int,
        energy: Int,
        notes: String = "",
        now: Long = System.currentTimeMillis()
    ) {
        val day = dayStart(now)
        val existing = dao.getForDay(day)
        dao.upsert(
            ReadinessCheckInEntity(
                id = existing?.id ?: Ids.newId(),
                dateMillis = day,
                sleep = sleep.coerceIn(1, 5),
                soreness = soreness.coerceIn(1, 5),
                energy = energy.coerceIn(1, 5),
                notes = notes,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                deletedAt = null
            )
        )
    }

    suspend fun delete(id: String, now: Long = System.currentTimeMillis()) =
        dao.softDelete(id, now)

    companion object {
        fun create(context: Context): ReadinessRepository =
            ReadinessRepository(GymCoachDatabase.get(context).readinessDao())

        /** Local midnight for the day containing [now]. */
        fun dayStart(now: Long): Long = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
