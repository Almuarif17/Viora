package com.snapvault.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.snapvault.app.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "snapvault_settings")

data class Settings(
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val theme: String = "Midnight",
    val downloadThreads: Int = 4,
    val wifiOnly: Boolean = false,
    val bubbleEnabled: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val lastUpdateCheckAt: Long = 0L,
    val dismissedUpdateVersion: String? = null,
    val lastKnownUpdateVersion: String? = null
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val THREADS = intPreferencesKey("download_threads")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val BUBBLE = booleanPreferencesKey("bubble_enabled")
        val AUTO_CHECK = booleanPreferencesKey("auto_check_updates")
        val LAST_CHECK = longPreferencesKey("last_update_check_at")
        val DISMISSED = stringPreferencesKey("dismissed_update_version")
        val LAST_KNOWN = stringPreferencesKey("last_known_update_version")
    }

    val settings: Flow<Settings> = context.settingsDataStore.data.map { prefs ->
        Settings(
            // Builds up to 1.0.6 could save their "yourname/snapvault" placeholder.
            githubRepo = prefs[Keys.GITHUB_REPO]?.takeUnless { it == "yourname/snapvault" } ?: BuildConfig.GITHUB_REPO,
            theme = prefs[Keys.THEME] ?: "Midnight",
            downloadThreads = prefs[Keys.THREADS] ?: 4,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            bubbleEnabled = prefs[Keys.BUBBLE] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK] ?: true,
            lastUpdateCheckAt = prefs[Keys.LAST_CHECK] ?: 0L,
            dismissedUpdateVersion = prefs[Keys.DISMISSED],
            lastKnownUpdateVersion = prefs[Keys.LAST_KNOWN]
        )
    }

    suspend fun setTheme(theme: String) {
        if (theme in listOf("Midnight", "Violet", "Daylight")) context.settingsDataStore.edit { it[Keys.THEME] = theme }
    }

    suspend fun setGithubRepo(repo: String) {
        context.settingsDataStore.edit { it[Keys.GITHUB_REPO] = repo.trim() }
    }

    suspend fun setThreads(count: Int) {
        context.settingsDataStore.edit { it[Keys.THREADS] = count.coerceIn(1, 8) }
    }

    suspend fun setWifiOnly(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = value }
    }

    suspend fun setBubbleEnabled(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.BUBBLE] = value }
    }

    suspend fun setAutoCheckUpdates(value: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_CHECK] = value }
    }

    suspend fun setLastCheck(at: Long) {
        context.settingsDataStore.edit { it[Keys.LAST_CHECK] = at }
    }

    suspend fun setDismissed(version: String?) {
        context.settingsDataStore.edit { if (version == null) it.remove(Keys.DISMISSED) else it[Keys.DISMISSED] = version }
    }

    suspend fun setLastKnown(version: String?) {
        context.settingsDataStore.edit { if (version == null) it.remove(Keys.LAST_KNOWN) else it[Keys.LAST_KNOWN] = version }
    }
}
