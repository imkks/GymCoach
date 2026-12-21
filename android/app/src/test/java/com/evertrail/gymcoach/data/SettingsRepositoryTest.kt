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
        assertEquals(original, prefs.toAppSettings())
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
