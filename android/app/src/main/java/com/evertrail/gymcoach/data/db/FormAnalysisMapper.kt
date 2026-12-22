package com.evertrail.gymcoach.data.db

import com.evertrail.gymcoach.data.db.entity.FormAnalysisEntity
import com.evertrail.gymcoach.llm.CoachEvidence
import com.evertrail.gymcoach.llm.CoachFix
import com.evertrail.gymcoach.llm.CoachReport
import com.evertrail.gymcoach.llm.LlmCoachResponse
import com.evertrail.gymcoach.trainer.Calibration
import com.evertrail.gymcoach.trainer.NotMeasuredItem
import com.evertrail.gymcoach.trainer.PoseTrack
import com.evertrail.gymcoach.trainer.Rep
import com.evertrail.gymcoach.trainer.RepeatedMistake
import com.evertrail.gymcoach.trainer.ScoredItem
import com.evertrail.gymcoach.trainer.ScoredRep
import com.evertrail.gymcoach.trainer.SetSummary
import com.evertrail.gymcoach.trainer.VideoMeta
import com.evertrail.gymcoach.trainer.WorkoutResult
import com.evertrail.gymcoach.ui.models.AnalyzedSetRecord
import com.evertrail.gymcoach.video.BenchmarkMetrics
import com.evertrail.gymcoach.video.WorkoutRunOutput
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Serializes & rehydrates full form analysis records (report JSON, verified LLM response,
 * and benchmark metrics) into Room so analyzed sets survive app restarts cleanly.
 * Raw video keyframe bitmaps remain in-memory only for the active session.
 */
object FormAnalysisMapper {

    fun toEntity(
        record: AnalyzedSetRecord,
        trainingStyle: String,
        analysisQuality: String,
        createdAtMs: Long = System.currentTimeMillis()
    ): FormAnalysisEntity {
        val res = record.output.result
        return FormAnalysisEntity(
            id = record.id,
            sourceLabel = record.sourceLabel,
            exerciseKey = res.exercise,
            trainingStyle = trainingStyle,
            analysisQuality = analysisQuality,
            angleMode = res.angleMode,
            setScore = res.summary.score,
            repCount = res.summary.nReps,
            velocityLossPct = res.summary.velocityLossPct,
            scoreTrendDelta = res.summary.scoreTrendDelta,
            topFix = res.summary.fixFirst,
            reportJson = record.output.jsonString.ifBlank { res.toJson().toString() },
            coachResponseJson = record.llmResp?.let(::serializeCoachResponse),
            benchmarkJson = serializeBenchmark(record.output.benchmark),
            createdAtMs = createdAtMs
        )
    }

    fun toRecord(entity: FormAnalysisEntity): AnalyzedSetRecord? = runCatching {
        val result = rehydrateWorkoutResult(entity.reportJson)
        val bench = deserializeBenchmark(entity.benchmarkJson)
        val llm = entity.coachResponseJson?.let(::deserializeCoachResponse)
        val output = WorkoutRunOutput(
            benchmark = bench,
            result = result,
            jsonString = entity.reportJson,
            snapshots = emptyList()
        )
        AnalyzedSetRecord(
            id = entity.id,
            output = output,
            llmResp = llm,
            sourceLabel = entity.sourceLabel
        )
    }.getOrNull()

