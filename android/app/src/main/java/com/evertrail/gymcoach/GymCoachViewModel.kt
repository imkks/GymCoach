package com.evertrail.gymcoach

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.evertrail.gymcoach.data.AppSettings
import com.evertrail.gymcoach.data.SettingsRepository
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Batch 0: owns app/engine settings (persisted via [SettingsRepository]) so
 * MainActivity is a thinner nav host. Screen-local state (analysis runs,
 * recent sets) stays in Compose for now and moves here in later batches.
 */
class GymCoachViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    /** Height from a saved body scan, used until the user sets one explicitly. */
    private var profileHeightText: String? = null

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { stored ->
                // Exercise + Engine Lab picks are session-only (original
                // app: in-memory, reset to auto/MediaPipe/CPU/Balanced
                // every launch); a stored-settings emission must not
                // reset picks the user made this session.
                val session = _settings.value
                val merged = stored.copy(
                    exercise = session.exercise,
                    backend = session.backend,
                    accel = session.accel,
                    trainingStyle = session.trainingStyle,
                    analysisQuality = session.analysisQuality,
                    overridesText = session.overridesText
                )
                _settings.value = if (!stored.heightPersisted && profileHeightText != null) {
                    merged.copy(heightText = profileHeightText!!)
                } else {
                    merged
                }
            }
        }
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        _settings.update(transform)
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    /** Session-only: in-memory, never persisted (auto-detect on launch). */
    fun setExercise(exercise: String) {
        _settings.update { it.copy(exercise = exercise) }
    }
    // Engine Lab picks: session-only, never persisted (see init).
    fun setBackend(backend: BackendKind) {
        _settings.update { it.copy(backend = backend) }
    }
    fun setAccel(accel: AccelMode) {
        _settings.update { it.copy(accel = accel) }
    }
    fun setTrainingStyle(style: TrainingStyle) {
        _settings.update { it.copy(trainingStyle = style) }
    }
    fun setAnalysisQuality(quality: AnalysisQuality) {
        _settings.update { it.copy(analysisQuality = quality) }
    }
    fun setOverridesText(text: String) {
        _settings.update { it.copy(overridesText = text) }
    }

    fun setHeightText(text: String) =
        update { it.copy(heightText = text, heightPersisted = true) }

    /** Seed height from the saved body profile without persisting it as a user choice. */
    fun applyProfileHeight(heightCm: Double) {
        profileHeightText = heightCm.toInt().toString()
        _settings.update { current ->
            if (current.heightPersisted) current
            else current.copy(heightText = profileHeightText!!)
        }
    }
}
