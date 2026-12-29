package com.evertrail.gymcoach.data.transfer

import com.evertrail.gymcoach.trainer.CameraViews
import com.evertrail.gymcoach.trainer.WorkoutResult
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.PoseRecording
import org.json.JSONArray
import org.json.JSONObject
import java.io.Writer

/** User annotations stay separate from engine predictions, including when the count is zero. */
data class CoachingLabels(
    val exercise: String,
    val view: String,
    val actualReps: Int?,
    val feedback: String,
    val notes: String
) {
    init {
        require(exercise.isNotBlank() && exercise.length <= 100)
        require(CameraViews.normalize(view) == view || view == "unknown")
        require(actualReps == null || actualReps in 0..999)
        require(feedback in feedbackOptions)
        require(notes.length <= 1000)
    }

    companion object {
        val feedbackOptions = linkedMapOf(
            "unrated" to "Unsure",
            "accurate" to "Accurate",
            "wrong_cue" to "Wrong cue",
            "missed_issue" to "Missed issue"
        )
    }
}

/** Explicit file export only. Never attach frame data or labels to a coach request or a backup. */
object CoachingData {
    const val SCHEMA = "gymcoach.coaching.v1"
    private val joints = listOf("nose", "left_eye", "right_eye", "left_ear", "right_ear",
        "left_shoulder", "right_shoulder", "left_elbow", "right_elbow", "left_wrist", "right_wrist",
        "left_hip", "right_hip", "left_knee", "right_knee", "left_ankle", "right_ankle")

    fun write(
        writer: Writer, appVersion: String, recording: PoseRecording, result: WorkoutResult,
        benchmark: BenchmarkMetrics, catalogSlug: String?, labels: CoachingLabels
    ) {
        val raw = recording.raw
        val meta = raw.meta
        require(meta.fps.isFinite() && meta.fps > 0 && raw.size == result.track.size)
        val report = result.toJson().apply {
            remove("anatomy_adjustments")
            remove("calibration")
            put("analyzed_side", result.side)
            put("catalog_slug", catalogSlug ?: JSONObject.NULL)
            put("training_style", recording.trainingStyle?.name ?: JSONObject.NULL)
            put("custom_thresholds", recording.customThresholds)
            // Reference comparisons can include partial movements excluded by the angle counter.
            recording.referenceCount?.let { count ->
                put("reference_counter", JSONObject().apply {
                    put("counted", count.countedReps.takeIf { count.notCountableReason == null } ?: JSONObject.NULL)
                    put("partial", count.partialReps)
                    put("uncertain", count.uncertainReps)
                    put("feature", count.featureName ?: JSONObject.NULL)
                    put("unavailable", count.notCountableReason ?: JSONObject.NULL)
                    put("windows", JSONArray().apply {
                        count.countedWindows.forEach { put(JSONArray(listOf(it.t0, it.tMid, it.t1))) }
                    })
                })
            }
            result.reps.forEachIndexed { index, scored ->
                getJSONArray("reps").getJSONObject(index).apply {
                    put("start_frame", scored.rep.t0)
                    put("turn_frame", scored.rep.tMid)
                    put("end_frame", scored.rep.t1)
                }
            }
        }
        val header = JSONObject().apply {
            put("sample_id", recording.id)
            put("app_version", appVersion)
            put("source", if (recording.liveTimeMs == null) "video" else "live")
            put("backend", benchmark.backendLabel)
            put("execution", benchmark.activeAccel)
            put("width", meta.width)
            put("height", meta.height)
            put("fps", meta.fps)
            put("frames", raw.size)
            put("joints", JSONArray(joints))
            put("has_world", raw.has3d)
            put("labels", JSONObject().apply {
                put("exercise", labels.exercise.trim())
                put("view", labels.view)
                put("actual_reps", labels.actualReps ?: JSONObject.NULL)
                put("feedback", labels.feedback)
                put("notes", labels.notes.trim())
            })
            put("engine", report)
        }
        // Keep only one pose in the JSON encoder at a time, even for long live recordings.
        writer.write("{\"schema\":\"$SCHEMA\",\"session\":$header,\"frames\":[")
        fun numbers(values: DoubleArray) = JSONArray().apply {
            values.forEach { put(if (it.isFinite()) it else JSONObject.NULL) }
        }
        for (t in 0 until raw.size) {
            if (t != 0) writer.write(",")
            val frame = JSONObject().apply {
                put("time_ms", recording.liveTimeMs?.get(t) ?: (1000.0 * t / meta.fps).toLong())
                put("valid", raw.valid[t])
                put("x_px", numbers(raw.x[t]))
                put("y_px", numbers(raw.y[t]))
                put("confidence", numbers(raw.conf[t]))
                if (raw.has3d) {
                    put("world_x_m", numbers(raw.wx!![t]))
                    put("world_y_m", numbers(raw.wy!![t]))
                    put("world_z_m", numbers(raw.wz!![t]))
                }
                put("back_outline_pct", raw.backOutlinePct?.getOrNull(t)?.takeIf { it.isFinite() } ?: JSONObject.NULL)
            }
            writer.write(frame.toString())
        }
        writer.write("]}")
    }
}
