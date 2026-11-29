package com.example.data

object PresencePolicy {
    /**
     * Messenger-style active/reachability window:
     * Once signed in, users remain online across background switches until they sign out
     * or remain inactive past this window (15 minutes).
     */
    const val INACTIVITY_OFFLINE_MS: Long = 15 * 60_000L

    /**
     * Heartbeat interval while the user session is active.
     */
    const val HEARTBEAT_INTERVAL_MS: Long = 40_000L

    /**
     * Considered actively in-app right now if last seen within 2 minutes.
     */
    const val RECENT_ACTIVE_MS: Long = 2 * 60_000L

    fun isOnline(presence: UserPresence?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (presence == null || !presence.online) return false
        val lastSeen = presence.lastSeenMs
        if (lastSeen <= 0L) return false
        val ageMs = nowMs - lastSeen
        return ageMs in -60_000L..INACTIVITY_OFFLINE_MS
    }

    fun formatStatusText(presence: UserPresence?, nowMs: Long = System.currentTimeMillis()): String {
        if (presence == null) return "Offline"
        if (isOnline(presence, nowMs)) {
            if (presence.activityStatus == "PRIVATE") return "Busy in Private"
            val diffMin = ((nowMs - presence.lastSeenMs) / 60_000L).coerceAtLeast(0L)
            return if ((nowMs - presence.lastSeenMs) <= RECENT_ACTIVE_MS) {
                "Online now"
            } else {
                "Active ${diffMin}m ago • Online"
            }
        }
        val diffMin = ((nowMs - presence.lastSeenMs) / 60_000L).coerceAtLeast(0L)
        return when {
            presence.lastSeenMs <= 0L -> "Offline"
            diffMin < 1L -> "Last seen just now"
            diffMin < 60L -> "Last seen ${diffMin}m ago"
            diffMin < 1440L -> "Last seen ${diffMin / 60}h ago"
            else -> "Offline"
        }
    }
}
