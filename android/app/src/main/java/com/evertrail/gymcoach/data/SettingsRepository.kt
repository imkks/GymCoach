package com.evertrail.gymcoach.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * App/engine settings that used to live only in MainActivity memory.
 * Persisted with DataStore so they survive restart. The DeepSeek API key is
 * deliberately NOT stored here (debug BuildConfig or in-memory entry only;
 * production goes through a backend proxy — see product plan §6).
 *
 * The coach-chat backend config ([CoachBackendConfig]) is the one
 * exception, and it does NOT live in this settings store: it has its
 * own DataStore file that is absent from the Auto Backup / device
 * transfer whitelist (res/xml/backup_rules.xml,
 * data_extraction_rules.xml) and from [AppSettings], so the per-app
 * API key can never ride along in a cloud backup or the ExportImport
 * settings map. It exists only on this device, entered by the user;
 * no key is baked into the APK.
 */

/**
 * User-entered LLM backend connection for the coach chatbot: base URL
 * + per-app API key. [toString] redacts the key so it cannot leak via
 * a stray log of the config object.
 */
data class CoachBackendConfig(
    val baseUrl: String = "",
    val apiKey: String = ""
) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank()

    override fun toString(): String =
        "CoachBackendConfig(baseUrl=$baseUrl, apiKey=${if (apiKey.isBlank()) "<unset>" else "<redacted>"})"
}
/** Primary training goal picked during onboarding (Batch 6). */
enum class TrainingGoal { STRENGTH, MUSCLE, FAT_LOSS, GENERAL }

/** Self-reported training experience picked during onboarding (Batch 6). */
enum class ExperienceLevel { BEGINNER, INTERMEDIATE, ADVANCED }

/** Equipment the user trains with, picked during onboarding (Batch 6). */
enum class EquipmentAccess { FULL_GYM, DUMBBELLS, BODYWEIGHT }

/** Display unit system for weights (Batch 6). Storage stays metric (kg). */
enum class UnitSystem { KG, LB }

data class AppSettings(
    val exercise: String = "auto",
    val backend: BackendKind = BackendKind.MEDIAPIPE_FULL,
    val accel: AccelMode = AccelMode.CPU,
    val trainingStyle: TrainingStyle = TrainingStyle.BALANCED,
    val analysisQuality: AnalysisQuality = AnalysisQuality.BALANCED,
    val heightText: String = "178",
    /** True once the user has explicitly set a height (vs. profile/default). */
    val heightPersisted: Boolean = false,
    val overridesText: String = "",
    // --- Onboarding (Batch 6) ---
    /** True once onboarding was finished or skipped; gates first launch. */
    val onboardingCompleted: Boolean = false,
    /** Null until picked (or if onboarding was skipped before this step). */
    val goal: TrainingGoal? = null,
    val experience: ExperienceLevel? = null,
    val equipment: EquipmentAccess? = null,
    val units: UnitSystem = UnitSystem.KG,
    /** Starter routine chosen in onboarding; null = "decide later"/skipped. */
    val onboardingRoutineId: String? = null,
    val onboardingRoutineName: String? = null,
    /**
     * Bodyweight entered in onboarding, canonical kg. Also written as a
     * BodyMetric row by OnboardingViewModel; kept here so the value
     * survives even if that write fails and for quick profile display.
     */
    val bodyweightKg: Double? = null,
    // Batch 7: workout reminders (WorkManager; see feature/reminders).
    /** Reminders are opt-in; enabling is what triggers the notification
     *  permission request on Android 13+. */
    val reminderEnabled: Boolean = false,
    /** ISO day-of-week numbers (Mon = 1 .. Sun = 7) reminders fire on. */
    val reminderDays: Set<Int> = DEFAULT_REMINDER_DAYS,
    /** Local time of day reminders fire (24h). */
    val reminderHour: Int = 17,
    val reminderMinute: Int = 30,
    // Batch 7: deload week (adaptation engine input).
    val deloadActive: Boolean = false,
    /** Epoch millis the deload week ends; null when no deload is running.
     *  Readers treat an expired timestamp as "not deloading" even if
     *  [deloadActive] was never flipped back off. */
    val deloadUntilMillis: Long? = null
)

/** Mon/Wed/Fri — a common 3-day split, and only a pre-selection: reminders
 *  stay off until the user enables them. */
val DEFAULT_REMINDER_DAYS: Set<Int> = setOf(1, 3, 5)

/**
 * Parse the stored comma-separated reminder days ("1,3,5"). Absent (null)
 * means never configured → [DEFAULT_REMINDER_DAYS]; an explicitly stored
 * empty string stays empty so "no days" round-trips honestly. Out-of-range
 * or unparsable entries are dropped.
 */
