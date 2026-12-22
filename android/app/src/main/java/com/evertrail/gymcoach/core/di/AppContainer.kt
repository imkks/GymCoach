package com.evertrail.gymcoach.core.di

import android.content.Context
import com.evertrail.gymcoach.data.db.GymCoachDatabase
import com.evertrail.gymcoach.data.prefs.AppPreferencesStore
import com.evertrail.gymcoach.data.prefs.SecureKeyStore
import com.evertrail.gymcoach.data.repo.GymCoachRepository

/**
 * Lightweight dependency container initialized once in GymCoachApplication.
 * Keeps DI explicit and zero-reflection while cleanly separating data, domain, and UI layers.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: GymCoachDatabase by lazy { GymCoachDatabase.getInstance(appContext) }
    val preferences: AppPreferencesStore by lazy { AppPreferencesStore(appContext) }
    val secureKeys: SecureKeyStore by lazy { SecureKeyStore(appContext) }
    val repository: GymCoachRepository by lazy {
        GymCoachRepository(
            context = appContext,
            database = database,
            preferences = preferences
        )
    }
}
