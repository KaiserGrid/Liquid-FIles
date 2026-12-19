package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.liquidFilesDataStore by preferencesDataStore(name = "liquid_files_settings")

enum class AppThemeMode {
    LIGHT, DARK, SYSTEM
}

enum class BrowserLayoutMode {
    COMPACT_LIST, SMALL_GRID
}

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("app_theme_mode")
    private val layoutKey = stringPreferencesKey("browser_layout_mode")
    private val storagePromptDismissedKey = booleanPreferencesKey("storage_prompt_dismissed")
    private val wirelessSaveTreeUriKey = stringPreferencesKey("wireless_save_tree_uri")
    private val wirelessSaveTreeLabelKey = stringPreferencesKey("wireless_save_tree_label")
    private val driveClientIdKey = stringPreferencesKey("drive_oauth_client_id")
    private val driveEmailKey = stringPreferencesKey("drive_account_email")
    private val driveDisplayNameKey = stringPreferencesKey("drive_display_name")
    private val driveLastSyncKey = longPreferencesKey("drive_last_sync_ms")
    private val appLockEnabledKey = booleanPreferencesKey("app_lock_enabled")
    private val appLockTimeoutMsKey = longPreferencesKey("app_lock_timeout_ms")
    private val indexTextContentKey = booleanPreferencesKey("index_text_content_enabled")
    private val backgroundSyncKey = booleanPreferencesKey("background_sync_enabled")

    val themeMode: Flow<AppThemeMode> = context.liquidFilesDataStore.data.map { prefs ->
        when (prefs[themeKey]) {
            AppThemeMode.LIGHT.name -> AppThemeMode.LIGHT
            AppThemeMode.DARK.name -> AppThemeMode.DARK
            else -> AppThemeMode.SYSTEM
        }
    }

    val layoutMode: Flow<BrowserLayoutMode> = context.liquidFilesDataStore.data.map { prefs ->
        when (prefs[layoutKey]) {
            BrowserLayoutMode.SMALL_GRID.name -> BrowserLayoutMode.SMALL_GRID
            else -> BrowserLayoutMode.COMPACT_LIST
        }
    }

    val storagePromptDismissed: Flow<Boolean> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[storagePromptDismissedKey] ?: false
    }

    val wirelessSaveTreeUri: Flow<String?> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[wirelessSaveTreeUriKey]?.takeIf { it.isNotBlank() }
    }

    val wirelessSaveTreeLabel: Flow<String?> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[wirelessSaveTreeLabelKey]?.takeIf { it.isNotBlank() }
    }

    val driveClientId: Flow<String> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[driveClientIdKey].orEmpty()
    }

    val driveAccountEmail: Flow<String?> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[driveEmailKey]?.takeIf { it.isNotBlank() }
    }

    val driveDisplayName: Flow<String?> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[driveDisplayNameKey]?.takeIf { it.isNotBlank() }
    }

    val driveLastSyncMs: Flow<Long> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[driveLastSyncKey] ?: 0L
    }

    val appLockEnabled: Flow<Boolean> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[appLockEnabledKey] ?: false
    }

    val appLockTimeoutMs: Flow<Long> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[appLockTimeoutMsKey] ?: 60_000L
    }

    val indexTextContentEnabled: Flow<Boolean> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[indexTextContentKey] ?: false
    }

    val backgroundSyncEnabled: Flow<Boolean> = context.liquidFilesDataStore.data.map { prefs ->
        prefs[backgroundSyncKey] ?: true
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.liquidFilesDataStore.edit { it[themeKey] = mode.name }
    }

    suspend fun setLayoutMode(mode: BrowserLayoutMode) {
        context.liquidFilesDataStore.edit { it[layoutKey] = mode.name }
    }

    suspend fun setStoragePromptDismissed(dismissed: Boolean) {
        context.liquidFilesDataStore.edit { it[storagePromptDismissedKey] = dismissed }
    }

    suspend fun setWirelessSaveFolder(uri: String?, label: String?) {
        context.liquidFilesDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(wirelessSaveTreeUriKey)
                prefs.remove(wirelessSaveTreeLabelKey)
            } else {
                prefs[wirelessSaveTreeUriKey] = uri
                prefs[wirelessSaveTreeLabelKey] = label ?: "Selected Folder"
            }
        }
    }

    suspend fun setDriveClientId(clientId: String) {
        context.liquidFilesDataStore.edit { it[driveClientIdKey] = clientId.trim() }
    }

    suspend fun setDriveAccount(email: String?, displayName: String?) {
        context.liquidFilesDataStore.edit { prefs ->
            if (email.isNullOrBlank()) {
                prefs.remove(driveEmailKey)
                prefs.remove(driveDisplayNameKey)
            } else {
                prefs[driveEmailKey] = email
                if (!displayName.isNullOrBlank()) {
                    prefs[driveDisplayNameKey] = displayName
                } else {
                    prefs.remove(driveDisplayNameKey)
                }
            }
        }
    }

    suspend fun setDriveLastSyncMs(timestamp: Long) {
        context.liquidFilesDataStore.edit { it[driveLastSyncKey] = timestamp }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.liquidFilesDataStore.edit { it[appLockEnabledKey] = enabled }
    }

    suspend fun setAppLockTimeoutMs(timeoutMs: Long) {
        context.liquidFilesDataStore.edit { it[appLockTimeoutMsKey] = timeoutMs }
    }

    suspend fun setIndexTextContentEnabled(enabled: Boolean) {
        context.liquidFilesDataStore.edit { it[indexTextContentKey] = enabled }
    }

    suspend fun setBackgroundSyncEnabled(enabled: Boolean) {
        context.liquidFilesDataStore.edit { it[backgroundSyncKey] = enabled }
    }
}
