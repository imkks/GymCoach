package com.evertrail.gymcoach.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.preferencesOf
import com.evertrail.gymcoach.data.transfer.ExportImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachBackendSettingsTest {

    @Test
    fun configRoundTripsAndClears() {
        val prefs = mutablePreferencesOf()
        assertEquals(CoachBackendConfig(), prefs.toCoachBackendConfig())
        prefs.applyCoachBackendConfig(
            CoachBackendConfig(" https://chat.example.com ", " llm_test ")
        )
        assertEquals(
            CoachBackendConfig("https://chat.example.com", "llm_test"),
            prefs.toCoachBackendConfig()
        )
        assertTrue(prefs.toCoachBackendConfig().isConfigured)
        prefs.applyCoachBackendConfig(CoachBackendConfig())
        assertEquals(CoachBackendConfig(), prefs.toCoachBackendConfig())
        assertFalse(prefs.toCoachBackendConfig().isConfigured)
    }

    @Test
    fun configToStringRedactsKey() {
        val text = CoachBackendConfig("https://chat.example.com", "llm_secret")
            .toString()
        assertFalse(text.contains("llm_secret"))
        assertTrue(text.contains("<redacted>"))
    }

    @Test
    fun backendKeyNeverInExportedSettings() {
        // The key lives outside AppSettings (separate on-device store),
        // so the export settings map structurally cannot contain it.
        // Guard the invariant: no key/url-ish entries, ever.
        val map = ExportImport.settingsToMap(AppSettings(onboardingCompleted = true))
        for (key in map.keys) {
            assertFalse(
                "exported settings must not carry backend credentials: $key",
                key.contains("api", ignoreCase = true) ||
                    key.contains("key", ignoreCase = true) ||
                    key.contains("backend", ignoreCase = true) ||
                    key.contains("url", ignoreCase = true)
            )
        }
        // And importing a bundle cannot clear or set it: applySettingsMap
        // only touches AppSettings fields.
        val restored = ExportImport.applySettingsMap(AppSettings(), map)
        assertEquals(map, ExportImport.settingsToMap(restored))
        assertEquals(
            CoachBackendConfig(),
            preferencesOf().toCoachBackendConfig()
        )
    }
}
