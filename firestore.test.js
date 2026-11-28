const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const crypto = require("node:crypto");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const EVE_UID = "eve_uid_003";
const PAIR_ID = `${ALICE_UID}_${BOB_UID}`;
const ROOM_ID = "GPR7X4K2";
const AUTO_SECRET = "auto_generated_secret_32bytes_token";
const PASSCODE_HASH = crypto
  .createHash("sha256")
  .update(`${ROOM_ID}:${AUTO_SECRET}`)
  .digest("hex");

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function baseMusic() {
  return {
    trackId: "midnight_lofi",
    trackTitle: "Midnight Lo-Fi Drift",
    artist: "G Private Synth",
    playing: false,
    positionSec: 0,
    updatedByUid: ALICE_UID,
    updatedByName: "Alice",
  };
}

function baseCall() {
  return {
    callStatus: "IDLE",
    callType: "VOICE",
    callerUid: "",
    callerName: "",
    callerMuted: false,
    calleeMuted: false,
    cameraOn: false,
    videoPausedForGame: false,
    wasVideoBeforeGame: false,
    startedEpochMillis: 0,
  };
}

function baseGame() {
  return {
    gameType: "NONE",
    gameStatus: "IDLE",
    proposedByUid: "",
    proposedByName: "",
    turnUid: "",
    board: "",
    winnerUid: "",
    playerOneScore: 0,
    playerTwoScore: 0,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Friend request, accept, own-message-only deletion, and stranger isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Alice sends friend request to Bob
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      requesterUid: ALICE_UID,
      requesterName: "Alice",
      recipientUid: BOB_UID,
      recipientName: "Bob",
      status: "PENDING",
      call: baseCall(),
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Stranger Eve cannot read or list friendship
  await assertFails(eveDb.collection("friendships").doc(PAIR_ID).get());
  await assertFails(eveDb.collection("friendships").get());

  // Bob accepts friend request
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Alice and Bob send normal friend messages
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("m1").set({
      pairId: PAIR_ID,
      senderUid: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Hey Bob!",
      createdAt: new Date(Date.now() - 900),
    })
  );
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("m2").set({
      pairId: PAIR_ID,
      senderUid: BOB_UID,
      senderName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Hi Alice!",
      createdAt: new Date(Date.now() - 800),
    })
  );

  // Alice can delete her own message m1, but CANNOT delete Bob's message m2
  await assertFails(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("m2").delete()
  );
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("m1").delete()
  );
});

test("Presence visibility restricted to accepted friends", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("presence").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      online: true,
      lastSeenMs: Date.now(),
      friendUids: [BOB_UID],
      updatedAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("presence").where("friendUids", "array-contains", BOB_UID).get()
  );
  await assertFails(eveDb.collection("presence").doc(ALICE_UID).get());
});

