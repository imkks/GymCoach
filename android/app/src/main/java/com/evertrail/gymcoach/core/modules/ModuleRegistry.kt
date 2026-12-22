package com.evertrail.gymcoach.core.modules

import org.json.JSONObject

/**
 * Single source of truth for optional GymCoach feature modules.
 * Switching a module OFF hides its UI, widgets, and notifications without deleting any Room data.
 */
enum class AppModule(
    val id: String,
    val title: String,
    val subtitle: String,
    val group: String
) {
    EFFORT(
        id = "effort",
        title = "RIR & RPE Effort",
        subtitle = "Effort column, RPE-adjusted e1RM, and velocity-loss RIR assist.",
        group = "Training"
    ),
    PLATES_WARMUPS(
        id = "plates_warmups",
        title = "Plates & Auto Warm-Ups",
        subtitle = "Quarter-unit DP plate calculator and load-snapped warm-up ramps.",
        group = "Training"
    ),
    CIRCUITS(
        id = "circuits",
        title = "Circuits & Interval Timers",
        subtitle = "Circuit, AMRAP, drift-free EMOM, Tabata, and run/walk timers.",
        group = "Training"
    ),
    STRENGTH_LEVELS(
        id = "strength_levels",
        title = "Strength Levels & Balance",
        subtitle = "Relative strength (% bodyweight), DOTS/Wilks, and agonist/antagonist ratios.",
        group = "Progress"
    ),
    BODY_METRICS(
        id = "body_metrics",
        title = "Body Metrics & Photos",
        subtitle = "Weigh-in history, rolling trend line, tape measurements, and progress photos.",
        group = "Progress"
    ),
    MOTIVATION_RECAPS(
        id = "motivation_recaps",
        title = "Streaks, Medals & Recaps",
        subtitle = "Rest-day-safe streaks, monthly challenges, medals, and recap cards.",
        group = "Progress"
    ),
    AI_COACH(
        id = "ai_coach",
        title = "AI Coach & Mid-Workout Adapt",
        subtitle = "Verified LLM form cues, session debriefs, weekly reviews, and live adapt.",
        group = "Coaching"
    ),
    VOICE_REST_COACH(
        id = "voice_rest_coach",
        title = "Voice Rest Coach",
        subtitle = "Spoken countdown cues and next-set reminders over headphones.",
        group = "Coaching"
    ),
    HEALTH_CONNECT(
        id = "health_connect",
        title = "Health Connect Sync",
        subtitle = "Sync completed workouts out and read weight, sleep, HRV, and heart rate.",
        group = "Ecosystem"
    ),
    TOOLS_CALCULATORS(
        id = "tools_calculators",
        title = "Calculators & Tools",
        subtitle = "1RM, plate, warm-up, RPE, DOTS/Wilks, BMI, BF%, FFMI, TDEE, and water tools.",
        group = "Ecosystem"
    ),
    GYM_PASS_NFC(
        id = "gym_pass_nfc",
        title = "Gym Pass Wallet & NFC",
        subtitle = "Store membership QR/barcodes and tap NFC stickers to start today's session.",
        group = "Ecosystem"
    ),
    INTEGRATIONS_BACKUP(
        id = "integrations_backup",
        title = "WebDAV, FIT & Geofence",
        subtitle = "Automated remote backups, Strava .fit export, and gym auto-switching.",
        group = "Ecosystem"
    );

    companion object {
        fun fromId(id: String): AppModule? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

enum class ModulePreset(val label: String, val subtitle: String) {
    JUST_LIFTING("Just Lifting", "Calm minimalist logger + on-device form check"),
    ATHLETE("Athlete", "Adds body tracking, AI coach, streaks & Health Connect"),
    FULL_STUDIO("Full Studio", "Every module enabled"),
    CUSTOM("Custom", "Tailored module selection")
}

data class ModuleConfig(
    val toggles: Map<AppModule, Boolean> = emptyMap()
) {
    /** Missing keys default to true so newly introduced modules remain visible unless explicitly turned off. */
    fun isOn(module: AppModule): Boolean = toggles[module] ?: true

    fun withToggle(module: AppModule, enabled: Boolean): ModuleConfig =
        copy(toggles = toggles + (module to enabled))

    fun enabledCount(): Int = AppModule.entries.count { isOn(it) }

    fun activePreset(): ModulePreset {
        val allPresets = listOf(ModulePreset.JUST_LIFTING, ModulePreset.ATHLETE, ModulePreset.FULL_STUDIO)
        return allPresets.firstOrNull { preset ->
            val target = presetMap(preset)
            AppModule.entries.all { mod -> isOn(mod) == (target[mod] ?: true) }
        } ?: ModulePreset.CUSTOM
    }

    fun toJson(): JSONObject = JSONObject().apply {
        AppModule.entries.forEach { mod ->
            if (toggles.containsKey(mod)) {
                put(mod.id, toggles[mod])
            }
        }
    }

    companion object {
        private val JUST_LIFTING_ON = setOf(
            AppModule.EFFORT,
            AppModule.PLATES_WARMUPS
        )

        private val ATHLETE_ON = setOf(
            AppModule.EFFORT,
            AppModule.PLATES_WARMUPS,
            AppModule.CIRCUITS,
            AppModule.STRENGTH_LEVELS,
            AppModule.BODY_METRICS,
            AppModule.MOTIVATION_RECAPS,
            AppModule.AI_COACH,
            AppModule.HEALTH_CONNECT
        )

        private fun presetMap(preset: ModulePreset): Map<AppModule, Boolean> = when (preset) {
            ModulePreset.JUST_LIFTING -> AppModule.entries.associateWith { it in JUST_LIFTING_ON }
            ModulePreset.ATHLETE -> AppModule.entries.associateWith { it in ATHLETE_ON }
            ModulePreset.FULL_STUDIO, ModulePreset.CUSTOM -> AppModule.entries.associateWith { true }
        }

        fun fromPreset(preset: ModulePreset): ModuleConfig =
            ModuleConfig(toggles = presetMap(preset))

        fun fromJson(obj: JSONObject?): ModuleConfig {
            if (obj == null) return ModuleConfig()
            val map = linkedMapOf<AppModule, Boolean>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val mod = AppModule.fromId(k) ?: continue
                map[mod] = obj.optBoolean(k, true)
            }
            return ModuleConfig(map)
        }
    }
}
