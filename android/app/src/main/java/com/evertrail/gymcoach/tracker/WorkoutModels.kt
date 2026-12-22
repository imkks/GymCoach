package com.evertrail.gymcoach.tracker

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

/**
 * Muscle groups with exponential fatigue recovery half-lives (hours).
 * Half-lives match empirical fatigue decay buckets (24h small/arms, 30h torso, 48h lower/axial).
 */
enum class MuscleGroup(val label: String, val halfLifeHours: Double, val isFront: Boolean) {
    CHEST("Chest", 30.0, true),
    FRONT_DELTS("Front Delts", 24.0, true),
    SIDE_DELTS("Side Delts", 24.0, true),
    BICEPS("Biceps", 24.0, true),
    FOREARMS("Forearms", 24.0, true),
    ABS("Abs", 24.0, true),
    QUADS("Quads", 48.0, true),
    ADDUCTORS("Adductors", 48.0, true),
    TIBIALIS("Tibialis", 24.0, true),

    UPPER_BACK("Upper Back", 30.0, false),
    LATS("Lats", 30.0, false),
    TRAPS("Traps", 30.0, false),
    REAR_DELTS("Rear Delts", 24.0, false),
    TRICEPS("Triceps", 24.0, false),
    LOWER_BACK("Lower Back", 48.0, false),
    GLUTES("Glutes", 48.0, false),
    HAMSTRINGS("Hamstrings", 48.0, false),
    CALVES("Calves", 48.0, false);