internal fun reminderDaysOrDefault(stored: String?): Set<Int> {
    if (stored == null) return DEFAULT_REMINDER_DAYS
    if (stored.isBlank()) return emptySet()
    return stored.split(',')
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..7 }
        .toSet()
}

internal fun encodeReminderDays(days: Set<Int>): String =
    days.filter { it in 1..7 }.sorted().joinToString(",")

internal fun backendKindOrDefault(name: String?): BackendKind =
    BackendKind.entries.firstOrNull { it.name == name } ?: BackendKind.MEDIAPIPE_FULL

internal fun accelModeOrDefault(name: String?): AccelMode =
    AccelMode.entries.firstOrNull { it.name == name } ?: AccelMode.CPU

internal fun trainingStyleOrDefault(name: String?): TrainingStyle =
    TrainingStyle.entries.firstOrNull { it.name == name } ?: TrainingStyle.BALANCED

internal fun analysisQualityOrDefault(name: String?): AnalysisQuality =
    AnalysisQuality.entries.firstOrNull { it.name == name } ?: AnalysisQuality.BALANCED

internal fun trainingGoalOrNull(name: String?): TrainingGoal? =
    TrainingGoal.entries.firstOrNull { it.name == name }

internal fun experienceLevelOrNull(name: String?): ExperienceLevel? =
    ExperienceLevel.entries.firstOrNull { it.name == name }

internal fun equipmentAccessOrNull(name: String?): EquipmentAccess? =
    EquipmentAccess.entries.firstOrNull { it.name == name }

internal fun unitSystemOrDefault(name: String?): UnitSystem =
    UnitSystem.entries.firstOrNull { it.name == name } ?: UnitSystem.KG

private object SettingsKeys {
    val EXERCISE = stringPreferencesKey("exercise")
    val BACKEND = stringPreferencesKey("backend")
    val ACCEL = stringPreferencesKey("accel")
    val TRAINING_STYLE = stringPreferencesKey("training_style")
    val ANALYSIS_QUALITY = stringPreferencesKey("analysis_quality")
    val HEIGHT_TEXT = stringPreferencesKey("height_text")
    val OVERRIDES_TEXT = stringPreferencesKey("overrides_text")
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    val GOAL = stringPreferencesKey("goal")
    val EXPERIENCE = stringPreferencesKey("experience")
    val EQUIPMENT = stringPreferencesKey("equipment")
    val UNITS = stringPreferencesKey("units")
    val ONBOARDING_ROUTINE_ID = stringPreferencesKey("onboarding_routine_id")
    val ONBOARDING_ROUTINE_NAME = stringPreferencesKey("onboarding_routine_name")
    val BODYWEIGHT_KG = doublePreferencesKey("bodyweight_kg")
    val REMINDER_ENABLED = stringPreferencesKey("reminder_enabled")
    val REMINDER_DAYS = stringPreferencesKey("reminder_days")
    val REMINDER_HOUR = stringPreferencesKey("reminder_hour")
    val REMINDER_MINUTE = stringPreferencesKey("reminder_minute")
    val DELOAD_ACTIVE = stringPreferencesKey("deload_active")
    val DELOAD_UNTIL_MILLIS = stringPreferencesKey("deload_until_millis")
}

internal fun Preferences.toAppSettings(): AppSettings {
    val defaults = AppSettings()
    return AppSettings(
        // Exercise selection is session-only, as in the original app:
        // every launch starts on "auto" (auto-detect). Persisting it
        // (Batch 0) meant one form check from the library/workout
        // (Batches 1/4 set a specific preset) silently disabled
        // auto-detection forever. Ignore any legacy stored value.
        exercise = defaults.exercise,
        // Engine Lab picks are session-only too, as in the original app
        // (all in-memory, reset every launch). Persisting them (Batch 0)
        // meant one experiment — RTMPose backend, GPU accel, 480p Fast
        // quality, preset overrides — silently degraded every later
        // pose track, which can make auto-ID fail ("could not
        // identify") long after the experiment was forgotten. Ignore
        // any legacy stored values; defaults are the original ones.
        backend = defaults.backend,
        accel = defaults.accel,
        trainingStyle = defaults.trainingStyle,
        analysisQuality = defaults.analysisQuality,
        heightText = this[SettingsKeys.HEIGHT_TEXT] ?: defaults.heightText,
        heightPersisted = this.contains(SettingsKeys.HEIGHT_TEXT),
        overridesText = defaults.overridesText,
        onboardingCompleted = this[SettingsKeys.ONBOARDING_COMPLETED] ?: false,
        goal = trainingGoalOrNull(this[SettingsKeys.GOAL]),
        experience = experienceLevelOrNull(this[SettingsKeys.EXPERIENCE]),
        equipment = equipmentAccessOrNull(this[SettingsKeys.EQUIPMENT]),
        units = unitSystemOrDefault(this[SettingsKeys.UNITS]),
        onboardingRoutineId = this[SettingsKeys.ONBOARDING_ROUTINE_ID],
        onboardingRoutineName = this[SettingsKeys.ONBOARDING_ROUTINE_NAME],
        bodyweightKg = this[SettingsKeys.BODYWEIGHT_KG]
            ?.takeIf { it.isFinite() && it > 0.0 },
        reminderEnabled = this[SettingsKeys.REMINDER_ENABLED]?.toBooleanStrictOrNull()
            ?: defaults.reminderEnabled,
        reminderDays = reminderDaysOrDefault(this[SettingsKeys.REMINDER_DAYS]),
        reminderHour = (this[SettingsKeys.REMINDER_HOUR]?.toIntOrNull()
            ?: defaults.reminderHour).coerceIn(0, 23),
        reminderMinute = (this[SettingsKeys.REMINDER_MINUTE]?.toIntOrNull()
            ?: defaults.reminderMinute).coerceIn(0, 59),
        deloadActive = this[SettingsKeys.DELOAD_ACTIVE]?.toBooleanStrictOrNull()
            ?: defaults.deloadActive,
        deloadUntilMillis = this[SettingsKeys.DELOAD_UNTIL_MILLIS]?.toLongOrNull()
            ?.takeIf { it > 0L }
    )
}

