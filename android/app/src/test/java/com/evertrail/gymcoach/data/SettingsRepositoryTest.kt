package com.evertrail.gymcoach.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.evertrail.gymcoach.pose.AccelMode
import com.evertrail.gymcoach.pose.BackendKind
import com.evertrail.gymcoach.trainer.AnalysisQuality
import com.evertrail.gymcoach.trainer.TrainingStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    @Test
    fun defaultsMatchPreviousInMemoryState() {
        val settings = preferencesOf().toAppSettings()
        assertEquals(AppSettings(), settings)
        assertEquals("auto", settings.exercise)
        assertEquals(BackendKind.MEDIAPIPE_FULL, settings.backend)
        assertEquals(AccelMode.CPU, settings.accel)
        assertEquals(TrainingStyle.BALANCED, settings.trainingStyle)
        assertEquals(AnalysisQuality.BALANCED, settings.analysisQuality)
        assertEquals("178", settings.heightText)
        assertFalse(settings.heightPersisted)
    }

    @Test
    fun unknownEnumNamesFallBackToDefaults() {
        assertEquals(BackendKind.MEDIAPIPE_FULL, backendKindOrDefault("NOPE"))
        assertEquals(BackendKind.MEDIAPIPE_FULL, backendKindOrDefault(null))
        assertEquals(AccelMode.CPU, accelModeOrDefault("quantum"))
        assertEquals(TrainingStyle.BALANCED, trainingStyleOrDefault(""))
        assertEquals(AnalysisQuality.BALANCED, analysisQualityOrDefault(null))
    }

    @Test
    fun roundTripPreservesSettings() {
        val original = AppSettings(
            exercise = "squat",
            backend = BackendKind.RTMPOSE_S,
            accel = AccelMode.GPU,
            trainingStyle = TrainingStyle.EXPLOSIVE,
            analysisQuality = AnalysisQuality.HIGH,
            heightText = "182",
            heightPersisted = true,
            overridesText = """{"curl":{}}"""
        )
        val prefs = mutablePreferencesOf()
        prefs.applySettings(original)
        // Exercise + Engine Lab picks are session-only (original app
        // reset them every launch); height round-trips, the rest come
        // back as original defaults (auto/MediaPipe/CPU/Balanced).
        assertEquals(
            AppSettings(heightText = "182", heightPersisted = true),
            prefs.toAppSettings()
        )
    }

    @Test
    fun legacyStoredExerciseIsIgnoredSoAutoDetectReturns() {
        // Regression: Batch 0 persisted the exercise pick, so one
        // library/workout form check (which sets a specific preset)
        // disabled auto-detection on every later launch.
        val prefs = mutablePreferencesOf()
        prefs[stringPreferencesKey("exercise")] = "squat"
        assertEquals("auto", prefs.toAppSettings().exercise)
        prefs.applySettings(AppSettings(exercise = "curl"))
        assertFalse(prefs.contains(stringPreferencesKey("exercise")))
        assertEquals("auto", prefs.toAppSettings().exercise)
    }

    @Test
    fun legacyStoredEnginePicksAreIgnoredSoDefaultsReturn() {
        // Regression: Batch 0 persisted Engine Lab picks, so one
        // experiment (RTMPose/GPU/480p Fast/overrides) degraded every
        // later pose track and could make auto-ID fail forever.
        val prefs = mutablePreferencesOf()
        prefs[stringPreferencesKey("backend")] = "RTMPOSE_S"
        prefs[stringPreferencesKey("accel")] = "GPU"
        prefs[stringPreferencesKey("training_style")] = "EXPLOSIVE"
        prefs[stringPreferencesKey("analysis_quality")] = "FAST"
        prefs[stringPreferencesKey("overrides_text")] = "{\"curl\":{}}"
        val settings = prefs.toAppSettings()
        assertEquals(BackendKind.MEDIAPIPE_FULL, settings.backend)
        assertEquals(AccelMode.CPU, settings.accel)
        assertEquals(TrainingStyle.BALANCED, settings.trainingStyle)
        assertEquals(AnalysisQuality.BALANCED, settings.analysisQuality)
        assertEquals("", settings.overridesText)
        prefs.applySettings(AppSettings(backend = BackendKind.RTMPOSE_S))
        for (key in listOf(
            "backend", "accel", "training_style", "analysis_quality", "overrides_text"
        )) {
            assertFalse(prefs.contains(stringPreferencesKey(key)))
        }
    }

    @Test
    fun heightNotPersistedUntilExplicitlySet() {
        val prefs = mutablePreferencesOf()
        prefs.applySettings(AppSettings(heightText = "190", heightPersisted = false))
        assertFalse(prefs.contains(stringPreferencesKey("height_text")))
        // Reading back therefore reports the default, not the un-persisted value.
        assertEquals("178", prefs.toAppSettings().heightText)

        prefs.applySettings(AppSettings(heightText = "190", heightPersisted = true))
        assertTrue(prefs.toAppSettings().heightPersisted)
        assertEquals("190", prefs.toAppSettings().heightText)
    }
}