    companion object {
        fun fromName(name: String?): MuscleGroup? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

enum class EquipmentKind(val label: String) {
    BARBELL("Barbell"),
    DUMBBELL("Dumbbell"),
    CABLE("Cable"),
    MACHINE("Machine"),
    BODYWEIGHT("Bodyweight"),
    KETTLEBELL("Kettlebell"),
    EZ_BAR("EZ Bar"),
    BAND("Band");

    companion object {
        fun fromName(name: String?): EquipmentKind? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

enum class SetType(val badge: String, val label: String) {
    WARMUP("W", "Warm-up"),
    WORKING("S", "Working"),
    TOP("T", "Top Set"),
    BACKOFF("B", "Back-off"),
    DROP("D", "Drop"),
    FAILURE("F", "Failure"),
    REST_PAUSE("RP", "Rest-Pause"),
    CLUSTER("C", "Cluster");

    val isWarmup: Boolean get() = this == WARMUP

    companion object {
        fun fromName(name: String?): SetType = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: WORKING
    }
}

enum class LogMode(val label: String) {
    REPS("Reps"),
    TIME("Timed Hold"),
    CARDIO("Cardio");

    companion object {
        fun fromName(name: String?): LogMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: REPS
    }
}

enum class SetScheme(val label: String) {
    STRAIGHT("Straight"),
    TOPSET_BACKOFF("Top + Back-off"),
    PYRAMID("Pyramid");

    companion object {
        fun fromName(name: String?): SetScheme =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: STRAIGHT
    }
}

enum class ProgressionPolicy(val label: String) {
    OFF("Manual"),
    LINEAR("Linear"),
    GREYSKULL("Greyskull LP"),
    DOUBLE("Double"),
    TRIPLE("Triple"),
    STEADY("Steady"),
    RPE_CEILING("RPE Ceiling"),
    FORM_GATED("Form-Gated"),
    UNDULATING("Undulating (DUP)"),
    DENSITY("Density"),
    LADDER("Ladder"),
    TIME("Timed Hold"),
    WENDLER("5/3/1 Wave"),
    ACCUMULATION("Accumulation");

    companion object {
        fun fromName(name: String?): ProgressionPolicy =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: FORM_GATED
    }
}

enum class PrKind(val label: String) {
    WEIGHT("Weight PR"),
    REP("Rep PR"),
    VOLUME("Volume PR"),
    E1RM("e1RM PR"),
    FORM_SCORE("Form PR");

    companion object {
        fun fromName(name: String?): PrKind? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

enum class RestAlarmMode(val label: String) {
    LOUD("Loud Alarm"),
    QUIET("Quiet Chime"),
    VIBRATE("Vibrate Only");

    companion object {
        fun fromName(name: String?): RestAlarmMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: LOUD
    }
}

data class CloudflareMediaConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val catalogPath: String = "catalog.json",
    val mediaPrefix: String = "media/",
    val cacheCapMb: Int = 150,
    val lastCatalogSyncMs: Long? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("base_url", baseUrl)
        put("catalog_path", catalogPath)
        put("media_prefix", mediaPrefix)
        put("cache_cap_mb", cacheCapMb)
        put("last_catalog_sync_ms", lastCatalogSyncMs ?: JSONObject.NULL)
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://pub-4fc369c316ee4ef6ae61898ac43602dc.r2.dev"

        fun fromJson(obj: JSONObject): CloudflareMediaConfig = CloudflareMediaConfig(
            baseUrl = obj.optString("base_url", DEFAULT_BASE_URL).ifBlank { DEFAULT_BASE_URL },
            catalogPath = obj.optString("catalog_path", "catalog.json"),
            mediaPrefix = obj.optString("media_prefix", "media/"),
            cacheCapMb = obj.optInt("cache_cap_mb", 150).coerceIn(25, 2000),
            lastCatalogSyncMs = if (obj.has("last_catalog_sync_ms") && !obj.isNull("last_catalog_sync_ms")) {
                obj.optLong("last_catalog_sync_ms")
            } else null
        )
    }
}

data class LlmProviderConfig(
    val providerName: String = "DeepSeek",
    val baseUrl: String = "https://api.deepseek.com/chat/completions",
    val model: String = "deepseek-chat",
    val maxTokens: Int = 1400,
    val consentAccepted: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("provider_name", providerName)
        put("base_url", baseUrl)
        put("model", model)
        put("max_tokens", maxTokens)
        put("consent_accepted", consentAccepted)
    }

    companion object {
        val DEEPSEEK = LlmProviderConfig(
            providerName = "DeepSeek",
            baseUrl = "https://api.deepseek.com/chat/completions",
            model = "deepseek-chat"
        )
        val OPENAI = LlmProviderConfig(
            providerName = "OpenAI",
            baseUrl = "https://api.openai.com/v1/chat/completions",
            model = "gpt-4o-mini"
        )
        val OPENROUTER = LlmProviderConfig(
            providerName = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1/chat/completions",
            model = "deepseek/deepseek-chat"
        )
        val GEMINI_COMPAT = LlmProviderConfig(
            providerName = "Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            model = "gemini-2.0-flash"
        )
        val OLLAMA_LAN = LlmProviderConfig(
            providerName = "Ollama LAN",
            baseUrl = "http://192.168.1.10:11434/v1/chat/completions",
            model = "qwen2.5:7b"
        )

        val PRESETS = listOf(DEEPSEEK, OPENAI, OPENROUTER, GEMINI_COMPAT, OLLAMA_LAN)

        fun fromJson(obj: JSONObject): LlmProviderConfig = LlmProviderConfig(
            providerName = obj.optString("provider_name", "DeepSeek"),
            baseUrl = obj.optString("base_url", DEEPSEEK.baseUrl),
            model = obj.optString("model", DEEPSEEK.model),
            maxTokens = obj.optInt("max_tokens", 1400).coerceIn(256, 8192),
            consentAccepted = obj.optBoolean("consent_accepted", false)
        )
    }
}

data class ExerciseDef(
    val id: String,
    val name: String,
    val primaryMuscle: MuscleGroup,
    val secondaryMuscles: List<MuscleGroup> = emptyList(),
    val equipment: EquipmentKind,
    val isCompound: Boolean = true,
    val isBodyweight: Boolean = false,
    val isUnilateral: Boolean = false,
    val isPairedDumbbell: Boolean = false,
    val posePresetKey: String? = null,
    val defaultIncrementKg: Double = 2.5,
    val aliases: List<String> = emptyList(),
    val isCustom: Boolean = false,
    val instructions: List<String> = emptyList(),
    val mediaPath: String? = null,
    val videoPath: String? = null,
    val isAssisted: Boolean = false,
    val logMode: LogMode = LogMode.REPS,
    val unitOverride: String? = null,
    val level: String = "Intermediate",
    val isFavorite: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("primary_muscle", primaryMuscle.name)
        put("secondary_muscles", JSONArray().apply { secondaryMuscles.forEach { put(it.name) } })
        put("equipment", equipment.name)
        put("is_compound", isCompound)
        put("is_bodyweight", isBodyweight)
        put("is_unilateral", isUnilateral)
        put("is_paired_db", isPairedDumbbell)
        put("pose_preset_key", posePresetKey ?: JSONObject.NULL)
        put("default_inc_kg", defaultIncrementKg)
        put("aliases", JSONArray().apply { aliases.forEach { put(it) } })
        put("is_custom", isCustom)
        put("instructions", JSONArray().apply { instructions.forEach { put(it) } })
        put("media_path", mediaPath ?: JSONObject.NULL)
        put("video_path", videoPath ?: JSONObject.NULL)
        put("is_assisted", isAssisted)
        put("log_mode", logMode.name)
        put("unit_override", unitOverride ?: JSONObject.NULL)
        put("level", level)
        put("is_favorite", isFavorite)
    }

    companion object {
        fun fromJson(obj: JSONObject): ExerciseDef {
            val secArr = obj.optJSONArray("secondary_muscles") ?: JSONArray()
            val sec = (0 until secArr.length()).mapNotNull { MuscleGroup.fromName(secArr.optString(it)) }
            val alArr = obj.optJSONArray("aliases") ?: JSONArray()
            val al = (0 until alArr.length()).mapNotNull { alArr.optString(it).takeIf { s -> s.isNotBlank() } }
            val insArr = obj.optJSONArray("instructions") ?: JSONArray()
            val ins = (0 until insArr.length()).mapNotNull { insArr.optString(it).takeIf { s -> s.isNotBlank() } }
            return ExerciseDef(
                id = obj.getString("id"),
                name = obj.getString("name"),
                primaryMuscle = MuscleGroup.fromName(obj.optString("primary_muscle")) ?: MuscleGroup.CHEST,
                secondaryMuscles = sec,
                equipment = EquipmentKind.fromName(obj.optString("equipment")) ?: EquipmentKind.BARBELL,
                isCompound = obj.optBoolean("is_compound", true),
                isBodyweight = obj.optBoolean("is_bodyweight", false),
                isUnilateral = obj.optBoolean("is_unilateral", false),
                isPairedDumbbell = obj.optBoolean("is_paired_db", false),
                posePresetKey = obj.optString("pose_preset_key", "").takeIf { it.isNotBlank() && it != "null" },
                defaultIncrementKg = obj.optDouble("default_inc_kg", 2.5),
                aliases = al,
                isCustom = obj.optBoolean("is_custom", false),
                instructions = ins,
                mediaPath = obj.optString("media_path", "").takeIf { it.isNotBlank() && it != "null" },
                videoPath = obj.optString("video_path", "").takeIf { it.isNotBlank() && it != "null" },
                isAssisted = obj.optBoolean("is_assisted", false),
                logMode = LogMode.fromName(obj.optString("log_mode")),
                unitOverride = obj.optString("unit_override", "").takeIf { it.isNotBlank() && it != "null" },
                level = obj.optString("level", "Intermediate").ifBlank { "Intermediate" },
                isFavorite = obj.optBoolean("is_favorite", false)
            )
        }
    }
}

data class GymPlace(
    val id: String,
    val name: String,
    val barWeightKg: Double = 20.0,
    val equipment: Set<EquipmentKind> = EquipmentKind.entries.toSet(),
    val plateInventory: Map<Double, Int> = mapOf(
        25.0 to 4, 20.0 to 4, 15.0 to 2, 10.0 to 4, 5.0 to 4, 2.5 to 2, 1.25 to 2
    ),
    val ownedDumbbells: List<Double> = listOf(
        2.5, 5.0, 7.5, 10.0, 12.5, 15.0, 17.5, 20.0, 22.5, 25.0, 27.5, 30.0, 35.0, 40.0, 45.0, 50.0
    ),
    val isDefault: Boolean = false,
    val barDefaults: Map<String, Double> = DEFAULT_BARS,
    val stackWeights: Map<String, List<Double>> = emptyMap()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("bar_weight_kg", barDefaults["barbell"] ?: barWeightKg)
        put("equipment", JSONArray().apply { equipment.forEach { put(it.name) } })
        put("plates", JSONObject().apply { plateInventory.forEach { (w, cnt) -> put(w.toString(), cnt) } })
        put("dumbbells", JSONArray().apply { ownedDumbbells.forEach { put(it) } })
        put("is_default", isDefault)
        put("bar_defaults", JSONObject().apply { barDefaults.forEach { (k, v) -> put(k, v) } })
        put("stack_weights", JSONObject().apply {
            stackWeights.forEach { (exId, list) ->
                put(exId, JSONArray().apply { list.forEach { put(it) } })
            }
        })
    }

    companion object {
        val DEFAULT_BARS: Map<String, Double> = mapOf(
            "barbell" to 20.0,
            "womens" to 15.0,
            "ez_bar" to 10.0,
            "trap_bar" to 25.0,
            "smith" to 10.0
        )

        fun fromJson(obj: JSONObject): GymPlace {
            val eqArr = obj.optJSONArray("equipment")
            val eq = if (eqArr != null && eqArr.length() > 0) {
                (0 until eqArr.length()).mapNotNull { EquipmentKind.fromName(eqArr.optString(it)) }.toSet()
            } else EquipmentKind.entries.toSet()
            val platesObj = obj.optJSONObject("plates")
            val plates = linkedMapOf<Double, Int>()
            if (platesObj != null) {
                val keys = platesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val w = k.toDoubleOrNull() ?: continue
                    val cnt = platesObj.optInt(k, 0)
                    if (w > 0 && cnt > 0) plates[w] = cnt
                }
            }
            val dbArr = obj.optJSONArray("dumbbells") ?: JSONArray()
            val dbs = (0 until dbArr.length()).mapNotNull { dbArr.optDouble(it).takeIf { d -> d.isFinite() && d > 0 } }.sorted()
            val barWeight = obj.optDouble("bar_weight_kg", 20.0)
            val barsObj = obj.optJSONObject("bar_defaults")
            val bars = DEFAULT_BARS.toMutableMap().apply { put("barbell", barWeight) }
            if (barsObj != null) {
                val keys = barsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = barsObj.optDouble(k)
                    if (v.isFinite() && v >= 0.0) bars[k] = v
                }
            }
            val stacksObj = obj.optJSONObject("stack_weights")
            val stacks = linkedMapOf<String, List<Double>>()
            if (stacksObj != null) {
                val keys = stacksObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = stacksObj.optJSONArray(k) ?: continue
                    val vals = (0 until arr.length()).mapNotNull { arr.optDouble(it).takeIf { d -> d.isFinite() && d > 0 } }.sorted().distinct()
                    if (vals.isNotEmpty()) stacks[k] = vals
                }
            }
            return GymPlace(
                id = obj.getString("id"),
                name = obj.getString("name"),
                barWeightKg = bars["barbell"] ?: barWeight,
                equipment = eq,
                plateInventory = plates.ifEmpty {
                    mapOf(20.0 to 4, 10.0 to 4, 5.0 to 4, 2.5 to 2, 1.25 to 2)
                },
                ownedDumbbells = dbs.ifEmpty { listOf(5.0, 10.0, 15.0, 20.0, 25.0, 30.0) },
                isDefault = obj.optBoolean("is_default", false),
                barDefaults = bars,
                stackWeights = stacks
            )
        }

        val COMMERCIAL_DEFAULT = GymPlace(
            id = "commercial_gym",
            name = "Commercial Gym",
            barWeightKg = 20.0,
            equipment = EquipmentKind.entries.toSet(),
            plateInventory = mapOf(25.0 to 4, 20.0 to 4, 15.0 to 2, 10.0 to 4, 5.0 to 4, 2.5 to 2, 1.25 to 2),
            ownedDumbbells = listOf(2.5, 5.0, 7.5, 10.0, 12.5, 15.0, 17.5, 20.0, 22.5, 25.0, 27.5, 30.0, 35.0, 40.0, 45.0, 50.0),
            isDefault = true
        )

        val HOME_RACK_DEFAULT = GymPlace(
            id = "home_rack",
            name = "Home Rack",
            barWeightKg = 20.0,
            equipment = setOf(
                EquipmentKind.BARBELL, EquipmentKind.DUMBBELL, EquipmentKind.BODYWEIGHT,
                EquipmentKind.KETTLEBELL, EquipmentKind.BAND
            ),
            plateInventory = mapOf(20.0 to 2, 10.0 to 2, 5.0 to 2, 2.5 to 2, 1.25 to 2),
            ownedDumbbells = listOf(5.0, 7.5, 10.0, 12.5, 15.0, 17.5, 20.0, 25.0, 30.0),
            isDefault = false
        )
    }
}

