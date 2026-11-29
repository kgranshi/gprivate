export const GCHAT_CONTRACT = Object.freeze({
  "schemaVersion": 1,
  "collections": {
    "users": "users",
    "usernames": "usernames",
    "friendCodes": "friend_codes",
    "emailLookup": "email_lookup",
    "friendships": "friendships",
    "rooms": "rooms",
    "familyRooms": "family_rooms",
    "presence": "presence",
    "reports": "reports",
    "appConfig": "app_config",
    "catalogGames": "catalog_games",
    "catalogThemes": "catalog_themes"
  },
  "subcollections": {
    "messages": "messages",
    "mediaChunks": "media_chunks",
    "callSignals": "call_signals",
    "voicePeers": "voice_peers",
    "voiceSignals": "voice_signals"
  },
  "callStatus": {
    "idle": "IDLE",
    "ringing": "RINGING",
    "active": "ACTIVE",
    "ended": "ENDED"
  },
  "messageTypes": {
    "text": "TEXT",
    "image": "IMAGE",
    "voice": "VOICE",
    "video": "VIDEO",
    "system": "SYSTEM"
  },
  "gameTypes": {
    "none": "NONE",
    "ludo": "LUDO",
    "baghChal": "BAGH_CHAL",
    "chess": "CHESS",
    "carrom": "CARROM",
    "pool": "POOL",
    "htmlWebGame": "HTML_WEB_GAME",
    "ticTacToe": "TIC_TAC_TOE",
    "connectFour": "CONNECT_FOUR",
    "rps": "RPS_DUEL"
  },
  "limits": {
    "privateRoomMembers": 2,
    "familyRoomMembers": 4,
    "ringTimeoutMs": 28000,
    "mediaChunkBytes": 180000,
    "maxMessageChars": 8000,
    "usernameMin": 3,
    "usernameMax": 24
  },
  "designTokens": {
    "bg": "#10121A",
    "bgGlow": "#2A2136",
    "surface": "#151822",
    "surfaceElevated": "#1D2130",
    "surfaceBright": "#262B3D",
    "border": "rgba(255,255,255,0.11)",
    "text": "#F3EFEA",
    "textMuted": "#B3B7C7",
    "primary": "#E5B97E",
    "primaryStrong": "#D5A76D",
    "secondary": "#E87A90",
    "emerald": "#7FD4C0",
    "danger": "#FB7185",
    "amber": "#FBBF24",
    "myBubble": "#422C0E",
    "myText": "#FFDBB2",
    "partnerBubble": "#262B3D",
    "partnerText": "#F3EFEA",
    "inputBar": "#151822",
    "radiusLg": "18px",
    "radiusMd": "12px",
    "radiusPill": "999px"
  }
});
