package com.evertrail.gymcoach.llm

import org.json.JSONObject
import kotlin.math.abs

data class CoachEvidence(
    val metric: String,
    val value: Double?
)

data class CoachFix(
    val title: String,
    val why: String,
    val cue: String,
    val drill: String,
    val evidence: List<CoachEvidence>
)

data class CoachReport(
    val summary: String,
    val fixes: List<CoachFix>,
    val goodNews: String,
    val notMeasuredNote: String,
    val safetyNote: String
)

/**
 * Port of tennis-engine 3/engine/trainer/llm.py validate():
 * checks every number cited in the LLM's evidence list against the measured report JSON
 * so hallucinated measurements are caught instead of trusted silently.
 */
object CoachValidator {

    private fun collectMeasuredNumbers(report: JSONObject): List<Double> {
        val pool = ArrayList<Double>()
        fun addIfNum(obj: JSONObject, key: String) {
            if (!obj.has(key) || obj.isNull(key)) return
            val v = obj.opt(key)
            if (v is Number) {
                val d = v.toDouble()
                if (d.isFinite()) pool.add(d)
            }
        }
        addIfNum(report, "camera_yaw_error_deg")
        val setObj = report.optJSONObject("set")
        if (setObj != null) {
            addIfNum(setObj, "score")
            addIfNum(setObj, "rms_z_score")
            addIfNum(setObj, "n_reps")
            addIfNum(setObj, "ref_lift_s")
            addIfNum(setObj, "ref_lower_s")
            addIfNum(setObj, "ref_clip_count")
            addIfNum(setObj, "ref_rep_count")
            addIfNum(setObj, "velocity_loss_pct")
            addIfNum(setObj, "score_trend_delta")
        }
        val traits = report.optJSONArray("trait_comparisons")
        if (traits != null) {
            for (i in 0 until traits.length()) {
                val tc = traits.optJSONObject(i) ?: continue
                addIfNum(tc, "user_median")
                addIfNum(tc, "ref_median")
                addIfNum(tc, "diff")
                addIfNum(tc, "ref_p10")
                addIfNum(tc, "ref_p90")
                addIfNum(tc, "ref_std")
                addIfNum(tc, "z_score")
            }
        }
        val reps = report.optJSONArray("reps")
        if (reps != null) {
            for (i in 0 until reps.length()) {
                val r = reps.optJSONObject(i) ?: continue
                addIfNum(r, "score")
                val metrics = r.optJSONObject("metrics")
                if (metrics != null) {
                    val keys = metrics.keys()
                    while (keys.hasNext()) addIfNum(metrics, keys.next())
                }
                val chk = r.optJSONArray("checklist")
                if (chk != null) {
                    for (j in 0 until chk.length()) {
                        val it = chk.optJSONObject(j) ?: continue
                        addIfNum(it, "value")
                    }
                }
                val kds = r.optJSONArray("key_diffs")
                if (kds != null) {
                    for (j in 0 until kds.length()) {
                        val kd = kds.optJSONObject(j) ?: continue
                        addIfNum(kd, "user_deg")
                        addIfNum(kd, "ref_deg")
                        addIfNum(kd, "diff_deg")
                        addIfNum(kd, "ref_p10")
                        addIfNum(kd, "ref_p90")
                        addIfNum(kd, "ref_std")
                        addIfNum(kd, "z_score")
                    }
                }
            }
        }
        return pool
    }

    private fun isClose(a: Double, b: Double, rtol: Double = 0.03, atol: Double = 0.05): Boolean =
        abs(a - b) <= (atol + rtol * abs(b))

    fun parseReport(jsonText: String): CoachReport {
        val fence = "```"
        val clean = jsonText.replace("${fence}json", "").replace(fence, "").trim()
        val obj = JSONObject(clean)
        val fixesArr = obj.optJSONArray("fixes")
        val fixes = ArrayList<CoachFix>()
        if (fixesArr != null) {
            for (i in 0 until fixesArr.length()) {
                val f = fixesArr.optJSONObject(i) ?: continue
                val evArr = f.optJSONArray("evidence")
                val evList = ArrayList<CoachEvidence>()
                if (evArr != null) {
                    for (j in 0 until evArr.length()) {
                        val e = evArr.optJSONObject(j) ?: continue
                        val rawVal = e.opt("value")
                        val numVal = when (rawVal) {
                            is Number -> rawVal.toDouble()
                            is String -> rawVal.toDoubleOrNull()
                            else -> null
                        }
                        evList.add(CoachEvidence(e.optString("metric", "unknown"), numVal))
                    }
                }
                fixes.add(
                    CoachFix(
                        title = f.optString("title", "Form cue"),
                        why = f.optString("why", ""),
                        cue = f.optString("cue", ""),
                        drill = f.optString("drill", ""),
                        evidence = evList
                    )
                )
            }
        }
        return CoachReport(
            summary = obj.optString("summary", ""),
            fixes = fixes,
            goodNews = obj.optString("good_news", ""),
            notMeasuredNote = obj.optString("not_measured_note", ""),
            safetyNote = obj.optString("safety_note", "")
        )
    }

    /** Returns empty list when all checks pass; otherwise human-readable problem strings. */
    fun validate(report: CoachReport, workoutJson: JSONObject): List<String> {
        val problems = ArrayList<String>()
        val pool = collectMeasuredNumbers(workoutJson)
        if (report.fixes.size > 3) {
            problems.add("more than three fixes (${report.fixes.size})")
        }
        if (report.safetyNote.isBlank()) {
            problems.add("missing safety_note")
        }
        for (fx in report.fixes) {
            for (ev in fx.evidence) {
                val v = ev.value
                if (v == null || !v.isFinite()) {
                    problems.add("non-numeric evidence for ${ev.metric}")
                    continue
                }
                if (pool.none { p -> isClose(v, p) }) {
                    problems.add("number not in report: ${ev.metric}=$v")
                }
            }
        }
        return problems
    }

    fun fallbackReport(workoutJson: JSONObject): CoachReport {
        val s = workoutJson.optJSONObject("set")
        val score = if (s != null && !s.isNull("score")) s.optInt("score").toString() else "--"
        val nReps = s?.optInt("n_reps") ?: 0
        val fixFirst = if (s != null && !s.isNull("fix_first")) s.optString("fix_first") else ""
        val nm = workoutJson.optJSONArray("not_measured")
        val nmNote = if (nm != null && nm.length() > 0) {
            val labels = (0 until nm.length()).mapNotNull { nm.optJSONObject(it)?.optString("label") }
            "Not measured in this clip: ${labels.joinToString(", ")}."
        } else ""
        val fixes = if (fixFirst.isNotBlank()) {
            listOf(CoachFix("Main fix", "", fixFirst, "", emptyList()))
        } else emptyList()
        return CoachReport(
            summary = "Set score $score/100 over $nReps reps.",
            fixes = fixes,
            goodNews = "",
            notMeasuredNote = nmNote,
            safetyNote = "Stop and get advice from a qualified professional if anything hurts."
        )
    }
}