data class LinkedFormMetrics(
    val recordId: Long?,
    val setScore: Int?,
    val repCount: Int,
    val velocityLossPct: Double? = null,
    val scoreTrendDelta: Int? = null,
    val estimatedRir: Double? = null,
    val topFix: String? = null,
    val trainingStyle: String = "BALANCED",
    val angleMode: String = "2D"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("record_id", recordId ?: JSONObject.NULL)
        put("set_score", setScore ?: JSONObject.NULL)
        put("rep_count", repCount)
        put("velocity_loss_pct", velocityLossPct ?: JSONObject.NULL)
        put("score_trend_delta", scoreTrendDelta ?: JSONObject.NULL)
        put("estimated_rir", estimatedRir ?: JSONObject.NULL)
        put("top_fix", topFix ?: JSONObject.NULL)
        put("training_style", trainingStyle)
        put("angle_mode", angleMode)
    }

    companion object {
        fun fromJson(obj: JSONObject): LinkedFormMetrics = LinkedFormMetrics(
            recordId = if (obj.has("record_id") && !obj.isNull("record_id")) obj.optLong("record_id") else null,
            setScore = if (obj.has("set_score") && !obj.isNull("set_score")) obj.optInt("set_score") else null,
            repCount = obj.optInt("rep_count", 0),
            velocityLossPct = if (obj.has("velocity_loss_pct") && !obj.isNull("velocity_loss_pct")) obj.optDouble("velocity_loss_pct") else null,
            scoreTrendDelta = if (obj.has("score_trend_delta") && !obj.isNull("score_trend_delta")) obj.optInt("score_trend_delta") else null,
            estimatedRir = if (obj.has("estimated_rir") && !obj.isNull("estimated_rir")) obj.optDouble("estimated_rir") else null,
            topFix = obj.optString("top_fix", "").takeIf { it.isNotBlank() && it != "null" },
            trainingStyle = obj.optString("training_style", "BALANCED"),
            angleMode = obj.optString("angle_mode", "2D")
        )
    }
}

