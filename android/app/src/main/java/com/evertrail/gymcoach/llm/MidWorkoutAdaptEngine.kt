package com.evertrail.gymcoach.llm

import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.PlateSolver
import com.evertrail.gymcoach.tracker.SetType
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Ported openGym live mid-workout `adapt` engine enhanced with GymCoach's live
 * biomechanics (`setScore`, `velocityLossPct`, `scoreTrendDelta`, `topFix`).
 *
 * Hard safety invariants:
 * - Never modifies completed sets.
 * - Never modifies the underlying saved routine.
 * - Max 6 mutations per proposal, max 1 mutation per exercise entry.
 * - Every mutation binds to (entryIndex, exerciseId, openWorkCount) and runs stale check before apply.
 */
enum class AdaptReason(val code: String, val label: String) {
    FORM_DROP("form_drop", "Form Dropping"),
    TIRED("tired", "Too Tired"),
    BUSY("busy", "Machine Taken"),
    SHORT_TIME("short", "Short on Time"),
    GREAT("great", "Feeling Great"),
    PAIN("pain", "Discomfort")
}

data class AdaptChange(
    val id: String,
    val type: String,               // swap|sets|reps|weight|add|skip|move|rest
    val entryIndex: Int?,
    val exId: String?,
    val exName: String?,
    val expectedOpenCount: Int = 0,
    val toExId: String? = null,
    val toExName: String? = null,
    val sets: Int? = null,
    val reps: Int? = null,
    val weightPct: Int? = null,
    val restSec: Int? = null,
    val place: String? = null,      // next|last
    val why: String,
    val stale: Boolean = false
)

data class AdaptProposal(
    val summary: String,
    val changes: List<AdaptChange>,
    val usedOfflineEngine: Boolean = false
)

data class AdaptValidationResult(
    val ok: Boolean,
    val proposal: AdaptProposal? = null,
    val errors: List<String> = emptyList()
)

object MidWorkoutAdaptEngine {
    val ALLOWED_TYPES = setOf("swap", "sets", "reps", "weight", "add", "skip", "move", "rest")
    private val ON_ENTRY = setOf("swap", "sets", "reps", "weight", "skip", "move", "rest")
    const val MAX_CHANGES = 6

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private const val ENDPOINT = "https://api.deepseek.com/chat/completions"

    private val SYSTEM_PROMPT = """
        You are the GymCoach live mid-workout coach. Adapt ONLY the unfinished sets of today's session.
        Reply with ONE valid JSON object and nothing else:
        {"summary": "1-2 sentences", "changes": [{"type":"swap|sets|reps|weight|add|skip|move|rest","entry":0,"exId":"...","to":"...","sets":2,"reps":8,"pct":-10,"rest":150,"place":"last","why":"short reason"}]}
        Rules:
        - NEVER touch an entry with open_sets == 0.
        - Max 6 changes, max 1 change per entry index.
        - For "weight", pct must be between -50 and +10 (non-zero).
        - For "swap" or "add", "to" must be an id from available_swaps.
    """.trimIndent()

    /** Strict allowlist outbound payload (zero PII, zero video). */
    fun buildTodayPayload(
        session: WorkoutSession,
        place: GymPlace,
        catalog: List<ExerciseDef>,
        reason: AdaptReason,
        note: String = ""
    ): JSONObject {
        val catMap = catalog.associateBy { it.id }
        val entriesArr = JSONArray()
        val inSessionIds = session.exercises.map { it.exerciseId }.toSet()

        session.exercises.forEachIndexed { idx, ex ->
            val def = catMap[ex.exerciseId]
            val lastForm = ex.completedWorkingSets().lastOrNull { it.linkedForm != null }?.linkedForm
            val openWork = ex.openWorkingSets()
            val doneWork = ex.completedWorkingSets()
            entriesArr.put(JSONObject().apply {
                put("i", idx)
                put("exId", ex.exerciseId)
                put("name", def?.name ?: ex.exerciseId)
                put("muscle", def?.primaryMuscle?.name ?: "")
                put("done_sets", doneWork.size)
                put("open_sets", openWork.size)
                put("target_reps", ex.targetRepMax)
                put("rest_sec", ex.restSeconds)
                if (openWork.isNotEmpty()) {
                    put("next_weight_kg", openWork.first().weightKg)
                }
                if (lastForm != null) {
                    put("form", JSONObject().apply {
                        put("score", lastForm.setScore ?: JSONObject.NULL)
                        put("velocity_loss_pct", lastForm.velocityLossPct ?: JSONObject.NULL)
                        put("score_trend_delta", lastForm.scoreTrendDelta ?: JSONObject.NULL)
                        put("top_fix", lastForm.topFix ?: JSONObject.NULL)
                    })
                }
            })
        }

        val swapsArr = JSONArray()
        catalog.filter { it.equipment in place.equipment && it.id !in inSessionIds }
            .take(30)
            .forEach { def ->
                swapsArr.put(JSONObject().apply {
                    put("id", def.id)
                    put("name", def.name)
                    put("muscle", def.primaryMuscle.name)
                    put("eq", def.equipment.name)
                })
            }

        return JSONObject().apply {
            put("reason", reason.code)
            if (note.isNotBlank()) put("note", note.trim().take(240))
            put("elapsed_min", session.durationMinutes())
            put("place", place.name)
            put("entries", entriesArr)
            put("available_swaps", swapsArr)
        }
    }

