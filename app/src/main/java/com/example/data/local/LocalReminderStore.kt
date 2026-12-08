package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.lexSnapPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lexsnap_reminder_prefs"
)

data class LocalReminderSettings(
    val enabled: Boolean = false,
    val hour: Int = 20,
    val minute: Int = 0,
    val dailyGoal: Int = 10,
    val cachedDueCount: Int = 0
)

class LocalReminderStore(private val context: Context) {
    private object Keys {
        val ENABLED = booleanPreferencesKey("reminder_enabled")
        val HOUR = intPreferencesKey("reminder_hour")
        val MINUTE = intPreferencesKey("reminder_minute")
        val DAILY_GOAL = intPreferencesKey("daily_goal")
        val CACHED_DUE_COUNT = intPreferencesKey("cached_due_count")
    }

    val settingsFlow: Flow<LocalReminderSettings> = context.lexSnapPrefsDataStore.data.map { prefs ->
        LocalReminderSettings(
            enabled = prefs[Keys.ENABLED] ?: false,
            hour = prefs[Keys.HOUR] ?: 20,
            minute = prefs[Keys.MINUTE] ?: 0,
            dailyGoal = prefs[Keys.DAILY_GOAL] ?: 10,
            cachedDueCount = prefs[Keys.CACHED_DUE_COUNT] ?: 0
        )
    }

    suspend fun getSnapshot(): LocalReminderSettings = settingsFlow.first()

    suspend fun saveReminder(enabled: Boolean, hour: Int, minute: Int, dailyGoal: Int) {
        context.lexSnapPrefsDataStore.edit { prefs ->
            prefs[Keys.ENABLED] = enabled
            prefs[Keys.HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.MINUTE] = minute.coerceIn(0, 59)
            prefs[Keys.DAILY_GOAL] = dailyGoal.coerceIn(1, 200)
        }
    }

    suspend fun updateCachedDueCount(dueCount: Int) {
        context.lexSnapPrefsDataStore.edit { prefs ->
            prefs[Keys.CACHED_DUE_COUNT] = dueCount.coerceAtLeast(0)
        }
    }
}
