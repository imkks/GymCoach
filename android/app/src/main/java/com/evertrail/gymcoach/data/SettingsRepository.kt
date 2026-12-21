package com.evertrail.gymcoach.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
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
 */
data class AppSettings(
    val exercise: String = "auto",
    val backend: BackendKind = BackendKind.MEDIAPIPE_FULL,
    val accel: AccelMode = AccelMode.CPU,
    val trainingStyle: TrainingStyle = TrainingStyle.BALANCED,
    val analysisQuality: AnalysisQuality = AnalysisQuality.BALANCED,
    val heightText: String = "178",
    /** True once the user has explicitly set a height (vs. profile/default). */
    val heightPersisted: Boolean = false,
    val overridesText: String = ""
)

internal fun backendKindOrDefault(name: String?): BackendKind =
    BackendKind.entries.firstOrNull { it.name == name } ?: BackendKind.MEDIAPIPE_FULL

internal fun accelModeOrDefault(name: String?): AccelMode =
    AccelMode.entries.firstOrNull { it.name == name } ?: AccelMode.CPU

internal fun trainingStyleOrDefault(name: String?): TrainingStyle =
    TrainingStyle.entries.firstOrNull { it.name == name } ?: TrainingStyle.BALANCED

internal fun analysisQualityOrDefault(name: String?): AnalysisQuality =
    AnalysisQuality.entries.firstOrNull { it.name == name } ?: AnalysisQuality.BALANCED

private object SettingsKeys {
    val EXERCISE = stringPreferencesKey("exercise")
    val BACKEND = stringPreferencesKey("backend")
    val ACCEL = stringPreferencesKey("accel")
    val TRAINING_STYLE = stringPreferencesKey("training_style")
    val ANALYSIS_QUALITY = stringPreferencesKey("analysis_quality")
    val HEIGHT_TEXT = stringPreferencesKey("height_text")
    val OVERRIDES_TEXT = stringPreferencesKey("overrides_text")
}

internal fun Preferences.toAppSettings(): AppSettings {
    val defaults = AppSettings()
    return AppSettings(
        exercise = this[SettingsKeys.EXERCISE] ?: defaults.exercise,
        backend = backendKindOrDefault(this[SettingsKeys.BACKEND]),
        accel = accelModeOrDefault(this[SettingsKeys.ACCEL]),
        trainingStyle = trainingStyleOrDefault(this[SettingsKeys.TRAINING_STYLE]),
        analysisQuality = analysisQualityOrDefault(this[SettingsKeys.ANALYSIS_QUALITY]),
        heightText = this[SettingsKeys.HEIGHT_TEXT] ?: defaults.heightText,
        heightPersisted = this.contains(SettingsKeys.HEIGHT_TEXT),
        overridesText = this[SettingsKeys.OVERRIDES_TEXT] ?: defaults.overridesText
    )
}

internal fun MutablePreferences.applySettings(settings: AppSettings) {
    this[SettingsKeys.EXERCISE] = settings.exercise
    this[SettingsKeys.BACKEND] = settings.backend.name
    this[SettingsKeys.ACCEL] = settings.accel.name
    this[SettingsKeys.TRAINING_STYLE] = settings.trainingStyle.name
    this[SettingsKeys.ANALYSIS_QUALITY] = settings.analysisQuality.name
    // Only persist height once explicitly set, so a body-scan profile height
    // is not frozen over by the "178" default.
    if (settings.heightPersisted) {
        this[SettingsKeys.HEIGHT_TEXT] = settings.heightText
    }
    this[SettingsKeys.OVERRIDES_TEXT] = settings.overridesText
}

private val Context.settingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "gymcoach_settings")

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val settings: Flow<AppSettings> = dataStore.data.map { it.toAppSettings() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            prefs.applySettings(transform(prefs.toAppSettings()))
        }
    }
}