data class WorkoutSet(
    val id: String,
    val setIndex: Int,
    val setType: SetType = SetType.WORKING,
    val weightKg: Double = 0.0,
    val reps: Int = 0,
    val leftReps: Int? = null,
    val rightReps: Int? = null,
    val warmupPct: Int? = null,
    val isBareBar: Boolean = false,
    val rir: Double? = null,
    val rpe: Double? = null,
    val completed: Boolean = false,
    val completedAtMs: Long? = null,
    val linkedForm: LinkedFormMetrics? = null,
    val prBadges: List<PrKind> = emptyList(),
    val durationSec: Int? = null,
    val distanceKm: Double? = null,
    val inclinePct: Double? = null,
    val note: String = ""
) {
    /** For unilateral lifts, the weaker side governs progression and e1RM. */
    fun effectiveReps(isUnilateral: Boolean): Int {
        if (isUnilateral && leftReps != null && rightReps != null) {
            return min(leftReps, rightReps)
        }
        return reps
    }

    fun volumeKg(isPairedDumbbell: Boolean, isUnilateral: Boolean): Double {
        if (setType.isWarmup || !completed) return 0.0
        val mult = if (isPairedDumbbell) 2.0 else 1.0
        val repTotal = if (isUnilateral && leftReps != null && rightReps != null) {
            leftReps + rightReps
        } else {
            reps
        }
        return weightKg * repTotal * mult
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("set_index", setIndex)
        put("set_type", setType.name)
        put("weight_kg", weightKg)
        put("reps", reps)
        put("left_reps", leftReps ?: JSONObject.NULL)
        put("right_reps", rightReps ?: JSONObject.NULL)
        put("warmup_pct", warmupPct ?: JSONObject.NULL)
        put("is_bare_bar", isBareBar)
        put("rir", rir ?: JSONObject.NULL)
        put("rpe", rpe ?: JSONObject.NULL)
        put("completed", completed)
        put("completed_at_ms", completedAtMs ?: JSONObject.NULL)
        put("linked_form", linkedForm?.toJson() ?: JSONObject.NULL)
        put("pr_badges", JSONArray().apply { prBadges.forEach { put(it.name) } })
        put("duration_sec", durationSec ?: JSONObject.NULL)
        put("distance_km", distanceKm ?: JSONObject.NULL)
        put("incline_pct", inclinePct ?: JSONObject.NULL)
        put("note", note)
    }

    companion object {
        fun fromJson(obj: JSONObject): WorkoutSet {
            val prArr = obj.optJSONArray("pr_badges") ?: JSONArray()
            val prs = (0 until prArr.length()).mapNotNull { PrKind.fromName(prArr.optString(it)) }
            return WorkoutSet(
                id = obj.getString("id"),
                setIndex = obj.optInt("set_index", 0),
                setType = SetType.fromName(obj.optString("set_type")),
                weightKg = obj.optDouble("weight_kg", 0.0),
                reps = obj.optInt("reps", 0),
                leftReps = if (obj.has("left_reps") && !obj.isNull("left_reps")) obj.optInt("left_reps") else null,
                rightReps = if (obj.has("right_reps") && !obj.isNull("right_reps")) obj.optInt("right_reps") else null,
                warmupPct = if (obj.has("warmup_pct") && !obj.isNull("warmup_pct")) obj.optInt("warmup_pct") else null,
                isBareBar = obj.optBoolean("is_bare_bar", false),
                rir = if (obj.has("rir") && !obj.isNull("rir")) obj.optDouble("rir") else null,
                rpe = if (obj.has("rpe") && !obj.isNull("rpe")) obj.optDouble("rpe") else null,
                completed = obj.optBoolean("completed", false),
                completedAtMs = if (obj.has("completed_at_ms") && !obj.isNull("completed_at_ms")) obj.optLong("completed_at_ms") else null,
                linkedForm = obj.optJSONObject("linked_form")?.let { LinkedFormMetrics.fromJson(it) },
                prBadges = prs,
                durationSec = if (obj.has("duration_sec") && !obj.isNull("duration_sec")) obj.optInt("duration_sec") else null,
                distanceKm = if (obj.has("distance_km") && !obj.isNull("distance_km")) obj.optDouble("distance_km") else null,
                inclinePct = if (obj.has("incline_pct") && !obj.isNull("incline_pct")) obj.optDouble("incline_pct") else null,
                note = obj.optString("note", "")
            )
        }
    }
}