    fun rehydrateWorkoutResult(reportJson: String): WorkoutResult {
        val obj = JSONObject(reportJson)
        val exercise = obj.optString("exercise", "unknown")
        val view = obj.optString("camera_view", "side")
        val angleMode = obj.optString("angle_mode", "2D")
        val yaw = obj.optDoubleOrNull("camera_yaw_error_deg")
        val profileUsed = obj.optBoolean("profile_used", false)
        val sanitizedOutliers = obj.optInt("sanitized_outliers", 0)

        val calObj = obj.optJSONObject("calibration")
        val calibration = Calibration(
            cmPerPx = calObj?.optDouble("cm_per_px", 0.2) ?: 0.2,
            floorY = 0.0,
            heightPx = 0.0,
            heightCm = calObj?.optDouble("height_cm", 178.0) ?: 178.0,
            nFrames = 0,
            method = calObj?.optString("method", "persisted") ?: "persisted",
            upright = calObj?.optBoolean("upright", true) ?: true
        )

        val fps = 30.0
        val setObj = obj.optJSONObject("set")
        val repObj = setObj?.optJSONObject("repeated")
        val repeated = repObj?.let {
            RepeatedMistake(
                id = it.optString("id"),
                label = it.optString("label"),
                count = it.optInt("count", 0),
                nReps = it.optInt("n_reps", 0),
                exampleFix = it.optString("example_fix")
            )
        }
        val summary = SetSummary(
            score = setObj?.optIntOrNull("score"),
            repeated = repeated,
            nReps = setObj?.optInt("n_reps", 0) ?: 0,
            bestRep = setObj?.optIntOrNull("best_rep"),
            worstRep = setObj?.optIntOrNull("worst_rep"),
            fixFirst = setObj?.optStringOrNull("fix_first"),
            velocityLossPct = setObj?.optDoubleOrNull("velocity_loss_pct"),
            scoreTrendDelta = setObj?.optIntOrNull("score_trend_delta")
        )

        val repsArr = obj.optJSONArray("reps") ?: JSONArray()
        val reps = (0 until repsArr.length()).mapNotNull { idx ->
            val r = repsArr.optJSONObject(idx) ?: return@mapNotNull null
            val startS = r.optDouble("start_s", 0.0)
            val endS = r.optDouble("end_s", startS)
            val t0 = (startS * fps).roundToInt()
            val t1 = (endS * fps).roundToInt().coerceAtLeast(t0)
            val tMid = (t0 + t1) / 2
            val mObj = r.optJSONObject("metrics")
            val metrics = linkedMapOf<String, Double>()
            if (mObj != null) {
                val keys = mObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = mObj.optDoubleOrNull(k)
                    if (v != null && v.isFinite()) metrics[k] = v
                }
            }
            val chkArr = r.optJSONArray("checklist") ?: JSONArray()
            val items = (0 until chkArr.length()).mapNotNull { j ->
                val c = chkArr.optJSONObject(j) ?: return@mapNotNull null
                ScoredItem(
                    id = c.optString("id"),
                    label = c.optString("label"),
                    at = "mid",
                    value = c.optDoubleOrNull("value"),
                    score = c.optDoubleOrNull("score"),
                    passed = if (c.has("passed") && !c.isNull("passed")) c.optBoolean("passed") else null,
                    weight = 1.0,
                    fix = c.optStringOrNull("fix")
                )
            }
            ScoredRep(
                rep = Rep(t0 = t0, tMid = tMid, t1 = t1, start = "bottom", holdLo = tMid, holdHi = tMid, e0 = t0, e1 = t1),
                metrics = metrics,
                items = items,
                score = r.optIntOrNull("score"),
                topFix = r.optStringOrNull("top_fix"),
                topItem = items.firstOrNull { it.passed == false }?.id
            )
        }

        val nmArr = obj.optJSONArray("not_measured") ?: JSONArray()
        val notMeasured = (0 until nmArr.length()).mapNotNull { idx ->
            val nm = nmArr.optJSONObject(idx) ?: return@mapNotNull null
            NotMeasuredItem(
                id = nm.optString("id"),
                label = nm.optString("label"),
                reason = nm.optString("reason")
            )
        }
        val warnArr = obj.optJSONArray("warnings") ?: JSONArray()
        val warnings = (0 until warnArr.length()).mapNotNull { warnArr.optString(it).takeIf { s -> s.isNotBlank() } }
        val adjArr = obj.optJSONArray("anatomy_adjustments") ?: JSONArray()
        val adjustments = (0 until adjArr.length()).mapNotNull { adjArr.optString(it).takeIf { s -> s.isNotBlank() } }

        val emptyTrack = PoseTrack(
            meta = VideoMeta(path = "", fps = fps, width = 0, height = 0, nFrames = 0),
            x = emptyArray(),
            y = emptyArray(),
            conf = emptyArray(),
            valid = BooleanArray(0)
        )

