package com.evertrail.gymcoach.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic tests for [BodyMetricType] and [BodyMetricMath] (no Room). */
class BodyMetricRepositoryTest {

    private val day = BodyMetricMath.DAY_MS
    private val now = 1_700_000_000_000L
    private var nextId = 0

    private fun entry(
        type: BodyMetricType = BodyMetricType.WEIGHT,
        value: Double,
        recordedDaysAgo: Long,
        deleted: Boolean = false,
        rawType: String? = null
    ): BodyMetricEntity {
        val recordedAt = now - recordedDaysAgo * day
        return BodyMetricEntity(
            id = "metric-${nextId++}",
            type = rawType ?: type.key,
            value = value,
            unit = type.unit,
            recordedAt = recordedAt,
            createdAt = recordedAt,
            updatedAt = recordedAt,
            deletedAt = if (deleted) now else null
        )
    }

    @Test
    fun `metric types carry canonical keys and units`() {
        assertEquals("weight", BodyMetricType.WEIGHT.key)
        assertEquals("kg", BodyMetricType.WEIGHT.unit)
        assertEquals(
            listOf("waist", "chest", "hips", "arm", "thigh", "neck"),
            BodyMetricType.entries.drop(1).map { it.key }
        )
        assertTrue(BodyMetricType.entries.drop(1).all { it.unit == "cm" })
        assertEquals(BodyMetricType.WAIST, BodyMetricType.fromKey("waist"))
        assertNull(BodyMetricType.fromKey("body_fat"))
    }

    @Test
    fun `latestPerType picks newest per type and skips deleted and unknown`() {
        val entries = listOf(
            entry(value = 80.0, recordedDaysAgo = 10),
            entry(value = 79.0, recordedDaysAgo = 2),
            entry(value = 78.0, recordedDaysAgo = 1, deleted = true),
            entry(type = BodyMetricType.WAIST, value = 86.0, recordedDaysAgo = 5),
            entry(value = 20.0, recordedDaysAgo = 0, rawType = "body_fat")
        )
        val latest = BodyMetricMath.latestPerType(entries)
        assertEquals(79.0, latest.getValue(BodyMetricType.WEIGHT).value, 0.0)
        assertEquals(86.0, latest.getValue(BodyMetricType.WAIST).value, 0.0)
        assertEquals(2, latest.size)
    }

    @Test
    fun `entriesForType is newest first and trendPoints oldest first`() {
        val entries = listOf(
            entry(value = 79.0, recordedDaysAgo = 2),
            entry(value = 81.0, recordedDaysAgo = 20),
            entry(value = 80.0, recordedDaysAgo = 10),
            entry(type = BodyMetricType.CHEST, value = 100.0, recordedDaysAgo = 1)
        )
        assertEquals(
            listOf(79.0, 80.0, 81.0),
            BodyMetricMath.entriesForType(entries, BodyMetricType.WEIGHT).map { it.value }
        )
        assertEquals(
            listOf(81.0, 80.0, 79.0),
            BodyMetricMath.trendPoints(entries).map { it.value }
        )
    }

    @Test
    fun `deltaVsPrevious needs two entries`() {
        assertNull(BodyMetricMath.deltaVsPrevious(emptyList(), BodyMetricType.WEIGHT))
        assertNull(
            BodyMetricMath.deltaVsPrevious(
                listOf(entry(value = 80.0, recordedDaysAgo = 0)),
                BodyMetricType.WEIGHT
            )
        )
        val entries = listOf(
            entry(value = 80.0, recordedDaysAgo = 7),
            entry(value = 79.4, recordedDaysAgo = 0)
        )
        assertEquals(
            -0.6,
            BodyMetricMath.deltaVsPrevious(entries, BodyMetricType.WEIGHT)!!,
            1e-9
        )
    }

    @Test
    fun `deltaVsDaysAgo uses newest entry at or before the cutoff`() {
        val entries = listOf(
            entry(value = 82.0, recordedDaysAgo = 45),
            entry(value = 81.0, recordedDaysAgo = 31),
            entry(value = 80.5, recordedDaysAgo = 10),
            entry(value = 79.0, recordedDaysAgo = 0)
        )
        // Baseline is the 31-days-ago entry, not the 45 or the 10.
        assertEquals(
            -2.0,
            BodyMetricMath.deltaVsDaysAgo(entries, BodyMetricType.WEIGHT, now = now)!!,
            1e-9
        )
    }

    @Test
    fun `deltaVsDaysAgo is null without an old enough baseline`() {
        val recentOnly = listOf(
            entry(value = 80.0, recordedDaysAgo = 10),
            entry(value = 79.0, recordedDaysAgo = 0)
        )
        assertNull(
            BodyMetricMath.deltaVsDaysAgo(recentOnly, BodyMetricType.WEIGHT, now = now)
        )
        // Latest entry itself is past the cutoff: nothing newer to compare.
        val staleOnly = listOf(entry(value = 80.0, recordedDaysAgo = 40))
        assertNull(
            BodyMetricMath.deltaVsDaysAgo(staleOnly, BodyMetricType.WEIGHT, now = now)
        )
        assertNull(
            BodyMetricMath.deltaVsDaysAgo(emptyList(), BodyMetricType.WEIGHT, now = now)
        )
    }
}
