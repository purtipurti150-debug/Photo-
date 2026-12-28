package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.builderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vijender_builder_prefs"
)

data class BuilderPreferences(
    val setupCompleted: Boolean = false,
    val themeMode: String = "dark", // dark, light, system
    val termuxHomePath: String = "/data/data/com.termux/files/home",
    val javaHomePath: String = "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk",
    val androidSdkPath: String = "/data/data/com.termux/files/home/android-sdk",
    val gradleHomePath: String = "/data/data/com.termux/files/home/.gradle",
    val localMavenRepoPath: String = "/data/data/com.termux/files/home/offline-m2",
    val sharedWorkspaceUri: String = "",
    val termuxExternalAppsStatus: String? = null,
    val minFreeSpaceMb: Int = 1536,
    val offlineModeDefault: Boolean = true,
    val lowRamModeDefault: Boolean = true,
    val maxHeapMb: Int = 1536,
    val maxWorkers: Int = 2,
    val autoCleanTempOnSuccess: Boolean = false,
    val lastKeystoreUri: String = "",
    val lastKeystoreAlias: String = "",
    val termuxEngineConfigured: Boolean = false
)

class PreferencesStore(private val context: Context) {

    private object Keys {
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TERMUX_HOME = stringPreferencesKey("termux_home")
        val JAVA_HOME = stringPreferencesKey("java_home")
        val ANDROID_SDK = stringPreferencesKey("android_sdk")
        val GRADLE_HOME = stringPreferencesKey("gradle_home")
        val LOCAL_M2 = stringPreferencesKey("local_m2")
        val SHARED_WORKSPACE_URI = stringPreferencesKey("shared_workspace_uri")
        val TERMUX_EXTERNAL_APPS_STATUS = stringPreferencesKey("termux_external_apps_status")
        val MIN_FREE_SPACE_MB = intPreferencesKey("min_free_space_mb")
        val OFFLINE_MODE_DEFAULT = booleanPreferencesKey("offline_mode_default")
        val LOW_RAM_MODE_DEFAULT = booleanPreferencesKey("low_ram_mode_default")
        val MAX_HEAP_MB = intPreferencesKey("max_heap_mb")
        val MAX_WORKERS = intPreferencesKey("max_workers")
        val AUTO_CLEAN_TEMP = booleanPreferencesKey("auto_clean_temp")
        val LAST_KEYSTORE_URI = stringPreferencesKey("last_keystore_uri")
        val LAST_KEYSTORE_ALIAS = stringPreferencesKey("last_keystore_alias")
        val TERMUX_ENGINE_CONFIGURED = booleanPreferencesKey("termux_engine_configured")
    }

    val preferencesFlow: Flow<BuilderPreferences> = context.builderDataStore.data.map { prefs ->
        BuilderPreferences(
            setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
            themeMode = prefs[Keys.THEME_MODE] ?: "dark",
            termuxHomePath = prefs[Keys.TERMUX_HOME] ?: "/data/data/com.termux/files/home",
            javaHomePath = prefs[Keys.JAVA_HOME] ?: "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk",
            androidSdkPath = prefs[Keys.ANDROID_SDK] ?: "/data/data/com.termux/files/home/android-sdk",
            gradleHomePath = prefs[Keys.GRADLE_HOME] ?: "/data/data/com.termux/files/home/.gradle",
            localMavenRepoPath = prefs[Keys.LOCAL_M2] ?: "/data/data/com.termux/files/home/offline-m2",
            sharedWorkspaceUri = prefs[Keys.SHARED_WORKSPACE_URI] ?: "",
            termuxExternalAppsStatus = prefs[Keys.TERMUX_EXTERNAL_APPS_STATUS],
            minFreeSpaceMb = prefs[Keys.MIN_FREE_SPACE_MB] ?: 1536,
            offlineModeDefault = prefs[Keys.OFFLINE_MODE_DEFAULT] ?: true,
            lowRamModeDefault = prefs[Keys.LOW_RAM_MODE_DEFAULT] ?: true,
            maxHeapMb = prefs[Keys.MAX_HEAP_MB] ?: 1536,
            maxWorkers = prefs[Keys.MAX_WORKERS] ?: 2,
            autoCleanTempOnSuccess = prefs[Keys.AUTO_CLEAN_TEMP] ?: false,
            lastKeystoreUri = prefs[Keys.LAST_KEYSTORE_URI] ?: "",
            lastKeystoreAlias = prefs[Keys.LAST_KEYSTORE_ALIAS] ?: "",
            termuxEngineConfigured = prefs[Keys.TERMUX_ENGINE_CONFIGURED] ?: false
        )
    }