test("Auto-connect Private Room invite, accept, and Instant Room Reset", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // Alice auto-creates 2-member Private Room for Alice & Bob
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set({
      roomCode: ROOM_ID,
      roomName: "Alice & Bob Private",
      ownerUid: ALICE_UID,
      memberOneUid: ALICE_UID,
      memberOneName: "Alice",
      memberTwoUid: BOB_UID,
      memberTwoName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      passcodeHash: PASSCODE_HASH,
      epoch: 1,
      themeId: "MIDNIGHT_OBSIDIAN",
      notificationPreviewsEnabled: false,
      music: baseMusic(),
      call: baseCall(),
      game: baseGame(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob reads room & updates theme/music immediately
  await assertSucceeds(bobDb.collection("rooms").doc(ROOM_ID).get());
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      themeId: "VELVET_ROSE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Instant Room Reset increments epoch
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      epoch: 2,
      lastResetByUid: ALICE_UID,
      music: baseMusic(),
      call: baseCall(),
      game: baseGame(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Admin RBAC, banning enforcement, MP3 catalog, and custom games security", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const spoofedAdminDb = testEnv
    .authenticatedContext("spoof_uid_002", {
      email: "koiralagopalpd@gmail.com",
      email_verified: false,
    })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Alice creates her own profile (cannot self-ban or omit required keys)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      friendCode: "G-ALICE1",
      banned: false,
      banReason: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Unverified email claim cannot publish MP3 tracks or ban users
  await assertFails(
    spoofedAdminDb.collection("catalog_tracks").doc("trk_spoof").set({
      trackId: "trk_spoof",
      title: "Fake Track",
      artist: "Spoof",
      mood: "Chill",
      mp3Url: "https://example.com/song.mp3",
      active: true,
      addedByUid: "spoof_uid_002",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Verified admin publishes an HTTPS MP3 track and a custom Truth/Dare game
  await assertSucceeds(
    adminDb.collection("catalog_tracks").doc("trk_love1").set({
      trackId: "trk_love1",
      title: "Evening Acoustic",
      artist: "Studio",
      mood: "Romantic",
      mp3Url: "https://cdn.example.com/evening.mp3",
      active: true,
      addedByUid: "admin_uid_001",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("catalog_games").doc("gm_td1").set({
      gameId: "gm_td1",
      title: "Late Night Truth or Dare",
      description: "Fun prompts for two",
      templateType: "TRUTH_OR_DARE",
      prompts: ["TRUTH||Favorite memory together?"],
      active: true,
      addedByUid: "admin_uid_001",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user can list active catalog tracks/games, but cannot write to them
  await assertSucceeds(
    aliceDb.collection("catalog_tracks").where("active", "==", true).get()
  );
  await assertSucceeds(
    aliceDb.collection("catalog_games").where("active", "==", true).get()
  );
  await assertFails(
    aliceDb.collection("catalog_tracks").doc("trk_love1").delete()
  );

  // Verified admin bans Alice; Alice can no longer update her presence
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      banned: true,
      banReason: "Policy violation",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("presence").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      online: true,
      lastSeenMs: Date.now(),
      friendUids: [],
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Normal friend call_signals and Admin WebRTC TURN/ICE config security", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const now = new Date(Date.now() - 2000);

  // Pending friendship cannot exchange call_signals
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      requesterUid: ALICE_UID,
      requesterName: "Alice",
      recipientUid: BOB_UID,
      recipientName: "Bob",
      status: "PENDING",
      call: baseCall(),
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("call_signals").doc("s1").set({
      pairId: PAIR_ID,
      senderUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signalType: "OFFER",
      payload: '{"sdp":"v=0"}',
      createdAt: new Date(Date.now() - 1500),
    })
  );

  // Accept friendship -> Alice & Bob can exchange and clean call_signals; Eve cannot
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 1200),
    })
  );
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("call_signals").doc("s1").set({
      pairId: PAIR_ID,
      senderUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      signalType: "OFFER",
      payload: '{"sdp":"v=0"}',
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).collection("call_signals")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertFails(
    eveDb.collection("friendships").doc(PAIR_ID).collection("call_signals").doc("s1").get()
  );
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).collection("call_signals").doc("s1").delete()
  );

  // Admin can configure app_config/webrtc_ice; regular user can get but cannot write
  await assertSucceeds(
    adminDb.collection("app_config").doc("webrtc_ice").set({
      configId: "webrtc_ice",
      turnUrls: ["turn:global.relay.metered.ca:80"],
      turnUsername: "u1",
      turnCredential: "p1",
      meteredApiUrl: "https://example.metered.live/api/v1/turn/credentials?apiKey=test",
      usePublicOpenRelay: true,
      updatedByUid: "admin_uid_001",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(aliceDb.collection("app_config").doc("webrtc_ice").get());
  await assertFails(
    aliceDb.collection("app_config").doc("webrtc_ice").set({
      configId: "webrtc_ice",
      turnUrls: [],
      turnUsername: "",
      turnCredential: "",
      meteredApiUrl: "",
      usePublicOpenRelay: false,
      updatedByUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 300),
    })
  );
});

test("Admin Cloudflare HTML_WEB_GAME catalog and in-room LUDO/CHESS/CARROM/POOL board sync", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // Admin cannot publish HTTP (non-HTTPS) web game URL
  await assertFails(
    adminDb.collection("catalog_games").doc("gm_bad_http").set({
      gameId: "gm_bad_http",
      title: "Insecure Game",
      description: "HTTP blocked",
      templateType: "HTML_WEB_GAME",
      prompts: ["http://insecure.pages.dev/game.html"],
      active: true,
      addedByUid: "admin_uid_001",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin publishes valid Cloudflare Pages HTTPS HTML5 game
  await assertSucceeds(
    adminDb.collection("catalog_games").doc("gm_cf_ludo").set({
      gameId: "gm_cf_ludo",
      title: "Cloudflare Ludo Royale",
      description: "Custom web game hosted on Cloudflare Pages",
      templateType: "HTML_WEB_GAME",
      prompts: ["https://gprivate-games.pages.dev/ludo"],
      active: true,
      addedByUid: "admin_uid_001",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Create room and sync large JSON board state (>1KB) for CARROM / HTML_WEB_GAME
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set({
      roomCode: ROOM_ID,
      roomName: "Game Arena",
      ownerUid: ALICE_UID,
      memberOneUid: ALICE_UID,
      memberOneName: "Alice",
      memberTwoUid: BOB_UID,
      memberTwoName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      passcodeHash: PASSCODE_HASH,
      epoch: 1,
      themeId: "MIDNIGHT_OBSIDIAN",
      notificationPreviewsEnabled: false,
      music: baseMusic(),
      call: baseCall(),
      game: baseGame(),
      createdAt: now,
      updatedAt: now,
    })
  );

  const largeBoard = JSON.stringify({
    pieces: Array.from({ length: 19 }, (_, i) => ({
      id: i,
      x: 150 + i * 2.5,
      y: 200 + i * 3.1,
      pocketed: false,
      color: i === 0 ? "red" : i % 2 === 0 ? "white" : "black",
    })),
    notes: "x".repeat(1200),
  });

  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      game: {
        gameType: "CARROM",
        gameStatus: "ACTIVE",
        proposedByUid: ALICE_UID,
        proposedByName: "Alice",
        turnUid: BOB_UID,
        board: largeBoard,
        winnerUid: "",
        playerOneScore: 1,
        playerTwoScore: 0,
      },
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      game: {
        gameType: "BAGH_CHAL",
        gameStatus: "ACTIVE",
        proposedByUid: ALICE_UID,
        proposedByName: "Alice",
        turnUid: ALICE_UID,
        board: JSON.stringify({ var: "BAGH_CHAL", ts: 2, seq: 1 }),
        winnerUid: "",
        playerOneScore: 1,
        playerTwoScore: 0,
      },
      updatedAt: new Date(Date.now() - 900),
    })
  );

  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).update({
      game: {
        gameType: "HTML_WEB_GAME",
        gameStatus: "ACTIVE",
        proposedByUid: ALICE_UID,
        proposedByName: "Alice",
        turnUid: BOB_UID,
        board: "gm_cf_ludo|{\"round\":2}",
        winnerUid: "",
        playerOneScore: 1,
        playerTwoScore: 1,
      },
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Admin seasonal themes (catalog_themes), live mood/typing presence, friend/room media chunks, reactions, and watch sync", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // 1. Admin creates seasonal wallpaper theme; non-admin cannot write
  await assertSucceeds(
    adminDb.collection("catalog_themes").doc("thm_tihar01").set({
      themeId: "thm_tihar01",
      name: "Tihar Gold Lights",
      subtitle: "Warm golden glow & sparkles",
      seasonTag: "Tihar",
      wallpaperUrl: "https://cdn.example.com/tihar_wall.jpg",
      ambientEffect: "FESTIVAL_LIGHTS",
      isDark: true,
      bgHex: "#0E0914",
      bgGlowHex: "#31183D",
      primaryHex: "#FBBF24",
      secondaryHex: "#FB7185",
      myBubbleHex: "#5B21B6",
      myTextHex: "#FFFFFF",
      partnerBubbleHex: "#201730",
      partnerTextHex: "#FEF3C7",
      inputBarHex: "#150F21",
      active: true,
      addedByUid: "admin_uid_001",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("catalog_themes").where("active", "==", true).get()
  );
  await assertFails(
    aliceDb.collection("catalog_themes").doc("thm_hack").set({
      themeId: "thm_hack",
      name: "Hack",
      subtitle: "No",
      seasonTag: "No",
      wallpaperUrl: "",
      ambientEffect: "NONE",
      isDark: true,
      bgHex: "#000000",
      bgGlowHex: "#000000",
      primaryHex: "#FFFFFF",
      secondaryHex: "#FFFFFF",
      myBubbleHex: "#111111",
      myTextHex: "#FFFFFF",
      partnerBubbleHex: "#222222",
      partnerTextHex: "#FFFFFF",
      inputBarHex: "#111111",
      active: true,
      addedByUid: ALICE_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // 2. Presence mood & typing indicator fields
  await assertSucceeds(
    aliceDb.collection("presence").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      online: true,
      lastSeenMs: Date.now(),
      friendUids: [BOB_UID],
      mood: "Chilling",
      typingToId: PAIR_ID,
      typingAtMs: Date.now(),
      updatedAt: now,
    })
  );

  // 3. Accepted friendship + voice/video chunk + partner reaction update + own-only delete
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      requesterUid: ALICE_UID,
      requesterName: "Alice",
      recipientUid: BOB_UID,
      recipientName: "Bob",
      status: "PENDING",
      call: baseCall(),
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).update({
      status: "ACCEPTED",
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("media_chunks").doc("fm_1_0").set({
      pairId: PAIR_ID,
      mediaId: "fm_1",
      chunkIndex: 0,
      senderUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      data: "SGVsbG8=",
      createdAt: new Date(Date.now() - 1800),
    })
  );
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).collection("media_chunks").doc("fm_1_0").get()
  );
  await assertFails(
    eveDb.collection("friendships").doc(PAIR_ID).collection("media_chunks").doc("fm_1_0").get()
  );
  await assertSucceeds(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("msg_v1").set({
      pairId: PAIR_ID,
      senderUid: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Voice note (5s)",
      messageType: "VOICE",
      replyToId: "",
      replyPreview: "",
      reactions: {},
      mediaId: "fm_1",
      chunkCount: 1,
      mimeType: "audio/mp4",
      durationSec: 5,
      sizeBytes: 1024,
      createdAt: new Date(Date.now() - 1600),
    })
  );
  // Bob can react to Alice's message, cannot delete Alice's chunk
  await assertSucceeds(
    bobDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("msg_v1").update({
      reactions: { [BOB_UID]: "❤️" },
    })
  );
  await assertFails(
    bobDb.collection("friendships").doc(PAIR_ID).collection("media_chunks").doc("fm_1_0").delete()
  );
  // Over 15s duration rejected
  await assertFails(
    aliceDb.collection("friendships").doc(PAIR_ID).collection("messages").doc("msg_bad_dur").set({
      pairId: PAIR_ID,
      senderUid: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Too long",
      messageType: "VIDEO",
      durationSec: 20,
      createdAt: new Date(Date.now() - 1500),
    })
  );

  // 4. Room uses admin catalog theme, synced watch state, encrypted room media chunks, and reactions
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set({
      roomCode: ROOM_ID,
      roomName: "Festival Room",
      ownerUid: ALICE_UID,
      memberOneUid: ALICE_UID,
      memberOneName: "Alice",
      memberTwoUid: BOB_UID,
      memberTwoName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      passcodeHash: PASSCODE_HASH,
      epoch: 1,
      themeId: "thm_tihar01",
      notificationPreviewsEnabled: false,
      music: baseMusic(),
      call: baseCall(),
      game: baseGame(),
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      watch: {
        videoUrl: "https://youtu.be/dQw4w9WgXcQ",
        videoId: "dQw4w9WgXcQ",
        title: "Watch Together",
        playing: true,
        positionSec: 12,
        updatedByUid: BOB_UID,
        updatedByName: "Bob",
      },
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).collection("media_chunks").doc("rm_1_0").set({
      roomId: ROOM_ID,
      mediaId: "rm_1",
      chunkIndex: 0,
      epoch: 1,
      senderUid: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      ciphertext: "ZW5j",
      iv: "aXYx",
      createdAt: new Date(Date.now() - 700),
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("rmsg_1").set({
      roomId: ROOM_ID,
      senderUid: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      epoch: 1,
      messageType: "VIDEO",
      ciphertext: "ZW5j",
      iv: "aXYx",
      mediaId: "rm_1",
      chunkCount: 1,
      mimeType: "video/mp4",
      durationSec: 10,
      sizeBytes: 2048,
      reactions: {},
      createdAt: new Date(Date.now() - 600),
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).collection("messages").doc("rmsg_1").update({
      reactions: { [BOB_UID]: "🔥" },
    })
  );
});

test("Onboarding @username claim, profile update, non-admin privacy, and G Chat support restrictions", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);
  const salt = "a".repeat(32);
  const hash = "b".repeat(64);

  // Admin publishes official support_admin config ('G Chat')
  await assertSucceeds(
    adminDb.collection("app_config").doc("support_admin").set({
      configId: "support_admin",
      adminUid: "admin_uid_001",
      displayName: "G Chat",
      updatedAt: now,
    })
  );

  // Alice completes onboarding profile and claims @alice_np
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Display",
      username: "alice_np",
      email: "alice@example.com",
      friendCode: "G-ALICE1",
      ageVerified18Plus: true,
      acceptedTerms: true,
      onboardingCompleted: true,
      avatarBase64: "",
      passwordSalt: salt,
      passwordHash: hash,
      privatePresenceMode: "BUSY",
      banned: false,
      banReason: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_np").set({
      username: "alice_np",
      userId: ALICE_UID,
      displayName: "Alice Display",
      friendCode: "G-ALICE1",
      updatedAt: now,
    })
  );

  // Reserved username & duplicate claim by Bob are rejected; listing /usernames is denied
  await assertFails(
    bobDb.collection("usernames").doc("admin").set({
      username: "admin",
      userId: BOB_UID,
      displayName: "Bob",
      friendCode: "G-BOB002",
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("usernames").doc("alice_np").set({
      username: "alice_np",
      userId: BOB_UID,
      displayName: "Bob",
      friendCode: "G-BOB002",
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("usernames").get());

  // Bob can look up exact @alice_np, but CANNOT read Alice's /users/{uid} (real Gmail privacy)
  await assertSucceeds(bobDb.collection("usernames").doc("alice_np").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  // Admin CAN read Alice's full user profile
  await assertSucceeds(adminDb.collection("users").doc(ALICE_UID).get());

  // Auto-friend Admin 'G' created as ACCEPTED immediately, while faking auto-friend with Bob is rejected
  const gPairId = `admin_uid_001_${ALICE_UID}`;
  const fakeAutoPairId = `${ALICE_UID}_${BOB_UID}`;
  await assertFails(
    aliceDb.collection("friendships").doc(fakeAutoPairId).set({
      memberUids: [ALICE_UID, BOB_UID],
      requesterUid: ALICE_UID,
      requesterName: "Alice Display",
      recipientUid: BOB_UID,
      recipientName: "Bob",
      status: "ACCEPTED",
      isAdminSupport: true,
      call: baseCall(),
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("friendships").doc(gPairId).set({
      memberUids: ["admin_uid_001", ALICE_UID],
      requesterUid: ALICE_UID,
      requesterName: "Alice Display",
      recipientUid: "admin_uid_001",
      recipientName: "G",
      status: "ACCEPTED",
      isAdminSupport: true,
      call: baseCall(),
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice can send TEXT to Admin 'G', CANNOT delete G, CANNOT send IMAGE/media, CANNOT call or invite Private Room
  await assertSucceeds(
    aliceDb.collection("friendships").doc(gPairId).collection("messages").doc("gm_1").set({
      pairId: gPairId,
      senderUid: ALICE_UID,
      senderName: "Alice Display",
      memberUids: ["admin_uid_001", ALICE_UID],
      text: "Hello Support!",
      messageType: "TEXT",
      createdAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("friendships").doc(gPairId).collection("messages").doc("gm_img").set({
      pairId: gPairId,
      senderUid: ALICE_UID,
      senderName: "Alice Display",
      memberUids: ["admin_uid_001", ALICE_UID],
      text: "Photo",
      messageType: "IMAGE",
      createdAt: new Date(Date.now() - 900),
    })
  );
  await assertFails(
    aliceDb.collection("friendships").doc(gPairId).update({
      call: { ...baseCall(), callStatus: "RINGING", callerUid: ALICE_UID, callerName: "Alice Display" },
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertFails(
    aliceDb.collection("friendships").doc(gPairId).update({
      privateInviteStatus: "PENDING",
      privateInviteByUid: ALICE_UID,
      privateInviteByName: "Alice Display",
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertFails(aliceDb.collection("friendships").doc(gPairId).delete());

  // Admin 'G' CAN initiate a call to Alice in the support chat
  await assertSucceeds(
    adminDb.collection("friendships").doc(gPairId).update({
      call: { ...baseCall(), callStatus: "RINGING", callerUid: "admin_uid_001", callerName: "G" },
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("User moderation reports, catalog audienceScope, custom private wallpaper, and Family Rooms", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // 1. Reports: Alice submits report; Eve cannot read/list; Alice cannot resolve; Admin lists & resolves
  await assertSucceeds(
    aliceDb.collection("reports").doc("rep_001").set({
      reporterUid: ALICE_UID,
      reporterName: "Alice",
      reportedUid: EVE_UID,
      reportedName: "Eve",
      pairId: `${ALICE_UID}_${EVE_UID}`,
      reason: "Harassment",
      details: "Spamming inappropriate texts",
      status: "OPEN",
      reviewedByUid: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(eveDb.collection("reports").doc("rep_001").get());
  await assertFails(aliceDb.collection("reports").get());
  await assertFails(
    aliceDb.collection("reports").doc("rep_001").update({
      status: "RESOLVED",
      reviewedByUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(adminDb.collection("reports").get());
  await assertSucceeds(
    adminDb.collection("reports").doc("rep_001").update({
      status: "RESOLVED",
      reviewedByUid: "admin_uid_001",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 2. audienceScope on catalog_themes and customWallpaperUrl on Private Room
  await assertSucceeds(
    adminDb.collection("catalog_themes").doc("thm_family_bright").set({
      themeId: "thm_family_bright",
      name: "Sunny Family Park",
      subtitle: "Cheerful sky Family theme",
      seasonTag: "Family",
      wallpaperUrl: "",
      ambientEffect: "SPARKLES",
      audienceScope: "FAMILY_ONLY",
      isDark: false,
      bgHex: "#F0F9FF",
      bgGlowHex: "#BAE6FD",
      primaryHex: "#0284C7",
      secondaryHex: "#10B981",
      myBubbleHex: "#0284C7",
      myTextHex: "#FFFFFF",
      partnerBubbleHex: "#FFFFFF",
      partnerTextHex: "#0F172A",
      inputBarHex: "#E0F2FE",
      active: true,
      addedByUid: "admin_uid_001",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("rooms").doc(ROOM_ID).set({
      roomCode: ROOM_ID,
      roomName: "Our Space",
      ownerUid: ALICE_UID,
      memberOneUid: ALICE_UID,
      memberOneName: "Alice",
      memberTwoUid: BOB_UID,
      memberTwoName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      passcodeHash: PASSCODE_HASH,
      epoch: 1,
      themeId: "MIDNIGHT_OBSIDIAN",
      customWallpaperUrl: "",
      notificationPreviewsEnabled: false,
      music: baseMusic(),
      call: baseCall(),
      game: baseGame(),
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc(ROOM_ID).update({
      customWallpaperUrl: "https://cdn.example.com/private-wall.jpg",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // 3. Family Room: max 4 members, unfiltered list denied, Truth or Dare blocked, voice mesh & own-only delete
  const famCode = "FAM7K2P9Q";
  const daveUid = "dave_uid_004";
  const fifthUid = "fifth_uid_005";
  const daveDb = testEnv.authenticatedContext(daveUid).firestore();
  await assertSucceeds(
    aliceDb.collection("family_rooms").doc(famCode).set({
      roomCode: famCode,
      roomName: "G Chat Family Home",
      ownerUid: ALICE_UID,
      memberUids: [ALICE_UID],
      memberNames: { [ALICE_UID]: "Alice" },
      themeId: "thm_family_bright",
      music: baseMusic(),
      game: baseGame(),
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("family_rooms").get());
  await assertSucceeds(bobDb.collection("family_rooms").doc(famCode).get());
  await assertSucceeds(
    bobDb.collection("family_rooms").doc(famCode).update({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      updatedAt: new Date(Date.now() - 700),
    })
  );
  await assertSucceeds(
    bobDb.collection("family_rooms").where("memberUids", "array-contains", BOB_UID).get()
  );

  // Adult TRUTH_OR_DARE rejected in Family Room; WORD_SCRAMBLE allowed
  await assertFails(
    bobDb.collection("family_rooms").doc(famCode).update({
      game: { ...baseGame(), gameType: "TRUTH_OR_DARE", gameStatus: "CHALLENGE", proposedByUid: BOB_UID },
      updatedAt: new Date(Date.now() - 600),
    })
  );
  await assertSucceeds(
    bobDb.collection("family_rooms").doc(famCode).update({
      game: { ...baseGame(), gameType: "WORD_SCRAMBLE", gameStatus: "ACTIVE", proposedByUid: BOB_UID },
      updatedAt: new Date(Date.now() - 550),
    })
  );

  // Family Room messages & media chunks + own-only delete
  await assertSucceeds(
    aliceDb.collection("family_rooms").doc(famCode).collection("messages").doc("fm_1").set({
      familyId: famCode,
      senderUid: ALICE_UID,
      senderName: "Alice",
      senderAvatarBase64: "",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Good morning family!",
      messageType: "TEXT",
      reactions: {},
      createdAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("family_rooms").doc(famCode).collection("messages").doc("fm_1").delete()
  );
  await assertSucceeds(
    bobDb.collection("family_rooms").doc(famCode).collection("messages").doc("fm_1").update({
      reactions: { [BOB_UID]: "❤️" },
    })
  );
  await assertSucceeds(
    aliceDb.collection("family_rooms").doc(famCode).collection("messages").doc("fm_1").delete()
  );

  // Add Eve (3rd) and Dave (4th) -> succeeds; adding a 5th member fails!
  await assertSucceeds(
    aliceDb.collection("family_rooms").doc(famCode).update({
      memberUids: [ALICE_UID, BOB_UID, EVE_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob", [EVE_UID]: "Eve" },
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(
    eveDb.collection("family_rooms").where("memberUids", "array-contains", EVE_UID).get()
  );
  await assertSucceeds(
    daveDb.collection("family_rooms").doc(famCode).update({
      memberUids: [ALICE_UID, BOB_UID, EVE_UID, daveUid],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob", [EVE_UID]: "Eve", [daveUid]: "Dave" },
      updatedAt: new Date(Date.now() - 350),
    })
  );
  await assertFails(
    aliceDb.collection("family_rooms").doc(famCode).update({
      memberUids: [ALICE_UID, BOB_UID, EVE_UID, daveUid, fifthUid],
      memberNames: {
        [ALICE_UID]: "Alice",
        [BOB_UID]: "Bob",
        [EVE_UID]: "Eve",
        [daveUid]: "Dave",
        [fifthUid]: "Fifth",
      },
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Voice peers and signals inside 4-member Family Room
  await assertSucceeds(
    aliceDb.collection("family_rooms").doc(famCode).collection("voice_peers").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      micMuted: false,
      sessionEpoch: 1,
      memberUids: [ALICE_UID, BOB_UID, EVE_UID, daveUid],
      updatedAt: new Date(Date.now() - 250),
    })
  );
  await assertSucceeds(
    aliceDb.collection("family_rooms").doc(famCode).collection("voice_signals").doc("vs_1").set({
      familyId: famCode,
      senderUid: ALICE_UID,
      targetUid: BOB_UID,
      memberUids: [ALICE_UID, BOB_UID, EVE_UID, daveUid],
      signalType: "OFFER",
      payload: '{"sdp":"v=0"}',
      createdAt: new Date(Date.now() - 200),
    })
  );

  // Unified short @username G Code (3+ chars) works in users, usernames, and friend_codes
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      username: "bob",
      friendCode: "bob",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.collection("friend_codes").doc("bob").set({
      friendCode: "bob",
      userId: BOB_UID,
      displayName: "Bob",
      updatedAt: now,
    })
  );
});

test("New user registration, onboarding transaction, and app_config/app_update security rules", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_001", {
      email: "koiralagopalpd@gmail.com",
      email_verified: true,
    })
    .firestore();
  const newUserUid = "new_user_uid_999";
  const newUserDb = testEnv.authenticatedContext(newUserUid, {
    email: "newuser@example.com",
    email_verified: true,
  }).firestore();
  const otherDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // 1. New user registerDirectory writes users/{uid}, friend_codes/G-NEW001, email_lookup/{hash}
  const emailHash = "c5f8d0e5b1a8e43b8c6b9a2f7f103d14a9e6c4b2d8f0a123456789abcdef0123";
  await assertSucceeds(
    newUserDb.collection("users").doc(newUserUid).set({
      userId: newUserUid,
      displayName: "New Member",
      username: "",
      email: "newuser@example.com",
      friendCode: "G-NEW001",
      ageVerified18Plus: true,
      acceptedTerms: false,
      onboardingCompleted: false,
      avatarBase64: "",
      passwordSalt: "",
      passwordHash: "",
      privatePresenceMode: "BUSY",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    newUserDb.collection("friend_codes").doc("G-NEW001").set({
      friendCode: "G-NEW001",
      userId: newUserUid,
      displayName: "New Member",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    newUserDb.collection("email_lookup").doc(emailHash).set({
      emailHash,
      userId: newUserUid,
      displayName: "New Member",
      friendCode: "G-NEW001",
      updatedAt: now,
    })
  );

  // 2. isUsernameAvailable check on /usernames/{clean} succeeds for signed-in new user
  await assertSucceeds(newUserDb.collection("usernames").doc("nepal_hero").get());

  // 3. completeOnboardingProfile updates users/{uid}, removes G-NEW001, claims usernames & friend_codes
  const passSalt = "0123456789abcdef0123456789abcdef";
  const passHash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
  await assertSucceeds(
    newUserDb.collection("users").doc(newUserUid).update({
      displayName: "Nepal Hero",
      username: "nepal_hero",
      friendCode: "nepal_hero",
      ageVerified18Plus: true,
      acceptedTerms: true,
      onboardingCompleted: true,
      passwordSalt: passSalt,
      passwordHash: passHash,
      email: "newuser@example.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(newUserDb.collection("friend_codes").doc("G-NEW001").delete());
  await assertSucceeds(
    newUserDb.collection("usernames").doc("nepal_hero").set({
      username: "nepal_hero",
      userId: newUserUid,
      displayName: "Nepal Hero",
      friendCode: "nepal_hero",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    newUserDb.collection("friend_codes").doc("nepal_hero").set({
      friendCode: "nepal_hero",
      userId: newUserUid,
      displayName: "Nepal Hero",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Presence write by new user succeeds
  await assertSucceeds(
    newUserDb.collection("presence").doc(newUserUid).set({
      userId: newUserUid,
      displayName: "Nepal Hero",
      username: "nepal_hero",
      avatarBase64: "",
      activityStatus: "",
      online: true,
      lastSeenMs: Date.now(),
      friendUids: [],
      mood: "",
      typingToId: "",
      typingAtMs: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Another user CANNOT overwrite new user's email_lookup or username
  await assertFails(
    otherDb.collection("email_lookup").doc(emailHash).set({
      emailHash,
      userId: BOB_UID,
      displayName: "Bob",
      friendCode: "bob",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // 4. app_config/app_update: Admin publishes, rejects http:// URLs, non-admin can read, cannot write
  await assertFails(
    adminDb.collection("app_config").doc("app_update").set({
      configId: "app_update",
      latestVersionCode: 2,
      latestVersionName: "1.1",
      releaseNotes: "Unsafe HTTP link",
      updateUrl: "http://example.com/app.apk",
      githubRepo: "owner/repo",
      forceUpdate: false,
      updatedByUid: "admin_uid_001",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("app_config").doc("app_update").set({
      configId: "app_update",
      latestVersionCode: 3,
      latestVersionName: "1.2",
      releaseNotes: "New user signup fix & in-app update prompt.",
      updateUrl: "https://github.com/owner/repo/releases/latest",
      githubRepo: "owner/repo",
      forceUpdate: false,
      updatedByUid: "admin_uid_001",
      updatedAt: now,
    })
  );
  await assertSucceeds(newUserDb.collection("app_config").doc("app_update").get());
  await assertFails(
    newUserDb.collection("app_config").doc("app_update").set({
      configId: "app_update",
      latestVersionCode: 99,
      latestVersionName: "9.9",
      releaseNotes: "Spoof",
      updateUrl: "https://evil.example.com",
      githubRepo: "",
      forceUpdate: true,
      updatedByUid: newUserUid,
      updatedAt: now,
    })
  );
});




