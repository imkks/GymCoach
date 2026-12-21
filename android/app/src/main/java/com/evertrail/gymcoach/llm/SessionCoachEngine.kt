package com.evertrail.gymcoach.llm

import com.evertrail.gymcoach.tracker.DeloadAdvice
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.LlmProviderConfig
import com.evertrail.gymcoach.tracker.RecoverySnapshot
import com.evertrail.gymcoach.tracker.RecoveryStatus
import com.evertrail.gymcoach.tracker.WorkoutSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Single source of truth for what leaves the device to any LLM provider.
 * Both outbound payload builders and the Data Consent Manifest dialog read directly from this list.
 */
data class CoachDataCategory(
    val id: String,
    val title: String,
    val detail: String,
    val sent: Boolean
)

object CoachConsentManifest {
    val CATEGORIES: List<CoachDataCategory> = listOf(
        CoachDataCategory(
            id = "sets",
            title = "Exercise & Set Numbers",
            detail = "Exercise IDs/names, weight, reps, RPE/RIR, completed set counts, and PR counts.",
            sent = true
        ),
        CoachDataCategory(
            id = "biomechanics",
            title = "Biomechanics Summary JSON (~2–5 KB)",
            detail = "Measured joint angles, tempo, velocity_loss_pct, score_trend_delta, camera yaw, and not_measured flags.",
            sent = true
        ),
        CoachDataCategory(
            id = "recovery",
            title = "Muscle Readiness & ACWR",
            detail = "Weekly effective hard sets, fatigue decay scores, and deload recommendations.",
            sent = true
        ),
        CoachDataCategory(
            id = "equipment",
            title = "Gym Equipment Profile",
            detail = "Active gym equipment types so swaps only recommend gear you actually have.",
            sent = true
        ),
        CoachDataCategory(
            id = "raw_media",
            title = "Raw Videos & Photos",
            detail = "NEVER uploaded. All video decoding and pose inference run 100% on your phone.",
            sent = false
        ),
        CoachDataCategory(
            id = "identity",
            title = "Name, Email & Location",
            detail = "NEVER sent. No account or personal identifier is attached to requests.",
            sent = false
        )
    )
}

data class SessionDebriefResult(
    val score: Int,
    val summary: String,
    val highlights: List<String>,
    val watch: List<String>,
    val nextTime: List<String>,
    val usedOffline: Boolean = false
)

data class WeeklyBlockReview(
    val summary: String,
    val volumeNote: String,
    val recoveryNote: String,
    val formTrendNote: String,
    val actionItems: List<String>,
    val usedOffline: Boolean = false
)

object SessionCoachEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    fun buildDebriefPayload(
        session: WorkoutSession,
        previousSameRoutine: WorkoutSession?,
        catalog: List<ExerciseDef>
    ): JSONObject {
        val catMap = catalog.associateBy { it.id }
        val exArr = JSONArray()
        session.exercises.forEach { ex ->
            val work = ex.completedWorkingSets()
            if (work.isEmpty()) return@forEach
            val avgScore = work.mapNotNull { it.linkedForm?.setScore }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            val maxVelLoss = work.mapNotNull { it.linkedForm?.velocityLossPct }.maxOrNull()
            exArr.put(JSONObject().apply {
                put("name", catMap[ex.exerciseId]?.name ?: ex.exerciseId)
                put("sets_done", work.size)
                put("top_weight_kg", work.maxOfOrNull { it.weightKg } ?: 0.0)
                put("top_reps", work.maxOfOrNull { it.effectiveReps(ex.isUnilateral) } ?: 0)
                if (avgScore != null) put("avg_form_score", avgScore)
                if (maxVelLoss != null) put("max_vel_loss_pct", maxVelLoss)
            })
        }
        return JSONObject().apply {
            put("task", "debrief")
            put("name", session.name)
            put("minutes", session.durationMinutes())
            put("volume_kg", session.totalVolumeKg().roundToInt())
            put("sets_done", session.totalCompletedWorkingSets())
            put("prs", session.totalPrCount())
            put("is_deload", session.isDeload)
            session.avgFormScore()?.let { put("avg_form_score", it) }
            session.sleepScore?.let { put("sleep_1_5", it) }
            session.energyScore?.let { put("energy_1_5", it) }
            previousSameRoutine?.let { put("prev_volume_kg", it.totalVolumeKg().roundToInt()) }
            put("exercises", exArr)
        }
    }

    fun offlineDebrief(session: WorkoutSession, catalog: List<ExerciseDef>): SessionDebriefResult {
        val vol = session.totalVolumeKg().roundToInt()
        val sets = session.totalCompletedWorkingSets()
        val prs = session.totalPrCount()
        val form = session.avgFormScore()
        val catMap = catalog.associateBy { it.id }

        val highlights = buildList {
            add("Logged $sets working sets ($vol kg volume) in ${session.durationMinutes()}m.")
            if (prs > 0) add("Hit $prs new PR badge${if (prs == 1) "" else "s"}!")
            if (form != null && form >= 80) add("Strong technique across recorded sets (avg $form/100).")
        }
        val watch = buildList {
            session.exercises.forEach { ex ->
                val low = ex.completedWorkingSets().mapNotNull { it.linkedForm?.setScore }.minOrNull()
                if (low != null && low < 75) {
                    val name = catMap[ex.exerciseId]?.name ?: ex.exerciseId
                    add("$name form dipped to $low/100 — prioritize setup & tempo next time.")
                }
            }
            if (session.energyScore != null && session.energyScore <= 2) {
                add("Low energy (${session.energyScore}/5) — consider extra sleep before next heavy day.")
            }
        }
        val nextTime = buildList {
            if (session.isDeload) add("Deload logged (noProg) — return to normal working volume next session.")
            else add("Follow Form-Gated progression banners on your next session for clean load jumps.")
            if (watch.isEmpty()) add("Keep filming 1 top set per compound lift to track velocity loss.")
        }
        val score = when {
            sets == 0 -> 5
            prs > 0 && (form == null || form >= 80) -> 9
            form != null && form < 70 -> 6
            else -> 8
        }
        return SessionDebriefResult(
            score = score,
            summary = if (session.isDeload) "Clean deload session — recovery banked without hurting progression."
            else "Solid ${session.name} session: $sets sets, $vol kg total" + (form?.let { ", avg form $it/100." } ?: "."),
            highlights = highlights,
            watch = watch,
            nextTime = nextTime,
            usedOffline = true
        )
    }

    suspend fun askSessionDebrief(
        apiKey: String,
        llmConfig: LlmProviderConfig,
        session: WorkoutSession,
        previousSameRoutine: WorkoutSession?,
        catalog: List<ExerciseDef>
    ): SessionDebriefResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext offlineDebrief(session, catalog)
        val payload = buildDebriefPayload(session, previousSameRoutine, catalog)
        val sys = "You are GymCoach. Give a concise post-workout debrief JSON ONLY: {\"score\":1-10,\"summary\":\"...\",\"highlights\":[\"...\"],\"watch\":[\"...\"],\"nextTime\":[\"...\"]}."
        val json = callOpenAiCompat(apiKey, llmConfig, sys, payload.toString())
            ?: return@withContext offlineDebrief(session, catalog)
        return@withContext SessionDebriefResult(
            score = json.optInt("score", 8).coerceIn(1, 10),
            summary = json.optString("summary", "Session logged.").take(400),
            highlights = jsonArrayStrings(json.optJSONArray("highlights")),
            watch = jsonArrayStrings(json.optJSONArray("watch")),
            nextTime = jsonArrayStrings(json.optJSONArray("nextTime")),
            usedOffline = false
        )
    }

    fun buildWeeklyPayload(
        history: List<WorkoutSession>,
        recovery: RecoverySnapshot,
        deloadAdvice: DeloadAdvice,
        catalog: List<ExerciseDef>
    ): JSONObject {
        val now = System.currentTimeMillis()
        val week = history.filter { (now - it.startedAtMs) <= 7L * 86_400_000L }
        val formScores = week.flatMap { it.exercises }.flatMap { it.sets }.mapNotNull { it.linkedForm?.setScore }
        val muscleObj = JSONObject()
        recovery.byMuscle.values.filter { it.weeklyEffectiveSets > 0.0 }.forEach { m ->
            muscleObj.put(m.muscle.label, m.weeklyEffectiveSets)
        }
        return JSONObject().apply {
            put("task", "weekly_review")
            put("sessions_7d", week.size)
            put("total_sets_7d", week.sumOf { it.totalCompletedWorkingSets() })
            put("total_volume_kg_7d", week.sumOf { it.totalVolumeKg() }.roundToInt())
            put("prs_7d", week.sumOf { it.totalPrCount() })
            put("acwr", recovery.acwr)
            put("ready_muscles", recovery.readyCount)
            put("fatigued_muscles", recovery.fatiguedCount)
            put("deload_recommended", deloadAdvice.shouldDeload)
            put("deload_reason", deloadAdvice.reason)
            if (formScores.isNotEmpty()) put("avg_form_7d", formScores.average().roundToInt())
            put("effective_sets_by_muscle", muscleObj)
        }
    }

    fun offlineWeeklyReview(
        history: List<WorkoutSession>,
        recovery: RecoverySnapshot,
        deloadAdvice: DeloadAdvice,
        catalog: List<ExerciseDef>
    ): WeeklyBlockReview {
        val now = System.currentTimeMillis()
        val week = history.filter { (now - it.startedAtMs) <= 7L * 86_400_000L }
        val sets = week.sumOf { it.totalCompletedWorkingSets() }
        val formScores = week.flatMap { it.exercises }.flatMap { it.sets }.mapNotNull { it.linkedForm?.setScore }
        val fatigued = recovery.byMuscle.values.filter { it.status == RecoveryStatus.FATIGUED }.map { it.muscle.label }
        val underTrained = recovery.byMuscle.values.filter { it.weeklyEffectiveSets < 2.0 }.take(3).map { it.muscle.label }

        val volNote = if (sets == 0) "No sessions logged in the last 7 days yet."
        else "${week.size} session(s), $sets effective sets, ACWR ${recovery.acwr}."
        val recNote = if (fatigued.isEmpty()) "All muscle groups are recovering well."
        else "Still fatigued: ${fatigued.joinToString(", ")}."
        val formNote = if (formScores.isEmpty()) "Record 1–2 top sets this week to unlock form-trend tracking."
        else String.format(Locale.US, "Average form score across %d analyzed set(s): %.0f/100.", formScores.size, formScores.average())

        val actions = buildList {
            if (deloadAdvice.shouldDeload) add("Run a 60% volume deload week (toggle Deload in Train).")
            if (underTrained.isNotEmpty()) add("Consider adding 2–4 sets for: ${underTrained.joinToString(", ")}.")
            if (isEmpty()) add("Stay the course — aim for +1 rep or smallest plate increment on clean Form ≥ 80 sets.")
        }
        return WeeklyBlockReview(
            summary = if (deloadAdvice.shouldDeload) deloadAdvice.reason else "Weekly review complete — solid momentum.",
            volumeNote = volNote,
            recoveryNote = recNote,
            formTrendNote = formNote,
            actionItems = actions,
            usedOffline = true
        )
    }

    suspend fun askWeeklyReview(
        apiKey: String,
        llmConfig: LlmProviderConfig,
        history: List<WorkoutSession>,
        recovery: RecoverySnapshot,
        deloadAdvice: DeloadAdvice,
        catalog: List<ExerciseDef>
    ): WeeklyBlockReview = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext offlineWeeklyReview(history, recovery, deloadAdvice, catalog)
        val payload = buildWeeklyPayload(history, recovery, deloadAdvice, catalog)
        val sys = "You are GymCoach. Give a concise weekly review JSON ONLY: {\"summary\":\"...\",\"volumeNote\":\"...\",\"recoveryNote\":\"...\",\"formTrendNote\":\"...\",\"actionItems\":[\"...\"]}."
        val json = callOpenAiCompat(apiKey, llmConfig, sys, payload.toString())
            ?: return@withContext offlineWeeklyReview(history, recovery, deloadAdvice, catalog)
        return@withContext WeeklyBlockReview(
            summary = json.optString("summary", "Weekly block review.").take(400),
            volumeNote = json.optString("volumeNote", "").take(250),
            recoveryNote = json.optString("recoveryNote", "").take(250),
            formTrendNote = json.optString("formTrendNote", "").take(250),
            actionItems = jsonArrayStrings(json.optJSONArray("actionItems")),
            usedOffline = false
        )
    }

    fun formatShareableRecap(session: WorkoutSession, catalog: List<ExerciseDef>): String {
        val catMap = catalog.associateBy { it.id }
        return buildString {
            appendLine("GymCoach • ${session.name}")
            appendLine("${session.durationMinutes()}m • ${session.totalCompletedWorkingSets()} sets • ${session.totalVolumeKg().roundToInt()} kg")
            session.avgFormScore()?.let { appendLine("Avg Form Score: $it/100") }
            if (session.totalPrCount() > 0) appendLine("PRs Hit: ${session.totalPrCount()}")
            appendLine()
            session.exercises.forEach { ex ->
                val work = ex.completedWorkingSets()
                if (work.isEmpty()) return@forEach
                val best = work.maxByOrNull { it.weightKg * it.effectiveReps(ex.isUnilateral) } ?: work.first()
                val name = catMap[ex.exerciseId]?.name ?: ex.exerciseId
                appendLine("- $name: ${work.size} sets (top ${best.weightKg}kg × ${best.effectiveReps(ex.isUnilateral)})")
            }
        }.trim()
    }

    private fun callOpenAiCompat(
        apiKey: String,
        config: LlmProviderConfig,
        systemPrompt: String,
        userContent: String
    ): JSONObject? = try {
        val reqBody = JSONObject().apply {
            put("model", config.model)
            put("temperature", 0.25)
            put("max_tokens", config.maxTokens)
            put("response_format", JSONObject().put("type", "json_object"))
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userContent))
            })
        }.toString()

        val req = Request.Builder()
            .url(config.baseUrl.ifBlank { LlmProviderConfig.DEEPSEEK.baseUrl })
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")
            .post(reqBody.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string() ?: return null
            val content = JSONObject(raw)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            val clean = content.replace("```json", "").replace("```", "").trim()
            JSONObject(clean)
        }
    } catch (_: Exception) {
        null
    }

    private fun jsonArrayStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.take(5)
    }
}