    suspend fun update(transform: (BuilderPreferences) -> BuilderPreferences) {
        context.builderDataStore.edit { prefs ->
            val current = BuilderPreferences(
                setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
                themeMode = prefs[Keys.THEME_MODE] ?: "dark",
                termuxHomePath = prefs[Keys.TERMUX_HOME] ?: "/data/data/com.termux/files/home",
                javaHomePath = prefs[Keys.JAVA_HOME] ?: "/data/data/com.termux/files/usr/lib/jvm/java-17-openjdk",
                androidSdkPath = prefs[Keys.ANDROID_SDK] ?: "/data/data/com.termux/files/home/android-sdk",
                gradleHomePath = prefs[Keys.GRADLE_HOME] ?: "/data/data/com.termux/files/home/.gradle",
                localMavenRepoPath = prefs[Keys.LOCAL_M2] ?: "/data/data/com.termux/files/home/offline-m2",
                sharedWorkspaceUri = prefs[Keys.SHARED_WORKSPACE_URI] ?: "",
                termuxExternalAppsStatus = prefs[Keys.TERMUX_EXTERNAL_APPS_STATUS],
                minFreeSpaceMb = prefs[Keys.MIN_FREE_SPACE_MB] ?: 1536,
                offlineModeDefault = prefs[Keys.OFFLINE_MODE_DEFAULT] ?: true,
                lowRamModeDefault = prefs[Keys.LOW_RAM_MODE_DEFAULT] ?: true,
                maxHeapMb = prefs[Keys.MAX_HEAP_MB] ?: 1536,
                maxWorkers = prefs[Keys.MAX_WORKERS] ?: 2,
                autoCleanTempOnSuccess = prefs[Keys.AUTO_CLEAN_TEMP] ?: false,
                lastKeystoreUri = prefs[Keys.LAST_KEYSTORE_URI] ?: "",
                lastKeystoreAlias = prefs[Keys.LAST_KEYSTORE_ALIAS] ?: "",
                termuxEngineConfigured = prefs[Keys.TERMUX_ENGINE_CONFIGURED] ?: false
            )
            val updated = transform(current)
            prefs[Keys.SETUP_COMPLETED] = updated.setupCompleted
            prefs[Keys.THEME_MODE] = updated.themeMode
            prefs[Keys.TERMUX_HOME] = updated.termuxHomePath
            prefs[Keys.JAVA_HOME] = updated.javaHomePath
            prefs[Keys.ANDROID_SDK] = updated.androidSdkPath
            prefs[Keys.GRADLE_HOME] = updated.gradleHomePath
            prefs[Keys.LOCAL_M2] = updated.localMavenRepoPath
            prefs[Keys.SHARED_WORKSPACE_URI] = updated.sharedWorkspaceUri
            updated.termuxExternalAppsStatus?.let {
                prefs[Keys.TERMUX_EXTERNAL_APPS_STATUS] = it
            } ?: prefs.remove(Keys.TERMUX_EXTERNAL_APPS_STATUS)
            prefs[Keys.MIN_FREE_SPACE_MB] = updated.minFreeSpaceMb
            prefs[Keys.OFFLINE_MODE_DEFAULT] = updated.offlineModeDefault
            prefs[Keys.LOW_RAM_MODE_DEFAULT] = updated.lowRamModeDefault
            prefs[Keys.MAX_HEAP_MB] = updated.maxHeapMb
            prefs[Keys.MAX_WORKERS] = updated.maxWorkers
            prefs[Keys.AUTO_CLEAN_TEMP] = updated.autoCleanTempOnSuccess
            // Note: Keystore passwords are NEVER persisted in DataStore for security.
            prefs[Keys.LAST_KEYSTORE_URI] = updated.lastKeystoreUri
            prefs[Keys.LAST_KEYSTORE_ALIAS] = updated.lastKeystoreAlias
            prefs[Keys.TERMUX_ENGINE_CONFIGURED] = updated.termuxEngineConfigured
        }
    }
}