    fun validateAdapt(
        data: JSONObject,
        session: WorkoutSession,
        catalog: List<ExerciseDef>,
        place: GymPlace
    ): AdaptValidationResult {
        val summary = data.optString("summary", "").trim()
        if (summary.isBlank()) return AdaptValidationResult(false, errors = listOf("summary is required"))
        val arr = data.optJSONArray("changes") ?: return AdaptValidationResult(false, errors = listOf("changes must be an array"))
        if (arr.length() > MAX_CHANGES) {
            return AdaptValidationResult(false, errors = listOf("too many changes (${arr.length()} > $MAX_CHANGES)"))
        }

        val catMap = catalog.associateBy { it.id }
        val inSession = session.exercises.map { it.exerciseId }.toMutableSet()
        val touchedEntries = mutableSetOf<Int>()
        val errors = mutableListOf<String>()
        val validChanges = mutableListOf<AdaptChange>()

        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val type = c.optString("type", "")
            val why = c.optString("why", "").trim()
            if (type !in ALLOWED_TYPES) {
                errors.add("changes[$i].type '$type' is not allowed")
                continue
            }
            if (why.isBlank()) {
                errors.add("changes[$i].why is required")
                continue
            }

            var entryIdx: Int? = null
            var ex: WorkoutExercise? = null
            var expectedOpen = 0
            if (type in ON_ENTRY) {
                if (!c.has("entry")) {
                    errors.add("changes[$i].entry is required for $type")
                    continue
                }
                entryIdx = c.optInt("entry", -1)
                if (entryIdx !in session.exercises.indices) {
                    errors.add("changes[$i].entry $entryIdx out of range")
                    continue
                }
                ex = session.exercises[entryIdx]
                val claimedId = c.optString("exId", "")
                if (claimedId.isNotBlank() && claimedId != ex.exerciseId) {
                    errors.add("changes[$i].exId mismatch at entry $entryIdx")
                    continue
                }
                expectedOpen = ex.openWorkingSets().size
                if (expectedOpen == 0) {
                    errors.add("changes[$i] targets completed entry $entryIdx (logged sets are immutable)")
                    continue
                }
                if (!touchedEntries.add(entryIdx)) {
                    errors.add("changes[$i] modifies entry $entryIdx twice")
                    continue
                }
            }

            val exName = ex?.let { catMap[it.exerciseId]?.name ?: it.exerciseId }
            var toId: String? = null
            var toName: String? = null
            var sets: Int? = null
            var reps: Int? = null
            var pct: Int? = null
            var restSec: Int? = null
            var placeVal: String? = null

            when (type) {
                "swap" -> {
                    val t = c.optString("to", "")
                    val targetDef = catMap[t]
                    if (targetDef == null || t == ex?.exerciseId || t in inSession || targetDef.equipment !in place.equipment) {
                        errors.add("changes[$i].to '$t' invalid swap")
                        continue
                    }
                    toId = t; toName = targetDef.name; inSession.add(t)
                }
                "sets" -> {
                    val v = c.optInt("sets", -1)
                    if (v !in 0..10 || v == expectedOpen) {
                        errors.add("changes[$i].sets invalid ($v)")
                        continue
                    }
                    sets = v
                }
                "reps" -> {
                    val v = c.optInt("reps", -1)
                    if (v !in 1..50) {
                        errors.add("changes[$i].reps invalid ($v)")
                        continue
                    }
                    reps = v
                }
                "weight" -> {
                    val v = c.optInt("pct", 0)
                    if (v == 0 || v !in -50..10) {
                        errors.add("changes[$i].pct must be in -50..10 and non-zero (got $v)")
                        continue
                    }
                    pct = v
                }
                "add" -> {
                    val t = c.optString("to", "")
                    val targetDef = catMap[t]
                    if (targetDef == null || t in inSession || targetDef.equipment !in place.equipment) {
                        errors.add("changes[$i].to '$t' invalid add")
                        continue
                    }
                    toId = t; toName = targetDef.name
                    sets = c.optInt("sets", 3).coerceIn(1, 6)
                    reps = c.optInt("reps", 10).coerceIn(1, 50)
                    inSession.add(t)
                }
                "move" -> {
                    val p = c.optString("place", "")
                    if (p != "next" && p != "last") {
                        errors.add("changes[$i].place must be next or last")
                        continue
                    }
                    if (ex != null && ex.completedWorkingSets().isNotEmpty()) {
                        errors.add("changes[$i] cannot move an exercise already started")
                        continue
                    }
                    placeVal = p
                }
                "rest" -> {
                    val r = c.optInt("rest", -1)
                    if (r !in 0..600) {
                        errors.add("changes[$i].rest must be 0..600")
                        continue
                    }
                    restSec = r
                }
                "skip" -> Unit
            }

            validChanges.add(
                AdaptChange(
                    id = "a$i",
                    type = type,
                    entryIndex = entryIdx,
                    exId = ex?.exerciseId,
                    exName = exName,
                    expectedOpenCount = expectedOpen,
                    toExId = toId,
                    toExName = toName,
                    sets = sets,
                    reps = reps,
                    weightPct = pct,
                    restSec = restSec,
                    place = placeVal,
                    why = why.take(280)
                )
            )
        }

