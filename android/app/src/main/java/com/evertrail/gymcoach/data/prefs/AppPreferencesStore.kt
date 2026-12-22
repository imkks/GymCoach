package com.evertrail.gymcoach.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.evertrail.gymcoach.core.modules.ModuleConfig
import com.evertrail.gymcoach.core.units.AppThemeMode
import com.evertrail.gymcoach.core.units.LengthUnit
import com.evertrail.gymcoach.core.units.WeightUnit
import com.evertrail.gymcoach.domain.planning.TrainingSchedule
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.tracker.ActiveRestTimer
import com.evertrail.gymcoach.tracker.CloudflareMediaConfig
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.LlmProviderConfig
import com.evertrail.gymcoach.tracker.RestAlarmMode
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.gymCoachDataStore: DataStore<Preferences> by preferencesDataStore(name = "gymcoach_prefs")

data class AppPreferences(
    val activePlaceId: String = GymPlace.COMMERCIAL_DEFAULT.id,
    val bodyweightKg: Double = 75.0,
    val restAlarmMode: RestAlarmMode = RestAlarmMode.LOUD,
    val activeRestTimer: ActiveRestTimer? = null,
    val mediaConfig: CloudflareMediaConfig = CloudflareMediaConfig(),
    val llmConfig: LlmProviderConfig = LlmProviderConfig(),
    val modules: ModuleConfig = ModuleConfig(),
    val weightUnit: WeightUnit = WeightUnit.KG,
    val lengthUnit: LengthUnit = LengthUnit.CM,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val backendKind: BackendKind = BackendKind.MEDIAPIPE_FULL,
    val accelMode: AccelMode = AccelMode.CPU,
    val trainingStyle: TrainingStyle = TrainingStyle.BALANCED,
    val analysisQuality: AnalysisQuality = AnalysisQuality.BALANCED,
    val overridesText: String = "",
    val heightText: String = "178",
    val legacyMigratedV1: Boolean = false,
    val trainingSchedule: TrainingSchedule = TrainingSchedule()
)

class AppPreferencesStore(private val context: Context) {

    private object Keys {
        val ACTIVE_PLACE_ID = stringPreferencesKey("active_place_id")
        val BODYWEIGHT_KG = doublePreferencesKey("bodyweight_kg")
        val REST_ALARM_MODE = stringPreferencesKey("rest_alarm_mode")
        val ACTIVE_REST_TIMER = stringPreferencesKey("active_rest_timer_json")
        val MEDIA_CONFIG = stringPreferencesKey("media_config_json")
        val LLM_CONFIG = stringPreferencesKey("llm_config_json")
        val MODULES = stringPreferencesKey("modules_json")
        val WEIGHT_UNIT = stringPreferencesKey("weight_unit")
        val LENGTH_UNIT = stringPreferencesKey("length_unit")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BACKEND_KIND = stringPreferencesKey("backend_kind")
        val ACCEL_MODE = stringPreferencesKey("accel_mode")
        val TRAINING_STYLE = stringPreferencesKey("training_style")
        val ANALYSIS_QUALITY = stringPreferencesKey("analysis_quality")
        val OVERRIDES_TEXT = stringPreferencesKey("overrides_text")
        val HEIGHT_TEXT = stringPreferencesKey("height_text")
        val LEGACY_MIGRATED_V1 = booleanPreferencesKey("legacy_migrated_v1")
        val TRAINING_SCHEDULE = stringPreferencesKey("training_schedule_json")
    }

