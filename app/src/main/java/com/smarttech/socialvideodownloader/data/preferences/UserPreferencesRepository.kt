package com.smarttech.socialvideodownloader.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "svd_user_preferences"
)

enum class AppLanguage(val tag: String) {
    SYSTEM("system"),
    ENGLISH("en"),
    ARABIC("ar");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag == tag } ?: SYSTEM
    }
}

enum class AppThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

data class UserPreferences(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val maxConcurrentDownloads: Int = DEFAULT_MAX_CONCURRENT,
    val libraryGridMode: Boolean = true
) {
    companion object {
        const val DEFAULT_MAX_CONCURRENT = 1
        const val MIN_CONCURRENT = 1
        const val MAX_CONCURRENT = 3
    }
}

class UserPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.userPreferencesDataStore

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val rawMax = prefs[KEY_MAX_CONCURRENT] ?: UserPreferences.DEFAULT_MAX_CONCURRENT
        val rawGrid = prefs[KEY_LIBRARY_GRID_MODE] ?: "grid"
        UserPreferences(
            language = AppLanguage.fromTag(prefs[KEY_LANGUAGE]),
            themeMode = AppThemeMode.fromKey(prefs[KEY_THEME_MODE]),
            maxConcurrentDownloads = rawMax.coerceIn(
                UserPreferences.MIN_CONCURRENT,
                UserPreferences.MAX_CONCURRENT
            ),
            libraryGridMode = rawGrid != "list"
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { prefs -> prefs[KEY_LANGUAGE] = language.tag }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { prefs -> prefs[KEY_THEME_MODE] = mode.key }
    }

    suspend fun setMaxConcurrentDownloads(limit: Int) {
        val clamped = limit.coerceIn(UserPreferences.MIN_CONCURRENT, UserPreferences.MAX_CONCURRENT)
        dataStore.edit { prefs -> prefs[KEY_MAX_CONCURRENT] = clamped }
    }

    suspend fun setLibraryGridMode(isGrid: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_LIBRARY_GRID_MODE] = if (isGrid) "grid" else "list" }
    }

    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")
        private val KEY_MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        private val KEY_LIBRARY_GRID_MODE = stringPreferencesKey("library_view_mode")
    }
}
