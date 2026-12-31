package com.evertrail.gymcoach.llm

import com.evertrail.gymcoach.trainer.AnalysisTypes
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
            addIfNum(setObj, "ref_lift_s")
            addIfNum(setObj, "ref_lower_s")
            addIfNum(setObj, "ref_clip_count")
            addIfNum(setObj, "ref_rep_count")
            addIfNum(setObj, "n_reps")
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
        val scope = workoutJson.optString("analysis_type")
        if ((scope == AnalysisTypes.REVIEW || scope == AnalysisTypes.COUNT_REPS) && report.fixes.isNotEmpty()) {
            problems.add("This analysis does not support form fixes.")
        }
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

    // --- Free-text chat replies (backend chatbot) -------------------------
    //
    // A chat reply is prose, not structured evidence, so it cannot be
    // validated the way a CoachReport can. What we CAN do honestly:
    // flag specific numeric claims (weights, reps, percentages, scores)
    // whose value never appeared in anything we sent the backend (the
    // labelled data message + the user's own messages). The UI appends
    // a visible "unverified numbers" caution; the reply itself is left
    // untouched. Generic programming advice ("3 sets of 10 reps") will
    // trip this too — that is intended: those numbers are guidance,
    // not measurements of this user, and the caution says so.

    private val NUMBER_UNIT = Regex(
        """(\d+(?:\.\d+)?)\s*(kg|kgs|lb|lbs|reps?|percent|pts?|points?)(?![a-z])""",
        RegexOption.IGNORE_CASE
    )
    private val NUMBER_PERCENT = Regex("""(\d+(?:\.\d+)?)\s*%""")
    private val NUMBER_OF_100 = Regex(
        """(\d+(?:\.\d+)?)\s*(?:/\s*100|out of 100)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SCORE_OF = Regex(
        """\bscore\s+(?:of\s+)?(\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val ANY_NUMBER = Regex("""\d+(?:\.\d+)?""")

    /**
     * Distinct numeric-claim texts in [reply] whose value is not present
     * (within the same tolerance as evidence validation) in
     * [contextSent]. Empty list = nothing to caution about. Matching is
     * by value only, not unit: "100" in context covers "100 kg".
     */
    fun unverifiedNumericClaims(reply: String, contextSent: String): List<String> {
        val contextNumbers = ANY_NUMBER.findAll(contextSent)
            .mapNotNull { it.value.toDoubleOrNull() }
            .filter { it.isFinite() }
            .toList()
        val claims = LinkedHashMap<String, Double>()
        for (pattern in listOf(NUMBER_UNIT, NUMBER_PERCENT, NUMBER_OF_100, SCORE_OF)) {
            for (match in pattern.findAll(reply)) {
                val value = match.groupValues[1].toDoubleOrNull() ?: continue
                if (!value.isFinite()) continue
                claims.putIfAbsent(match.value.trim(), value)
            }
        }
        return claims.entries
            .filter { (_, value) -> contextNumbers.none { isClose(value, it) } }
            .map { it.key }
    }

    fun fallbackReport(workoutJson: JSONObject): CoachReport {
        val s = workoutJson.optJSONObject("set")
        val score = if (s != null && !s.isNull("score")) s.optInt("score") else null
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
        val observations = workoutJson.optJSONArray("observations")
        val details = (0 until (observations?.length() ?: 0)).mapNotNull {
            observations?.optJSONObject(it)?.optString("text")
        }
        val summary = if (score == null) "$nReps reps counted." else "Set score $score/100 over $nReps reps."
        return CoachReport(
            summary = (listOf(summary) + details).joinToString(" "),
            fixes = fixes,
            goodNews = "",
            notMeasuredNote = nmNote,
            safetyNote = "Stop and get advice from a qualified professional if anything hurts."
        )
    }
}