        if (errors.isNotEmpty()) return AdaptValidationResult(false, errors = errors)
        return AdaptValidationResult(true, AdaptProposal(summary.take(500), validChanges))
    }

    /** Marks changes stale if the lifter kept logging while the AI request was in flight. */
    fun markAdaptStale(proposal: AdaptProposal, currentSession: WorkoutSession): AdaptProposal {
        val checked = proposal.changes.map { ch ->
            if (ch.type == "add") return@map ch.copy(stale = false)
            val idx = ch.entryIndex ?: return@map ch.copy(stale = true)
            val cur = currentSession.exercises.getOrNull(idx)
            val stale = cur == null || cur.exerciseId != ch.exId || cur.openWorkingSets().size != ch.expectedOpenCount
            ch.copy(stale = stale)
        }
        return proposal.copy(changes = checked)
    }

    fun applyAdapt(
        session: WorkoutSession,
        proposal: AdaptProposal,
        acceptedIds: Set<String>,
        place: GymPlace,
        catalog: List<ExerciseDef>
    ): WorkoutSession {
        val catMap = catalog.associateBy { it.id }
        val freshProposal = markAdaptStale(proposal, session)
        val exs = session.exercises.toMutableList()
        val moveToFront = mutableListOf<WorkoutExercise>()
        val moveToEnd = mutableListOf<WorkoutExercise>()
        val skipIds = mutableSetOf<String>()

        for (ch in freshProposal.changes) {
            if (ch.id !in acceptedIds || ch.stale) continue
            when (ch.type) {
                "add" -> {
                    val toId = ch.toExId ?: continue
                    val def = catMap[toId] ?: continue
                    val count = ch.sets ?: 3
                    val r = ch.reps ?: 10
                    val sets = (0 until count).map { sIdx ->
                        WorkoutSet(
                            id = "adapt_${System.currentTimeMillis()}_$sIdx",
                            setIndex = sIdx,
                            setType = SetType.WORKING,
                            reps = r
                        )
                    }
                    exs.add(
                        WorkoutExercise(
                            id = "adapt_ex_${System.currentTimeMillis()}_${exs.size}",
                            exerciseId = toId,
                            orderIndex = exs.size,
                            isUnilateral = def.isUnilateral,
                            isPairedDumbbell = def.isPairedDumbbell,
                            targetSets = count,
                            targetRepMin = r,
                            targetRepMax = r,
                            restSeconds = if (def.isCompound) 120 else 75,
                            sets = sets
                        )
                    )
                }
                else -> {
                    val idx = ch.entryIndex ?: continue
                    val cur = exs.getOrNull(idx) ?: continue
                    val def = catMap[cur.exerciseId]
                    when (ch.type) {
                        "weight" -> {
                            val pct = ch.weightPct ?: continue
                            val mult = 1.0 + pct / 100.0
                            val updatedSets = cur.sets.map { s ->
                                if (s.completed || s.setType.isWarmup || s.weightKg <= 0.0) s
                                else {
                                    val raw = s.weightKg * mult
                                    val snapped = when (def?.equipment) {
                                        EquipmentKind.BARBELL -> PlateSolver.snapDownToLoadable(raw, place.barWeightKg, place.plateInventory)
                                        EquipmentKind.DUMBBELL -> PlateSolver.snapDownDumbbell(raw, place.ownedDumbbells)
                                        else -> (floor(raw / 2.5) * 2.5).coerceAtLeast(2.5)
                                    }
                                    s.copy(weightKg = snapped)
                                }
                            }
                            exs[idx] = cur.copy(sets = updatedSets)
                        }
                        "sets" -> {
                            val targetOpen = ch.sets ?: continue
                            val keptDoneAndWarm = cur.sets.filter { it.completed || it.setType.isWarmup }
                            val open = cur.sets.filter { !it.completed && !it.setType.isWarmup }
                            val newOpen = if (targetOpen <= open.size) {
                                open.take(targetOpen)
                            } else {
                                val template = open.lastOrNull() ?: keptDoneAndWarm.lastOrNull()
                                open + (open.size until targetOpen).map { k ->
                                    WorkoutSet(
                                        id = "adapt_s_${System.currentTimeMillis()}_$k",
                                        setIndex = keptDoneAndWarm.size + k,
                                        weightKg = template?.weightKg ?: 0.0,
                                        reps = template?.reps ?: cur.targetRepMin
                                    )
                                }
                            }
                            val reindexed = (keptDoneAndWarm + newOpen).mapIndexed { i, s -> s.copy(setIndex = i) }
                            exs[idx] = cur.copy(sets = reindexed, targetSets = reindexed.count { !it.setType.isWarmup })
                        }
                        "reps" -> {
                            val r = ch.reps ?: continue
                            val updated = cur.sets.map { s -> if (!s.completed && !s.setType.isWarmup) s.copy(reps = r) else s }
                            exs[idx] = cur.copy(sets = updated, targetRepMin = r, targetRepMax = r)
                        }
                        "rest" -> exs[idx] = cur.copy(restSeconds = ch.restSec ?: cur.restSeconds)
                        "swap" -> {
                            val toId = ch.toExId ?: continue
                            val newDef = catMap[toId] ?: continue
                            exs[idx] = cur.copy(
                                exerciseId = toId,
                                swappedFromExerciseId = cur.swappedFromExerciseId ?: cur.exerciseId,
                                isUnilateral = newDef.isUnilateral,
                                isPairedDumbbell = newDef.isPairedDumbbell
                            )
                        }
                        "skip" -> skipIds.add(cur.id)
                        "move" -> {
                            if (ch.place == "next") moveToFront.add(cur) else moveToEnd.add(cur)
                        }
                    }
                }
            }
        }

        val movedIds = (moveToFront + moveToEnd).map { it.id }.toSet()
        val remaining = exs.filter { it.id !in skipIds && it.id !in movedIds }
        val finalList = (moveToFront + remaining + moveToEnd).mapIndexed { i, e -> e.copy(orderIndex = i) }
        return session.copy(exercises = finalList)
    }

    /** Instant deterministic offline fallback when in a no-signal gym or without an API key. */
    fun offlineBiomechanicsAdapt(
        session: WorkoutSession,
        reason: AdaptReason,
        place: GymPlace,
        catalog: List<ExerciseDef>
    ): AdaptProposal {
        val catMap = catalog.associateBy { it.id }
        val changes = mutableListOf<AdaptChange>()
        val inSession = session.exercises.map { it.exerciseId }.toSet()

        session.exercises.forEachIndexed { idx, ex ->
            if (changes.size >= MAX_CHANGES) return@forEachIndexed
            val open = ex.openWorkingSets()
            if (open.isEmpty()) return@forEachIndexed
            val def = catMap[ex.exerciseId]
            val name = def?.name ?: ex.exerciseId
            val lastForm = ex.completedWorkingSets().lastOrNull { it.linkedForm != null }?.linkedForm

            when (reason) {
                AdaptReason.FORM_DROP -> {
                    val hasLoad = open.any { it.weightKg > 0.0 }
                    val score = lastForm?.setScore
                    val vel = lastForm?.velocityLossPct
                    if (hasLoad && ((score != null && score < 80) || (vel ?: 0.0) > 25.0 || changes.isEmpty())) {
                        val why = buildString {
                            if (score != null) append("Form $score/100")
                            if (vel != null) {
                                if (isNotEmpty()) append(", ")
                                append("velocity drop ${vel.roundToInt()}%")
                            }
                            if (isEmpty()) append("Technique fatigue")
                            append(" → drop -10% on remaining sets to lock in crisp reps.")
                        }
                        changes.add(AdaptChange("off_$idx", "weight", idx, ex.exerciseId, name, open.size, weightPct = -10, why = why))
                    } else {
                        changes.add(AdaptChange("off_$idx", "rest", idx, ex.exerciseId, name, open.size, restSec = (ex.restSeconds + 45).coerceAtMost(300), why = "Add +45s rest for cleaner form recovery."))
                    }
                }
                AdaptReason.TIRED -> {
                    if (open.size >= 2) {
                        changes.add(AdaptChange("off_$idx", "sets", idx, ex.exerciseId, name, open.size, sets = open.size - 1, why = "Trim 1 working set to keep quality high today."))
                    } else if (open.any { it.weightKg > 0.0 }) {
                        changes.add(AdaptChange("off_$idx", "weight", idx, ex.exerciseId, name, open.size, weightPct = -5, why = "Drop -5% to stay crisp while fatigued."))
                    }
                }
                AdaptReason.SHORT_TIME -> {
                    if (open.size >= 2) {
                        changes.add(AdaptChange("off_$idx", "sets", idx, ex.exerciseId, name, open.size, sets = (open.size - 1).coerceAtLeast(1), why = "Shorten session while hitting every muscle."))
                    } else if (idx == session.exercises.lastIndex) {
                        changes.add(AdaptChange("off_$idx", "skip", idx, ex.exerciseId, name, open.size, why = "Skip final accessory to finish on time."))
                    }
                }
                AdaptReason.BUSY -> {
                    if (def != null && changes.isEmpty()) {
                        val alt = catalog.firstOrNull {
                            it.id !in inSession && it.equipment in place.equipment && it.primaryMuscle == def.primaryMuscle
                        }
                        if (alt != null) {
                            changes.add(AdaptChange("off_$idx", "swap", idx, ex.exerciseId, name, open.size, toExId = alt.id, toExName = alt.name, why = "Same primary muscle (${def.primaryMuscle.label}) available at ${place.name}."))
                        } else {
                            changes.add(AdaptChange("off_$idx", "move", idx, ex.exerciseId, name, open.size, place = "last", why = "Push to end while waiting for the station."))
                        }
                    }
                }
                AdaptReason.GREAT -> {
                    if (open.any { it.weightKg > 0.0 } && changes.isEmpty()) {
                        changes.add(AdaptChange("off_$idx", "weight", idx, ex.exerciseId, name, open.size, weightPct = 5, why = "Feeling strong → +5% on remaining working sets."))
                    }
                }
                AdaptReason.PAIN -> {
                    if (changes.isEmpty()) {
                        changes.add(AdaptChange("off_$idx", "skip", idx, ex.exerciseId, name, open.size, why = "Stop aggravating movement immediately — switch only if pain-free and consult a pro if it persists."))
                    }
                }
            }
        }

        val summary = if (changes.isEmpty()) {
            "No unfinished sets need adjustment right now."
        } else {
            "Offline Coach plan for '${reason.label}' (${changes.size} safe tweak${if (changes.size == 1) "" else "s"} — completed sets untouched)."
        }
        return AdaptProposal(summary, changes, usedOfflineEngine = true)
    }

    suspend fun askAdapt(
        apiKey: String,
        session: WorkoutSession,
        place: GymPlace,
        catalog: List<ExerciseDef>,
        reason: AdaptReason,
        note: String = "",
        model: String = "deepseek-chat",
        baseUrl: String = ENDPOINT
    ): AdaptProposal = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext offlineBiomechanicsAdapt(session, reason, place, catalog)
        return@withContext try {
            val payload = buildTodayPayload(session, place, catalog, reason, note)
            val reqBody = JSONObject().apply {
                put("model", model)
                put("temperature", 0.2)
                put("response_format", JSONObject().put("type", "json_object"))
                put("messages", JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
                    put(JSONObject().put("role", "user").put("content", payload.toString()))
                })
            }.toString()

            val req = Request.Builder()
                .url(baseUrl)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Content-Type", "application/json")
                .post(reqBody.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val raw = resp.body?.string() ?: error("empty")
                val content = JSONObject(raw)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                val clean = content.replace("```json", "").replace("```", "").trim()
                val res = validateAdapt(JSONObject(clean), session, catalog, place)
                if (res.ok && res.proposal != null) res.proposal else offlineBiomechanicsAdapt(session, reason, place, catalog)
            }
        } catch (_: Exception) {
            offlineBiomechanicsAdapt(session, reason, place, catalog)
        }
    }
}
