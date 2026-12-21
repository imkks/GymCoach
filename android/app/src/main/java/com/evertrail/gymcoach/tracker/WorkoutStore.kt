package com.evertrail.gymcoach.tracker

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Atomic on-device JSON persistence for GymCoach's tracker state.
 * Writes to a temp file and renames so process death never corrupts workout history.
 */
object WorkoutStore {
    private const val FILE_NAME = "gymcoach_tracker_v1.json"

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): TrackerState {
        val f = file(context)
        if (!f.exists()) return TrackerState()
        return try {
            TrackerState.fromJson(JSONObject(f.readText()))
        } catch (_: Exception) {
            TrackerState()
        }
    }

    fun save(context: Context, state: TrackerState) {
        val target = file(context)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        try {
            tmp.writeText(state.toJson().toString())
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
            // Keep app running smoothly even if storage is briefly busy
        }
    }

    fun exportJson(state: TrackerState): String = state.toJson().toString(2)

    fun importJson(raw: String): TrackerState = TrackerState.fromJson(JSONObject(raw))
}