    val preferencesFlow: Flow<AppPreferences> = context.gymCoachDataStore.data.map { p ->
        val restTimer = p[Keys.ACTIVE_REST_TIMER]?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { ActiveRestTimer.fromJson(JSONObject(raw)) }.getOrNull()
        }
        val mediaCfg = p[Keys.MEDIA_CONFIG]?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { CloudflareMediaConfig.fromJson(JSONObject(raw)) }.getOrNull()
        } ?: CloudflareMediaConfig()
        val llmCfg = p[Keys.LLM_CONFIG]?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { LlmProviderConfig.fromJson(JSONObject(raw)) }.getOrNull()
        } ?: LlmProviderConfig()
        val modules = p[Keys.MODULES]?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { ModuleConfig.fromJson(JSONObject(raw)) }.getOrNull()
        } ?: ModuleConfig()
        val schedule = p[Keys.TRAINING_SCHEDULE]?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { TrainingSchedule.fromJson(JSONObject(raw)) }.getOrNull()
        } ?: TrainingSchedule()

        AppPreferences(
            activePlaceId = p[Keys.ACTIVE_PLACE_ID] ?: GymPlace.COMMERCIAL_DEFAULT.id,
            bodyweightKg = p[Keys.BODYWEIGHT_KG] ?: 75.0,
            restAlarmMode = RestAlarmMode.fromName(p[Keys.REST_ALARM_MODE]),
            activeRestTimer = restTimer,
            mediaConfig = mediaCfg,
            llmConfig = llmCfg,
            modules = modules,
            weightUnit = WeightUnit.fromName(p[Keys.WEIGHT_UNIT]),
            lengthUnit = LengthUnit.fromName(p[Keys.LENGTH_UNIT]),
            themeMode = AppThemeMode.fromName(p[Keys.THEME_MODE]),
            backendKind = enumOrDefault(p[Keys.BACKEND_KIND], BackendKind.MEDIAPIPE_FULL),
            accelMode = enumOrDefault(p[Keys.ACCEL_MODE], AccelMode.CPU),
            trainingStyle = enumOrDefault(p[Keys.TRAINING_STYLE], TrainingStyle.BALANCED),
            analysisQuality = enumOrDefault(p[Keys.ANALYSIS_QUALITY], AnalysisQuality.BALANCED),
            overridesText = p[Keys.OVERRIDES_TEXT] ?: "",
            heightText = p[Keys.HEIGHT_TEXT] ?: "178",
            legacyMigratedV1 = p[Keys.LEGACY_MIGRATED_V1] ?: false,
            trainingSchedule = schedule
        )
    }

    suspend fun isLegacyMigrated(): Boolean =
        context.gymCoachDataStore.data.first()[Keys.LEGACY_MIGRATED_V1] ?: false

    suspend fun markLegacyMigrated() {
        context.gymCoachDataStore.edit { it[Keys.LEGACY_MIGRATED_V1] = true }
    }

    suspend fun setActivePlaceId(id: String) {
        context.gymCoachDataStore.edit { it[Keys.ACTIVE_PLACE_ID] = id }
    }

    suspend fun setBodyweightKg(kg: Double) {
        context.gymCoachDataStore.edit { it[Keys.BODYWEIGHT_KG] = kg }
    }

    suspend fun setRestAlarmMode(mode: RestAlarmMode) {
        context.gymCoachDataStore.edit { it[Keys.REST_ALARM_MODE] = mode.name }
    }

    suspend fun setActiveRestTimer(timer: ActiveRestTimer?) {
        context.gymCoachDataStore.edit {
            if (timer == null) it.remove(Keys.ACTIVE_REST_TIMER)
            else it[Keys.ACTIVE_REST_TIMER] = timer.toJson().toString()
        }
    }

    suspend fun setMediaConfig(config: CloudflareMediaConfig) {
        context.gymCoachDataStore.edit { it[Keys.MEDIA_CONFIG] = config.toJson().toString() }
    }

    suspend fun setLlmConfig(config: LlmProviderConfig) {
        context.gymCoachDataStore.edit { it[Keys.LLM_CONFIG] = config.toJson().toString() }
    }

    suspend fun setModules(config: ModuleConfig) {
        context.gymCoachDataStore.edit { it[Keys.MODULES] = config.toJson().toString() }
    }

    suspend fun setWeightUnit(unit: WeightUnit) {
        context.gymCoachDataStore.edit { it[Keys.WEIGHT_UNIT] = unit.name }
    }

    suspend fun setLengthUnit(unit: LengthUnit) {
        context.gymCoachDataStore.edit { it[Keys.LENGTH_UNIT] = unit.name }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.gymCoachDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setBackendKind(kind: BackendKind) {
        context.gymCoachDataStore.edit { it[Keys.BACKEND_KIND] = kind.name }
    }

    suspend fun setAccelMode(mode: AccelMode) {
        context.gymCoachDataStore.edit { it[Keys.ACCEL_MODE] = mode.name }
    }

    suspend fun setTrainingStyle(style: TrainingStyle) {
        context.gymCoachDataStore.edit { it[Keys.TRAINING_STYLE] = style.name }
    }

    suspend fun setAnalysisQuality(quality: AnalysisQuality) {
        context.gymCoachDataStore.edit { it[Keys.ANALYSIS_QUALITY] = quality.name }
    }

    suspend fun setOverridesText(text: String) {
        context.gymCoachDataStore.edit { it[Keys.OVERRIDES_TEXT] = text }
    }

    suspend fun setHeightText(text: String) {
        context.gymCoachDataStore.edit { it[Keys.HEIGHT_TEXT] = text }
    }

    suspend fun setTrainingSchedule(schedule: TrainingSchedule) {
        context.gymCoachDataStore.edit { it[Keys.TRAINING_SCHEDULE] = schedule.toJson().toString() }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        if (raw.isNullOrBlank()) fallback
        else enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback
}