internal fun MutablePreferences.applySettings(settings: AppSettings) {
    // Session-only (see toAppSettings): never persist the exercise pick,
    // and clear any legacy value so auto-detect returns on next launch.
    remove(SettingsKeys.EXERCISE)
    // Session-only engine picks (see toAppSettings): never persist,
    // and clear legacy values so original defaults return on launch.
    remove(SettingsKeys.BACKEND)
    remove(SettingsKeys.ACCEL)
    remove(SettingsKeys.TRAINING_STYLE)
    remove(SettingsKeys.ANALYSIS_QUALITY)
    // Only persist height once explicitly set, so a body-scan profile height
    // is not frozen over by the "178" default. When it is not set (or not
    // a plausible number), remove any stored value: toAppSettings treats
    // key presence as "explicitly set", so leaving a stale key behind
    // would resurrect an old height as if the user had just entered it.
    val height = settings.heightText.toDoubleOrNull()
    if (settings.heightPersisted && height != null && height.isFinite() &&
        height > 0.0
    ) {
        this[SettingsKeys.HEIGHT_TEXT] = settings.heightText
    } else {
        remove(SettingsKeys.HEIGHT_TEXT)
    }
    remove(SettingsKeys.OVERRIDES_TEXT)
    this[SettingsKeys.ONBOARDING_COMPLETED] = settings.onboardingCompleted
    // Nullable onboarding picks: absent key = not picked yet.
    if (settings.goal != null) this[SettingsKeys.GOAL] = settings.goal.name
    else remove(SettingsKeys.GOAL)
    if (settings.experience != null) {
        this[SettingsKeys.EXPERIENCE] = settings.experience.name
    } else remove(SettingsKeys.EXPERIENCE)
    if (settings.equipment != null) {
        this[SettingsKeys.EQUIPMENT] = settings.equipment.name
    } else remove(SettingsKeys.EQUIPMENT)
    this[SettingsKeys.UNITS] = settings.units.name
    if (settings.onboardingRoutineId != null) {
        this[SettingsKeys.ONBOARDING_ROUTINE_ID] = settings.onboardingRoutineId
    } else remove(SettingsKeys.ONBOARDING_ROUTINE_ID)
    if (settings.onboardingRoutineName != null) {
        this[SettingsKeys.ONBOARDING_ROUTINE_NAME] = settings.onboardingRoutineName
    } else remove(SettingsKeys.ONBOARDING_ROUTINE_NAME)
    val bodyweight = settings.bodyweightKg?.takeIf { it.isFinite() && it > 0.0 }
    if (bodyweight != null) this[SettingsKeys.BODYWEIGHT_KG] = bodyweight
    else remove(SettingsKeys.BODYWEIGHT_KG)
    this[SettingsKeys.REMINDER_ENABLED] = settings.reminderEnabled.toString()
    this[SettingsKeys.REMINDER_DAYS] = encodeReminderDays(settings.reminderDays)
    this[SettingsKeys.REMINDER_HOUR] = settings.reminderHour.coerceIn(0, 23).toString()
    this[SettingsKeys.REMINDER_MINUTE] = settings.reminderMinute.coerceIn(0, 59).toString()
    this[SettingsKeys.DELOAD_ACTIVE] = settings.deloadActive.toString()
    val deloadUntil = settings.deloadUntilMillis
    if (deloadUntil != null && deloadUntil > 0L) {
        this[SettingsKeys.DELOAD_UNTIL_MILLIS] = deloadUntil.toString()
    } else {
        // No running deload: remove the key so "absent" stays the one
        // representation of none (mirrors the height handling above).
        this.remove(SettingsKeys.DELOAD_UNTIL_MILLIS)
    }
}

