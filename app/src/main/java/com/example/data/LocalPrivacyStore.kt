package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.privacyDataStore by preferencesDataStore(name = "g_private_room_vault")

class LocalPrivacyStore(private val context: Context) {

    private fun passcodeKey(roomId: String) = stringPreferencesKey("room_passcode_${roomId.uppercase()}")
    private fun verifiedEpochKey(roomId: String) = longPreferencesKey("verified_epoch_${roomId.uppercase()}")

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