data class WorkoutExercise(
    val id: String,
    val exerciseId: String,
    val orderIndex: Int,
    val supersetGroupId: String? = null,
    val swappedFromExerciseId: String? = null,
    val routineSlotIndex: Int? = null,
    val isUnilateral: Boolean = false,
    val isPairedDumbbell: Boolean = false,
    val targetSets: Int = 3,
    val targetRepMin: Int = 8,
    val targetRepMax: Int = 12,
    val targetRir: Double = 2.0,
    val restSeconds: Int = 120,
    val progressionPolicy: ProgressionPolicy = ProgressionPolicy.FORM_GATED,
    val notes: String = "",
    val sets: List<WorkoutSet> = emptyList(),
    val backupExerciseIds: List<String> = emptyList(),
    val logMode: LogMode = LogMode.REPS,
    val unitOverride: String? = null,
    val setScheme: SetScheme = SetScheme.STRAIGHT,
    val rpeCap: Double? = null,
    val trainingMaxKg: Double? = null
) {
    fun workingSets(): List<WorkoutSet> = sets.filter { !it.setType.isWarmup }
    fun openWorkingSets(): List<WorkoutSet> = sets.filter { !it.setType.isWarmup && !it.completed }
    fun completedWorkingSets(): List<WorkoutSet> = sets.filter { !it.setType.isWarmup && it.completed }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("exercise_id", exerciseId)
        put("order_index", orderIndex)
        put("superset_group_id", supersetGroupId ?: JSONObject.NULL)
        put("swapped_from_id", swappedFromExerciseId ?: JSONObject.NULL)
        put("routine_slot_index", routineSlotIndex ?: JSONObject.NULL)
        put("is_unilateral", isUnilateral)
        put("is_paired_db", isPairedDumbbell)
        put("target_sets", targetSets)
        put("target_rep_min", targetRepMin)
        put("target_rep_max", targetRepMax)
        put("target_rir", targetRir)
        put("rest_seconds", restSeconds)
        put("progression_policy", progressionPolicy.name)
        put("notes", notes)
        put("sets", JSONArray().apply { sets.forEach { put(it.toJson()) } })
        put("backup_ids", JSONArray().apply { backupExerciseIds.forEach { put(it) } })
        put("log_mode", logMode.name)
        put("unit_override", unitOverride ?: JSONObject.NULL)
        put("set_scheme", setScheme.name)
        put("rpe_cap", rpeCap ?: JSONObject.NULL)
        put("training_max_kg", trainingMaxKg ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(obj: JSONObject): WorkoutExercise {
            val sArr = obj.optJSONArray("sets") ?: JSONArray()
            val sets = (0 until sArr.length()).mapNotNull { sArr.optJSONObject(it)?.let(WorkoutSet::fromJson) }
            val bArr = obj.optJSONArray("backup_ids") ?: JSONArray()
            val backups = (0 until bArr.length()).mapNotNull { bArr.optString(it).takeIf { s -> s.isNotBlank() } }
            return WorkoutExercise(
                id = obj.getString("id"),
                exerciseId = obj.getString("exercise_id"),
                orderIndex = obj.optInt("order_index", 0),
                supersetGroupId = obj.optString("superset_group_id", "").takeIf { it.isNotBlank() && it != "null" },
                swappedFromExerciseId = obj.optString("swapped_from_id", "").takeIf { it.isNotBlank() && it != "null" },
                routineSlotIndex = if (obj.has("routine_slot_index") && !obj.isNull("routine_slot_index")) obj.optInt("routine_slot_index") else null,
                isUnilateral = obj.optBoolean("is_unilateral", false),
                isPairedDumbbell = obj.optBoolean("is_paired_db", false),
                targetSets = obj.optInt("target_sets", 3),
                targetRepMin = obj.optInt("target_rep_min", 8),
                targetRepMax = obj.optInt("target_rep_max", 12),
                targetRir = obj.optDouble("target_rir", 2.0),
                restSeconds = obj.optInt("rest_seconds", 120),
                progressionPolicy = ProgressionPolicy.fromName(obj.optString("progression_policy")),
                notes = obj.optString("notes", ""),
                sets = sets,
                backupExerciseIds = backups,
                logMode = LogMode.fromName(obj.optString("log_mode")),
                unitOverride = obj.optString("unit_override", "").takeIf { it.isNotBlank() && it != "null" },
                setScheme = SetScheme.fromName(obj.optString("set_scheme")),
                rpeCap = if (obj.has("rpe_cap") && !obj.isNull("rpe_cap")) obj.optDouble("rpe_cap") else null,
                trainingMaxKg = if (obj.has("training_max_kg") && !obj.isNull("training_max_kg")) obj.optDouble("training_max_kg") else null
            )
        }
    }
}

