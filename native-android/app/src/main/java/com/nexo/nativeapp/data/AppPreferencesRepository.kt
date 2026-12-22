package com.nexo.nativeapp.data
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
private val Context.nexoPreferences by preferencesDataStore(name = "nexo_native_preferences")
enum class ThemePreference { SYSTEM, LIGHT, DARK }
class AppPreferencesRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_preference")
    private val hapticsKey = booleanPreferencesKey("haptics_enabled")
    private val selectedProfileKey = stringPreferencesKey("selected_native_profile_id")
    /** Native metadata selection only; this does not start or change the active VPN tunnel. */
    val selectedProfileId: Flow<String?> = context.nexoPreferences.data.map { it[selectedProfileKey] }
    val theme: Flow<ThemePreference> = context.nexoPreferences.data.map { values ->
        runCatching { ThemePreference.valueOf(values[themeKey] ?: ThemePreference.SYSTEM.name) }
            .getOrDefault(ThemePreference.SYSTEM)
    }
    val hapticsEnabled: Flow<Boolean> = context.nexoPreferences.data.map { it[hapticsKey] ?: true }
    suspend fun setTheme(theme: ThemePreference) {
        context.nexoPreferences.edit { it[themeKey] = theme.name }
    }
    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.nexoPreferences.edit { it[hapticsKey] = enabled }
    }
    suspend fun selectNativeProfile(profileId: String?) {
        context.nexoPreferences.edit { values ->
            if (profileId.isNullOrBlank()) values.remove(selectedProfileKey)
            else values[selectedProfileKey] = profileId
        }
    }
}
