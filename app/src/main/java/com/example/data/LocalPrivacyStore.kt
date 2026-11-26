package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
    private val typingIndicatorKey = booleanPreferencesKey("chat_typing_indicator_enabled")
    private val moodSharingKey = booleanPreferencesKey("chat_mood_sharing_enabled")
    private val myMoodKey = stringPreferencesKey("chat_my_mood_status")

    val screenShieldEnabled: Flow<Boolean> = context.privacyDataStore.data.map { prefs ->
        prefs[screenShieldKey] ?: true
    }

    val appLockEnabled: Flow<Boolean> = context.privacyDataStore.data.map { prefs ->
        prefs[appLockKey] ?: false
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

    suspend fun setScreenShieldEnabled(enabled: Boolean) {
        context.privacyDataStore.edit { prefs ->
            prefs[screenShieldKey] = enabled
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        context.privacyDataStore.edit { prefs ->
            prefs[appLockKey] = enabled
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