data class WorkoutSession(
    val id: String,
    val routineId: String? = null,
    val gymPlaceId: String = GymPlace.COMMERCIAL_DEFAULT.id,
    val name: String,
    val startedAtMs: Long,
    val finishedAtMs: Long? = null,
    val bodyweightKg: Double = 75.0,
    val isDeload: Boolean = false,
    val noProg: Boolean = false,
    val sleepScore: Int? = null,
    val energyScore: Int? = null,
    val notes: String = "",
    val exercises: List<WorkoutExercise> = emptyList(),
    val pausedAtMs: Long? = null,
    val pausedTotalMs: Long = 0L
) {
    val isPaused: Boolean get() = pausedAtMs != null && finishedAtMs == null

    fun totalVolumeKg(): Double = exercises.sumOf { ex ->
        ex.sets.sumOf { it.volumeKg(ex.isPairedDumbbell, ex.isUnilateral) }
    }

    fun totalCompletedWorkingSets(): Int = exercises.sumOf { it.completedWorkingSets().size }

    fun totalWorkingSetsPlanned(): Int = exercises.sumOf { it.workingSets().size }

    fun totalPrCount(): Int = exercises.sumOf { ex -> ex.sets.count { it.prBadges.isNotEmpty() } }

    fun avgFormScore(): Int? {
        val scores = exercises.flatMap { it.sets }.mapNotNull { it.linkedForm?.setScore }
        return if (scores.isNotEmpty()) scores.average().toInt() else null
    }

    fun durationMinutes(nowMs: Long = System.currentTimeMillis()): Int {
        val end = finishedAtMs ?: nowMs
        val currentPause = if (pausedAtMs != null && finishedAtMs == null) (end - pausedAtMs).coerceAtLeast(0L) else 0L
        val activeMs = (end - startedAtMs - pausedTotalMs - currentPause).coerceAtLeast(0L)
        return (activeMs / 60_000L).toInt().coerceAtLeast(1)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("routine_id", routineId ?: JSONObject.NULL)
        put("gym_place_id", gymPlaceId)
        put("name", name)
        put("started_at_ms", startedAtMs)
        put("finished_at_ms", finishedAtMs ?: JSONObject.NULL)
        put("bodyweight_kg", bodyweightKg)
        put("is_deload", isDeload)
        put("no_prog", noProg)
        put("sleep_score", sleepScore ?: JSONObject.NULL)
        put("energy_score", energyScore ?: JSONObject.NULL)
        put("notes", notes)
        put("exercises", JSONArray().apply { exercises.forEach { put(it.toJson()) } })
        put("paused_at_ms", pausedAtMs ?: JSONObject.NULL)
        put("paused_total_ms", pausedTotalMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): WorkoutSession {
            val eArr = obj.optJSONArray("exercises") ?: JSONArray()
            val exs = (0 until eArr.length()).mapNotNull { eArr.optJSONObject(it)?.let(WorkoutExercise::fromJson) }
            return WorkoutSession(
                id = obj.getString("id"),
                routineId = obj.optString("routine_id", "").takeIf { it.isNotBlank() && it != "null" },
                gymPlaceId = obj.optString("gym_place_id", GymPlace.COMMERCIAL_DEFAULT.id),
                name = obj.optString("name", "Workout"),
                startedAtMs = obj.optLong("started_at_ms", System.currentTimeMillis()),
                finishedAtMs = if (obj.has("finished_at_ms") && !obj.isNull("finished_at_ms")) obj.optLong("finished_at_ms") else null,
                bodyweightKg = obj.optDouble("bodyweight_kg", 75.0),
                isDeload = obj.optBoolean("is_deload", false),
                noProg = obj.optBoolean("no_prog", false),
                sleepScore = if (obj.has("sleep_score") && !obj.isNull("sleep_score")) obj.optInt("sleep_score") else null,
                energyScore = if (obj.has("energy_score") && !obj.isNull("energy_score")) obj.optInt("energy_score") else null,
                notes = obj.optString("notes", ""),
                exercises = exs,
                pausedAtMs = if (obj.has("paused_at_ms") && !obj.isNull("paused_at_ms")) obj.optLong("paused_at_ms") else null,
                pausedTotalMs = obj.optLong("paused_total_ms", 0L)
            )
        }
    }
}

