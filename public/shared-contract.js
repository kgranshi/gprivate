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
    "bg": "#0b0d14",
    "bgGlow": "#181c30",
    "surface": "#141826",
    "surfaceElevated": "#1c2235",
    "surfaceBright": "#252c44",
    "border": "rgba(255,255,255,0.11)",
    "text": "#f8fafc",
    "textMuted": "#94a3b8",
    "primary": "#a78bfa",
    "primaryStrong": "#7c3aed",
    "secondary": "#f472b6",
    "emerald": "#34d399",
    "danger": "#fb7185",
    "amber": "#fbbf24",
    "myBubble": "#422c0e",
    "myText": "#ffddb2",
    "partnerBubble": "#262b3d",
    "partnerText": "#f3efea",
    "inputBar": "#151822",
    "radiusLg": "18px",
    "radiusMd": "12px",
    "radiusPill": "999px"
  }
});
