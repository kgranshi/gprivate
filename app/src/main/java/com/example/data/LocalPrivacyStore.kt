package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.privacyDataStore by preferencesDataStore(name = "g_private_room_vault")

class LocalPrivacyStore(private val context: Context) {

    private fun passcodeKey(roomId: String) = stringPreferencesKey("room_passcode_${roomId.uppercase()}")
    private fun verifiedEpochKey(roomId: String) = longPreferencesKey("verified_epoch_${roomId.uppercase()}")
    private val screenShieldKey = booleanPreferencesKey("privacy_screen_shield_enabled")
    private val appLockKey = booleanPreferencesKey("privacy_app_lock_enabled")
    private val autoLockTimeoutMinutesKey = intPreferencesKey("privacy_auto_lock_timeout_minutes")
    private val lastBackgroundStopMsKey = longPreferencesKey("privacy_last_background_stop_ms")
    private val typingIndicatorKey = booleanPreferencesKey("chat_typing_indicator_enabled")
    private val moodSharingKey = booleanPreferencesKey("chat_mood_sharing_enabled")
    private val myMoodKey = stringPreferencesKey("chat_my_mood_status")
    private val selectedAppThemeIdKey = stringPreferencesKey("global_selected_theme_id")
    private val privatePresenceModeKey = stringPreferencesKey("privacy_private_presence_mode") // BUSY | OFFLINE
    private val localUsernameKey = stringPreferencesKey("auth_local_username")
    private val localPasswordSaltKey = stringPreferencesKey("auth_local_password_salt")
    private val localPasswordHashKey = stringPreferencesKey("auth_local_password_hash")

    val screenShieldEnabled: Flow<Boolean> = context.privacyDataStore.data.map { prefs ->
        prefs[screenShieldKey] ?: true
    }

    val appLockEnabled: Flow<Boolean> = context.privacyDataStore.data.map { prefs ->
        prefs[appLockKey] ?: true
    }

    // Default: 10 minutes. -1 = Off (manual/disabled)
    val autoLockTimeoutMinutes: Flow<Int> = context.privacyDataStore.data.map { prefs ->
        prefs[autoLockTimeoutMinutesKey] ?: 10
    }

    val lastBackgroundStopMs: Flow<Long> = context.privacyDataStore.data.map { prefs ->
        prefs[lastBackgroundStopMsKey] ?: 0L
    }

    val typingIndicatorEnabled: Flow<Boolean> = context.privacyDataStore.data.map { prefs ->
        prefs[typingIndicatorKey] ?: true
    }

    val moodSharingEnabled: Flow<Boolean> = context.privacyDataStore.data.map { prefs ->
        prefs[moodSharingKey] ?: true
    }

    val myMoodStatus: Flow<String> = context.privacyDataStore.data.map { prefs ->
        prefs[myMoodKey] ?: ""
    }

    val selectedAppThemeId: Flow<String> = context.privacyDataStore.data.map { prefs ->
        prefs[selectedAppThemeIdKey] ?: "MIDNIGHT_OBSIDIAN"
    }

    val privatePresenceMode: Flow<String> = context.privacyDataStore.data.map { prefs ->
        prefs[privatePresenceModeKey] ?: "BUSY"
    }

    val localUsername: Flow<String> = context.privacyDataStore.data.map { prefs ->
        prefs[localUsernameKey] ?: ""
    }

    val localPasswordSalt: Flow<String> = context.privacyDataStore.data.map { prefs ->
        prefs[localPasswordSaltKey] ?: ""
    }

    val localPasswordHash: Flow<String> = context.privacyDataStore.data.map { prefs ->
        prefs[localPasswordHashKey] ?: ""
    }

    suspend fun setScreenShieldEnabled(enabled: Boolean) {
        context.privacyDataStore.edit { prefs ->
            prefs[screenShieldKey] = enabled
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.privacyDataStore.edit { prefs ->
            prefs[appLockKey] = enabled
            if (!enabled) {
                prefs[autoLockTimeoutMinutesKey] = -1
            } else if ((prefs[autoLockTimeoutMinutesKey] ?: -1) <= 0) {
                prefs[autoLockTimeoutMinutesKey] = 10
            }
        }
    }

    suspend fun setAutoLockTimeoutMinutes(minutes: Int) {
        context.privacyDataStore.edit { prefs ->
            prefs[autoLockTimeoutMinutesKey] = minutes
            prefs[appLockKey] = minutes >= 0
        }
    }

    suspend fun setLastBackgroundStopMs(ms: Long) {
        context.privacyDataStore.edit { prefs ->
            prefs[lastBackgroundStopMsKey] = ms
        }
    }

    suspend fun setTypingIndicatorEnabled(enabled: Boolean) {
        context.privacyDataStore.edit { prefs ->
            prefs[typingIndicatorKey] = enabled
        }
    }

    suspend fun setMoodSharingEnabled(enabled: Boolean) {
        context.privacyDataStore.edit { prefs ->
            prefs[moodSharingKey] = enabled
        }
    }

    suspend fun setMyMoodStatus(mood: String) {
        context.privacyDataStore.edit { prefs ->
            prefs[myMoodKey] = mood.trim().take(40)
        }
    }

    suspend fun setSelectedAppThemeId(themeId: String) {
        context.privacyDataStore.edit { prefs ->
            prefs[selectedAppThemeIdKey] = themeId.trim().ifBlank { "MIDNIGHT_OBSIDIAN" }
        }
    }

    suspend fun setPrivatePresenceMode(mode: String) {
        val clean = if (mode.uppercase() == "OFFLINE") "OFFLINE" else "BUSY"
        context.privacyDataStore.edit { prefs ->
            prefs[privatePresenceModeKey] = clean
        }
    }

    suspend fun saveLocalVaultCredentials(username: String, saltHex: String, hashHex: String) {
        context.privacyDataStore.edit { prefs ->
            prefs[localUsernameKey] = username.trim().lowercase()
            prefs[localPasswordSaltKey] = saltHex.trim()
            prefs[localPasswordHashKey] = hashHex.trim()
        }
    }

    suspend fun clearLocalVaultCredentials() {
        context.privacyDataStore.edit { prefs ->
            prefs.remove(localUsernameKey)
            prefs.remove(localPasswordSaltKey)
            prefs.remove(localPasswordHashKey)
            prefs.remove(lastBackgroundStopMsKey)
        }
    }

    suspend fun saveRoomPasscode(roomId: String, passcode: String) {
        context.privacyDataStore.edit { prefs ->
            prefs[passcodeKey(roomId)] = passcode
        }
    }

    suspend fun getRoomPasscode(roomId: String): String? {
        return context.privacyDataStore.data.map { prefs ->
            prefs[passcodeKey(roomId)]
        }.first()
    }

    suspend fun saveVerifiedEpoch(roomId: String, epoch: Long) {
        context.privacyDataStore.edit { prefs ->
            prefs[verifiedEpochKey(roomId)] = epoch
        }
    }

    suspend fun getVerifiedEpoch(roomId: String): Long {
        return context.privacyDataStore.data.map { prefs ->
            prefs[verifiedEpochKey(roomId)] ?: 0L
        }.first()
    }

    suspend fun clearRoomSecrets(roomId: String) {
        context.privacyDataStore.edit { prefs ->
            prefs.remove(passcodeKey(roomId))
            prefs.remove(verifiedEpochKey(roomId))
        }
    }
}