data class RoutineFolder(
    val id: String,
    val name: String,
    val orderIndex: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("order_index", orderIndex)
    }

    companion object {
        fun fromJson(obj: JSONObject): RoutineFolder = RoutineFolder(
            id = obj.getString("id"),
            name = obj.optString("name", "Folder"),
            orderIndex = obj.optInt("order_index", 0)
        )
    }
}

data class RoutineExerciseSlot(
    val exerciseId: String,
    val targetSets: Int = 3,
    val targetRepMin: Int = 8,
    val targetRepMax: Int = 12,
    val targetRir: Double = 2.0,
    val restSeconds: Int = 120,
    val progressionPolicy: ProgressionPolicy = ProgressionPolicy.FORM_GATED,
    val supersetGroupId: String? = null,
    val backupExerciseIds: List<String> = emptyList(),
    val setScheme: SetScheme = SetScheme.STRAIGHT,
    val targetDurationSec: Int? = null,
    val rpeCap: Double? = null,
    val trainingMaxKg: Double? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("exercise_id", exerciseId)
        put("target_sets", targetSets)
        put("target_rep_min", targetRepMin)
        put("target_rep_max", targetRepMax)
        put("target_rir", targetRir)
        put("rest_seconds", restSeconds)
        put("progression_policy", progressionPolicy.name)
        put("superset_group_id", supersetGroupId ?: JSONObject.NULL)
        put("backup_ids", JSONArray().apply { backupExerciseIds.forEach { put(it) } })
        put("set_scheme", setScheme.name)
        put("target_duration_sec", targetDurationSec ?: JSONObject.NULL)
        put("rpe_cap", rpeCap ?: JSONObject.NULL)
        put("training_max_kg", trainingMaxKg ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(obj: JSONObject): RoutineExerciseSlot {
            val bArr = obj.optJSONArray("backup_ids") ?: JSONArray()
            val backups = (0 until bArr.length()).mapNotNull { bArr.optString(it).takeIf { s -> s.isNotBlank() } }
            return RoutineExerciseSlot(
                exerciseId = obj.getString("exercise_id"),
                targetSets = obj.optInt("target_sets", 3),
                targetRepMin = obj.optInt("target_rep_min", 8),
                targetRepMax = obj.optInt("target_rep_max", 12),
                targetRir = obj.optDouble("target_rir", 2.0),
                restSeconds = obj.optInt("rest_seconds", 120),
                progressionPolicy = ProgressionPolicy.fromName(obj.optString("progression_policy")),
                supersetGroupId = obj.optString("superset_group_id", "").takeIf { it.isNotBlank() && it != "null" },
                backupExerciseIds = backups,
                setScheme = SetScheme.fromName(obj.optString("set_scheme")),
                targetDurationSec = if (obj.has("target_duration_sec") && !obj.isNull("target_duration_sec")) obj.optInt("target_duration_sec") else null,
                rpeCap = if (obj.has("rpe_cap") && !obj.isNull("rpe_cap")) obj.optDouble("rpe_cap") else null,
                trainingMaxKg = if (obj.has("training_max_kg") && !obj.isNull("training_max_kg")) obj.optDouble("training_max_kg") else null
            )
        }
    }
}

