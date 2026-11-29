package com.example.shared

/** Generated from shared/contract/gchat-contract.json. Do not edit by hand. */
object GChatContract {
    const val SCHEMA_VERSION = 1
    object Collections {
        const val Users = "users"
        const val Usernames = "usernames"
        const val FriendCodes = "friend_codes"
        const val EmailLookup = "email_lookup"
        const val Friendships = "friendships"
        const val Rooms = "rooms"
        const val FamilyRooms = "family_rooms"
        const val Presence = "presence"
        const val Reports = "reports"
        const val AppConfig = "app_config"
        const val CatalogGames = "catalog_games"
        const val CatalogThemes = "catalog_themes"
    }
    object Subcollections {
        const val Messages = "messages"
        const val MediaChunks = "media_chunks"
        const val CallSignals = "call_signals"
        const val VoicePeers = "voice_peers"
        const val VoiceSignals = "voice_signals"
    }
    object CallStatus {
        const val Idle = "IDLE"
        const val Ringing = "RINGING"
        const val Active = "ACTIVE"
        const val Ended = "ENDED"
    }
    object MessageTypes {
        const val Text = "TEXT"
        const val Image = "IMAGE"
        const val Voice = "VOICE"
        const val Video = "VIDEO"
        const val System = "SYSTEM"
    }
    object GameTypes {
        const val None = "NONE"
        const val Ludo = "LUDO"
        const val BaghChal = "BAGH_CHAL"
        const val Chess = "CHESS"
        const val Carrom = "CARROM"
        const val Pool = "POOL"
        const val HtmlWebGame = "HTML_WEB_GAME"
        const val TicTacToe = "TIC_TAC_TOE"
        const val ConnectFour = "CONNECT_FOUR"
        const val Rps = "RPS_DUEL"
    }
    object Limits {
        const val PrivateRoomMembers = 2
        const val FamilyRoomMembers = 4
        const val RingTimeoutMs = 28000
        const val MediaChunkBytes = 180000
        const val MaxMessageChars = 8000
        const val UsernameMin = 3
        const val UsernameMax = 24
    }
}
