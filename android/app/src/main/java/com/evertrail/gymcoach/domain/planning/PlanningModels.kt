package com.evertrail.gymcoach.domain.planning

import org.json.JSONArray
import org.json.JSONObject

/**
 * Scheduling and mesocycle domain models for Milestone M2.
 * Pure Kotlin (no Android framework dependencies except org.json available in JVM tests).
 */
enum class ScheduleMode(val label: String) {
    WEEKDAY_GRID("Weekday Grid"),
    ROTATION_QUEUE("Rolling Queue");

    companion object {
        fun fromName(name: String?): ScheduleMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: WEEKDAY_GRID
    }
}

data class TrainingSchedule(
    val mode: ScheduleMode = ScheduleMode.WEEKDAY_GRID,
    // Keys are ISO weekday ints 1=Mon through 7=Sun; values are routineId or "REST" / null.
    val weekdayMap: Map<Int, String?> = emptyMap(),
    // Keys are "yyyy-MM-dd"; values are routineId or "REST".
    val dayOverrides: Map<String, String?> = emptyMap(),
    // Ordered queue of routineIds or "REST" tokens for ROTATION_QUEUE mode.
    val rotationIds: List<String> = emptyList(),
    val rotationIndex: Int = 0,
    // 0 = disabled, or 4..12 weeks between scheduled deload weeks.
    val deloadEveryWeeks: Int = 0,
    val deloadAnchorEpochDay: Long = 0L,
    val deloadShiftWeeks: Int = 0,
    val skippedDeloadWeeks: Set<Int> = emptySet()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("mode", mode.name)
        put("weekday_map", JSONObject().apply {
            weekdayMap.forEach { (k, v) -> put(k.toString(), v ?: JSONObject.NULL) }
        })
        put("day_overrides", JSONObject().apply {
            dayOverrides.forEach { (k, v) -> put(k, v ?: JSONObject.NULL) }
        })
        put("rotation_ids", JSONArray().apply { rotationIds.forEach { put(it) } })
        put("rotation_index", rotationIndex)
        put("deload_every_weeks", deloadEveryWeeks)
        put("deload_anchor_epoch_day", deloadAnchorEpochDay)
        put("deload_shift_weeks", deloadShiftWeeks)
        put("skipped_deload_weeks", JSONArray().apply { skippedDeloadWeeks.forEach { put(it) } })
    }

    companion object {
        const val REST_TOKEN = "REST"

        fun fromJson(obj: JSONObject): TrainingSchedule {
            val wMap = linkedMapOf<Int, String?>()
            obj.optJSONObject("weekday_map")?.let { wm ->
                val keys = wm.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val day = k.toIntOrNull() ?: continue
                    val v = if (wm.isNull(k)) null else wm.optString(k).takeIf { it.isNotBlank() && it != "null" }
                    wMap[day] = v
                }
            }
            val oMap = linkedMapOf<String, String?>()
            obj.optJSONObject("day_overrides")?.let { om ->
                val keys = om.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = if (om.isNull(k)) null else om.optString(k).takeIf { it.isNotBlank() && it != "null" }
                    oMap[k] = v
                }
            }
            val rotArr = obj.optJSONArray("rotation_ids") ?: JSONArray()
            val rot = (0 until rotArr.length()).mapNotNull { rotArr.optString(it).takeIf { s -> s.isNotBlank() } }
            val skipArr = obj.optJSONArray("skipped_deload_weeks") ?: JSONArray()
            val skips = (0 until skipArr.length()).map { skipArr.optInt(it) }.toSet()
            return TrainingSchedule(
                mode = ScheduleMode.fromName(obj.optString("mode")),
                weekdayMap = wMap,
                dayOverrides = oMap,
                rotationIds = rot,
                rotationIndex = obj.optInt("rotation_index", 0).coerceAtLeast(0),
                deloadEveryWeeks = obj.optInt("deload_every_weeks", 0).let { if (it in 4..12) it else 0 },
                deloadAnchorEpochDay = obj.optLong("deload_anchor_epoch_day", 0L),
                deloadShiftWeeks = obj.optInt("deload_shift_weeks", 0),
                skippedDeloadWeeks = skips
            )
        }
    }
}

data class ProgrammeWeek(
    val weekNumber: Int,
    val label: String,
    val pct1Rm: Double,
    val targetRpe: Double,
    val setMultiplier: Double = 1.0,
    val isDeload: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("week_number", weekNumber)
        put("label", label)
        put("pct_1rm", pct1Rm)
        put("target_rpe", targetRpe)
        put("set_multiplier", setMultiplier)
        put("is_deload", isDeload)
    }

    companion object {
        fun fromJson(obj: JSONObject): ProgrammeWeek = ProgrammeWeek(
            weekNumber = obj.optInt("week_number", 1).coerceAtLeast(1),
            label = obj.optString("label", "Week ${obj.optInt("week_number", 1)}"),
            pct1Rm = obj.optDouble("pct_1rm", 0.75).coerceIn(0.40, 1.05),
            targetRpe = obj.optDouble("target_rpe", 8.0).coerceIn(5.0, 10.0),
            setMultiplier = obj.optDouble("set_multiplier", 1.0).coerceIn(0.3, 2.0),
            isDeload = obj.optBoolean("is_deload", false)
        )
    }
}

data class TrainingProgramme(
    val id: String,
    val name: String,
    val description: String,
    val durationWeeks: Int,
    val routineIds: List<String>,
    val weeks: List<ProgrammeWeek>,
    val currentWeek: Int = 1,
    val isPaused: Boolean = false,
    val completedCycles: Int = 0,
    val isActive: Boolean = false,
    val startedAtMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("description", description)
        put("duration_weeks", durationWeeks)
        put("routine_ids", JSONArray().apply { routineIds.forEach { put(it) } })
        put("weeks", JSONArray().apply { weeks.forEach { put(it.toJson()) } })
        put("current_week", currentWeek)
        put("is_paused", isPaused)
        put("completed_cycles", completedCycles)
        put("is_active", isActive)
        put("started_at_ms", startedAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): TrainingProgramme {
            val rArr = obj.optJSONArray("routine_ids") ?: JSONArray()
            val rIds = (0 until rArr.length()).mapNotNull { rArr.optString(it).takeIf { s -> s.isNotBlank() } }
            val wArr = obj.optJSONArray("weeks") ?: JSONArray()
            val wks = (0 until wArr.length()).mapNotNull { wArr.optJSONObject(it)?.let(ProgrammeWeek::fromJson) }
            val dur = obj.optInt("duration_weeks", wks.size.coerceAtLeast(1)).coerceIn(1, 16)
            return TrainingProgramme(
                id = obj.getString("id"),
                name = obj.optString("name", "Programme"),
                description = obj.optString("description", ""),
                durationWeeks = dur,
                routineIds = rIds,
                weeks = wks,
                currentWeek = obj.optInt("current_week", 1).coerceIn(1, dur),
                isPaused = obj.optBoolean("is_paused", false),
                completedCycles = obj.optInt("completed_cycles", 0).coerceAtLeast(0),
                isActive = obj.optBoolean("is_active", false),
                startedAtMs = obj.optLong("started_at_ms", 0L)
            )
        }
    }
}
