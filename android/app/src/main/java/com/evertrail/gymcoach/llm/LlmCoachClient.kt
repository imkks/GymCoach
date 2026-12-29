package com.evertrail.gymcoach.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class LlmCoachResponse(
    val report: CoachReport,
    val validationProblems: List<String>,
    val latencyMs: Long,
    val payloadBytes: Int,
    val usedFallback: Boolean
)

object LlmCoachClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val ENDPOINT = "https://api.deepseek.com/chat/completions"

    private val SYSTEM_PROMPT = """
        You are a friendly, experienced strength coach reading a measured report of one gym set computed locally on the user's phone.
        You get the exercise, camera_view, angle_mode (3D or 2D), set summary, not_measured items, warnings, and per-rep scores, metrics, and checklist results.
        Rules:
        - Use ONLY the numbers provided and NEVER invent measurements.
        - Respect analysis_type. For count_reps, report the count and return no fixes. For range_tempo, discuss only the provided range and tempo measurements.
        - For rep_review, summarize only observations within this set. Do not assign grades, faults or fixes.
        - A back outline is the visible silhouette. Never infer spinal shape, rounding, neutrality or safety from it or from torso lean. Wrist and hip motion cannot prove bar path or contact with a bench.
        - Skip reps with a tracking_note when assessing form. Never call a rep good if no checks were assessed.
        - Give at most three fixes, ordered by importance, each with one cue the person can say to themselves and one drill.
        - Group related problems into one cause.
        - If not_measured has items, explicitly note in not_measured_note what could not be measured and why (never guess them).
        - When trait_comparisons is present, prioritize traits with large |z_score| or outside [ref_p10, ref_p90] and compare the user's set median (user_median) against the reference median (ref_median).
        - If warnings say tracking or camera angle was poor, explain how that limits certainty.
        - Do not diagnose pain or injury and do not claim to prevent injury.
        - Reply with ONE valid JSON object and nothing else, using keys:
          summary (string),
          fixes (array of {title, why, cue, drill, evidence: [{metric, value}]}),
          good_news (string),
          not_measured_note (string),
          safety_note (string).
        - evidence values MUST be numbers copied from the report.
        - safety_note must remind the person to stop and consult a qualified professional if anything hurts.
    """.trimIndent()

    private fun buildSlimPayload(workoutJson: JSONObject): JSONObject {
        val slimReps = JSONArray()
        val reps = workoutJson.optJSONArray("reps")
        if (reps != null) {
            for (i in 0 until reps.length()) {
                val r = reps.optJSONObject(i) ?: continue
                val slimChk = JSONArray()
                val chk = r.optJSONArray("checklist")
                if (chk != null) {
                    for (j in 0 until chk.length()) {
                        val it = chk.optJSONObject(j) ?: continue
                        slimChk.put(JSONObject().apply {
                            put("label", it.opt("label"))
                            put("value", it.opt("value"))
                            put("passed", it.opt("passed"))
                        })
                    }
                }
                slimReps.put(JSONObject().apply {
                    put("rep", r.opt("rep"))
                    put("score", r.opt("score"))
                    put("top_fix", r.opt("top_fix"))
                    r.optString("tracking_note").takeIf { it.isNotBlank() }?.let { put("tracking_note", it) }
                    put("metrics", r.opt("metrics"))
                    put("checklist", slimChk)
                    r.optJSONArray("key_diffs")?.let { put("key_diffs", it) }
                })
            }
        }
        return JSONObject().apply {
            put("exercise", workoutJson.opt("exercise"))
            put("analysis_type", workoutJson.opt("analysis_type"))
            workoutJson.opt("mode")?.let { put("mode", it) }
            workoutJson.opt("tolerance_deg")?.let { put("tolerance_deg", it) }
            put("camera_view", workoutJson.opt("camera_view"))
            put("angle_mode", workoutJson.opt("angle_mode"))
            put("camera_yaw_error_deg", workoutJson.opt("camera_yaw_error_deg"))
            put("profile_used", workoutJson.opt("profile_used"))
            put("anatomy_adjustments", workoutJson.opt("anatomy_adjustments") ?: JSONArray())
            put("set", workoutJson.opt("set"))
            workoutJson.optJSONArray("observations")?.let { put("observations", it) }
            workoutJson.optJSONArray("trait_comparisons")?.let { put("trait_comparisons", it) }
            put("not_measured", workoutJson.opt("not_measured") ?: JSONArray())
            put("warnings", workoutJson.opt("warnings") ?: JSONArray())
            put("reps", slimReps)
        }
    }

    suspend fun askDeepSeek(
        apiKey: String,
        workoutJsonString: String,
        model: String = "deepseek-chat"
    ): LlmCoachResponse = withContext(Dispatchers.IO) {
        val fullJson = JSONObject(workoutJsonString)
        val slimStr = buildSlimPayload(fullJson).toString()
        val payloadBytes = slimStr.toByteArray().size
        val t0 = System.nanoTime()

        try {
            val reqBody = JSONObject().apply {
                put("model", model)
                put("temperature", 0.3)
                put("response_format", JSONObject().put("type", "json_object"))
                put("messages", JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
                    put(JSONObject().put("role", "user").put("content", slimStr))
                })
            }.toString()

            val req = Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Content-Type", "application/json")
                .post(reqBody.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: ""
                val latencyMs = (System.nanoTime() - t0) / 1_000_000
                if (!resp.isSuccessful) error("DeepSeek HTTP ${resp.code}")
                val content = JSONObject(raw)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                val report = CoachValidator.parseReport(content)
                val problems = CoachValidator.validate(report, fullJson)
                val useLocal = problems.isNotEmpty()
                LlmCoachResponse(if (useLocal) CoachValidator.fallbackReport(fullJson) else report,
                    problems, latencyMs, payloadBytes, usedFallback = useLocal)
            }
        } catch (e: Exception) {
            val latencyMs = (System.nanoTime() - t0) / 1_000_000
            val fallback = CoachValidator.fallbackReport(fullJson)
            LlmCoachResponse(
                report = fallback,
                validationProblems = listOf("LLM unavailable (${e.javaClass.simpleName}): ${e.message ?: "error"}"),
                latencyMs = latencyMs,
                payloadBytes = payloadBytes,
                usedFallback = true
            )
        }
    }
}