private val Context.settingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "gymcoach_settings")

/**
 * Coach-chat backend credentials. Separate file on purpose: the backup
 * whitelist includes only gymcoach_settings, so this store (and the
 * API key in it) stays on-device. Do not add it to backup_rules.xml /
 * data_extraction_rules.xml.
 */
private val Context.coachBackendDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "gymcoach_coach_backend")

private object CoachBackendKeys {
    val BASE_URL = stringPreferencesKey("coach_backend_base_url")
    val API_KEY = stringPreferencesKey("coach_backend_api_key")
    /** Anonymous stable id sent as X-User-Id; not tied to any account. */
    val USER_ID = stringPreferencesKey("coach_backend_user_id")
}

internal fun Preferences.toCoachBackendConfig(): CoachBackendConfig = CoachBackendConfig(
    baseUrl = this[CoachBackendKeys.BASE_URL] ?: "",
    apiKey = this[CoachBackendKeys.API_KEY] ?: ""
)

internal fun MutablePreferences.applyCoachBackendConfig(config: CoachBackendConfig) {
    val url = config.baseUrl.trim()
    val key = config.apiKey.trim()
    if (url.isEmpty()) remove(CoachBackendKeys.BASE_URL)
    else this[CoachBackendKeys.BASE_URL] = url
    if (key.isEmpty()) remove(CoachBackendKeys.API_KEY)
    else this[CoachBackendKeys.API_KEY] = key
}

class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    // Required (no fallback to the settings store): the API key must
    // never land in the backed-up/exported settings file by accident.
    private val coachBackendStore: DataStore<Preferences>
) {

    constructor(context: Context) : this(
        context.applicationContext.settingsDataStore,
        context.applicationContext.coachBackendDataStore
    )

    /** Coach-chat backend config; empty until the user sets it up. */
    val coachBackendConfig: Flow<CoachBackendConfig> =
        coachBackendStore.data.map { it.toCoachBackendConfig() }

    suspend fun setCoachBackendConfig(baseUrl: String, apiKey: String) {
        coachBackendStore.edit { prefs ->
            prefs.applyCoachBackendConfig(CoachBackendConfig(baseUrl, apiKey))
        }
    }

    /**
     * Stable anonymous id for the backend's X-User-Id header (scopes
     * sessions/rate limits server-side). Generated once, stored beside
     * the key, contains no personal data.
     */
    suspend fun coachUserId(): String {
        val store = coachBackendStore
        var id: String? = null
        store.edit { prefs ->
            id = prefs[CoachBackendKeys.USER_ID]?.takeIf { it.isNotBlank() }
                ?: java.util.UUID.randomUUID().toString().also {
                    prefs[CoachBackendKeys.USER_ID] = it
                }
        }
        return id ?: java.util.UUID.randomUUID().toString()
    }

    val settings: Flow<AppSettings> = dataStore.data.map { it.toAppSettings() }

    /** First-launch gate: false until onboarding is finished or skipped. */
    val onboardingCompleted: Flow<Boolean> =
        dataStore.data.map { it[SettingsKeys.ONBOARDING_COMPLETED] ?: false }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            prefs.applySettings(transform(prefs.toAppSettings()))
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) =
        update { it.copy(onboardingCompleted = completed) }

    suspend fun setUnits(units: UnitSystem) = update { it.copy(units = units) }

    /**
     * Persists the onboarding picks and marks onboarding completed in one
     * write. Null picks leave any previously stored value untouched, so a
     * skip after partial answers keeps what was already chosen; [heightCm]
     * when non-null also becomes the explicit (persisted) profile height.
     */
    suspend fun completeOnboarding(
        goal: TrainingGoal?,
        experience: ExperienceLevel?,
        equipment: EquipmentAccess?,
        units: UnitSystem,
        routineId: String?,
        routineName: String?,
        bodyweightKg: Double?,
        heightCm: Int?
    ) = update { current ->
        current.copy(
            onboardingCompleted = true,
            goal = goal ?: current.goal,
            experience = experience ?: current.experience,
            equipment = equipment ?: current.equipment,
            units = units,
            onboardingRoutineId = routineId ?: current.onboardingRoutineId,
            onboardingRoutineName = routineName ?: current.onboardingRoutineName,
            bodyweightKg = bodyweightKg?.takeIf { it.isFinite() && it > 0.0 }
                ?: current.bodyweightKg,
            heightText = heightCm?.toString() ?: current.heightText,
            heightPersisted = heightCm != null || current.heightPersisted
        )
    }
}