        return WorkoutResult(
            exercise = exercise,
            label = exercise.replace('_', ' ').split(' ').joinToString(" ") { w ->
                w.replaceFirstChar { it.uppercaseChar() }
            },
            view = view,
            side = "left",
            calibration = calibration,
            reps = reps,
            summary = summary,
            warnings = warnings,
            fps = fps,
            track = emptyTrack,
            notMeasured = notMeasured,
            angleMode = angleMode,
            cameraYawErrorDeg = yaw,
            profileUsed = profileUsed,
            sanitizedOutliers = sanitizedOutliers,
            anatomyAdjustments = adjustments
        )
    }

    fun serializeBenchmark(b: BenchmarkMetrics): String = JSONObject().apply {
        put("backend_label", b.backendLabel)
        put("active_accel", b.activeAccel)
        put("frames_processed", b.framesProcessed)
        put("video_width", b.videoWidth)
        put("video_height", b.videoHeight)
        put("decode_ms", b.decodeMs)
        put("pose_ms", b.poseMs)
        put("math_ms", b.mathMs)
        put("total_ms", b.totalMs)
    }.toString()

    fun deserializeBenchmark(raw: String): BenchmarkMetrics {
        val obj = runCatching { JSONObject(raw) }.getOrNull()
        return BenchmarkMetrics(
            backendLabel = obj?.optString("backend_label", "Persisted") ?: "Persisted",
            activeAccel = obj?.optString("active_accel", "CPU") ?: "CPU",
            framesProcessed = obj?.optInt("frames_processed", 0) ?: 0,
            videoWidth = obj?.optInt("video_width", 0) ?: 0,
            videoHeight = obj?.optInt("video_height", 0) ?: 0,
            decodeMs = obj?.optLong("decode_ms", 0L) ?: 0L,
            poseMs = obj?.optLong("pose_ms", 0L) ?: 0L,
            mathMs = obj?.optLong("math_ms", 0L) ?: 0L,
            totalMs = obj?.optLong("total_ms", 0L) ?: 0L
        )
    }

    fun serializeCoachResponse(resp: LlmCoachResponse): String {
        val r = resp.report
        val fixesArr = JSONArray().apply {
            r.fixes.forEach { fx ->
                val evArr = JSONArray().apply {
                    fx.evidence.forEach { ev ->
                        put(JSONObject().apply {
                            put("metric", ev.metric)
                            put("value", ev.value ?: JSONObject.NULL)
                        })
                    }
                }
                put(JSONObject().apply {
                    put("title", fx.title)
                    put("why", fx.why)
                    put("cue", fx.cue)
                    put("drill", fx.drill)
                    put("evidence", evArr)
                })
            }
        }
        val reportObj = JSONObject().apply {
            put("summary", r.summary)
            put("fixes", fixesArr)
            put("good_news", r.goodNews)
            put("not_measured_note", r.notMeasuredNote)
            put("safety_note", r.safetyNote)
        }
        val probArr = JSONArray().apply { resp.validationProblems.forEach { put(it) } }
        return JSONObject().apply {
            put("report", reportObj)
            put("validation_problems", probArr)
            put("latency_ms", resp.latencyMs)
            put("payload_bytes", resp.payloadBytes)
            put("used_fallback", resp.usedFallback)
        }.toString()
    }

    fun deserializeCoachResponse(raw: String): LlmCoachResponse? = runCatching {
        val obj = JSONObject(raw)
        val rObj = obj.getJSONObject("report")
        val fixesArr = rObj.optJSONArray("fixes") ?: JSONArray()
        val fixes = (0 until fixesArr.length()).mapNotNull { i ->
            val fx = fixesArr.optJSONObject(i) ?: return@mapNotNull null
            val evArr = fx.optJSONArray("evidence") ?: JSONArray()
            val evidence = (0 until evArr.length()).mapNotNull { j ->
                val ev = evArr.optJSONObject(j) ?: return@mapNotNull null
                CoachEvidence(ev.optString("metric", ""), ev.optDoubleOrNull("value"))
            }
            CoachFix(
                title = fx.optString("title", ""),
                why = fx.optString("why", ""),
                cue = fx.optString("cue", ""),
                drill = fx.optString("drill", ""),
                evidence = evidence
            )
        }
        val probsArr = obj.optJSONArray("validation_problems") ?: JSONArray()
        val probs = (0 until probsArr.length()).mapNotNull { probsArr.optString(it).takeIf { s -> s.isNotBlank() } }
        LlmCoachResponse(
            report = CoachReport(
                summary = rObj.optString("summary", ""),
                fixes = fixes,
                goodNews = rObj.optString("good_news", ""),
                notMeasuredNote = rObj.optString("not_measured_note", ""),
                safetyNote = rObj.optString("safety_note", "")
            ),
            validationProblems = probs,
            latencyMs = obj.optLong("latency_ms", 0L),
            payloadBytes = obj.optInt("payload_bytes", 0),
            usedFallback = obj.optBoolean("used_fallback", false)
        )
    }.getOrNull()

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeIf { it.isFinite() } else null

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() && it != "null" } else null
}