data class RoutineTemplate(
    val id: String,
    val name: String,
    val splitTag: String = "Custom",
    val slots: List<RoutineExerciseSlot> = emptyList(),
    val folderId: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("split_tag", splitTag)
        put("folder_id", folderId ?: JSONObject.NULL)
        put("slots", JSONArray().apply { slots.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): RoutineTemplate {
            val arr = obj.optJSONArray("slots") ?: JSONArray()
            val slots = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(RoutineExerciseSlot::fromJson) }
            return RoutineTemplate(
                id = obj.getString("id"),
                name = obj.getString("name"),
                splitTag = obj.optString("split_tag", "Custom"),
                slots = slots,
                folderId = obj.optString("folder_id", "").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
}

data class ActiveRestTimer(
    val endsAtEpochMs: Long,
    val totalSeconds: Int,
    val frozenRemainingSec: Int? = null,
    val exerciseName: String = ""
) {
    fun remainingSeconds(nowMs: Long = System.currentTimeMillis()): Int =
        frozenRemainingSec ?: ((endsAtEpochMs - nowMs) / 1000L).toInt().coerceAtLeast(0)

    val isPaused: Boolean get() = frozenRemainingSec != null

    fun toJson(): JSONObject = JSONObject().apply {
        put("ends_at_epoch_ms", endsAtEpochMs)
        put("total_seconds", totalSeconds)
        put("frozen_remaining_sec", frozenRemainingSec ?: JSONObject.NULL)
        put("exercise_name", exerciseName)
    }

    companion object {
        fun fromJson(obj: JSONObject): ActiveRestTimer = ActiveRestTimer(
            endsAtEpochMs = obj.optLong("ends_at_epoch_ms", 0L),
            totalSeconds = obj.optInt("total_seconds", 90),
            frozenRemainingSec = if (obj.has("frozen_remaining_sec") && !obj.isNull("frozen_remaining_sec")) obj.optInt("frozen_remaining_sec") else null,
            exerciseName = obj.optString("exercise_name", "")
        )
    }
}

data class TrackerState(
    val places: List<GymPlace> = listOf(GymPlace.COMMERCIAL_DEFAULT, GymPlace.HOME_RACK_DEFAULT),
    val routines: List<RoutineTemplate> = ExerciseCatalog.STARTER_ROUTINES,
    val history: List<WorkoutSession> = emptyList(),
    val activeSession: WorkoutSession? = null,
    val activeRestTimer: ActiveRestTimer? = null,
    val activePlaceId: String = GymPlace.COMMERCIAL_DEFAULT.id,
    val bodyweightKg: Double = 75.0,
    val customExercises: List<ExerciseDef> = emptyList(),
    val exerciseNotes: Map<String, String> = emptyMap(),
    val restAlarmMode: RestAlarmMode = RestAlarmMode.LOUD,
    val mediaConfig: CloudflareMediaConfig = CloudflareMediaConfig(),
    val llmConfig: LlmProviderConfig = LlmProviderConfig(),
    val remoteCatalog: List<ExerciseDef> = emptyList(),
    val folders: List<RoutineFolder> = emptyList(),
    val favoriteExerciseIds: Set<String> = emptySet()
) {
    fun activePlace(): GymPlace =
        places.firstOrNull { it.id == activePlaceId } ?: places.firstOrNull() ?: GymPlace.COMMERCIAL_DEFAULT

    /**
     * Merges built-in ExerciseCatalog.ALL + remote Cloudflare catalog (overlaying media/instructions
     * while preserving built-in posePresetKey) + user custom exercises, applying favorite flags.
     */
    fun fullCatalog(): List<ExerciseDef> {
        val merged = if (remoteCatalog.isEmpty()) {
            ExerciseCatalog.ALL + customExercises
        } else {
            val remoteById = remoteCatalog.associateBy { it.id }
            val mergedBuiltIns = ExerciseCatalog.ALL.map { local ->
                val rem = remoteById[local.id] ?: return@map local
                local.copy(
                    mediaPath = rem.mediaPath ?: local.mediaPath,
                    videoPath = rem.videoPath ?: local.videoPath,
                    instructions = rem.instructions.ifEmpty { local.instructions },
                    aliases = (local.aliases + rem.aliases).distinct()
                )
            }
            val builtInIds = ExerciseCatalog.ALL.map { it.id }.toSet()
            val extras = remoteCatalog.filter { it.id !in builtInIds }
            mergedBuiltIns + extras + customExercises
        }
        return if (favoriteExerciseIds.isEmpty()) merged
        else merged.map { def -> if (def.id in favoriteExerciseIds) def.copy(isFavorite = true) else def }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("version", 2)
        put("places", JSONArray().apply { places.forEach { put(it.toJson()) } })
        put("routines", JSONArray().apply { routines.forEach { put(it.toJson()) } })
        put("history", JSONArray().apply { history.forEach { put(it.toJson()) } })
        put("active_session", activeSession?.toJson() ?: JSONObject.NULL)
        put("active_rest_timer", activeRestTimer?.toJson() ?: JSONObject.NULL)
        put("active_place_id", activePlaceId)
        put("bodyweight_kg", bodyweightKg)
        put("custom_exercises", JSONArray().apply { customExercises.forEach { put(it.toJson()) } })
        put("exercise_notes", JSONObject().apply { exerciseNotes.forEach { (k, v) -> put(k, v) } })
        put("rest_alarm_mode", restAlarmMode.name)
        put("media_config", mediaConfig.toJson())
        put("llm_config", llmConfig.toJson())
        put("remote_catalog", JSONArray().apply { remoteCatalog.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): TrackerState {
            val places = obj.optJSONArray("places")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(GymPlace::fromJson) }
            }.orEmpty().ifEmpty { listOf(GymPlace.COMMERCIAL_DEFAULT, GymPlace.HOME_RACK_DEFAULT) }
            val routines = obj.optJSONArray("routines")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(RoutineTemplate::fromJson) }
            }.orEmpty().ifEmpty { ExerciseCatalog.STARTER_ROUTINES }
            val history = obj.optJSONArray("history")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(WorkoutSession::fromJson) }
            }.orEmpty()
            val custom = obj.optJSONArray("custom_exercises")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(ExerciseDef::fromJson) }
            }.orEmpty()
            val notesObj = obj.optJSONObject("exercise_notes")
            val notes = linkedMapOf<String, String>()
            if (notesObj != null) {
                val keys = notesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = notesObj.optString(k, "")
                    if (v.isNotBlank()) notes[k] = v
                }
            }
            val remote = obj.optJSONArray("remote_catalog")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(ExerciseDef::fromJson) }
            }.orEmpty()
            return TrackerState(
                places = places,
                routines = routines,
                history = history,
                activeSession = obj.optJSONObject("active_session")?.let(WorkoutSession::fromJson),
                activeRestTimer = obj.optJSONObject("active_rest_timer")?.let(ActiveRestTimer::fromJson),
                activePlaceId = obj.optString("active_place_id", places.first().id),
                bodyweightKg = obj.optDouble("bodyweight_kg", 75.0),
                customExercises = custom,
                exerciseNotes = notes,
                restAlarmMode = RestAlarmMode.fromName(obj.optString("rest_alarm_mode")),
                mediaConfig = obj.optJSONObject("media_config")?.let(CloudflareMediaConfig::fromJson) ?: CloudflareMediaConfig(),
                llmConfig = obj.optJSONObject("llm_config")?.let(LlmProviderConfig::fromJson) ?: LlmProviderConfig(),
                remoteCatalog = remote
            )
        }
    }
}
