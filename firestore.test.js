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

