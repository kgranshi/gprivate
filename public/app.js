import { GCHAT_CONTRACT } from "./shared-contract.js";
import { GCHAT_ROOM_THEMES } from "./room-themes.js";
import { initializeApp } from "https://www.gstatic.com/firebasejs/11.1.0/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithCredential,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut,
  onAuthStateChanged,
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-auth.js";
import {
  getFirestore,
  collection,
  doc,
  getDoc,
  getDocs,
  setDoc,
  addDoc,
  updateDoc,
  deleteDoc,
  query,
  where,
  onSnapshot,
  writeBatch,
  runTransaction,
  serverTimestamp,
} from "https://www.gstatic.com/firebasejs/11.1.0/firebase-firestore.js";

const cfg = window.GCHAT_CONFIG || {};
const LOCAL_FB_KEY = "gchat_web_firebase_override_v1";
const PRIMARY_ADMIN_EMAIL = (cfg.primaryAdminEmail || "koiralagopalpd@gmail.com").toLowerCase();
const DATABASE_ID = cfg.databaseId || "ai-studio-android-c6e7978b-290c-440c-88d3-2d26430be616";
const USERNAME_REGEX = /^[a-z0-9_.]{3,24}$/;
const RESERVED_USERNAMES = new Set(["admin", "g", "support", "system", "moderator"]);
const ONLINE_WINDOW_MS = 15 * 60_000;
const PRESENCE_RECENT_MS = 2 * 60_000;
const PRESENCE_HEARTBEAT_MS = 40_000;
const RING_TIMEOUT_MS = GCHAT_CONTRACT.limits.ringTimeoutMs;
const CONTRACT = GCHAT_CONTRACT;

const BUILT_IN_TRACKS = [
  { id: "midnight_lofi", title: "Midnight Lo-Fi Drift", artist: "G Private Synth", mood: "Warm & Slow", mp3Url: "" },
  { id: "rain_sanctuary", title: "Rain on Sanctuary Glass", artist: "Duo Ambient", mood: "Calm Rain", mp3Url: "" },
  { id: "warm_rhodes", title: "Warm Rhodes Dusk", artist: "Velvet Keys", mood: "Soulful", mp3Url: "" },
  { id: "starlight_pulse", title: "Starlight Pulse", artist: "Nocturne Echo", mood: "Dreamy", mp3Url: "" },
  { id: "ocean_horizon", title: "Ocean Horizon", artist: "Blue Hour", mood: "Meditative", mp3Url: "" },
];

// -------------------- Safe DOM Helpers --------------------
function $(id) {
  return document.getElementById(id);
}

function el(tag, props = {}, children = []) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (k === "class") node.className = v;
    else if (k === "text") node.textContent = v;
    else if (k === "onclick") node.addEventListener("click", v);
    else if (k === "style") node.setAttribute("style", v);
    else if (v !== undefined && v !== null) node.setAttribute(k, String(v));
  }
  const list = Array.isArray(children) ? children : [children];
  for (const c of list) {
    if (c == null) continue;
    node.appendChild(typeof c === "string" ? document.createTextNode(c) : c);
  }
  return node;
}

function clear(node) {
  while (node.firstChild) node.removeChild(node.firstChild);
}

let toastTimer = null;
function showToast(msg) {
  const t = $("toast");
  t.textContent = msg;
  t.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add("hidden"), 3200);
}

function showModal(builderFn) {
  const backdrop = $("modal-backdrop");
  const card = $("modal-card");
  clear(card);
  builderFn(card, () => backdrop.classList.add("hidden"));
  backdrop.classList.remove("hidden");
}

function closeModal() {
  $("modal-backdrop").classList.add("hidden");
}

$("modal-backdrop").addEventListener("click", (e) => {
  if (e.target === $("modal-backdrop")) closeModal();
});

// -------------------- Crypto Matching RoomCrypto.kt --------------------
async function sha256Hex(str) {
  const data = new TextEncoder().encode(str);
  const hash = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(hash))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function bytesToBase64(bytes) {
  let bin = "";
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  for (let i = 0; i < arr.length; i += 1) bin += String.fromCharCode(arr[i]);
  return btoa(bin);
}

function base64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) out[i] = bin.charCodeAt(i);
  return out;
}

async function deriveEpochKey(roomId, passcode, epoch) {
  const normalizedRoom = roomId.trim().toUpperCase();
  const salt = new TextEncoder().encode(`GPrivateRoom|${normalizedRoom}|epoch:${epoch}`);
  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(passcode.trim()),
    "PBKDF2",
    false,
    ["deriveKey"]
  );
  return crypto.subtle.deriveKey(
    { name: "PBKDF2", salt, iterations: 12000, hash: "SHA-256" },
    keyMaterial,
    { name: "AES-GCM", length: 256 },
    false,
    ["encrypt", "decrypt"]
  );
}


async function hashAppPassword(password, saltHex) {
  const salt = new TextEncoder().encode(`GChatVault|${saltHex}`);
  const material = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(password),
    "PBKDF2",
    false,
    ["deriveBits"],
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt, iterations: 24000, hash: "SHA-256" },
    material,
    256,
  );
  return Array.from(new Uint8Array(bits), (b) => b.toString(16).padStart(2, "0")).join("");
}

function generateVaultSaltHex() {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, "0")).join("");
}

async function encryptRoomText(plaintext, key, roomId, epoch) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aad = new TextEncoder().encode(`${roomId}|epoch:${epoch}`);
  const plainBytes = new TextEncoder().encode(plaintext);
  const cipher = await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData: aad, tagLength: 128 }, key, plainBytes);
  return { ciphertext: bytesToBase64(new Uint8Array(cipher)), iv: bytesToBase64(iv) };
}

async function decryptRoomText(ciphertextB64, ivB64, key, roomId, epoch) {
  const aad = new TextEncoder().encode(`${roomId}|epoch:${epoch}`);
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: base64ToBytes(ivB64), additionalData: aad, tagLength: 128 },
    key,
    base64ToBytes(ciphertextB64)
  );
  return new TextDecoder().decode(plain);
}

async function passcodeVerifierHash(roomId, passcode) {
  return sha256Hex(`${roomId.trim().toUpperCase()}:${passcode.trim()}`);
}

async function friendCodeForUid(uid) {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const hash = await sha256Hex(`FC|${uid}`);
  let code = "";
  for (let i = 0; i < 6; i += 1) {
    const val = parseInt(hash.slice(i * 2, i * 2 + 2), 16);
    code += chars[val % chars.length];
  }
  return `G-${code}`;
}

function generateId(prefix, len = 10) {
  const chars = "abcdefghijklmnopqrstuvwxyz0123456789";
  const bytes = crypto.getRandomValues(new Uint8Array(len));
  return `${prefix}_${Array.from(bytes, (b) => chars[b % chars.length]).join("")}`;
}

function generateRoomCode(prefix = "GPR") {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const bytes = crypto.getRandomValues(new Uint8Array(6));
  return `${prefix}${Array.from(bytes, (b) => chars[b % chars.length]).join("")}`;
}

function parseMp3Metadata(url) {
  try {
    const u = new URL(url);
    const rawFile = decodeURIComponent(u.pathname.split("/").pop() || "");
    const clean = rawFile.replace(/\.(mp3|m4a|wav|ogg|aac)$/i, "").replace(/[_]+/g, " ").trim();
    if (!clean) return { title: "New Track", artist: "G Chat Music" };
    if (clean.includes(" - ")) {
      const parts = clean.split(" - ");
      return { artist: parts[0].trim().slice(0, 60) || "G Chat Music", title: parts.slice(1).join(" - ").trim().slice(0, 80) || clean };
    }
    return { title: clean.slice(0, 80), artist: "Cloudflare R2" };
  } catch {
    return { title: "New Track", artist: "G Chat Music" };
  }
}

// -------------------- Firebase Bootstrap --------------------
function resolveFirebaseConfig() {
  try {
    const localRaw = localStorage.getItem(LOCAL_FB_KEY);
    if (localRaw) {
      const parsed = JSON.parse(localRaw);
      if (parsed && parsed.apiKey && parsed.projectId) return parsed;
    }
  } catch {
    // ignore invalid localStorage JSON
  }
  const c = cfg.firebaseConfig || {};
  if (c.apiKey && c.projectId && !String(c.apiKey).startsWith("REPLACE")) return c;
  return null;
}

if (cfg.apkDownloadUrl && cfg.apkDownloadUrl.startsWith("https://")) {
  const link = $("apk-download-link");
  link.href = cfg.apkDownloadUrl;
  link.classList.remove("hidden");
}

const resolvedFbConfig = resolveFirebaseConfig();
let firebaseApp = null;
let auth = null;
let db = null;

if (!resolvedFbConfig) {
  $("firebase-missing-banner").classList.remove("hidden");
  $("google-signin-btn").disabled = true;
} else {
  firebaseApp = initializeApp(resolvedFbConfig);
  auth = getAuth(firebaseApp);
  db = getFirestore(firebaseApp, DATABASE_ID);
  getRedirectResult(auth).catch((err) => {
    if (err?.message) {
      $("login-error").textContent = err.message;
      $("login-error").classList.remove("hidden");
    }
  });
}

// Native Android shell authentication adapter.
// The Android Credential Manager supplies a short-lived Google ID token; the
// Web Firebase SDK exchanges it with the same Firebase project and named DB.
window.GChatNativeAuth = Object.freeze({
  async signInWithGoogleIdToken(idToken) {
    if (!auth || !idToken || typeof idToken !== "string") {
      throw new Error("Native Google sign-in is unavailable.");
    }
    const credential = GoogleAuthProvider.credential(idToken);
    return signInWithCredential(auth, credential);
  },
  async signOut() {
    return signOutEverywhere();
  }
});


async function signOutEverywhere() {
  stopFriendRingtone();
  stopPrivateRoomRingtone();
  teardownWebRtc();
  teardownPrivateRoomRtc();
  if (state.user && db) {
    try {
      await setDoc(doc(db, CONTRACT.collections.presence, state.user.uid), {
        online: false,
        activityStatus: "",
        typingToId: "",
        typingAtMs: 0,
        lastSeenMs: Date.now(),
        updatedAt: serverTimestamp(),
      }, { merge: true });
    } catch {}
  }
  if (auth) await signOut(auth);
  if (window.GChatAndroid?.signOutNative) {
    const nativeSignOut = () => window.GChatAndroid.signOutNative(window.__GCHAT_NATIVE_BRIDGE_NONCE);
    if (window.__GCHAT_NATIVE_BRIDGE_NONCE) nativeSignOut();
    else window.addEventListener("gchat-native-bridge-ready", nativeSignOut, { once: true });
  }
}

 // -------------------- App State --------------------
const state = {
  user: null,
  isAdmin: false,
  myProfile: null,
  friendships: [],
  presenceMap: new Map(),
  familyRooms: [],
  catalogTracks: [],
  catalogGames: [],
  catalogThemes: [],
  supportAdminConfig: null,
  iceConfig: null,
  appUpdateConfig: null,
  sidebarTab: "friends",
  activeMode: null, // "friend" | "family" | "private"
  activeId: null,
  activeSubtab: "chat",
  messages: [],
  replyTo: null,
  familyPeers: [],
  privateRoom: null,
  privateSecret: null,
  privateKey: null,
  decryptedTexts: new Map(),
  privateMediaUrls: new Map(),
  voiceRecorder: null,
  voiceStream: null,
  voiceChunks: [],
  voiceTimer: null,
  // Call state
  callMinimized: false,
  activeWebGame: null,
  lastMusicSyncKey: "",
  youtubePlayer: null,
  youtubeApiLoading: false,
  lastWatchSyncKey: "",
  privateRoomPc: null,
  privateRoomSignalUnsub: null,
  processedPrivateSignals: new Set(),
  pendingPrivateIce: [],
  privateRoomCallMinimized: false,
  privateRingInterval: null,
  privateRingContext: null,
  privateRingTimeout: null,
  privateRingSession: "",
  privateNotifiedSession: "",
  typingEnabled: localStorage.getItem("gchat_typing_enabled") !== "false",
  moodSharingEnabled: localStorage.getItem("gchat_mood_sharing") !== "false",
  myMood: localStorage.getItem("gchat_my_mood") || "",
  lastTypingSentMs: 0,
  pc: null,
  localStream: null,
  facingMode: "user",
  micMuted: false,
  speakerOn: false,
  camOff: false,
  activeCallPairId: null,
  friendCallEpoch: 0,
  processedSignalIds: new Set(),
  pendingFriendIce: [],
  friendRingInterval: null,
  friendRingContext: null,
  friendNotifiedSession: "",
  lastActivityMs: Date.now(),
  offlineDueToInactivity: false,
  ringTimer: null,
  heartbeatTimer: null,
  unsubs: [],
  convUnsubs: [],
};

function syncNativeVaultCredentials(profile = state.myProfile) {
  if (
    profile?.passwordSalt &&
    profile?.passwordHash &&
    window.GChatAndroid?.saveLocalVaultCredentials &&
    window.__GCHAT_NATIVE_BRIDGE_NONCE
  ) {
    window.GChatAndroid.saveLocalVaultCredentials(
      window.__GCHAT_NATIVE_BRIDGE_NONCE,
      profile.username || "",
      profile.passwordSalt,
      profile.passwordHash,
    );
  }
}
window.GChatNativeBridgeReady = () => {
  syncNativeVaultCredentials();
  window.dispatchEvent(new Event("gchat-native-bridge-ready"));
};

if (window.GChatAndroid?.requestGoogleSignIn) {
  const nativeSignInButton = $("google-signin-btn");
  nativeSignInButton.disabled = true;
  nativeSignInButton.textContent = "Preparing secure sign-in…";
  window.addEventListener("gchat-native-bridge-ready", () => {
    nativeSignInButton.disabled = false;
    nativeSignInButton.textContent = "Continue with Google";
  }, { once: true });
}


function cleanupAllListeners() {
  if(state.privateRoomSignalUnsub){try{state.privateRoomSignalUnsub()}catch{}state.privateRoomSignalUnsub=null;}
  if(typeof clearPrivateMediaUrls==="function")clearPrivateMediaUrls();
  if(typeof stopFriendRingtone==="function")stopFriendRingtone();
  if(typeof stopPrivateRoomRingtone==="function")stopPrivateRoomRingtone();
  state.unsubs.forEach((u) => { try { u(); } catch {} });
  state.unsubs = [];
  cleanupConvListeners();
  clearInterval(state.heartbeatTimer);
  clearTimeout(state.ringTimer);
}

function cleanupConvListeners() {
  state.convUnsubs.forEach((u) => { try { u(); } catch {} });
  state.convUnsubs = [];
}

function isPresenceOnline(presence) {
  if (!presence || !presence.online) return false;
  const age = Date.now() - (presence.lastSeenMs || 0);
  return age >= -60_000 && age <= ONLINE_WINDOW_MS;
}

function formatPresenceStatus(presence) {
  if (!presence) return "Offline";
  if (isPresenceOnline(presence)) {
    if (presence.activityStatus === "PRIVATE") return "Busy in Private";
    const diffMin = Math.max(0, Math.floor((Date.now() - (presence.lastSeenMs || 0)) / 60_000));
    return (Date.now() - (presence.lastSeenMs || 0)) <= PRESENCE_RECENT_MS
      ? "Online now"
      : `Active ${diffMin}m ago • Online`;
  }
  const lastSeen = presence.lastSeenMs || 0;
  if (lastSeen <= 0) return "Offline";
  const diffMin = Math.max(0, Math.floor((Date.now() - lastSeen) / 60_000));
  if (diffMin < 1) return "Last seen just now";
  if (diffMin < 60) return `Last seen ${diffMin}m ago`;
  if (diffMin < 1440) return `Last seen ${Math.floor(diffMin / 60)}h ago`;
  return "Offline";
}

function resolveDisplayName(uid, fallback = "Friend") {
  const p = state.presenceMap.get(uid);
  if (p && p.displayName && p.displayName.trim()) return p.displayName.trim();
  if (fallback && fallback.trim()) return fallback.trim();
  return "Friend";
}

function getPartnerUid(f) {
  return f.requesterUid === state.user.uid ? f.recipientUid : f.requesterUid;
}

function getFriendshipNameFallback(f) {
  return f.requesterUid === state.user.uid ? f.recipientName : f.requesterName;
}

// -------------------- Local Web Config Override Modal --------------------
$("open-web-config-btn").addEventListener("click", () => {
  showModal((card, close) => {
    card.appendChild(el("h3", { text: "Configure Firebase Web SDK" }));
    card.appendChild(el("p", {
      class: "muted",
      text: "Paste your firebaseConfig JSON object from Firebase Console -> Project Settings -> Your Apps -> Web App."
    }));
    const ta = el("textarea", {
      class: "textarea",
      placeholder: '{"apiKey":"...","authDomain":"...","projectId":"...","appId":"..."}'
    });
    const existing = resolveFirebaseConfig();
    if (existing) ta.value = JSON.stringify(existing, null, 2);
    const err = el("div", { class: "error-box hidden" });
    const saveBtn = el("button", {
      class: "btn btn-primary",
      text: "Save & Reload",
      onclick: () => {
        try {
          const parsed = JSON.parse(ta.value.trim());
          if (!parsed.apiKey || !parsed.projectId) throw new Error("apiKey and projectId are required.");
          localStorage.setItem(LOCAL_FB_KEY, JSON.stringify(parsed));
          close();
          location.reload();
        } catch (e) {
          err.textContent = e.message || "Invalid JSON";
          err.classList.remove("hidden");
        }
      }
    });
    const clearBtn = el("button", {
      class: "btn btn-secondary btn-sm",
      text: "Reset Override",
      onclick: () => {
        localStorage.removeItem(LOCAL_FB_KEY);
        close();
        location.reload();
      }
    });
    card.append(ta, err, el("div", { style: "display:flex;gap:8px;justify-content:flex-end;" }, [clearBtn, saveBtn]));
  });
});

// -------------------- Google Sign-In --------------------
$("google-signin-btn").addEventListener("click", async () => {
  if (window.GChatAndroid?.requestGoogleSignIn) {
    $("login-error").classList.add("hidden");
    window.GChatAndroid.requestGoogleSignIn(window.__GCHAT_NATIVE_BRIDGE_NONCE);
    return;
  }
  if (!auth) return;
  $("login-error").classList.add("hidden");
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: "select_account" });
  try {
    await signInWithPopup(auth, provider);
  } catch (err) {
    if (err?.code === "auth/popup-blocked" || err?.code === "auth/operation-not-supported-in-this-environment") {
      await signInWithRedirect(auth, provider);
    } else {
      $("login-error").textContent = err?.message || "Google Sign-In failed.";
      $("login-error").classList.remove("hidden");
    }
  }
});

$("ob-signout-btn").addEventListener("click", () => window.GChatNativeAuth.signOut());

// -------------------- Auth Lifecycle & Admin Auto-Recognition --------------------
if (auth) {
  onAuthStateChanged(auth, async (user) => {
    cleanupAllListeners();
    state.user = user;
    if (!user) {
      $("login-view").classList.remove("hidden");
      $("onboarding-view").classList.add("hidden");
      $("app-view").classList.add("hidden");
      return;
    }

    const email = (user.email || "").trim().toLowerCase();
    state.isAdmin = email === PRIMARY_ADMIN_EMAIL;

    try {
      await bootstrapDirectory(user);
      if (state.isAdmin) {
        await setDoc(doc(db, CONTRACT.collections.appConfig, "support_admin"), {
          configId: "support_admin",
          adminUid: user.uid,
          displayName: "G Chat",
          updatedAt: serverTimestamp(),
        });
      }
      startGlobalListeners(user);
    } catch (e) {
      showToast(e?.message || "Initialization error");
    }
  });
}

async function bootstrapDirectory(user) {
  const uid = user.uid;
  const email = (user.email || "").trim().toLowerCase();
  const isPrimaryAdmin = email === PRIMARY_ADMIN_EMAIL;
  const userRef = doc(db, CONTRACT.collections.users, uid);
  const existingSnap = await getDoc(userRef);
  const existing = existingSnap.exists() ? existingSnap.data() : null;

  const existingUsername = existing?.username && USERNAME_REGEX.test(existing.username) ? existing.username : "";
  const targetAdminUsername = existingUsername || "g_chat";
  let canClaimAdminUsername = false;

  if (isPrimaryAdmin) {
    const uSnap = await getDoc(doc(db, CONTRACT.collections.usernames, targetAdminUsername));
    canClaimAdminUsername = !uSnap.exists() || uSnap.data()?.userId === uid;
  }

  const friendCode =
    isPrimaryAdmin && canClaimAdminUsername
      ? targetAdminUsername
      : existingUsername || existing?.friendCode || (await friendCodeForUid(uid));

  const persistedName = isPrimaryAdmin
    ? "G Chat"
    : (existing?.displayName && existing.displayName.trim()) || user.displayName || "Member";

  if (existing?.passwordSalt && existing?.passwordHash) syncNativeVaultCredentials(existing);

  const batch = writeBatch(db);
  if (!existingSnap.exists()) {
    batch.set(userRef, {
      userId: uid,
      displayName: persistedName,
      username: isPrimaryAdmin && canClaimAdminUsername ? targetAdminUsername : "",
      email,
      friendCode,
      ageVerified18Plus: true,
      acceptedTerms: isPrimaryAdmin,
      onboardingCompleted: isPrimaryAdmin,
      avatarBase64: "",
      passwordSalt: "",
      passwordHash: "",
      privatePresenceMode: "BUSY",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } else {
    const upd = { friendCode, updatedAt: serverTimestamp() };
    if (email && !existing.email) upd.email = email;
    if (isPrimaryAdmin) {
      upd.displayName = "G Chat";
      upd.acceptedTerms = true;
      upd.onboardingCompleted = true;
      upd.ageVerified18Plus = true;
      if (canClaimAdminUsername) upd.username = targetAdminUsername;
    } else if (!existing.displayName) {
      upd.displayName = persistedName;
    }
    batch.update(userRef, upd);
  }

  if (isPrimaryAdmin && canClaimAdminUsername) {
    batch.set(doc(db, CONTRACT.collections.usernames, targetAdminUsername), {
      username: targetAdminUsername,
      userId: uid,
      displayName: persistedName,
      friendCode,
      updatedAt: serverTimestamp(),
    });
  }

  const fcRef = doc(db, CONTRACT.collections.friendCodes, friendCode);
  const fcSnap = await getDoc(fcRef);
  if (!fcSnap.exists() || fcSnap.data()?.userId === uid) {
    batch.set(fcRef, { friendCode, userId: uid, displayName: persistedName, updatedAt: serverTimestamp() });
  }

  if (email) {
    const eHash = await sha256Hex(email);
    const eRef = doc(db, CONTRACT.collections.emailLookup, eHash);
    const eSnap = await getDoc(eRef);
    if (!eSnap.exists() || eSnap.data()?.userId === uid) {
      batch.set(eRef, { emailHash: eHash, userId: uid, displayName: persistedName, friendCode, updatedAt: serverTimestamp() });
    }
  }
  await batch.commit();
}

// -------------------- Onboarding Form --------------------
$("ob-submit-btn").addEventListener("click", async () => {
  const err = $("onboarding-error");
  err.classList.add("hidden");
  try {
    const user = state.user;
    if (!user) return;
    const displayName = $("ob-display-name").value.trim().slice(0, 60);
    const cleanUsername = $("ob-username").value.trim().replace(/^@/, "").toLowerCase();
    if (!displayName) throw new Error("Please enter a Display Name.");
    if (!USERNAME_REGEX.test(cleanUsername) || RESERVED_USERNAMES.has(cleanUsername)) {
      throw new Error("Username must be 3-24 lowercase letters, numbers, dots, or underscores.");
    }
    if (!$("ob-age-confirm").checked) throw new Error("Please accept the terms to continue.");
    const appPassword = $("ob-password").value;
    const confirmPassword = $("ob-confirm-password").value;
    if (appPassword.length < 4) throw new Error("App Password must be at least 4 characters.");
    if (appPassword !== confirmPassword) throw new Error("App Passwords do not match.");
    const passwordSalt = generateVaultSaltHex();
    const passwordHash = await hashAppPassword(appPassword, passwordSalt);

    const uRef = doc(db, CONTRACT.collections.usernames, cleanUsername);
    const fcRef = doc(db, CONTRACT.collections.friendCodes, cleanUsername);
    const userRef = doc(db, CONTRACT.collections.users, user.uid);
    const eHash = user.email ? await sha256Hex(user.email.trim().toLowerCase()) : "";

    await runTransaction(db, async (tx) => {
      const uSnap = await tx.get(uRef);
      const userSnap = await tx.get(userRef);
      const fcSnap = await tx.get(fcRef);
      if (uSnap.exists() && uSnap.data()?.userId !== user.uid) {
        throw new Error(`@${cleanUsername} is already taken.`);
      }
      if (fcSnap.exists() && fcSnap.data()?.userId !== user.uid) {
        throw new Error("Friend code already claimed.");
      }
      const oldUsername = userSnap.data()?.username;
      if (oldUsername && oldUsername !== cleanUsername) {
        tx.delete(doc(db, CONTRACT.collections.usernames, oldUsername));
      }
      tx.set(uRef, {
        username: cleanUsername,
        userId: user.uid,
        displayName,
        friendCode: cleanUsername,
        updatedAt: serverTimestamp(),
      });
      tx.set(fcRef, {
        friendCode: cleanUsername,
        userId: user.uid,
        displayName,
        updatedAt: serverTimestamp(),
      });
      if (eHash) {
        tx.set(doc(db, CONTRACT.collections.emailLookup, eHash), {
          emailHash: eHash,
          userId: user.uid,
          displayName,
          friendCode: cleanUsername,
          updatedAt: serverTimestamp(),
        });
      }
      tx.update(userRef, {
        displayName,
        username: cleanUsername,
        friendCode: cleanUsername,
        acceptedTerms: true,
        onboardingCompleted: true,
        ageVerified18Plus: true,
        passwordSalt,
        passwordHash,
        updatedAt: serverTimestamp(),
      });
    });
    syncNativeVaultCredentials({ username: cleanUsername, passwordSalt, passwordHash });
    showToast("Welcome to G Chat!");
  } catch (e) {
    err.textContent = e?.message || "Could not complete setup.";
    err.classList.remove("hidden");
  }
});

// -------------------- Global Firestore Listeners --------------------
function startGlobalListeners(user) {
  const uid = user.uid;

  // 1. My Profile
  state.unsubs.push(
    onSnapshot(doc(db, CONTRACT.collections.users, uid), (snap) => {
      state.myProfile = snap.exists() ? { id: snap.id, ...snap.data() } : null;
      const p = state.myProfile;
      syncNativeVaultCredentials(p);

      if (p?.banned) {
        $("login-error").textContent = p.banReason || "This account is suspended.";
        $("login-error").classList.remove("hidden");
        signOutEverywhere();
        return;
      }

      if (!state.isAdmin && (!p || !p.onboardingCompleted)) {
        $("login-view").classList.add("hidden");
        $("app-view").classList.add("hidden");
        $("onboarding-view").classList.remove("hidden");
        if (!$("ob-display-name").value && p?.displayName) $("ob-display-name").value = p.displayName;
        return;
      }

      $("login-view").classList.add("hidden");
      $("onboarding-view").classList.add("hidden");
      $("app-view").classList.remove("hidden");

      const liveName = state.isAdmin ? "G Chat" : p?.displayName || "Member";
      const liveHandle = state.isAdmin ? "@g_chat" : p?.username ? `@${p.username}` : p?.friendCode || "";
      $("my-display-name").textContent = liveName;
      $("my-username-line").textContent = liveHandle;
      $("my-avatar-letter").textContent = liveName.charAt(0).toUpperCase();
      $("admin-badge").classList.toggle("hidden", !state.isAdmin);
      $("open-admin-btn").classList.toggle("hidden", !state.isAdmin);

      syncPresenceHeartbeat();
    })
  );

  // 2. Friendships
  state.unsubs.push(
    onSnapshot(query(collection(db, CONTRACT.collections.friendships), where("memberUids", "array-contains", uid)), (snap) => {
      state.friendships = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      renderSidebar();
      checkIncomingOrRingingCalls();
      syncPresenceHeartbeat();
    })
  );

  // 3. Family Rooms
  state.unsubs.push(
    onSnapshot(query(collection(db, CONTRACT.collections.familyRooms), where("memberUids", "array-contains", uid)), (snap) => {
      state.familyRooms = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      renderSidebar();
      if (state.activeMode === "family" && state.activeId) {
        renderActiveHeader();
        renderRoomMusicState();
      }
    })
  );

  // 4. Support Admin Config
  state.unsubs.push(
    onSnapshot(doc(db, CONTRACT.collections.appConfig, "support_admin"), (snap) => {
      state.supportAdminConfig = snap.exists() ? snap.data() : null;
    })
  );

  // 5. Catalog Tracks
  state.unsubs.push(
    onSnapshot(query(collection(db, "catalog_tracks"), where("active", "==", true)), (snap) => {
      state.catalogTracks = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      if (state.activeMode === "family" || state.activeMode === "private") {
        renderMusicTracksList();
      }
    })
  );

  // 5b. Admin-curated game catalog shared with Android
  state.unsubs.push(
    onSnapshot(query(collection(db, CONTRACT.collections.catalogGames), where("active", "==", true)), (snap) => {
      state.catalogGames = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      if (state.activeMode === "private") renderGamesList();
    })
  );

  // Shared admin-curated themes
  state.unsubs.push(
    onSnapshot(query(collection(db, CONTRACT.collections.catalogThemes), where("active", "==", true)), (snap) => {
      state.catalogThemes = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      if(state.activeMode==="private"||state.activeMode==="family")applyRoomTheme();
    })
  );

  // 6. WebRTC ICE & App Update Config
  state.unsubs.push(
    onSnapshot(doc(db, CONTRACT.collections.appConfig, "webrtc_ice"), (snap) => {
      state.iceConfig = snap.exists() ? snap.data() : null;
      if(state.isAdmin && !state.iceConfig?.meteredApiUrl) {
        setDoc(doc(db, CONTRACT.collections.appConfig,"webrtc_ice"),{meteredApiUrl:"https://gchat-turn.kgranshi.workers.dev/turn-credentials",updatedAt:serverTimestamp()},{merge:true}).catch(e=>console.warn("Could not save default TURN endpoint",e));
      }
    })
  );
  state.unsubs.push(
    onSnapshot(doc(db, CONTRACT.collections.appConfig, "app_update"), (snap) => {
      state.appUpdateConfig = snap.exists() ? snap.data() : null;
      const url = state.appUpdateConfig?.updateUrl;
      if (url && url.startsWith("https://")) {
        const link = $("apk-download-link");
        link.href = url;
        link.classList.remove("hidden");
      }
    })
  );

  // 7. Peer Presence Listener (friends + family members + admin)
  state.unsubs.push(
    onSnapshot(query(collection(db, CONTRACT.collections.presence), where("friendUids", "array-contains", uid)), (snap) => {
      snap.docs.forEach((d) => state.presenceMap.set(d.id, d.data()));
      renderSidebar();
      if (state.activeMode === "friend" || state.activeMode === "private") { renderActiveHeader(); renderMessages(); }
    })
  );

  clearInterval(state.heartbeatTimer);
  state.lastActivityMs = Date.now();
  state.offlineDueToInactivity = false;
  state.heartbeatTimer = setInterval(syncPresenceHeartbeat, PRESENCE_HEARTBEAT_MS);
}

function recordWebActivity() {
  state.lastActivityMs = Date.now();
  if (state.offlineDueToInactivity && state.user) {
    state.offlineDueToInactivity = false;
    syncPresenceHeartbeat();
  }
}

["pointerdown", "keydown", "touchstart"].forEach((evName) => {
  window.addEventListener(evName, () => recordWebActivity(), { passive: true });
});

document.addEventListener("visibilitychange", () => {
  if (!document.hidden && state.user) {
    state.lastActivityMs = Date.now();
    state.offlineDueToInactivity = false;
    syncPresenceHeartbeat();
  }
});

async function syncPresenceHeartbeat() {
  if (!state.user || !state.myProfile) return;
  const uid = state.user.uid;
  const now = Date.now();
  const hasAnyCall =
    state.friendships.some((f) => f.status === "ACCEPTED" && f.call?.callStatus && f.call.callStatus !== "IDLE") ||
    Boolean(state.privateRoom?.call?.callStatus && state.privateRoom.call.callStatus !== "IDLE");
  if (hasAnyCall) {
    state.lastActivityMs = now;
  }
  const isWithinWindow = (now - state.lastActivityMs) <= ONLINE_WINDOW_MS;
  if (!isWithinWindow && state.offlineDueToInactivity) return;
  state.offlineDueToInactivity = !isWithinWindow;

  const friendUids = Array.from(
    new Set([
      ...state.friendships.flatMap((f) => f.memberUids || []),
      ...state.familyRooms.flatMap((r) => r.memberUids || []),
    ].filter((id) => id && id !== uid))
  );
  const myName = state.isAdmin ? "G Chat" : state.myProfile.displayName || "Member";
  try {
    await setDoc(doc(db, CONTRACT.collections.presence, uid), {
      userId: uid,
      displayName: myName,
      username: state.myProfile.username || "",
      avatarBase64: state.myProfile.avatarBase64 || "",
      activityStatus: state.activeMode === "private" && isWithinWindow ? "PRIVATE" : "",
      online: isWithinWindow,
      lastSeenMs: now,
      friendUids,
      updatedAt: serverTimestamp(),
    });
  } catch {
    // ignore transient presence errors
  }
}

// -------------------- Sidebar Tabs & Rendering --------------------
$("tab-friends-btn").addEventListener("click", () => {
  state.sidebarTab = "friends";
  $("tab-friends-btn").classList.add("active");
  $("tab-family-btn").classList.remove("active");
  $("sidebar-friends").classList.remove("hidden");
  $("sidebar-family").classList.add("hidden");
});

$("tab-family-btn").addEventListener("click", () => {
  state.sidebarTab = "family";
  $("tab-family-btn").classList.add("active");
  $("tab-friends-btn").classList.remove("active");
  $("sidebar-family").classList.remove("hidden");
  $("sidebar-friends").classList.add("hidden");
});

function renderSidebar() {
  if (!state.user) return;
  const uid = state.user.uid;

  // Hide "Talking with G Chat" support thread from Friend List for non-admins (moved into Settings!)
  const acceptedFriends = state.friendships.filter(
    (f) => f.status === "ACCEPTED" && (state.isAdmin || !f.isAdminSupport)
  );
  const incoming = state.friendships.filter(
    (f) => f.status === "PENDING" && f.recipientUid === uid
  );

  $("tab-friends-btn").textContent = `Friends (${acceptedFriends.length})`;
  $("tab-family-btn").textContent = `Family (${state.familyRooms.length})`;

  // Incoming Friend Requests
  const reqBox = $("incoming-requests-box");
  clear(reqBox);
  if (incoming.length > 0) {
    reqBox.classList.remove("hidden");
    incoming.forEach((req) => {
      const name = resolveDisplayName(req.requesterUid, req.requesterName);
      reqBox.appendChild(
        el("div", { class: "card" }, [
          el("div", { class: "friend-name", text: `Friend Request: ${name}` }),
          el("div", { style: "display:flex;gap:8px;" }, [
            el("button", { class: "btn btn-emerald btn-sm", text: "Accept", onclick: () => acceptFriend(req) }),
            el("button", { class: "btn btn-danger btn-sm", text: "Decline", onclick: () => deleteDoc(doc(db, CONTRACT.collections.friendships, req.id)) }),
          ]),
        ])
      );
    });
  } else {
    reqBox.classList.add("hidden");
  }

  // Accepted Friends List
  const fBox = $("friends-list-box");
  clear(fBox);
  if (acceptedFriends.length === 0) {
    fBox.appendChild(el("div", { class: "card" }, [
      el("div", { class: "muted", text: "No friends yet. Add a friend above or open Talking with G Chat in Settings." })
    ]));
  } else {
    acceptedFriends.forEach((f) => {
      const pUid = getPartnerUid(f);
      const pPres = state.presenceMap.get(pUid);
      const pName = resolveDisplayName(pUid, getFriendshipNameFallback(f));
      const online = isPresenceOnline(pPres);
      const isSelected = state.activeMode === "friend" && state.activeId === f.id;

      const card = el("div", { class: `card ${isSelected ? "selected" : ""}` }, [
        el("div", { class: "card-row", style: "cursor:pointer;", onclick: () => openFriendChat(f.id) }, [
          el("div", { style: "min-width:0;" }, [
            el("div", { class: "friend-name", text: pName }),
            el("div", {
              class: "friend-sub",
              text: formatPresenceStatus(pPres),
            }),
          ]),
          el("span", {
            class: `pill ${online ? "pill-emerald" : "pill-muted"}`,
            text: online ? "Live" : "Offline",
          }),
        ]),
        el("div", { style: "display:flex;gap:6px;flex-wrap:wrap;" }, [
          el("button", { class: "btn btn-secondary btn-sm", text: "Chat", onclick: () => openFriendChat(f.id) }),
          el("button", { class: "btn btn-secondary btn-sm", text: "Audio", onclick: () => startFriendCall(f, "VOICE") }),
          el("button", { class: "btn btn-primary btn-sm", text: "Video", onclick: () => startFriendCall(f, "VIDEO") }),
        ]),
      ]);
      fBox.appendChild(card);
    });
  }

  // Family Rooms List (always show who the ../4 members are!)
  const famBox = $("family-list-box");
  clear(famBox);
  if (state.familyRooms.length === 0) {
    famBox.appendChild(el("div", { class: "card" }, [
      el("div", { class: "muted", text: "No Family Rooms yet. Create one above (up to 4 members)." })
    ]));
  } else {
    state.familyRooms.forEach((room) => {
      const uids = room.memberUids || [];
      const names = uids.map((m) =>
        m === uid ? "You" : resolveDisplayName(m, room.memberNames?.[m] || "Member")
      );
      const selected = state.activeMode === "family" && state.activeId === room.id;
      famBox.appendChild(
        el("div", {
          class: `card ${selected ? "selected" : ""}`,
          style: "cursor:pointer;",
          onclick: () => openFamilyRoom(room.id),
        }, [
          el("div", { class: "card-row" }, [
            el("div", { class: "friend-name", text: room.roomName || "Family Room" }),
            el("span", { class: "pill", text: `${uids.length}/4` }),
          ]),
          el("div", { class: "friend-sub", text: `Members: ${names.join(", ")}` }),
        ])
      );
    });
  }
}

// -------------------- Friend Actions --------------------
$("add-friend-btn").addEventListener("click", async () => {
  const raw = $("add-friend-input").value.trim();
  if (!raw || !state.user) return;
  try {
    const uid = state.user.uid;
    let targetUid = "";
    let targetName = "Friend";

    if (raw.includes("@") && !raw.startsWith("@") && raw.split("@")[1]?.includes(".")) {
      const h = await sha256Hex(raw.toLowerCase());
      const s = await getDoc(doc(db, CONTRACT.collections.emailLookup, h));
      if (!s.exists()) throw new Error("No user found with that Gmail.");
      targetUid = s.data().userId;
      targetName = s.data().displayName || "Friend";
    } else {
      const cleanU = raw.replace(/^@/, "").toLowerCase();
      let s = USERNAME_REGEX.test(cleanU) ? await getDoc(doc(db, CONTRACT.collections.usernames, cleanU)) : null;
      if (s && s.exists()) {
        targetUid = s.data().userId;
        targetName = s.data().displayName || "Friend";
      } else {
        const code = raw.replace(/^@/, "");
        let fc = await getDoc(doc(db, CONTRACT.collections.friendCodes, code));
        if (!fc.exists()) fc = await getDoc(doc(db, CONTRACT.collections.friendCodes, code.toUpperCase()));
        if (!fc.exists()) throw new Error(`No user found for ${raw}`);
        targetUid = fc.data().userId;
        targetName = fc.data().displayName || "Friend";
      }
    }

    if (!targetUid || targetUid === uid) throw new Error("Cannot add yourself.");
    const sorted = [uid, targetUid].sort();
    const pairId = `${sorted[0]}_${sorted[1]}`;
    const existing = await getDoc(doc(db, CONTRACT.collections.friendships, pairId));
    if (existing.exists()) throw new Error("Friendship or request already exists.");

    const myName = state.isAdmin ? "G Chat" : state.myProfile?.displayName || "Member";
    await setDoc(doc(db, CONTRACT.collections.friendships, pairId), {
      memberUids: sorted,
      requesterUid: uid,
      requesterName: myName,
      recipientUid: targetUid,
      recipientName: targetName,
      status: "PENDING",
      isAdminSupport: false,
      call: { callStatus: "IDLE", callType: "VOICE", callerUid: "", callerName: "", callerMuted: false, calleeMuted: false, cameraOn: false, videoPausedForGame: false, wasVideoBeforeGame: false, startedEpochMillis: 0 },
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    $("add-friend-input").value = "";
    showToast(`Friend request sent to ${targetName}!`);
  } catch (e) {
    showToast(e?.message || "Failed to add friend.");
  }
});

async function acceptFriend(req) {
  await updateDoc(doc(db, CONTRACT.collections.friendships, req.id), { status: "ACCEPTED", updatedAt: serverTimestamp() });
  await syncPresenceHeartbeat();
  showToast("Friend request accepted!");
}

async function openSupportChatInSettings() {
  if (!state.user || state.isAdmin) return;
  const uid = state.user.uid;
  const adminUid = state.supportAdminConfig?.adminUid;
  if (!adminUid) {
    showToast("G Chat Support is not initialized yet. Admin needs to sign in once.");
    return;
  }
  const sorted = [uid, adminUid].sort();
  const pairId = `${sorted[0]}_${sorted[1]}`;
  const ref = doc(db, CONTRACT.collections.friendships, pairId);
  const snap = await getDoc(ref);
  if (!snap.exists()) {
    const myName = state.myProfile?.displayName || "Member";
    await setDoc(ref, {
      memberUids: sorted,
      requesterUid: adminUid,
      requesterName: "G Chat",
      recipientUid: uid,
      recipientName: myName,
      status: "ACCEPTED",
      isAdminSupport: true,
      call: { callStatus: "IDLE", callType: "VOICE", callerUid: "", callerName: "", callerMuted: false, calleeMuted: false, cameraOn: false, videoPausedForGame: false, wasVideoBeforeGame: false, startedEpochMillis: 0 },
      privateInviteStatus: "NONE",
      privateInviteByUid: "",
      privateInviteByName: "",
      privateRoomId: "",
      privateAutoKey: "",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }
  closeModal();
  openFriendChat(pairId);
}

async function deletePrivateRoomSubcollection(roomId, subcollectionName) {
  const q=query(collection(db, CONTRACT.collections.rooms,roomId,subcollectionName),where("memberUids","array-contains",state.user.uid));
  const snap=await getDocs(q);
  for(let i=0;i<snap.docs.length;i+=400){const batch=writeBatch(db);snap.docs.slice(i,i+400).forEach(d=>batch.delete(d.ref));await batch.commit();}
}
async function resetPrivateRoomData() {
  const room=state.privateRoom;if(!room)return;
  if(!confirm("Reset this Private Room for both devices? All messages and shared media will be deleted. The room will remain open."))return;
  try{
    await deletePrivateRoomSubcollection(room.roomCode,"messages");
    await deletePrivateRoomSubcollection(room.roomCode,"media_chunks");
    await deletePrivateRoomSubcollection(room.roomCode,"call_signals");
    await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{
      epoch:(room.epoch||1)+1,lastResetByUid:state.user.uid,
      music:{trackId:"midnight_lofi",trackTitle:"Midnight Lo-Fi Drift",artist:"G Private Synth",playing:false,positionSec:0,updatedByUid:state.user.uid,updatedByName:state.myProfile?.displayName||"Member"},
      watch:{videoUrl:"",videoId:"",title:"",playing:false,positionSec:0,updatedByUid:"",updatedByName:""},
      call:{callStatus:"IDLE",callType:"VOICE",callerUid:"",callerName:"",callerMuted:false,calleeMuted:false,cameraOn:false,videoPausedForGame:false,wasVideoBeforeGame:false,startedEpochMillis:0},
      game:{gameType:"NONE",gameStatus:"IDLE",proposedByUid:"",proposedByName:"",turnUid:"",board:"",winnerUid:"",playerOneScore:0,playerTwoScore:0},
      updatedAt:serverTimestamp()
    });
    state.messages=[];state.decryptedTexts.clear();clearPrivateMediaUrls();showToast("Private Room reset for both devices.");
  }catch(e){showToast(e.message||"Room reset failed.");}
}
async function exitAndClearPrivateRoom({signOutAfter=false}={}) {
  const room=state.privateRoom;if(!room)return;
  if(!confirm("Exit and permanently clear this Private Room for both devices? All room messages, photos, videos, voice notes and call history will be deleted."))return;
  try{
    await deletePrivateRoomSubcollection(room.roomCode,"messages");
    await deletePrivateRoomSubcollection(room.roomCode,"media_chunks");
    await deletePrivateRoomSubcollection(room.roomCode,"call_signals");
    cleanupConvListeners();
    if(state.privateRoomSignalUnsub){state.privateRoomSignalUnsub();state.privateRoomSignalUnsub=null;}
    await deleteDoc(doc(db, CONTRACT.collections.rooms,room.roomCode));
    let pairId="";
    if((room.memberUids||[]).length===2){
      const f=state.friendships.find(x=>(x.memberUids||[]).length===2&&room.memberUids.every(uid=>x.memberUids.includes(uid)));
      if(f){pairId=f.id;if(f.privateRoomId===room.roomCode)await updateDoc(doc(db, CONTRACT.collections.friendships,f.id),{privateInviteStatus:"NONE",privateInviteByUid:"",privateInviteByName:"",privateRoomId:"",privateAutoKey:"",updatedAt:serverTimestamp()});}
    }
    teardownPrivateRoomRtc();clearPrivateMediaUrls();try{state.youtubePlayer?.stopVideo?.();}catch{}state.lastWatchSyncKey="";updatePrivatePresenceTyping(false);state.privateRoom=null;state.privateKey=null;state.privateSecret=null;state.messages=[];state.decryptedTexts.clear();
    if(signOutAfter){await signOutEverywhere();return;}
    if(pairId)openFriendChat(pairId);else{$("active-conversation-pane").classList.add("hidden");$("empty-pane-placeholder").classList.remove("hidden");$("workspace").classList.remove("chat-open");state.activeMode=null;state.activeId=null;}
    showToast("Private Room and its shared data were cleared on both devices.");
  }catch(e){showToast(e.message||"Could not clear Private Room.");}
}

function openPrivateRoomSettings() {
  const room=state.privateRoom;if(!room)return;
  showModal((card,close)=>{
    card.appendChild(el("h3",{text:"Private Room Settings"}));
    const name=el("input",{class:"input",maxlength:"50",value:room.roomName||"Our Private Room",placeholder:"Room name"});
    const wallpaper=el("input",{class:"input",maxlength:"500",value:room.customWallpaperUrl||"",placeholder:"https:// wallpaper image URL"});
    const theme=el("select",{class:"input"});
    [["MIDNIGHT_OBSIDIAN","Midnight Obsidian"],["VELVET_ROSE","Velvet Rose"],["EMERALD_SANCTUARY","Emerald Sanctuary"],["SUNSET_EMBER","Sunset Ember"],["ARCTIC_SLATE","Arctic Slate"]].forEach(([v,t])=>theme.appendChild(el("option",{value:v,text:t})));
    state.catalogThemes.filter(t=>(t.audienceScope!=="FAMILY_ONLY")&&(t.audienceScope!=="PRIVATE_ADULT"||state.myProfile?.ageVerified18Plus===true)).forEach(t=>theme.appendChild(el("option",{value:t.themeId,text:t.name||t.themeId})));
    theme.value=room.themeId||"MIDNIGHT_OBSIDIAN";
    const preview=el("input",{type:"checkbox"});preview.checked=room.notificationPreviewsEnabled===true;
    const browserNotif=el("button",{class:"btn btn-secondary btn-sm",text:"Enable browser call notifications",onclick:async()=>{if(!("Notification"in window))return showToast("This browser does not support notifications.");const permission=await Notification.requestPermission();showToast(permission==="granted"?"Call notifications enabled.":"Notification permission not granted.");}});
    const typing=el("input",{type:"checkbox"});typing.checked=state.typingEnabled;
    const moodSharing=el("input",{type:"checkbox"});moodSharing.checked=state.moodSharingEnabled;
    const mood=el("input",{class:"input",maxlength:"40",value:state.myMood,placeholder:"Your mood/status (optional)"});
    card.appendChild(el("label",{class:"field-label"},[el("span",{class:"muted",text:"Room name"}),name]));
    card.appendChild(el("label",{class:"field-label"},[el("span",{class:"muted",text:"Shared theme"}),theme]));
    card.appendChild(el("label",{class:"field-label"},[el("span",{class:"muted",text:"Custom wallpaper HTTPS URL"}),wallpaper]));
    card.appendChild(el("label",{class:"card-row"},[el("span",{text:"Show notification previews"}),preview]));
    card.appendChild(browserNotif);
    card.appendChild(el("label",{class:"card-row"},[el("span",{text:"Typing indicator"}),typing]));
    card.appendChild(el("label",{class:"card-row"},[el("span",{text:"Share mood"}),moodSharing]));
    card.appendChild(el("label",{class:"field-label"},[el("span",{class:"muted",text:"Mood / status"}),mood]));
    card.appendChild(el("div",{class:"card"},[
      el("strong",{text:"Shared data controls"}),
      el("p",{class:"muted",text:"Reset deletes shared messages and media but keeps this room. Exit & Clear deletes the room for both devices."}),
      el("div",{class:"card-row"},[
        el("button",{class:"btn btn-secondary btn-sm",text:"Reset Room Data",onclick:()=>resetPrivateRoomData()}),
        el("button",{class:"btn btn-danger btn-sm",text:"Exit & Clear",onclick:()=>{close();exitAndClearPrivateRoom()}})
      ])
    ]));
    card.appendChild(el("div",{class:"card-row"},[
      el("button",{class:"btn btn-secondary",text:"Cancel",onclick:close}),
      el("button",{class:"btn btn-primary",text:"Save Room Settings",onclick:async()=>{
        const cleanWallpaper=wallpaper.value.trim();
        if(cleanWallpaper && !cleanWallpaper.startsWith("https://"))return showToast("Wallpaper must start with https://");
        try{
          await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{roomName:name.value.trim().slice(0,50)||"Our Private Room",themeId:theme.value,customWallpaperUrl:cleanWallpaper,notificationPreviewsEnabled:preview.checked,updatedAt:serverTimestamp()});
          state.typingEnabled=typing.checked;state.moodSharingEnabled=moodSharing.checked;state.myMood=mood.value.trim().slice(0,40);
          localStorage.setItem("gchat_typing_enabled",String(state.typingEnabled));localStorage.setItem("gchat_mood_sharing",String(state.moodSharingEnabled));localStorage.setItem("gchat_my_mood",state.myMood);
          await setDoc(doc(db, CONTRACT.collections.presence,state.user.uid),{mood:state.moodSharingEnabled?state.myMood:"",typingToId:"",typingAtMs:0,lastSeenMs:Date.now(),updatedAt:serverTimestamp()},{merge:true});
          close();showToast("Private Room settings saved.");
        }catch(e){showToast(e.message||"Could not save room settings.");}
      }})
    ]));
  });
}

// -------------------- Open Conversations --------------------
$("mobile-back-btn").addEventListener("click", () => {
  $("workspace").classList.remove("chat-open");
});

function switchSubtab(tab) {
  state.activeSubtab = tab;
  document.querySelectorAll(".room-subtab").forEach((b) => {
    b.classList.toggle("active", b.dataset.subtab === tab);
  });
  $("subview-chat").classList.toggle("hidden", tab !== "chat");
  $("subview-music").classList.toggle("hidden", tab !== "music");
  $("subview-games").classList.toggle("hidden", tab !== "games");
}

document.querySelectorAll(".room-subtab").forEach((btn) => {
  btn.addEventListener("click", () => switchSubtab(btn.dataset.subtab));
});

const BUILTIN_ROOM_THEMES=GCHAT_ROOM_THEMES;
function applyRoomTheme(){
 const room=state.activeMode==="private"?state.privateRoom:state.activeMode==="family"?state.familyRooms.find(r=>r.id===state.activeId):null;
 const id=room?.themeId||"MIDNIGHT_OBSIDIAN";
 const custom=state.catalogThemes.find(t=>t.themeId===id&&(state.activeMode==="family"?t.audienceScope!=="PRIVATE_ADULT":t.audienceScope!=="FAMILY_ONLY")&&(t.audienceScope!=="PRIVATE_ADULT"||state.myProfile?.ageVerified18Plus===true));
 const base=BUILTIN_ROOM_THEMES[id]||BUILTIN_ROOM_THEMES.MIDNIGHT_OBSIDIAN;
 const color=custom?{bg:custom.bgHex||base.bg,glow:custom.bgGlowHex||base.glow,surface:base.surface,elevated:base.elevated,bright:base.bright,text:base.text,muted:base.muted,primary:custom.primaryHex||base.primary,secondary:custom.secondaryHex||base.secondary,mine:custom.myBubbleHex||base.mine,mineText:custom.myTextHex||base.mineText,partner:custom.partnerBubbleHex||base.partner,partnerText:custom.partnerTextHex||base.partnerText,input:custom.inputBarHex||base.surface}:base;
 const root=document.documentElement;
 root.style.setProperty("--bg",color.bg);root.style.setProperty("--bg-glow",color.glow);
 root.style.setProperty("--surface",color.surface);root.style.setProperty("--surface-elevated",color.elevated);root.style.setProperty("--surface-bright",color.bright);
 root.style.setProperty("--text",color.text);root.style.setProperty("--text-muted",color.muted);root.style.setProperty("--primary",color.primary);root.style.setProperty("--primary-strong",color.primary);root.style.setProperty("--secondary",color.secondary);
 root.style.setProperty("--my-bubble",color.mine);root.style.setProperty("--my-text",color.mineText);root.style.setProperty("--partner-bubble",color.partner);root.style.setProperty("--partner-text",color.partnerText);root.style.setProperty("--input-bar",color.input||color.surface);
 const wallpaper=room?.customWallpaperUrl||custom?.wallpaperUrl||"";
 document.body.style.backgroundImage=wallpaper.startsWith("https://")?'linear-gradient(rgba(8,10,18,.48),rgba(8,10,18,.58)),url("'+wallpaper+'")':"";
 document.body.style.backgroundSize=wallpaper?"cover":"";document.body.style.backgroundPosition=wallpaper?"center":"";
}

function renderActiveHeader() {
  applyRoomTheme();
  const uid = state.user.uid;
  const actBox = $("conv-actions");
  clear(actBox);
  $("family-member-strip").classList.add("hidden");
  $("room-subtabs").classList.add("hidden");
  $("conv-badge").classList.add("hidden");

  if (state.activeMode === "friend") {
    const f = state.friendships.find((x) => x.id === state.activeId);
    if (!f) return;
    const pUid = getPartnerUid(f);
    const pPres = state.presenceMap.get(pUid);
    const pName = f.isAdminSupport && !state.isAdmin ? "G Chat" : resolveDisplayName(pUid, getFriendshipNameFallback(f));

    $("conv-title").textContent = pName;
    $("conv-subtitle").textContent = formatPresenceStatus(pPres);
    switchSubtab("chat");

    actBox.append(
      el("button", { class: "btn btn-secondary btn-sm", text: "Audio", onclick: () => startFriendCall(f, "VOICE") }),
      el("button", { class: "btn btn-primary btn-sm", text: "Video", onclick: () => startFriendCall(f, "VIDEO") }),
      el("button", { class: "btn btn-secondary btn-sm", text: "Go Private", onclick: () => startOrJoinPrivateRoom(f) })
    );
  } else if (state.activeMode === "family") {
    const room = state.familyRooms.find((r) => r.id === state.activeId);
    if (!room) return;
    const uids = room.memberUids || [];
    $("conv-title").textContent = room.roomName || "Family Room";
    $("conv-subtitle").textContent = `Room ${room.roomCode || room.id}`;
    const badge = $("conv-badge");
    badge.textContent = `${uids.length}/4 Members`;
    badge.classList.remove("hidden");
    badge.style.cursor = "pointer";
    badge.onclick = () => showFamilyMembersModal(room);

    $("room-subtabs").classList.remove("hidden");
    const strip = $("family-member-strip");
    clear(strip);
    strip.classList.remove("hidden");
    uids.forEach((mUid) => {
      const mName = resolveDisplayName(mUid, room.memberNames?.[mUid] || "Member");
      const peer = state.familyPeers.find((p) => p.uid === mUid);
      const label = `${mUid === uid ? `${mName} (You)` : mName}${mUid === room.ownerUid ? " ★" : ""}${peer ? (peer.micMuted ? " 🔇" : " 🎙") : ""}`;
      strip.appendChild(el("span", { class: "member-chip", text: label, onclick: () => showFamilyMembersModal(room) }));
    });
    if (uids.length < 4) {
      actBox.appendChild(el("button", { class: "btn btn-primary btn-sm", text: "+ Invite Friend", onclick: () => showInviteToFamilyModal(room) }));
    }
    actBox.appendChild(el("button", { class: "btn btn-secondary btn-sm", text: "Members", onclick: () => showFamilyMembersModal(room) }));
  } else if (state.activeMode === "private") {
    const r = state.privateRoom;
    $("conv-title").textContent = r?.roomName || "Private Room";
    const partnerMood=state.moodSharingEnabled?(state.presenceMap.get(privateRoomPartnerUid())?.mood||""):"";
    $("conv-subtitle").textContent = `E2E AES-256-GCM • Code ${r?.roomCode || state.activeId}`+(partnerMood?` • ${partnerMood}`:"");
    const badge = $("conv-badge");
    badge.textContent = "E2E Encrypted";
    badge.classList.remove("hidden");
    $("room-subtabs").classList.remove("hidden");
    if (r) actBox.append(
      el("button", { class: "btn btn-secondary btn-sm", text: "Audio", onclick: () => startPrivateRoomCall("VOICE").catch(e=>showToast(e.message)) }),
      el("button", { class: "btn btn-primary btn-sm", text: "Video", onclick: () => startPrivateRoomCall("VIDEO").catch(e=>showToast(e.message)) }),
      el("button", { class: "btn btn-secondary btn-sm", text: "Room Settings", onclick: openPrivateRoomSettings })
    );
  }
}

function openFriendChat(pairId) {
  cleanupConvListeners();
  clearReplyTarget();
  state.activeMode = "friend";
  state.activeId = pairId;
  state.messages = [];
  $("empty-pane-placeholder").classList.add("hidden");
  $("active-conversation-pane").classList.remove("hidden");
  $("workspace").classList.add("chat-open");
  renderSidebar();
  renderActiveHeader();

  state.convUnsubs.push(
    onSnapshot(
      query(collection(db, CONTRACT.collections.friendships, pairId, CONTRACT.subcollections.messages), where("memberUids", "array-contains", state.user.uid)),
      (snap) => {
        state.messages = snap.docs
          .map((d) => ({ id: d.id, ...d.data() }))
          .sort((a, b) => (a.createdAt?.toMillis?.() || 0) - (b.createdAt?.toMillis?.() || 0));
        renderMessages();
      }
    )
  );
  attachCallSignalListener(pairId);
}

// -------------------- Family Room Creation, Members Dialog, Music & Chat --------------------
$("create-family-btn").addEventListener("click", async () => {
  if (!state.user) return;
  const name = $("create-family-input").value.trim() || "Family Room";
  const uid = state.user.uid;
  const code = generateRoomCode("FAM");
  const myName = state.isAdmin ? "G Chat" : state.myProfile?.displayName || "Member";
  const t = BUILT_IN_TRACKS[0];
  await setDoc(doc(db, CONTRACT.collections.familyRooms, code), {
    roomCode: code,
    roomName: name.slice(0, 50),
    ownerUid: uid,
    memberUids: [uid],
    memberNames: { [uid]: myName },
    themeId: "MIDNIGHT_OBSIDIAN",
    music: { trackId: t.id, trackTitle: t.title, artist: t.artist, playing: false, positionSec: 0, updatedByUid: uid, updatedByName: myName },
    game: { gameType: "NONE", gameStatus: "IDLE", proposedByUid: "", proposedByName: "", turnUid: "", board: "", winnerUid: "", playerOneScore: 0, playerTwoScore: 0 },
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  $("create-family-input").value = "";
  openFamilyRoom(code);
  showToast(`Created Family Room ${code}`);
});

function openFamilyRoom(familyId) {
  cleanupConvListeners();
  clearReplyTarget();
  state.activeMode = "family";
  state.activeId = familyId;
  state.messages = [];
  state.familyPeers = [];
  $("empty-pane-placeholder").classList.add("hidden");
  $("active-conversation-pane").classList.remove("hidden");
  $("workspace").classList.add("chat-open");
  switchSubtab("chat");
  renderSidebar();
  renderActiveHeader();
  renderMusicTracksList();
  renderGamesList();

  state.convUnsubs.push(
    onSnapshot(
      query(collection(db, CONTRACT.collections.familyRooms, familyId, CONTRACT.subcollections.messages), where("memberUids", "array-contains", state.user.uid)),
      (snap) => {
        state.messages = snap.docs
          .map((d) => ({ id: d.id, ...d.data() }))
          .sort((a, b) => (a.createdAt?.toMillis?.() || 0) - (b.createdAt?.toMillis?.() || 0));
        renderMessages();
      }
    )
  );
  state.convUnsubs.push(
    onSnapshot(
      query(collection(db, CONTRACT.collections.familyRooms, familyId, CONTRACT.subcollections.voicePeers), where("memberUids", "array-contains", state.user.uid)),
      (snap) => {
        state.familyPeers = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        renderActiveHeader();
      }
    )
  );
}

function showFamilyMembersModal(room) {
  const uid = state.user.uid;
  const uids = room.memberUids || [];
  showModal((card, close) => {
    card.appendChild(el("h3", { text: `Family Members (${uids.length}/4)` }));
    uids.forEach((mUid) => {
      const mName = resolveDisplayName(mUid, room.memberNames?.[mUid] || "Member");
      const peer = state.familyPeers.find((p) => p.uid === mUid);
      card.appendChild(
        el("div", { class: "track-row" }, [
          el("div", {}, [
            el("strong", { text: mUid === uid ? `${mName} (You)` : mName }),
            el("div", { class: "muted", text: mUid === room.ownerUid ? "Room Host" : "Member" }),
          ]),
          el("span", {
            class: `pill ${peer?.micMuted === false ? "pill-emerald" : "pill-muted"}`,
            text: peer ? (peer.micMuted ? "Mic Muted" : "Mic Live") : "Voice Off",
          }),
        ])
      );
    });
    card.appendChild(el("button", { class: "btn btn-secondary", text: "Close", onclick: close }));
  });
}

function showInviteToFamilyModal(room) {
  const accepted = state.friendships.filter((f) => f.status === "ACCEPTED" && !f.isAdminSupport);
  const existing = new Set(room.memberUids || []);
  showModal((card, close) => {
    card.appendChild(el("h3", { text: "Invite Friend to Family Room" }));
    const candidates = accepted.filter((f) => !existing.has(getPartnerUid(f)));
    if (candidates.length === 0) {
      card.appendChild(el("p", { class: "muted", text: "No eligible friends outside this room yet." }));
    } else {
      candidates.forEach((f) => {
        const pUid = getPartnerUid(f);
        const pName = resolveDisplayName(pUid, getFriendshipNameFallback(f));
        card.appendChild(
          el("div", { class: "track-row" }, [
            el("strong", { text: pName }),
            el("button", {
              class: "btn btn-primary btn-sm",
              text: "Invite",
              onclick: async () => {
                const newMembers = [...(room.memberUids || []), pUid];
                if (newMembers.length > 4) {
                  showToast("Family Room supports up to 4 members.");
                  return;
                }
                const nextNames = { ...(room.memberNames || {}), [pUid]: pName };
                await updateDoc(doc(db, CONTRACT.collections.familyRooms, room.id), {
                  memberUids: newMembers,
                  memberNames: nextNames,
                  updatedAt: serverTimestamp(),
                });
                close();
                showToast(`${pName} added to Family Room!`);
              },
            }),
          ])
        );
      });
    }
    card.appendChild(el("button", { class: "btn btn-secondary", text: "Close", onclick: close }));
  });
}

// -------------------- Private E2E Room --------------------
async function startOrJoinPrivateRoom(friendship) {
  try {
    if (friendship.privateInviteStatus === "PENDING" && friendship.privateInviteByUid !== state.user.uid && friendship.privateRoomId && friendship.privateAutoKey) {
      const secret = friendship.privateAutoKey;
      const roomId = friendship.privateRoomId;
      await updateDoc(doc(db, CONTRACT.collections.friendships, friendship.id), {
        privateInviteStatus: "ACTIVE",
        privateAutoKey: "",
        updatedAt: serverTimestamp(),
      });
      await openPrivateRoom(roomId, secret);
      return;
    }

    const myName = state.isAdmin ? "G Chat" : state.myProfile?.displayName || "Member";
    const pUid = getPartnerUid(friendship);
    const pName = resolveDisplayName(pUid, getFriendshipNameFallback(friendship));
    const roomId = generateRoomCode("GPR");
    const autoSecret = bytesToBase64(crypto.getRandomValues(new Uint8Array(24)));
    const verifier = await passcodeVerifierHash(roomId, autoSecret);

    const batch = writeBatch(db);
    batch.set(doc(db, CONTRACT.collections.rooms, roomId), {
      roomCode: roomId,
      roomName: `${myName} & ${pName}`.slice(0, 50),
      ownerUid: state.user.uid,
      memberOneUid: state.user.uid,
      memberOneName: myName,
      memberTwoUid: pUid,
      memberTwoName: pName,
      memberUids: [state.user.uid, pUid],
      passcodeHash: verifier,
      epoch: 1,
      themeId: "MIDNIGHT_OBSIDIAN",
      music: { trackId: "midnight_lofi", trackTitle: "Midnight Lo-Fi Drift", artist: "G Private Synth", playing: false, positionSec: 0, updatedByUid: state.user.uid, updatedByName: myName },
      call: { callStatus: "IDLE", callType: "VOICE", callerUid: "", callerName: "", callerMuted: false, calleeMuted: false, cameraOn: false, videoPausedForGame: false, wasVideoBeforeGame: false, startedEpochMillis: 0 },
      game: { gameType: "NONE", gameStatus: "IDLE", proposedByUid: "", proposedByName: "", turnUid: "", board: "", winnerUid: "", playerOneScore: 0, playerTwoScore: 0 },
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    batch.update(doc(db, CONTRACT.collections.friendships, friendship.id), {
      privateInviteStatus: "PENDING",
      privateInviteByUid: state.user.uid,
      privateInviteByName: myName,
      privateRoomId: roomId,
      privateAutoKey: autoSecret,
      updatedAt: serverTimestamp(),
    });
    await batch.commit();
    await openPrivateRoom(roomId, autoSecret);
  } catch (e) {
    showToast(e?.message || "Could not open Private Room.");
  }
}

async function openPrivateRoom(roomId, secret) {
  cleanupConvListeners();
  clearReplyTarget();
  if (state.privateRoomSignalUnsub) { state.privateRoomSignalUnsub(); state.privateRoomSignalUnsub = null; }
  clearPrivateMediaUrls();
  state.activeMode = "private";
  state.activeId = roomId;
  state.privateSecret = secret;
  state.privateKey = await deriveEpochKey(roomId, secret, 1);
  state.messages = [];
  state.replyTo=null;clearReplyTarget();
  state.decryptedTexts.clear();
  clearPrivateMediaUrls();

  $("empty-pane-placeholder").classList.add("hidden");
  $("active-conversation-pane").classList.remove("hidden");
  $("workspace").classList.add("chat-open");
  switchSubtab("chat");
  renderMusicTracksList();
  renderGamesList();

  state.convUnsubs.push(
    onSnapshot(doc(db, CONTRACT.collections.rooms, roomId), async (snap) => {
      if (!snap.exists()) {
        const deletedRoom=state.privateRoom;
        if(deletedRoom){teardownPrivateRoomRtc();clearPrivateMediaUrls();try{state.youtubePlayer?.stopVideo?.();}catch{}state.lastWatchSyncKey="";updatePrivatePresenceTyping(false);const f=state.friendships.find(x=>(x.memberUids||[]).length===2&&deletedRoom.memberUids?.every(uid=>x.memberUids.includes(uid)));state.privateRoom=null;state.privateKey=null;state.privateSecret=null;if(f)openFriendChat(f.id);else{$("active-conversation-pane").classList.add("hidden");$("empty-pane-placeholder").classList.remove("hidden");$("workspace").classList.remove("chat-open");state.activeMode=null;state.activeId=null;}}
        return;
      }
      state.privateRoom = { id: snap.id, ...snap.data() };
      const ep = state.privateRoom.epoch || 1;
      state.privateKey = await deriveEpochKey(roomId, state.privateSecret, ep);
      renderActiveHeader();
      renderRoomMusicState();
      renderGamesList();
      syncWebGameFrame();
      renderPrivateRoomCallUi();
    })
  );

  if (state.privateRoomSignalUnsub) state.privateRoomSignalUnsub();
  state.privateRoomSignalUnsub = onSnapshot(
    query(collection(db, CONTRACT.collections.rooms, roomId, CONTRACT.subcollections.callSignals), where("memberUids", "array-contains", state.user.uid)),
    (snap) => processPrivateRoomSignals(snap, roomId)
  );

  state.convUnsubs.push(
    onSnapshot(
      query(collection(db, CONTRACT.collections.rooms, roomId, CONTRACT.subcollections.messages), where("memberUids", "array-contains", state.user.uid)),
      async (snap) => {
        state.messages = snap.docs
          .map((d) => ({ id: d.id, ...d.data() }))
          .sort((a, b) => (a.createdAt?.toMillis?.() || 0) - (b.createdAt?.toMillis?.() || 0));
        for (const m of state.messages) {
          if(state.activeMode==="private" && ["IMAGE","VOICE","VIDEO"].includes(m.messageType)) hydratePrivateMedia(m);
          if(state.activeMode==="private" && m.replyCiphertext && m.replyIv && !state.decryptedTexts.has("reply:"+m.id)) { try { state.decryptedTexts.set("reply:"+m.id,await decryptRoomText(m.replyCiphertext,m.replyIv,state.privateKey,roomId,m.epoch||1)); } catch {} }
          if (m.ciphertext && m.iv && m.messageType === "TEXT" && !state.decryptedTexts.has(m.id)) {
            try {
              const txt = await decryptRoomText(m.ciphertext, m.iv, state.privateKey, roomId, m.epoch || 1);
              state.decryptedTexts.set(m.id, txt);
            } catch {
              state.decryptedTexts.set(m.id, "[Encrypted with another passcode/epoch]");
            }
          }
        }
        renderMessages();
      }
    )
  );
}

async function encryptRoomBytes(bytes, key, roomId, epoch) {
  const iv=crypto.getRandomValues(new Uint8Array(12));
  const aad=new TextEncoder().encode(`${roomId}|epoch:${epoch}`);
  const cipher=await crypto.subtle.encrypt({name:"AES-GCM",iv,additionalData:aad,tagLength:128},key,bytes);
  return {ciphertext:bytesToBase64(new Uint8Array(cipher)),iv:bytesToBase64(iv)};
}
async function decryptRoomBytes(ciphertext,iv,key,roomId,epoch) {
  const aad=new TextEncoder().encode(`${roomId}|epoch:${epoch}`);
  return new Uint8Array(await crypto.subtle.decrypt({name:"AES-GCM",iv:base64ToBytes(iv),additionalData:aad,tagLength:128},key,base64ToBytes(ciphertext)));
}
async function compressPrivateImage(file) {
  const bitmap=await createImageBitmap(file);
  const scale=Math.min(1,1400/Math.max(bitmap.width,bitmap.height));
  const canvas=document.createElement("canvas");canvas.width=Math.round(bitmap.width*scale);canvas.height=Math.round(bitmap.height*scale);
  canvas.getContext("2d").drawImage(bitmap,0,0,canvas.width,canvas.height);bitmap.close();
  let q=.78,blob;
  do {blob=await new Promise(resolve=>canvas.toBlob(resolve,"image/jpeg",q));q-=.08} while(blob&&blob.size>235000&&q>.3);
  if(!blob||blob.size>240000)throw new Error("Photo is too large after compression. Choose a smaller image.");
  return new Uint8Array(await blob.arrayBuffer());
}
async function sendPrivateMediaBytes(type,bytes,mimeType,durationSec=0) {
  const room=state.privateRoom,key=state.privateKey;if(!room||!key)throw new Error("Private room key is not ready.");
  if(!bytes?.length||bytes.length>5*1024*1024)throw new Error("Media must be under 5 MB.");
  if(durationSec>15)throw new Error("Voice and video clips must be 15 seconds or shorter.");
  const name=state.isAdmin?"G Chat":state.myProfile?.displayName||"Member",epoch=room.epoch||1;
  const reply=state.replyTo;const encReply=reply?.preview?await encryptRoomText(reply.preview,key,room.roomCode,epoch):null;
  if(type==="IMAGE") {
    const enc=await encryptRoomBytes(bytes,key,room.roomCode,epoch);
    await addDoc(collection(db, CONTRACT.collections.rooms,room.roomCode,"messages"),{roomId:room.roomCode,senderUid:state.user.uid,senderName:name,memberUids:room.memberUids,epoch,messageType:"IMAGE",ciphertext:enc.ciphertext,iv:enc.iv,replyToId:reply?.id||"",replyCiphertext:encReply?.ciphertext||"",replyIv:encReply?.iv||"",reactions:{},mediaId:"",chunkCount:0,mimeType:"image/jpeg",durationSec:0,sizeBytes:bytes.length,createdAt:serverTimestamp()});
    clearReplyTarget();return;
  }
  const mediaId=`rm_${Date.now()}_${Math.floor(1000+Math.random()*9000)}`,chunkSize=420000,count=Math.ceil(bytes.length/chunkSize);
  for(let i=0;i<count;i++){
    const enc=await encryptRoomBytes(bytes.slice(i*chunkSize,Math.min(bytes.length,(i+1)*chunkSize)),key,room.roomCode,epoch);
    await setDoc(doc(db, CONTRACT.collections.rooms,room.roomCode,"media_chunks",`${mediaId}_${i}`),{roomId:room.roomCode,mediaId,chunkIndex:i,epoch,senderUid:state.user.uid,memberUids:room.memberUids,ciphertext:enc.ciphertext,iv:enc.iv,createdAt:serverTimestamp()});
  }
  const label=type==="VOICE"?`Private Voice (${durationSec}s)`:`Private Video (${durationSec}s)`;
  const encLabel=await encryptRoomText(label,key,room.roomCode,epoch);
  await addDoc(collection(db, CONTRACT.collections.rooms,room.roomCode,"messages"),{roomId:room.roomCode,senderUid:state.user.uid,senderName:name,memberUids:room.memberUids,epoch,messageType:type,ciphertext:encLabel.ciphertext,iv:encLabel.iv,replyToId:reply?.id||"",replyCiphertext:encReply?.ciphertext||"",replyIv:encReply?.iv||"",reactions:{},mediaId,chunkCount:count,mimeType:mimeType.slice(0,64),durationSec:Math.min(15,Math.max(0,durationSec)),sizeBytes:bytes.length,createdAt:serverTimestamp()});
  clearReplyTarget();
}
async function hydratePrivateMedia(message) {
  if(state.privateMediaUrls.has(message.id)||!state.privateKey)return;
  try{
    const epoch=message.epoch||state.privateRoom?.epoch||1;let bytes;
    if(message.messageType==="IMAGE") bytes=await decryptRoomBytes(message.ciphertext,message.iv,state.privateKey,state.activeId,epoch);
    else if(["VOICE","VIDEO"].includes(message.messageType)&&message.mediaId&&message.chunkCount>0){
      const parts=[];
      for(let i=0;i<message.chunkCount;i++){const snap=await getDoc(doc(db, CONTRACT.collections.rooms,state.activeId,"media_chunks",`${message.mediaId}_${i}`));if(!snap.exists())throw new Error("Missing media chunk");const d=snap.data();parts.push(await decryptRoomBytes(d.ciphertext,d.iv,state.privateKey,state.activeId,d.epoch||epoch));}
      const total=parts.reduce((n,p)=>n+p.length,0);bytes=new Uint8Array(total);let offset=0;for(const p of parts){bytes.set(p,offset);offset+=p.length;}
    } else return;
    const blob=new Blob([bytes],{type:message.mimeType||"application/octet-stream"});
    state.privateMediaUrls.set(message.id,URL.createObjectURL(blob));
    renderMessages();
  }catch(e){console.warn("Private media decrypt failed",e);}
}
function clearPrivateMediaUrls(){for(const url of state.privateMediaUrls.values())URL.revokeObjectURL(url);state.privateMediaUrls.clear();}
async function togglePrivateReaction(message,emoji){
  const reactions={...(message.reactions||{})};if(reactions[state.user.uid]===emoji)delete reactions[state.user.uid];else reactions[state.user.uid]=emoji;
  await updateDoc(doc(db, CONTRACT.collections.rooms,state.activeId,"messages",message.id),{reactions});
}
async function deletePrivateMessage(message){
  if(message.mediaId&&message.chunkCount>0){for(let i=0;i<message.chunkCount;i++)await deleteDoc(doc(db, CONTRACT.collections.rooms,state.activeId,"media_chunks",`${message.mediaId}_${i}`));}
  await deleteDoc(doc(db, CONTRACT.collections.rooms,state.activeId,"messages",message.id));
  const url=state.privateMediaUrls.get(message.id);if(url)URL.revokeObjectURL(url);state.privateMediaUrls.delete(message.id);
}

// -------------------- Messaging (Friend / Family / Private E2E) --------------------
function privateRoomPartnerUid(){
 const r=state.privateRoom;if(!r)return "";
 return state.user?.uid===r.memberOneUid?(r.memberTwoUid||""):(r.memberOneUid||"");
}
async function updatePrivatePresenceTyping(hasText){
 if(!state.user||state.activeMode!=="private"||!state.privateRoom)return;
 const now=Date.now();if(hasText&&now-state.lastTypingSentMs<2500)return;
 state.lastTypingSentMs=now;
 const mood=state.moodSharingEnabled?state.myMood:"";
 await setDoc(doc(db, CONTRACT.collections.presence,state.user.uid),{mood,typingToId:hasText&&state.typingEnabled?state.privateRoom.roomCode:"",typingAtMs:hasText&&state.typingEnabled?now:0,lastSeenMs:now,updatedAt:serverTimestamp()},{merge:true}).catch(()=>{});
}
function partnerIsTyping(){
 if(!state.typingEnabled||!state.privateRoom)return false;
 const p=state.presenceMap.get(privateRoomPartnerUid());
 return !!(p?.typingToId===state.privateRoom.roomCode&&Date.now()-(p.typingAtMs||0)<7000);
}

function setReplyToMessage(message){
 const preview=state.activeMode==="private"?(state.decryptedTexts.get(message.id)||`[${message.messageType||"Private message"}]`):(message.text||`[${message.messageType||"Message"}]`);
 state.replyTo={id:message.id,preview:String(preview).slice(0,160)};
 $("reply-preview-text").textContent="Replying to: "+state.replyTo.preview;
 $("reply-preview-box").classList.remove("hidden");
 $("chat-text-input").focus();
}
function clearReplyTarget(){state.replyTo=null;$("reply-preview-box").classList.add("hidden");$("reply-preview-text").textContent="";}
$("reply-cancel-btn").addEventListener("click",clearReplyTarget);

function renderMessages() {
  const box = $("chat-messages");
  clear(box);
  const uid = state.user.uid;
  if(state.activeMode==="private"&&partnerIsTyping()) box.appendChild(el("div",{class:"muted",style:"padding:6px 12px;font-size:13px;",text:(state.presenceMap.get(privateRoomPartnerUid())?.displayName||"Partner")+" is typing…"}));
  if (state.messages.length === 0) {
    box.appendChild(el("div", { class: "muted", style: "margin:auto;text-align:center;", text: "No messages yet. Say hello!" }));
    return;
  }
  state.messages.forEach((m) => {
    const mine = m.senderUid === uid;
    const senderLabel = mine ? "You" : resolveDisplayName(m.senderUid, m.senderName || "Member");
    const bodyText =
      state.activeMode === "private" && m.messageType === "TEXT"
        ? state.decryptedTexts.get(m.id) || "Decrypting..."
        : m.text || `[${m.messageType || "Media"}]`;

    const bubble = el("div", { class: "msg-bubble" });
    const replyText=state.activeMode==="private"?(state.decryptedTexts.get("reply:"+m.id)||""):(m.replyPreview||"");
    if(m.replyToId&&replyText)bubble.appendChild(el("div",{class:"muted",style:"font-size:12px;border-left:2px solid currentColor;padding-left:7px;margin-bottom:6px;",text:"↪ "+replyText}));
    if(state.activeMode==="private" && ["IMAGE","VOICE","VIDEO"].includes(m.messageType)){
      const url=state.privateMediaUrls.get(m.id);
      if(!url) bubble.appendChild(el("div",{class:"muted",text:"Decrypting private "+m.messageType.toLowerCase()+"…"}));
      else if(m.messageType==="IMAGE") bubble.appendChild(el("img",{src:url,alt:"Private photo",style:"max-width:min(70vw,340px);max-height:420px;border-radius:12px;display:block;"}));
      else if(m.messageType==="VOICE") bubble.appendChild(el("audio",{src:url,controls:"controls",preload:"metadata",style:"max-width:260px;width:100%;"}));
      else bubble.appendChild(el("video",{src:url,controls:"controls",playsinline:"",preload:"metadata",style:"max-width:min(70vw,340px);max-height:420px;border-radius:12px;"}));
    } else bubble.appendChild(el("div", { text: bodyText }));
    const row=el("div",{class:`msg-row ${mine ? "mine" : "theirs"}`},[el("div",{class:"msg-sender",text:senderLabel}),bubble]);
    {
      const actions=el("div",{class:"msg-actions"});
      actions.appendChild(el("button",{class:"reaction-btn",text:"Reply",onclick:()=>setReplyToMessage(m)}));
      if(state.activeMode==="private"){
        ["❤️","😂","👍","🔥"].forEach(emoji=>actions.appendChild(el("button",{class:"reaction-btn",text:emoji,onclick:()=>togglePrivateReaction(m,emoji).catch(e=>showToast(e.message))})));
        if(mine)actions.appendChild(el("button",{class:"reaction-btn",text:"Delete",onclick:()=>deletePrivateMessage(m).catch(e=>showToast(e.message))}));
      }
      row.appendChild(actions);
      const existing=Object.entries(m.reactions||{}).map(([id,e])=>e).filter(Boolean);
      if(existing.length)row.appendChild(el("div",{class:"muted",text:existing.join(" ")}));
    }
    box.appendChild(row);
  });
  box.scrollTop = box.scrollHeight;
}

$("chat-text-input").addEventListener("input",()=>{if(state.activeMode==="private"&&state.typingEnabled)updatePrivatePresenceTyping(!!$("chat-text-input").value.trim());});
$("chat-composer").addEventListener("submit", async (e) => {
  e.preventDefault();
  const input = $("chat-text-input");
  const text = input.value.trim();
  if (!text || !state.user || !state.activeId) return;
  input.value = "";
  const replyTarget=state.replyTo;
  if(state.activeMode==="private") updatePrivatePresenceTyping(false);
  const uid = state.user.uid;
  const myName = state.isAdmin ? "G Chat" : state.myProfile?.displayName || "Member";

  try {
    if (state.activeMode === "friend") {
      const f = state.friendships.find((x) => x.id === state.activeId);
      if (!f) return;
      await addDoc(collection(db, CONTRACT.collections.friendships, f.id, CONTRACT.subcollections.messages), {
        pairId: f.id,
        senderUid: uid,
        senderName: myName,
        memberUids: f.memberUids,
        text: text.slice(0, 4000),
        messageType: "TEXT",
        replyToId: replyTarget?.id || "",
        replyPreview: replyTarget?.preview || "",
        reactions: {},
        mediaId: "",
        chunkCount: 0,
        mimeType: "",
        durationSec: 0,
        sizeBytes: 0,
        createdAt: serverTimestamp(),
      });
    } else if (state.activeMode === "family") {
      const room = state.familyRooms.find((r) => r.id === state.activeId);
      if (!room) return;
      await addDoc(collection(db, CONTRACT.collections.familyRooms, room.id, CONTRACT.subcollections.messages), {
        familyId: room.id,
        senderUid: uid,
        senderName: myName,
        senderAvatarBase64: state.myProfile?.avatarBase64 || "",
        memberUids: room.memberUids,
        text: text.slice(0, 4000),
        messageType: "TEXT",
        replyToId: replyTarget?.id || "",
        replyPreview: replyTarget?.preview || "",
        reactions: {},
        mediaId: "",
        chunkCount: 0,
        mimeType: "",
        durationSec: 0,
        sizeBytes: 0,
        createdAt: serverTimestamp(),
      });
    } else if (state.activeMode === "private" && state.privateRoom && state.privateKey) {
      const room = state.privateRoom;
      const enc = await encryptRoomText(text, state.privateKey, room.roomCode, room.epoch || 1);
      const encReply = replyTarget?.preview ? await encryptRoomText(replyTarget.preview,state.privateKey,room.roomCode,room.epoch||1) : null;
      await addDoc(collection(db, CONTRACT.collections.rooms, room.roomCode, CONTRACT.subcollections.messages), {
        roomId: room.roomCode,
        senderUid: uid,
        senderName: myName,
        memberUids: room.memberUids,
        epoch: room.epoch || 1,
        messageType: "TEXT",
        ciphertext: enc.ciphertext,
        iv: enc.iv,
        replyToId: replyTarget?.id || "",
        replyCiphertext: encReply?.ciphertext || "",
        replyIv: encReply?.iv || "",
        reactions: {},
        mediaId: "",
        chunkCount: 0,
        mimeType: "",
        durationSec: 0,
        sizeBytes: 0,
        createdAt: serverTimestamp(),
      });
    }
    clearReplyTarget();
  } catch (err) {
    showToast(err?.message || "Message failed to send.");
  }
});

$("chat-photo-input").addEventListener("change",async e=>{
 const file=e.target.files?.[0];e.target.value="";if(!file||state.activeMode!=="private")return showToast("Photo sharing is available inside the Private Room.");
 try{const bytes=await compressPrivateImage(file);await sendPrivateMediaBytes("IMAGE",bytes,"image/jpeg",0);showToast("Encrypted photo sent.");}catch(err){showToast(err.message||"Photo upload failed.");}
});
$("chat-video-input").addEventListener("change",async e=>{
 const file=e.target.files?.[0];e.target.value="";if(!file||state.activeMode!=="private")return showToast("Video sharing is available inside the Private Room.");
 if(file.size>5*1024*1024)return showToast("Video must be under 5 MB.");
 try{const url=URL.createObjectURL(file),v=document.createElement("video");v.preload="metadata";v.src=url;await new Promise((resolve,reject)=>{v.onloadedmetadata=resolve;v.onerror=reject});const dur=Math.ceil(v.duration);URL.revokeObjectURL(url);if(dur>15)return showToast("Video must be 15 seconds or shorter.");await sendPrivateMediaBytes("VIDEO",new Uint8Array(await file.arrayBuffer()),file.type||"video/mp4",dur);showToast("Encrypted video sent.");}catch(err){showToast(err.message||"Video upload failed.");}
});
$("voice-record-btn").addEventListener("click",async()=>{
 if(state.activeMode!=="private")return showToast("Voice notes are available inside the Private Room.");
 if(state.voiceRecorder?.state==="recording"){state.voiceRecorder.stop();$("voice-record-btn").textContent="🎙";return;}
 try{
  const stream=await navigator.mediaDevices.getUserMedia({audio:true});
  const mime=["audio/mp4","audio/webm;codecs=opus","audio/webm"].find(t=>MediaRecorder.isTypeSupported(t))||"";
  const rec=new MediaRecorder(stream,mime?{mimeType:mime}:undefined);state.voiceRecorder=rec;state.voiceStream=stream;state.voiceChunks=[];
  rec.ondataavailable=e=>{if(e.data.size)state.voiceChunks.push(e.data)};
  rec.onstop=async()=>{clearTimeout(state.voiceTimer);stream.getTracks().forEach(t=>t.stop());state.voiceStream=null;const blob=new Blob(state.voiceChunks,{type:rec.mimeType||"audio/webm"});const dur=Math.min(15,Math.max(1,Math.ceil((Date.now()-state.voiceStartedAt)/1000)));try{await sendPrivateMediaBytes("VOICE",new Uint8Array(await blob.arrayBuffer()),blob.type,dur);showToast("Encrypted voice note sent.");}catch(err){showToast(err.message||"Voice note failed.");}};
  state.voiceStartedAt=Date.now();rec.start();$("voice-record-btn").textContent="■ Stop";
  state.voiceTimer=setTimeout(()=>{if(rec.state==="recording")rec.stop();$("voice-record-btn").textContent="🎙";},15000);
 }catch(err){showToast("Microphone permission is required for voice notes.");}
});

function extractYouTubeId(input){
 const raw=String(input||"").trim();if(/^[a-zA-Z0-9_-]{11}$/.test(raw))return raw;
 try{const u=new URL(raw);if(u.hostname.endsWith("youtu.be"))return u.pathname.split("/").filter(Boolean)[0]||"";if(u.hostname.includes("youtube.com")){if(u.pathname==="/watch")return u.searchParams.get("v")||"";const p=u.pathname.split("/").filter(Boolean);if(["embed","shorts","live"].includes(p[0]))return p[1]||"";}}catch{}return "";
}
function ensureYouTubePlayer(){
 if(state.youtubePlayer||state.youtubeApiLoading)return;
 if(window.YT?.Player){createYouTubePlayer();return;}
 state.youtubeApiLoading=true;window.onYouTubeIframeAPIReady=()=>{state.youtubeApiLoading=false;createYouTubePlayer();};
 if(!document.querySelector('script[data-youtube-api]')){const s=document.createElement("script");s.src="https://www.youtube.com/iframe_api";s.dataset.youtubeApi="1";document.head.appendChild(s);}
}
function createYouTubePlayer(){
 if(!window.YT?.Player||state.youtubePlayer)return;
 state.youtubePlayer=new YT.Player("youtube-player",{width:"100%",height:"100%",videoId:"",playerVars:{playsinline:1,rel:0,enablejsapi:1},events:{onReady:()=>syncWatchPlayer(),onError:()=>showToast("This YouTube video cannot be embedded.")}});
}
function syncWatchPlayer(){
 const room=state.privateRoom,w=room?.watch;if(!w?.videoId)return;
 ensureYouTubePlayer();if(!state.youtubePlayer?.loadVideoById)return;
 const key=`${w.videoId}|${w.playing}|${w.positionSec||0}|${w.updatedByUid||""}`;
 if(key===state.lastWatchSyncKey)return;
 const current=state.youtubePlayer.getVideoData?.().video_id||"";
 if(current!==w.videoId){if(w.playing)state.youtubePlayer.loadVideoById({videoId:w.videoId,startSeconds:w.positionSec||0});else state.youtubePlayer.cueVideoById({videoId:w.videoId,startSeconds:w.positionSec||0});}
 else{if(w.playing)state.youtubePlayer.playVideo();else state.youtubePlayer.pauseVideo();if(Number.isFinite(Number(w.positionSec)))state.youtubePlayer.seekTo(Number(w.positionSec)||0,true);}
 state.lastWatchSyncKey=key;
}
async function startWatchTogether(){
 const room=state.privateRoom;if(!room)return;
 const videoId=extractYouTubeId($("watch-url-input").value);if(!videoId)return showToast("Paste a valid YouTube link or 11-character video ID.");
 const title=$("watch-title-input").value.trim().slice(0,80)||"YouTube Together";
 await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{
  watch:{videoUrl:$("watch-url-input").value.trim().slice(0,300),videoId,title,playing:true,positionSec:0,updatedByUid:state.user.uid,updatedByName:state.myProfile?.displayName||"Member"},
  "music.playing":false,updatedAt:serverTimestamp()
 });
 $("watch-url-input").value="";$("watch-title-input").value="";
}
async function toggleWatchTogether(){
 const room=state.privateRoom,w=room?.watch;if(!w?.videoId)return;
 const playing=!w.playing;let pos=Number(w.positionSec)||0;
 try{pos=Math.floor(state.youtubePlayer?.getCurrentTime?.()||pos)}catch{}
 await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{"watch.playing":playing,"watch.positionSec":pos,"watch.updatedByUid":state.user.uid,"watch.updatedByName":state.myProfile?.displayName||"Member","music.playing":false,updatedAt:serverTimestamp()});
}
async function seekWatchTogether(delta){
 const room=state.privateRoom,w=room?.watch;if(!w?.videoId)return;
 let pos=Number(w.positionSec)||0;try{pos=state.youtubePlayer?.getCurrentTime?.()||pos}catch{}pos=Math.max(0,Math.floor(pos+delta));
 await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{"watch.positionSec":pos,"watch.updatedByUid":state.user.uid,"watch.updatedByName":state.myProfile?.displayName||"Member",updatedAt:serverTimestamp()});
}
async function stopWatchTogether(){
 const room=state.privateRoom;if(!room)return;
 await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{watch:{videoUrl:"",videoId:"",title:"",playing:false,positionSec:0,updatedByUid:"",updatedByName:""},updatedAt:serverTimestamp()});
 state.lastWatchSyncKey="";
 try{state.youtubePlayer?.stopVideo?.();}catch{}
}

// -------------------- Music Player --------------------
function renderMusicTracksList() {
  const list = $("music-tracks-list");
  clear(list);
  const custom = state.catalogTracks.filter((t) =>
    state.activeMode === "family" ? t.audienceScope !== "PRIVATE_ADULT" : true
  );
  const all = [...custom, ...BUILT_IN_TRACKS];
  all.forEach((t) => {
    list.appendChild(
      el("div", { class: "track-row" }, [
        el("div", {}, [
          el("strong", { text: t.title }),
          el("div", { class: "muted", text: `${t.artist || "Music"} • ${t.mood || "Chill"}` }),
        ]),
        el("button", {
          class: "btn btn-primary btn-sm",
          text: "Play",
          onclick: () => playRoomTrack(t),
        }),
      ])
    );
  });
}

async function playRoomTrack(track) {
  const targetCol = state.activeMode === "family" ? "family_rooms" : "rooms";
  const myName = state.isAdmin ? "G Chat" : state.myProfile?.displayName || "Member";
  await updateDoc(doc(db, targetCol, state.activeId), {
    music: {
      trackId: track.trackId || track.id,
      trackTitle: track.title,
      artist: track.artist || "Music",
      playing: true,
      positionSec: 0,
      updatedByUid: state.user.uid,
      updatedByName: myName,
    },
    updatedAt: serverTimestamp(),
  });
}

function renderRoomMusicState() {
  const room = state.activeMode === "family" ? state.familyRooms.find((r) => r.id === state.activeId) : state.privateRoom;
  if (!room || !room.music) return;
  const watching=!!room.watch?.videoId;
  if(!watching){try{state.youtubePlayer?.stopVideo?.();}catch{}state.lastWatchSyncKey="";}
  $("watch-start-row").classList.toggle("hidden",watching);
  $("watch-active-box").classList.toggle("hidden",!watching);
  $("shared-music-box").classList.toggle("hidden",watching);
  if(watching){$("watch-video-title").textContent=room.watch.title||"YouTube Together";$("watch-play-pause-btn").textContent=room.watch.playing?"Pause Together":"Play Together";syncWatchPlayer();}
  $("now-playing-title").textContent = room.music.trackTitle || "No track";
  $("now-playing-artist").textContent = room.music.artist || "";
  const match = state.catalogTracks.find((t) => t.trackId === room.music.trackId || t.id === room.music.trackId);
  const audio = $("room-audio-player");
  if (match && match.mp3Url && match.mp3Url.startsWith("https://")) {
    if (audio.src !== match.mp3Url) audio.src = match.mp3Url;
    const syncKey = `${room.music.trackId || ""}|${room.music.updatedByUid || ""}|${room.music.positionSec || 0}`;
    if (syncKey !== state.lastMusicSyncKey) { if (Number.isFinite(Number(room.music.positionSec))) { try { audio.currentTime = Number(room.music.positionSec) || 0; } catch {} } state.lastMusicSyncKey = syncKey; }
    if (room.music.playing && audio.paused) audio.play().catch(() => {});
    else if (!room.music.playing && !audio.paused) audio.pause();
  }
}

$("music-play-pause-btn").addEventListener("click", async () => {
  const room = state.activeMode === "family" ? state.familyRooms.find((r) => r.id === state.activeId) : state.privateRoom;
  if (!room || !room.music) return;
  const targetCol = state.activeMode === "family" ? "family_rooms" : "rooms";
  await updateDoc(doc(db, targetCol, state.activeId), {
    "music.playing": !room.music.playing,
    "music.positionSec": Math.max(0, Math.floor($("room-audio-player").currentTime || room.music.positionSec || 0)),
    "music.updatedByUid": state.user.uid,
    "music.updatedByName": state.myProfile?.displayName || "Member",
    updatedAt: serverTimestamp(),
  });
});

function currentPrivateGame() {
  return state.privateRoom?.game || {};
}

function webGameName(type) {
  return ({ LUDO: "Nepali Ludo", CHESS: "Chess", CARROM: "Carrom", POOL: "8-Ball Pool", BAGH_CHAL: "Bagh-Chal", TIC_TAC_TOE: "Tic-Tac-Toe", CONNECT_FOUR: "Connect Four", RPS_DUEL: "Rock Paper Scissors", TRUTH_OR_DARE: "Truth or Dare", COUPLE_QUIZ: "Couple Quiz", WORD_SCRAMBLE: "Word Scramble" })[type] || type;
}

async function proposeWebCustomGame(cg) {
  const room=state.privateRoom;if(!room||state.activeMode!=="private")return;
  const type=cg.templateType||"TRUTH_OR_DARE",id=cg.gameId;
  let board=`${id}|0|READY`;
  if(type==="HTML_WEB_GAME")board=`${id}|{}`;
  if(type==="WORD_SCRAMBLE"){const word=(cg.prompts?.[0]||"").split("||")[0].trim();board=`${id}|0|${word.split("").sort(()=>Math.random()-.5).join("")}`;}
  await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{game:{gameType:type,gameStatus:"CHALLENGE",proposedByUid:state.user.uid,proposedByName:state.myProfile?.displayName||"Player",turnUid:state.user.uid,board,winnerUid:"",playerOneScore:0,playerTwoScore:0},updatedAt:serverTimestamp()});
  showToast((cg.title||"Custom game")+" invitation sent.");
}
async function submitCustomGameAction(action,value="") {
  const room=state.privateRoom;if(!room)return;
  const ref=doc(db, CONTRACT.collections.rooms,room.roomCode);
  await runTransaction(db,async tx=>{
    const snap=await tx.get(ref);if(!snap.exists())return;
    const live=snap.data(),g=live.game||{};
    if(g.gameStatus!=="ACTIVE"||g.turnUid!==state.user.uid)return;
    const parts=String(g.board||"").split("|"),gameId=parts[0],idx=Number(parts[1])||0;
    const cg=state.catalogGames.find(x=>x.gameId===gameId);if(!cg)return;
    let p1=g.playerOneScore||0,p2=g.playerTwoScore||0,board="",status="ACTIVE",winner="";
    const partner=state.user.uid===live.memberOneUid?live.memberTwoUid:live.memberOneUid;
    const nextIdx=idx+1,finished=nextIdx>=cg.prompts.length;
    if(g.gameType==="TRUTH_OR_DARE"){
      if(action==="DONE"){if(state.user.uid===live.memberOneUid)p1++;else p2++;}
      status=finished?"FINISHED":"ACTIVE";winner=finished?(p1>p2?live.memberOneUid:p2>p1?(live.memberTwoUid||state.user.uid):"DRAW"):"";
      board=finished?`${gameId}|${idx}|DONE`:`${gameId}|${nextIdx}|READY`;
    }else if(g.gameType==="COUPLE_QUIZ"){
      const fields=String(cg.prompts?.[idx]||"").split("||"),correct=Number(fields[4])||0,hit=Number(value)===correct;
      if(hit){if(state.user.uid===live.memberOneUid)p1++;else p2++;}
      status=finished?"FINISHED":"ACTIVE";winner=finished?(p1>p2?live.memberOneUid:p2>p1?(live.memberTwoUid||state.user.uid):"DRAW"):"";
      board=finished?`${gameId}|${idx}|DONE`:`${gameId}|${nextIdx}|${hit?"CORRECT":"MISSED"}`;
    }else if(g.gameType==="WORD_SCRAMBLE"){
      const answer=String(cg.prompts?.[idx]||"").split("||")[0].trim();
      if(String(value).trim().toLowerCase()!==answer.toLowerCase())throw new Error("Not quite — try again!");
      if(state.user.uid===live.memberOneUid)p1++;else p2++;
      status=finished?"FINISHED":"ACTIVE";winner=finished?(p1>p2?live.memberOneUid:p2>p1?(live.memberTwoUid||state.user.uid):"DRAW"):"";
      const nextWord=String(cg.prompts?.[nextIdx]||"").split("||")[0].trim();
      const scrambled=nextWord.split("").sort(()=>Math.random()-.5).join("");
      board=finished?`${gameId}|${idx}|SOLVED`:`${gameId}|${nextIdx}|${scrambled}`;
    }else return;
    const next={...g,board,gameStatus:status,turnUid:finished?"":(partner||state.user.uid),winnerUid:winner,playerOneScore:p1,playerTwoScore:p2};
    const updates={game:next,updatedAt:serverTimestamp()};
    if(finished&&live.call?.callStatus==="ACTIVE"&&live.call.videoPausedForGame&&live.call.wasVideoBeforeGame)updates.call={...live.call,cameraOn:true,videoPausedForGame:false,wasVideoBeforeGame:false};
    tx.update(ref,updates);
  });
}
function renderCustomGamePanel(box,game){
  const cg=state.catalogGames.find(x=>x.gameId===String(game.board||"").split("|")[0]);if(!cg)return;
  const parts=String(game.board||"").split("|"),idx=Number(parts[1])||0,enabled=game.gameStatus==="ACTIVE"&&game.turnUid===state.user.uid;
  box.appendChild(el("div",{class:"card"},[
    el("strong",{text:cg.title||"Custom Game"}),
    el("div",{class:"muted",text:game.gameStatus==="FINISHED"?"Finished":enabled?"Your turn":"Partner's turn"}),
    el("div",{class:"muted",text:`Round ${Math.min(idx+1,cg.prompts.length)} / ${cg.prompts.length}`})
  ]));
  const raw=String(cg.prompts?.[idx]||""),fields=raw.split("||");
  if(game.gameStatus==="FINISHED"){box.appendChild(el("div",{class:"card",text:game.winnerUid==="DRAW"?"It's a draw!":game.winnerUid===state.user.uid?"You won!":"Game completed."}));return;}
  if(game.gameType==="TRUTH_OR_DARE"){
    box.appendChild(el("div",{class:"card"},[el("strong",{text:(fields[0]||"CARD").toUpperCase()}),el("p",{text:fields[1]||"No prompt"}),el("div",{class:"card-row"},[
      el("button",{class:"btn btn-secondary",text:"Skip",onclick:()=>submitCustomGameAction("SKIP").catch(e=>showToast(e.message))}),
      el("button",{class:"btn btn-primary",text:"Done (+1)",onclick:()=>submitCustomGameAction("DONE").catch(e=>showToast(e.message))})
    ])]));
    box.querySelectorAll("button").forEach(b=>b.disabled=!enabled);
  }else if(game.gameType==="COUPLE_QUIZ"){
    const panel=el("div",{class:"card"},[el("strong",{text:fields[0]||"Question"})]);
    fields.slice(1,4).forEach((opt,i)=>{if(opt)panel.appendChild(el("button",{class:"btn btn-secondary",style:"display:block;width:100%;margin-top:8px;",text:String.fromCharCode(65+i)+". "+opt,onclick:()=>submitCustomGameAction("ANSWER",String(i)).catch(e=>showToast(e.message))}));});
    panel.querySelectorAll("button").forEach(b=>b.disabled=!enabled);box.appendChild(panel);
  }else if(game.gameType==="WORD_SCRAMBLE"){
    const input=el("input",{class:"input",placeholder:"Your answer"}),panel=el("div",{class:"card"},[
      el("strong",{text:parts[2]?.split("").join(" ")||"Unscramble the word"}),
      el("p",{class:"muted",text:"Hint: "+(fields[1]||"Unscramble the letters")}),input,
      el("button",{class:"btn btn-primary",text:"Submit Guess",onclick:()=>submitCustomGameAction("GUESS",input.value).catch(e=>showToast(e.message))})
    ]);panel.querySelector("button").disabled=!enabled;box.appendChild(panel);
  }
}
async function proposeWebGame(type) {
  const room = state.privateRoom;
  if (!room || state.activeMode !== "private") return;
  if (!["LUDO", "CHESS", "CARROM", "POOL", "BAGH_CHAL", "TIC_TAC_TOE", "CONNECT_FOUR", "RPS_DUEL"].includes(type)) return;
  const game = {
    gameType: type, gameStatus: "CHALLENGE",
    proposedByUid: state.user.uid,
    proposedByName: state.myProfile?.displayName || state.user.displayName || "Player",
    turnUid: state.user.uid, board: ({ TIC_TAC_TOE:".........", CONNECT_FOUR:".".repeat(42), RPS_DUEL:"1|0|0|-|-", BAGH_CHAL:JSON.stringify({goatsPlaced:0,goatsCaptured:0,tigers:[0,4,20,24],goats:[],turn:"TIGER"}) })[type] || "{}", winnerUid: "",
    playerOneScore: 0, playerTwoScore: 0
  };
  await updateDoc(doc(db, CONTRACT.collections.rooms, state.activeId), { game, updatedAt: serverTimestamp() });
  showToast(type + " invitation sent.");
}

async function acceptWebGame() {
  const game = currentPrivateGame();
  if (!game.gameType || game.gameStatus !== "CHALLENGE") return;
  const initialBoard = game.gameType === "LUDO" || game.gameType === "CHESS" ||
    game.gameType === "CARROM" || game.gameType === "POOL" ? "{}" : game.board || "{}";
  const updates = { game: { ...game, gameStatus: "ACTIVE", turnUid: game.proposedByUid || state.user.uid, board: initialBoard, winnerUid: "" }, updatedAt: serverTimestamp() };
  if (state.privateRoom?.call?.callStatus === "ACTIVE" && (state.privateRoom.call.callType === "VIDEO" || state.privateRoom.call.cameraOn)) {
    updates.call = { ...state.privateRoom.call, cameraOn: false, videoPausedForGame: true, wasVideoBeforeGame: true };
  }
  await updateDoc(doc(db, CONTRACT.collections.rooms, state.activeId), updates);
}

async function closeWebGame() {
  if (!state.activeId || state.activeMode !== "private") return;
  const updates = { game: { gameType: "NONE", gameStatus: "IDLE", proposedByUid: "", proposedByName: "", turnUid: "", board: "", winnerUid: "", playerOneScore: 0, playerTwoScore: 0 }, updatedAt: serverTimestamp() };
  if (state.privateRoom?.call?.callStatus === "ACTIVE" && state.privateRoom.call.videoPausedForGame && state.privateRoom.call.wasVideoBeforeGame) {
    updates.call = { ...state.privateRoom.call, cameraOn: true, videoPausedForGame: false, wasVideoBeforeGame: false };
  }
  await updateDoc(doc(db, CONTRACT.collections.rooms, state.activeId), updates);
  state.activeWebGame = null;
}

function buildWebGameContext(game) {
  const room = state.privateRoom || {};
  const uid = state.user?.uid || "";
  const oneUid = room.memberOneUid || room.ownerUid || room.createdByUid || "";
  const twoUid = room.memberTwoUid || "";
  const isOne = uid === oneUid;
  const partnerUid = isOne ? twoUid : oneUid;
  const me = state.myProfile?.displayName || state.user?.displayName || "Player";
  const partner = state.presenceMap.get(partnerUid)?.displayName || "Partner";
  let board = game.board || "{}";
  try { board = JSON.parse(board); } catch { board = {}; }
  return {
    roomCode: room.roomCode || room.id || state.activeId,
    gameType: game.gameType || "NONE", gameId: game.gameType === "HTML_WEB_GAME" ? String(board).split("|")[0] : String(game.gameType || "").toLowerCase(),
    gameStatus: game.gameStatus || "IDLE", proposedByUid: game.proposedByUid || "", myUid: uid, myName: me,
    partnerUid, partnerName: partner, isPlayerOne: isOne, isSolo: !partnerUid,
    isMyTurn: game.turnUid === uid, turnUid: game.turnUid || "",
    winnerUid: game.winnerUid || "", playerOneUid: oneUid, playerOneName: isOne ? me : partner,
    playerTwoUid: twoUid, playerTwoName: isOne ? partner : me,
    playerOneScore: game.playerOneScore || 0, playerTwoScore: game.playerTwoScore || 0,
    board
  };
}

function pushWebGameContext() {
  const frame = $("web-game-frame");
  const game = currentPrivateGame();
  if (!frame?.contentWindow || !["ACTIVE","FINISHED"].includes(game.gameStatus)) return;
  const context = buildWebGameContext(game);
  const board = typeof game.board === "string" ? game.board : JSON.stringify(game.board || {});
  frame.contentWindow.postMessage({ type: "GCHAT_ROOM_GAME_STATE", board, context }, location.origin);
}

function syncWebGameFrame() {
  const game = currentPrivateGame();
  const stage = $("web-game-stage");
  if (!stage) return;
  const supported = ["LUDO", "CHESS", "CARROM", "POOL", "BAGH_CHAL", "TIC_TAC_TOE", "CONNECT_FOUR", "RPS_DUEL"];
  if (["ACTIVE","FINISHED"].includes(game.gameStatus) && supported.includes(game.gameType)) {
    stage.classList.remove("hidden");
    const frame = $("web-game-frame");
    const src = "./games/" + game.gameType.toLowerCase() + ".html";
    if (frame.dataset.gameSrc !== src) {
      frame.dataset.gameSrc = src;
      frame.src = src;
    } else {
      pushWebGameContext();
    }
  } else {
    stage.classList.add("hidden");
    const frame = $("web-game-frame");
    if (frame) { frame.src = "about:blank"; frame.dataset.gameSrc = ""; }
  }
}

window.GPrivateRoomBridge = {
  getContext() { return JSON.stringify(buildWebGameContext(currentPrivateGame())); },
    async submitRpsChoice(choice) {
    if (!["R","P","S"].includes(choice) || !state.activeId) return;
    const ref=doc(db, CONTRACT.collections.rooms,state.activeId);
    await runTransaction(db,async tx=>{
      const snap=await tx.get(ref);if(!snap.exists())return;
      const room=snap.data(),g=room.game||{};
      if(g.gameType!=="RPS_DUEL"||g.gameStatus!=="ACTIVE")return;
      const parts=String(g.board||"1|0|0|-|-").split("|");while(parts.length<5)parts.push("-");
      let round=Number(parts[0])||1,s1=Number(parts[1])||0,s2=Number(parts[2])||0,c1=parts[3],c2=parts[4];
      const isOne=state.user.uid===room.memberOneUid;
      if((isOne&&c1!=="-")||(!isOne&&c2!=="-"))return;
      if(isOne)c1=choice;else c2=choice;
      if(!room.memberTwoUid)c2=["R","P","S"][Math.floor(Math.random()*3)];
      let status="ACTIVE",winner="";
      if(c1!=="-"&&c2!=="-"){
        if(c1!==c2){if((c1==="R"&&c2==="S")||(c1==="P"&&c2==="R")||(c1==="S"&&c2==="P"))s1++;else s2++;}
        if(s1>=3||s2>=3||round>=5){status="FINISHED";winner=s1>s2?room.memberOneUid:s2>s1?(room.memberTwoUid||state.user.uid):"DRAW";}
        else{round++;c1="-";c2="-";}
      }
      const next={...g,board:`${round}|${s1}|${s2}|${c1}|${c2}`,gameStatus:status,winnerUid:winner,turnUid:status==="FINISHED"?"":(g.proposedByUid||state.user.uid),playerOneScore:(g.playerOneScore||0)+(winner===room.memberOneUid?1:0),playerTwoScore:(g.playerTwoScore||0)+(winner===room.memberTwoUid&&winner?1:0)};
      const updates={game:next,updatedAt:serverTimestamp()};
      if(status==="FINISHED"&&room.call?.callStatus==="ACTIVE"&&room.call.videoPausedForGame&&room.call.wasVideoBeforeGame)updates.call={...room.call,cameraOn:true,videoPausedForGame:false,wasVideoBeforeGame:false};
      tx.update(ref,updates);
    });
  },
  async sendState(stateJson, nextTurnToken) {
    const game = currentPrivateGame();
    const room = state.privateRoom;
    if (!room || game.gameStatus !== "ACTIVE") return;
    if (game.turnUid && game.turnUid !== state.user.uid) return;
    if (String(stateJson || "").length > 16384) return showToast("Game state exceeded the 16 KB sync limit.");
    const oneUid = room.memberOneUid || room.ownerUid || room.createdByUid || "";
    const nextUid = nextTurnToken === "PARTNER"
      ? (state.user.uid === oneUid ? room.memberTwoUid : oneUid)
      : state.user.uid;
    await updateDoc(doc(db, CONTRACT.collections.rooms, state.activeId), {
      "game.board": stateJson, "game.turnUid": nextTurnToken === "ME" ? state.user.uid : (nextUid || game.turnUid || state.user.uid),
      updatedAt: serverTimestamp()
    });
  },
  async reportWin(result) {
    const room = state.privateRoom;
    const game = currentPrivateGame();
    if (!room || game.gameStatus !== "ACTIVE") return;
    const oneUid = room.memberOneUid || room.ownerUid || room.createdByUid || "";
    const winnerUid = result === "DRAW" ? "DRAW" : result === "P1" ? oneUid : result === "P2" ? (room.memberTwoUid || "BOT_AI") : result === "ME" ? state.user.uid : result === "PARTNER" ? (state.user.uid === oneUid ? room.memberTwoUid : oneUid) : (result === "BOT_AI" ? "BOT_AI" : state.user.uid);
    const updates = {
      "game.gameStatus": "FINISHED", "game.turnUid": "", "game.winnerUid": winnerUid || state.user.uid,
      "game.playerOneScore": (game.playerOneScore || 0) + (winnerUid === oneUid ? 1 : 0),
      "game.playerTwoScore": (game.playerTwoScore || 0) + (winnerUid === room.memberTwoUid ? 1 : 0),
      updatedAt: serverTimestamp()
    };
    if (room.call?.callStatus === "ACTIVE" && room.call.videoPausedForGame && room.call.wasVideoBeforeGame) {
      updates.call = { ...room.call, cameraOn: true, videoPausedForGame: false, wasVideoBeforeGame: false };
    }
    await updateDoc(doc(db, CONTRACT.collections.rooms, state.activeId), updates);
  }
};

window.addEventListener("message", (event) => {
  if (event.origin !== location.origin || event.data?.type !== "GCHAT_GAME_READY") return;
  pushWebGameContext();
});

function renderGamesList() {
  const box = $("games-list-box");
  clear(box);
  const game = currentPrivateGame();
  const options = [
    ["LUDO", "Nepali Ludo (Web board)"],
    ["CHESS", "Chess"],
    ["CARROM", "Carrom Board"],
    ["POOL", "8-Ball Pool"],
    ["BAGH_CHAL", "Bagh-Chal (Tiger & Goats)"],
    ["TIC_TAC_TOE", "Tic-Tac-Toe"],
    ["CONNECT_FOUR", "Connect Four"],
    ["RPS_DUEL", "Rock Paper Scissors"]
  ];
  if (game.gameStatus === "CHALLENGE") {
    box.appendChild(el("div", { class: "card" }, [
      el("strong", { text: webGameName(game.gameType) + " invitation" }),
      el("div", { class: "muted", text: (game.proposedByName || "Partner") + " wants to play." }),
      el("div", { class: "card-row" }, [
        el("button", { class: "btn btn-primary btn-sm", text: "Accept & Start", onclick: () => acceptWebGame().catch(e => showToast(e.message)) }),
        el("button", { class: "btn btn-secondary btn-sm", text: "Decline", onclick: () => closeWebGame().catch(e => showToast(e.message)) })
      ])
    ]));
    return;
  }
  if (game.gameStatus === "ACTIVE" || game.gameStatus === "FINISHED") {
    if (["TRUTH_OR_DARE","COUPLE_QUIZ","WORD_SCRAMBLE"].includes(game.gameType)) renderCustomGamePanel(box,game);
    box.appendChild(el("div", { class: "card" }, [
      el("strong", { text: webGameName(game.gameType) + (game.gameStatus === "FINISHED" ? " — Finished" : " — Live") }),
      el("div", { class: "muted", text: game.gameStatus === "FINISHED" ? "Game finished." : "Your turn: " + (game.turnUid === state.user.uid ? "You" : "Partner") }),
      el("button", { class: "btn btn-danger btn-sm", text: "Close Game", onclick: () => closeWebGame().catch(e => showToast(e.message)) })
    ]));
    syncWebGameFrame();
    return;
  }
  options.forEach(([type, title]) => box.appendChild(el("div", { class: "card card-row" }, [
    el("strong", { text: title }),
    el("button", { class: "btn btn-primary btn-sm", text: "Play", onclick: () => proposeWebGame(type).catch(e => showToast(e.message)) })
  ])));
  state.catalogGames.filter(cg=>["TRUTH_OR_DARE","COUPLE_QUIZ","WORD_SCRAMBLE"].includes(cg.templateType)&&cg.audienceScope!=="FAMILY_ONLY"&&(cg.audienceScope!=="PRIVATE_ADULT"||state.myProfile?.ageVerified18Plus===true)&&(cg.templateType!=="TRUTH_OR_DARE"||state.myProfile?.ageVerified18Plus===true)).forEach(cg=>box.appendChild(el("div",{class:"card card-row"},[
    el("div",{},[el("strong",{text:cg.title||cg.gameId}),el("div",{class:"muted",text:cg.description||cg.templateType})]),
    el("button",{class:"btn btn-primary btn-sm",text:"Play",onclick:()=>proposeWebCustomGame(cg).catch(e=>showToast(e.message))})
  ])));
}

// -------------------- Android-compatible Private Room WebRTC --------------------
async function sendPrivateRoomSignal(type, payload) {
  const room = state.privateRoom;
  if (!room || !state.user) return;
  await addDoc(collection(db, CONTRACT.collections.rooms, room.roomCode, CONTRACT.subcollections.callSignals), {
    roomId: room.roomCode, senderUid: state.user.uid, memberUids: room.memberUids,
    signalType: type, payload: JSON.stringify(payload).slice(0, 31500), createdAt: serverTimestamp()
  });
}

async function startPrivateRoomCall(callType) {
  const room = state.privateRoom;
  if (!room || !room.memberUids?.includes(state.user.uid)) return;
  if (room.call?.callStatus !== "IDLE") return showToast("A room call is already in progress.");
  const pauseVideo = callType === "VIDEO" && room.game?.gameStatus === "ACTIVE";
  const session = Date.now();
  const callerName = state.myProfile?.displayName || state.user.displayName || "Member";
  await updateDoc(doc(db, CONTRACT.collections.rooms, room.roomCode), {
    call: { callStatus:"RINGING", callType, callerUid:state.user.uid, callerName, callerMuted:false, calleeMuted:false, cameraOn:callType==="VIDEO" && !pauseVideo, videoPausedForGame:pauseVideo, wasVideoBeforeGame:pauseVideo, startedEpochMillis:session },
    updatedAt:serverTimestamp()
  });
  await beginPrivateRoomRtc(room, pauseVideo ? "VOICE" : callType, true, session);
  renderPrivateRoomCallUi();
}

async function acceptPrivateRoomCall() {
  const room = state.privateRoom;
  if (!room?.call || room.call.callStatus !== "RINGING" || room.call.callerUid === state.user.uid) return;
  const call = room.call;
  const pauseVideo = call.callType === "VIDEO" && room.game?.gameStatus === "ACTIVE";
  await updateDoc(doc(db, CONTRACT.collections.rooms, room.roomCode), {
    "call.callStatus":"ACTIVE", "call.cameraOn":call.callType==="VIDEO" && !pauseVideo,
    "call.videoPausedForGame":pauseVideo, updatedAt:serverTimestamp()
  });
  await beginPrivateRoomRtc(room, pauseVideo ? "VOICE" : call.callType, false, call.startedEpochMillis);
  renderPrivateRoomCallUi();
}

async function beginPrivateRoomRtc(room, callType, isCaller, session) {
  teardownPrivateRoomRtc();
  state.processedPrivateSignals.clear();
  state.pendingPrivateIce = [];
  const pc = new RTCPeerConnection(await getRtcIceConfig());
  state.privateRoomPc = pc;
  const stream = await navigator.mediaDevices.getUserMedia({audio:true,video:callType==="VIDEO" ? {facingMode:state.facingMode}:false});
  state.localStream = stream;
  $("local-video").srcObject = stream;
  stream.getTracks().forEach(track=>pc.addTrack(track,stream));
  pc.ontrack = (e) => {
    const remoteStream = e.streams?.[0] || new MediaStream([e.track]);
    const remoteAudio = $("remote-audio");
    const remoteVid = $("remote-video");
    if (remoteAudio && remoteAudio.srcObject !== remoteStream) {
      remoteAudio.srcObject = remoteStream;
      remoteAudio.play?.().catch(() => {});
    }
    if (remoteVid && remoteVid.srcObject !== remoteStream) {
      remoteVid.srcObject = remoteStream;
      remoteVid.play?.().catch(() => {});
    }
  };
  pc.onicecandidate = e => { if(e.candidate) sendPrivateRoomSignal("ICE",{session,sdpMid:e.candidate.sdpMid,sdpMLineIndex:e.candidate.sdpMLineIndex,candidate:e.candidate.candidate}).catch(()=>{}); };
  if(isCaller) {
    const offer=await pc.createOffer();
    await pc.setLocalDescription(offer);
    await sendPrivateRoomSignal("OFFER",{session,sdp:offer.sdp});
  } else {
    const existing = await getDocs(query(collection(db, CONTRACT.collections.rooms, room.roomCode, CONTRACT.subcollections.callSignals), where("memberUids", "array-contains", state.user.uid)));
    await processPrivateRoomSignals(existing, room.roomCode);
  }
}

async function processPrivateRoomSignals(snap, roomId) {
  const pc=state.privateRoomPc;
  if(!pc || state.privateRoom?.roomCode!==roomId) return;
  const currentSession=state.privateRoom?.call?.startedEpochMillis || 0;
  for(const d of snap.docs) {
    if(state.processedPrivateSignals.has(d.id)) continue;
    const sig=d.data();
    if(sig.senderUid===state.user.uid) {state.processedPrivateSignals.add(d.id);continue;}
    let payload={};try{payload=JSON.parse(sig.payload||"{}")}catch{continue}
    if(payload.session && currentSession && payload.session!==currentSession) continue;
    state.processedPrivateSignals.add(d.id);
    try {
      if(sig.signalType==="OFFER") {
        await pc.setRemoteDescription({type:"offer",sdp:payload.sdp});
        for(const candidate of state.pendingPrivateIce.splice(0)) await pc.addIceCandidate(candidate);
        const answer=await pc.createAnswer();await pc.setLocalDescription(answer);
        await sendPrivateRoomSignal("ANSWER",{session:currentSession,sdp:answer.sdp});
      } else if(sig.signalType==="ANSWER") {
        await pc.setRemoteDescription({type:"answer",sdp:payload.sdp});
        for(const candidate of state.pendingPrivateIce.splice(0)) await pc.addIceCandidate(candidate);
      } else if(sig.signalType==="ICE" && payload.candidate) {
        const candidate={candidate:payload.candidate,sdpMid:payload.sdpMid||null,sdpMLineIndex:payload.sdpMLineIndex??0};
        if(pc.remoteDescription) await pc.addIceCandidate(candidate); else state.pendingPrivateIce.push(candidate);
      } else if(sig.signalType==="HANGUP") {
        teardownPrivateRoomRtc();
      }
    } catch(err){console.warn("Private room signal processing:",err)}
  }
}

function stopPrivateRoomRingtone(){
 if(state.privateRingInterval)clearInterval(state.privateRingInterval);state.privateRingInterval=null;
 try{state.privateRingContext?.close?.()}catch{}state.privateRingContext=null;
}
function startPrivateRoomRingtone(){
 if(state.privateRingInterval)return;
 const Ctx=window.AudioContext||window.webkitAudioContext;if(!Ctx)return;
 try{
  const ctx=new Ctx();state.privateRingContext=ctx;
  const beep=()=>{if(ctx.state==="closed")return;const osc=ctx.createOscillator(),gain=ctx.createGain();osc.type="sine";osc.frequency.value=880;gain.gain.setValueAtTime(.0001,ctx.currentTime);gain.gain.exponentialRampToValueAtTime(.08,ctx.currentTime+.03);gain.gain.exponentialRampToValueAtTime(.0001,ctx.currentTime+.28);osc.connect(gain);gain.connect(ctx.destination);osc.start();osc.stop(ctx.currentTime+.3);};
  beep();state.privateRingInterval=setInterval(beep,1400);
 }catch(e){console.warn("Browser ringtone unavailable",e);}
}
function armPrivateRoomRingTimeout(room,call){
 const key=room.roomCode+":"+(call.startedEpochMillis||0);if(state.privateRingSession===key)return;
 if(state.privateRingTimeout)clearTimeout(state.privateRingTimeout);
 state.privateRingSession=key;
 const deadline=(call.startedEpochMillis||Date.now())+28000;
 state.privateRingTimeout=setTimeout(async()=>{
  const latest=state.privateRoom?.call;
  if(latest?.callStatus==="RINGING"&&latest.startedEpochMillis===call.startedEpochMillis){
   stopPrivateRoomRingtone();teardownPrivateRoomRtc();
   await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{call:{callStatus:"IDLE",callType:"VOICE",callerUid:"",callerName:"",callerMuted:false,calleeMuted:false,cameraOn:false,videoPausedForGame:false,wasVideoBeforeGame:false,startedEpochMillis:0},updatedAt:serverTimestamp()}).catch(()=>{});
  }
 },Math.max(500,deadline-Date.now()));
 if(document.hidden&&state.privateNotifiedSession!==key&&"Notification"in window&&Notification.permission==="granted"){
  state.privateNotifiedSession=key;try{const n=new Notification("G Chat — Incoming call",{body:(call.callerName||"Partner")+" is calling your Private Room"});n.onclick=()=>window.focus();}catch{}
 }
}

function renderPrivateRoomCallUi() {
  const room=state.privateRoom, call=room?.call;
  if(!room || !call || call.callStatus==="IDLE") {
    stopPrivateRoomRingtone();if(state.privateRingTimeout)clearTimeout(state.privateRingTimeout);state.privateRingTimeout=null;state.privateRingSession="";
    $("incoming-call-banner").classList.add("hidden");
    $("call-stage-inline").classList.add("hidden");
    if(state.privateRoomPc) teardownPrivateRoomRtc();
    return;
  }
  const isCaller=call.callerUid===state.user.uid;
  const video=call.callType==="VIDEO" && !call.videoPausedForGame && call.cameraOn!==false;
  state.localStream?.getVideoTracks().forEach(track=>{track.enabled=video;});
  if(call.callStatus==="RINGING") { armPrivateRoomRingTimeout(room,call);startPrivateRoomRingtone(); } else { stopPrivateRoomRingtone();if(state.privateRingTimeout)clearTimeout(state.privateRingTimeout);state.privateRingTimeout=null;state.privateRingSession=""; }
  if(call.callStatus==="RINGING" && !isCaller) {
    $("incoming-call-title").textContent=(call.callerName||"Partner")+" • "+(video?"Video Call":"Voice Call");
    $("incoming-call-subtitle").textContent="Incoming private room call";
    $("incoming-call-banner").classList.remove("hidden");
    $("accept-call-btn").onclick=()=>acceptPrivateRoomCall().catch(e=>showToast(e.message));
    $("decline-call-btn").onclick=()=>endPrivateRoomCall();
    return;
  }
  $("incoming-call-banner").classList.add("hidden");
  const name=call.callerUid===state.user.uid?(room.memberTwoName||"Partner"):(call.callerName||room.memberOneName||"Partner");
  if(call.callStatus==="ACTIVE" && video && !state.privateRoomCallMinimized) {
    $("call-stage-inline").classList.add("hidden");$("call-fullscreen").classList.remove("hidden");
    $("fs-partner-name").textContent=name;$("fs-call-status").textContent="Private room video call";
    $("fs-end-btn").onclick=()=>endPrivateRoomCall();
    $("fs-minimize-btn").onclick=()=>{state.privateRoomCallMinimized=true;renderPrivateRoomCallUi()};
  } else {
    $("call-fullscreen").classList.add("hidden");$("call-stage-inline").classList.remove("hidden");
    $("inline-call-label").textContent=(video?"Video":"Voice")+" • "+name;
    $("inline-call-sub").textContent=call.callStatus==="RINGING"?"Ringing…":"Connected";
    $("inline-expand-btn").classList.toggle("hidden",!(video&&call.callStatus==="ACTIVE"));
    $("inline-expand-btn").onclick=()=>{state.privateRoomCallMinimized=false;renderPrivateRoomCallUi()};
    $("inline-end-btn").onclick=()=>endPrivateRoomCall();
    $("inline-mute-btn").onclick=async()=>{state.micMuted=!state.micMuted;state.localStream?.getAudioTracks().forEach(t=>t.enabled=!state.micMuted);$("inline-mute-btn").textContent=state.micMuted?"Unmute":"Mute";await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{[call.callerUid===state.user.uid?"call.callerMuted":"call.calleeMuted"]:state.micMuted,updatedAt:serverTimestamp()}).catch(()=>{});};
  }
}

async function endPrivateRoomCall() {
  const room=state.privateRoom;if(!room)return;
  try{await sendPrivateRoomSignal("HANGUP",{session:room.call?.startedEpochMillis||0})}catch{}
  stopPrivateRoomRingtone();if(state.privateRingTimeout)clearTimeout(state.privateRingTimeout);state.privateRingTimeout=null;state.privateRingSession="";
  teardownPrivateRoomRtc();
  state.privateRoomCallMinimized=false;
  await updateDoc(doc(db, CONTRACT.collections.rooms,room.roomCode),{call:{callStatus:"IDLE",callType:"VOICE",callerUid:"",callerName:"",callerMuted:false,calleeMuted:false,cameraOn:false,videoPausedForGame:false,wasVideoBeforeGame:false,startedEpochMillis:0},updatedAt:serverTimestamp()});
  renderPrivateRoomCallUi();
}

function teardownPrivateRoomRtc() {
  stopPrivateRoomRingtone();
  if(state.privateRoomPc){try{state.privateRoomPc.close()}catch{}state.privateRoomPc=null}
  if(state.localStream){state.localStream.getTracks().forEach(t=>t.stop());state.localStream=null}
  $("local-video").srcObject=null;$("remote-video").srcObject=null;
  const ra=$("remote-audio");if(ra)ra.srcObject=null;
}

$("watch-start-btn").addEventListener("click",()=>startWatchTogether().catch(e=>showToast(e.message)));
$("watch-play-pause-btn").addEventListener("click",()=>toggleWatchTogether().catch(e=>showToast(e.message)));
$("watch-back-btn").addEventListener("click",()=>seekWatchTogether(-10).catch(e=>showToast(e.message)));
$("watch-forward-btn").addEventListener("click",()=>seekWatchTogether(10).catch(e=>showToast(e.message)));
$("watch-stop-btn").addEventListener("click",()=>stopWatchTogether().catch(e=>showToast(e.message)));

// -------------------- WebRTC Calling (Offline Block + 28s Auto-Cut + Full-Screen Answered Video) --------------------
async function getRtcIceConfig() {
  const iceServers = [
    { urls: "stun:stun.cloudflare.com:3478" },
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" },
  ];
  const ic = state.iceConfig;
  const turnEndpoint = (ic?.meteredApiUrl || "https://gchat-turn.kgranshi.workers.dev/turn-credentials").trim();
  // Fetch fresh short-lived Cloudflare TURN credentials for every new call.
  if (turnEndpoint.startsWith("https://")) {
    try {
      const resp = await fetch(turnEndpoint, {
        method: "GET",
        cache: "no-store",
        headers: { Accept: "application/json" },
      });
      if (resp.ok) {
        const data = await resp.json();
        const dynamicServers = Array.isArray(data) ? data : data?.iceServers;
        if (Array.isArray(dynamicServers)) {
          for (const server of dynamicServers) {
            if (!server?.urls) continue;
            const hasUrls = Array.isArray(server.urls)
              ? server.urls.length > 0
              : typeof server.urls === "string" && server.urls.trim().length > 0;
            if (hasUrls) iceServers.push(server);
          }
        }
      } else {
        console.warn("TURN credential endpoint returned HTTP", resp.status);
      }
    } catch (error) {
      console.warn("Could not fetch fresh TURN credentials; using configured fallback ICE servers.", error);
    }
  }
  if (ic?.turnUrls?.length && ic.turnUsername && ic.turnCredential) {
    iceServers.push({ urls: ic.turnUrls, username: ic.turnUsername, credential: ic.turnCredential });
  }
  return { iceServers };
}

function stopFriendRingtone() {
  if (state.friendRingInterval) clearInterval(state.friendRingInterval);
  state.friendRingInterval = null;
  try { state.friendRingContext?.close?.(); } catch {}
  state.friendRingContext = null;
}

function startFriendRingtone(isIncoming) {
  if (state.friendRingInterval) return;
  const Ctx = window.AudioContext || window.webkitAudioContext;
  if (!Ctx) return;
  try {
    const ctx = new Ctx();
    state.friendRingContext = ctx;
    const beep = () => {
      if (ctx.state === "closed") return;
      if (ctx.state === "suspended") ctx.resume?.().catch(() => {});
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "sine";
      osc.frequency.value = isIncoming ? 880 : 440;
      const dur = isIncoming ? 0.34 : 0.45;
      gain.gain.setValueAtTime(0.0001, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(isIncoming ? 0.09 : 0.045, ctx.currentTime + 0.03);
      gain.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + dur);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + dur + 0.02);
    };
    beep();
    state.friendRingInterval = setInterval(beep, isIncoming ? 1500 : 2800);
  } catch (e) {
    console.warn("Friend ringtone unavailable", e);
  }
}

async function clearFriendCallSignals(pairId) {
  try {
    const q = query(
      collection(db, CONTRACT.collections.friendships, pairId, CONTRACT.subcollections.callSignals),
      where("memberUids", "array-contains", state.user.uid)
    );
    const snap = await getDocs(q);
    for (let i = 0; i < snap.docs.length; i += 400) {
      const batch = writeBatch(db);
      snap.docs.slice(i, i + 400).forEach((d) => batch.delete(d.ref));
      await batch.commit();
    }
  } catch {}
}

async function startFriendCall(friendship, callType) {
  recordWebActivity();
  const pUid = getPartnerUid(friendship);
  const pName = resolveDisplayName(pUid, getFriendshipNameFallback(friendship));
  const pPres = state.presenceMap.get(pUid);
  // Strictly refuse RINGING when partner is offline
  if (!isPresenceOnline(pPres)) {
    showToast(`${pName} is offline right now.`);
    return;
  }
  const myName = state.isAdmin ? "G Chat" : state.myProfile?.displayName || "Member";
  const sessionEpoch = Date.now();
  openFriendChat(friendship.id);
  state.callMinimized = false;
  await clearFriendCallSignals(friendship.id);
  await updateDoc(doc(db, CONTRACT.collections.friendships, friendship.id), {
    call: {
      callStatus: "RINGING",
      callType,
      callerUid: state.user.uid,
      callerName: myName,
      callerMuted: false,
      calleeMuted: false,
      cameraOn: callType === "VIDEO",
      videoPausedForGame: false,
      wasVideoBeforeGame: false,
      startedEpochMillis: sessionEpoch,
    },
    updatedAt: serverTimestamp(),
  });
  await beginWebRtc(friendship, callType, true, sessionEpoch);
}

function checkIncomingOrRingingCalls() {
  if (!state.user) return;
  const uid = state.user.uid;
  const incoming = state.friendships.find(
    (f) => f.status === "ACCEPTED" && f.call?.callStatus === "RINGING" && f.call?.callerUid !== uid
  );
  const banner = $("incoming-call-banner");
  if (incoming) {
    const cName = resolveDisplayName(incoming.call.callerUid, incoming.call.callerName);
    const isVid = incoming.call.callType === "VIDEO";
    $("incoming-call-title").textContent = `${cName} • ${isVid ? "Video Call" : "Voice Call"}`;
    $("incoming-call-subtitle").textContent = "Incoming call...";
    banner.classList.remove("hidden");
    startFriendRingtone(true);
    const nKey = `${incoming.id}:${incoming.call.startedEpochMillis || 0}`;
    if (document.hidden && state.friendNotifiedSession !== nKey && "Notification" in window && Notification.permission === "granted") {
      state.friendNotifiedSession = nKey;
      try {
        const n = new Notification("G Chat — Incoming call", { body: `${cName} is calling you` });
        n.onclick = () => window.focus();
      } catch {}
    }
    $("accept-call-btn").onclick = async () => {
      recordWebActivity();
      stopFriendRingtone();
      banner.classList.add("hidden");
      openFriendChat(incoming.id);
      state.callMinimized = false;
      const sessionEpoch = incoming.call.startedEpochMillis || Date.now();
      await updateDoc(doc(db, CONTRACT.collections.friendships, incoming.id), {
        "call.callStatus": "ACTIVE",
        "call.startedEpochMillis": sessionEpoch,
        updatedAt: serverTimestamp(),
      });
      await beginWebRtc(incoming, incoming.call.callType || "VIDEO", false, sessionEpoch);
    };
    $("decline-call-btn").onclick = () => endFriendCall(incoming);
  } else if (state.activeMode !== "private") {
    banner.classList.add("hidden");
  }

  // Outgoing RINGING timeout + auto-cut if partner goes offline
  const outgoingRinging = state.friendships.find(
    (f) => f.status === "ACCEPTED" && f.call?.callStatus === "RINGING" && f.call?.callerUid === uid
  );
  clearTimeout(state.ringTimer);
  if (outgoingRinging) {
    startFriendRingtone(false);
    const pUid = getPartnerUid(outgoingRinging);
    const pPres = state.presenceMap.get(pUid);
    if (pPres && !isPresenceOnline(pPres)) {
      endFriendCall(outgoingRinging);
      showToast(`${resolveDisplayName(pUid)} went offline — call ended.`);
      return;
    }
    const elapsed = Date.now() - (outgoingRinging.call.startedEpochMillis || Date.now());
    const remain = Math.max(1000, RING_TIMEOUT_MS - elapsed);
    state.ringTimer = setTimeout(() => {
      endFriendCall(outgoingRinging);
      showToast("No answer — call ended.");
    }, remain);
  } else if (!incoming) {
    stopFriendRingtone();
  }

  // Update inline or full-screen overlay for active/ringing friend call
  const activeF = state.friendships.find(
    (f) => f.status === "ACCEPTED" && (f.id === state.activeCallPairId || f.call?.callStatus === "ACTIVE" || (f.call?.callStatus === "RINGING" && f.call?.callerUid === uid))
  );
  updateCallUiOverlay(activeF);
}

async function toggleFriendMicMute(friendship) {
  state.micMuted = !state.micMuted;
  state.localStream?.getAudioTracks().forEach((t) => { t.enabled = !state.micMuted; });
  $("fs-mute-btn").textContent = state.micMuted ? "🔇" : "🎤";
  $("inline-mute-btn").textContent = state.micMuted ? "Unmute" : "Mute";
  const field = friendship.call?.callerUid === state.user.uid ? "call.callerMuted" : "call.calleeMuted";
  await updateDoc(doc(db, CONTRACT.collections.friendships, friendship.id), {
    [field]: state.micMuted,
    updatedAt: serverTimestamp(),
  }).catch(() => {});
}

function updateCallUiOverlay(friendship) {
  if (state.activeMode === "private") return;
  const inline = $("call-stage-inline");
  const fs = $("call-fullscreen");
  if (!friendship || !friendship.call || friendship.call.callStatus === "IDLE") {
    inline.classList.add("hidden");
    fs.classList.add("hidden");
    if (state.pc) teardownWebRtc();
    return;
  }

  const isVideo = friendship.call.callType === "VIDEO" || friendship.call.cameraOn === true;
  const isAnswered = friendship.call.callStatus === "ACTIVE";
  const pUid = getPartnerUid(friendship);
  const pName = resolveDisplayName(pUid, getFriendshipNameFallback(friendship));

  $("inline-mute-btn").textContent = state.micMuted ? "Unmute" : "Mute";
  $("inline-mute-btn").onclick = () => toggleFriendMicMute(friendship);
  $("fs-mute-btn").textContent = state.micMuted ? "🔇" : "🎤";
  $("fs-mute-btn").onclick = () => toggleFriendMicMute(friendship);

  // Once answered, open Full-Screen Video Call overlay automatically
  if (isVideo && isAnswered && !state.callMinimized) {
    inline.classList.add("hidden");
    fs.classList.remove("hidden");
    $("fs-partner-name").textContent = pName;
    $("fs-call-status").textContent = "HD Video Connected";
    $("fs-end-btn").onclick = () => endFriendCall(friendship);
    $("fs-minimize-btn").onclick = () => {
      state.callMinimized = true;
      updateCallUiOverlay(friendship);
    };
  } else {
    fs.classList.add("hidden");
    inline.classList.remove("hidden");
    $("inline-call-label").textContent = `${isVideo ? "Video Call" : "Voice Call"} • ${pName}`;
    $("inline-call-sub").textContent = friendship.call.callStatus === "RINGING" ? "Ringing..." : "Connected";
    $("inline-expand-btn").classList.toggle("hidden", !(isVideo && isAnswered));
    $("inline-expand-btn").onclick = () => {
      state.callMinimized = false;
      updateCallUiOverlay(friendship);
    };
    $("inline-end-btn").onclick = () => endFriendCall(friendship);
  }
}

function parseFriendSignalPayload(rawPayload) {
  if (typeof rawPayload !== "string") return {};
  const trimmed = rawPayload.trim();
  if (trimmed.startsWith("{")) {
    try { return JSON.parse(trimmed); } catch {}
  }
  return { rawSdp: trimmed };
}

async function processFriendCallSignals(snap, pairId) {
  const pc = state.pc;
  if (!pc || state.activeCallPairId !== pairId) return;
  const f = state.friendships.find((x) => x.id === pairId);
  const currentSession = state.friendCallEpoch || f?.call?.startedEpochMillis || 0;
  for (const d of snap.docs) {
    if (state.processedSignalIds.has(d.id)) continue;
    const sig = d.data();
    if (sig.senderUid === state.user.uid) {
      state.processedSignalIds.add(d.id);
      continue;
    }
    const payload = parseFriendSignalPayload(sig.payload);
    if (payload.session && currentSession && Number(payload.session) !== Number(currentSession)) continue;
    state.processedSignalIds.add(d.id);
    try {
      if (sig.signalType === "OFFER") {
        const sdp = payload.sdp || payload.rawSdp || "";
        if (!sdp) continue;
        await pc.setRemoteDescription({ type: "offer", sdp });
        for (const candidate of state.pendingFriendIce.splice(0)) {
          await pc.addIceCandidate(candidate).catch(() => {});
        }
        const ans = await pc.createAnswer();
        await pc.setLocalDescription(ans);
        await sendCallSignal(pairId, "ANSWER", JSON.stringify({ session: currentSession, sdp: ans.sdp }));
      } else if (sig.signalType === "ANSWER") {
        const sdp = payload.sdp || payload.rawSdp || "";
        if (!sdp) continue;
        await pc.setRemoteDescription({ type: "answer", sdp });
        for (const candidate of state.pendingFriendIce.splice(0)) {
          await pc.addIceCandidate(candidate).catch(() => {});
        }
      } else if (sig.signalType === "ICE" && payload.candidate) {
        const candidate = {
          candidate: payload.candidate,
          sdpMid: payload.sdpMid || null,
          sdpMLineIndex: payload.sdpMLineIndex ?? 0,
        };
        if (pc.remoteDescription) {
          await pc.addIceCandidate(candidate).catch(() => {});
        } else {
          state.pendingFriendIce.push(candidate);
        }
      } else if (sig.signalType === "HANGUP") {
        teardownWebRtc();
      }
    } catch (err) {
      console.warn("Friend call signal error:", err);
    }
  }
}

function attachCallSignalListener(pairId) {
  state.convUnsubs.push(
    onSnapshot(
      query(collection(db, CONTRACT.collections.friendships, pairId, CONTRACT.subcollections.callSignals), where("memberUids", "array-contains", state.user.uid)),
      (snap) => {
        processFriendCallSignals(snap, pairId).catch(() => {});
      }
    )
  );
}

async function sendCallSignal(pairId, signalType, payload) {
  const f = state.friendships.find((x) => x.id === pairId);
  if (!f) return;
  await addDoc(collection(db, CONTRACT.collections.friendships, pairId, CONTRACT.subcollections.callSignals), {
    pairId,
    senderUid: state.user.uid,
    memberUids: f.memberUids,
    signalType,
    payload: String(payload).slice(0, 31500),
    createdAt: serverTimestamp(),
  });
}

async function beginWebRtc(friendship, callType, isCaller, sessionEpoch = Date.now()) {
  teardownWebRtc();
  setCallSpeaker(false);
  state.activeCallPairId = friendship.id;
  state.friendCallEpoch = sessionEpoch;
  state.processedSignalIds.clear();
  state.pendingFriendIce = [];
  const rtcCfg = await getRtcIceConfig();
  const pc = new RTCPeerConnection(rtcCfg);
  state.pc = pc;

  const stream = await navigator.mediaDevices.getUserMedia({
    audio: true,
    video: callType === "VIDEO" ? { facingMode: state.facingMode } : false,
  });
  state.localStream = stream;
  $("local-video").srcObject = stream;
  stream.getTracks().forEach((tr) => pc.addTrack(tr, stream));

  pc.ontrack = (evt) => {
    const remoteStream = evt.streams?.[0] || new MediaStream([evt.track]);
    const remoteAudio = $("remote-audio");
    const remoteVid = $("remote-video");
    if (remoteAudio && remoteAudio.srcObject !== remoteStream) {
      remoteAudio.srcObject = remoteStream;
      remoteAudio.play?.().catch(() => {});
    }
    if (remoteVid && remoteVid.srcObject !== remoteStream) {
      remoteVid.srcObject = remoteStream;
      remoteVid.play?.().catch(() => {});
    }
  };
  pc.onicecandidate = (evt) => {
    if (evt.candidate) {
      sendCallSignal(
        friendship.id,
        "ICE",
        JSON.stringify({
          session: sessionEpoch,
          sdpMid: evt.candidate.sdpMid,
          sdpMLineIndex: evt.candidate.sdpMLineIndex,
          candidate: evt.candidate.candidate,
        })
      ).catch(() => {});
    }
  };

  if (isCaller) {
    const offer = await pc.createOffer();
    await pc.setLocalDescription(offer);
    await sendCallSignal(friendship.id, "OFFER", JSON.stringify({ session: sessionEpoch, sdp: offer.sdp }));
  } else {
    const existing = await getDocs(
      query(
        collection(db, CONTRACT.collections.friendships, friendship.id, CONTRACT.subcollections.callSignals),
        where("memberUids", "array-contains", state.user.uid)
      )
    );
    await processFriendCallSignals(existing, friendship.id);
  }
}

async function endFriendCall(friendship) {
  try {
    await sendCallSignal(friendship.id, "HANGUP", JSON.stringify({ session: friendship.call?.startedEpochMillis || state.friendCallEpoch || 0 }));
  } catch {}
  stopFriendRingtone();
  teardownWebRtc();
  try {
    await updateDoc(doc(db, CONTRACT.collections.friendships, friendship.id), {
      call: {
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
      },
      updatedAt: serverTimestamp(),
    });
  } catch {
    // ignore cleanup error
  }
}

function setCallSpeaker(enabled) {
  state.speakerOn = !!enabled;
  if (window.GChatAndroid?.setSpeakerphoneEnabled && window.__GCHAT_NATIVE_BRIDGE_NONCE) {
    window.GChatAndroid.setSpeakerphoneEnabled(window.__GCHAT_NATIVE_BRIDGE_NONCE, state.speakerOn);
  }
  $("fs-speaker-btn").textContent = state.speakerOn ? "🔊" : "🔈";
  $("inline-speaker-btn").textContent = state.speakerOn ? "Speaker On" : "Speaker";
}

function teardownWebRtc() {
  stopFriendRingtone();
  if (window.GChatAndroid?.resetCallAudioRoute && window.__GCHAT_NATIVE_BRIDGE_NONCE) {
    window.GChatAndroid.resetCallAudioRoute(window.__GCHAT_NATIVE_BRIDGE_NONCE);
  }
  state.speakerOn = false;
  state.micMuted = false;
  state.camOff = false;
  state.pendingFriendIce = [];
  state.friendCallEpoch = 0;
  $("fs-speaker-btn").textContent = "🔈";
  $("inline-speaker-btn").textContent = "Speaker";
  $("fs-mute-btn").textContent = "🎤";
  $("fs-mute-btn").onclick = null;
  $("inline-mute-btn").textContent = "Mute";
  $("inline-mute-btn").onclick = null;
  $("fs-cam-btn").textContent = "📹";
  if (state.pc) { try { state.pc.close(); } catch {} state.pc = null; }
  if (state.localStream) { state.localStream.getTracks().forEach((t) => t.stop()); state.localStream = null; }
  $("local-video").srcObject = null;
  $("remote-video").srcObject = null;
  const ra = $("remote-audio");
  if (ra) ra.srcObject = null;
  state.activeCallPairId = null;
  clearTimeout(state.ringTimer);
}

if (window.GChatAndroid?.setSpeakerphoneEnabled) {
  $("fs-speaker-btn").classList.remove("hidden");
  $("inline-speaker-btn").classList.remove("hidden");
}
$("fs-speaker-btn").addEventListener("click", () => setCallSpeaker(!state.speakerOn));
$("inline-speaker-btn").addEventListener("click", () => setCallSpeaker(!state.speakerOn));

$("fs-mute-btn").addEventListener("click", async () => {
  if (state.activeMode === "private" && state.privateRoom?.call?.callStatus === "ACTIVE") {
    state.micMuted = !state.micMuted;
    state.localStream?.getAudioTracks().forEach((t) => { t.enabled = !state.micMuted; });
    $("fs-mute-btn").textContent = state.micMuted ? "🔇" : "🎤";
    const room = state.privateRoom;
    await updateDoc(doc(db, CONTRACT.collections.rooms, room.roomCode), {
      [room.call.callerUid === state.user.uid ? "call.callerMuted" : "call.calleeMuted"]: state.micMuted,
      updatedAt: serverTimestamp(),
    }).catch(() => {});
  }
});

$("fs-cam-btn").addEventListener("click", async () => {
  state.camOff = !state.camOff;
  state.localStream?.getVideoTracks().forEach((t) => { t.enabled = !state.camOff; });
  $("fs-cam-btn").textContent = state.camOff ? "🚫" : "📹";
  if (state.activeMode === "private") {
    const room = state.privateRoom;
    if (room?.call?.callStatus === "ACTIVE") {
      await updateDoc(doc(db, CONTRACT.collections.rooms, room.roomCode), {
        "call.cameraOn": !state.camOff,
        "call.callType": "VIDEO",
        "call.videoPausedForGame": false,
        updatedAt: serverTimestamp(),
      }).catch(() => {});
    }
  } else if (state.activeCallPairId) {
    const f = state.friendships.find((x) => x.id === state.activeCallPairId);
    if (f?.call?.callStatus && f.call.callStatus !== "IDLE") {
      await updateDoc(doc(db, CONTRACT.collections.friendships, f.id), {
        "call.cameraOn": !state.camOff,
        "call.callType": !state.camOff ? "VIDEO" : f.call.callType,
        updatedAt: serverTimestamp(),
      }).catch(() => {});
    }
  }
});

$("fs-flip-cam-btn").addEventListener("click", async () => {
  const activePc = state.pc || state.privateRoomPc;
  if (!activePc || !state.localStream) return;
  state.facingMode = state.facingMode === "user" ? "environment" : "user";
  try {
    const nextStream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: state.facingMode }, audio: false });
    const newTrack = nextStream.getVideoTracks()[0];
    const sender = activePc?.getSenders().find((s) => s.track?.kind === "video");
    if (sender && newTrack) await sender.replaceTrack(newTrack);
    state.localStream.getVideoTracks().forEach((t) => t.stop());
    state.localStream.addTrack(newTrack);
    $("local-video").srcObject = state.localStream;
  } catch (e) {
    showToast("Camera switch unavailable on this device.");
  }
});

// -------------------- Settings Modal (with "Talking with G Chat" moved here!) --------------------
$("open-settings-btn").addEventListener("click", () => {
  if (!state.user || !state.myProfile) return;
  const p = state.myProfile;
  showModal((card, close) => {
    card.appendChild(el("h3", { text: "Profile & Settings" }));

    // Moved "Talking with G Chat" here for non-admin users so Friend List stays clean!
    if (!state.isAdmin) {
      card.appendChild(
        el("div", { class: "card", style: "border-color:rgba(167,139,250,0.45);" }, [
          el("div", { class: "card-row" }, [
            el("div", {}, [
              el("strong", { text: "Talking with G Chat" }),
              el("div", { class: "muted", text: "Message G Chat support directly without cluttering your Friend List." }),
            ]),
            el("button", {
              class: "btn btn-primary btn-sm",
              text: "Open",
              onclick: openSupportChatInSettings,
            }),
          ]),
        ])
      );
    }

    const nameInput = el("input", { class: "input", value: state.isAdmin ? "G Chat" : p.displayName || "", maxlength: "60" });
    if (state.isAdmin) nameInput.disabled = true;

    card.appendChild(el("label", {}, [el("span", { class: "muted", text: "Display Name (shown instead of Gmail)" }), nameInput]));
    card.appendChild(el("div", { class: "muted", text: `Friend Code: ${p.friendCode || ""}` }));
    const newAppPassword = el("input", { class: "input", type: "password", minlength: "4", autocomplete: "new-password", placeholder: "New App Password (min 4 chars)" });
    const confirmAppPassword = el("input", { class: "input", type: "password", minlength: "4", autocomplete: "new-password", placeholder: "Confirm new App Password" });
    const changeAppPasswordBtn = el("button", {
      class: "btn btn-secondary btn-sm",
      text: "Change App Password",
      onclick: async () => {
        const password = newAppPassword.value;
        if (password.length < 4) return showToast("App Password must be at least 4 characters.");
        if (password !== confirmAppPassword.value) return showToast("App Passwords do not match.");
        try {
          const salt = generateVaultSaltHex();
          const hash = await hashAppPassword(password, salt);
          await updateDoc(doc(db, CONTRACT.collections.users, state.user.uid), {
            passwordSalt: salt,
            passwordHash: hash,
            updatedAt: serverTimestamp(),
          });
          if (window.GChatAndroid?.saveLocalVaultCredentials && window.__GCHAT_NATIVE_BRIDGE_NONCE) {
            window.GChatAndroid.saveLocalVaultCredentials(
              window.__GCHAT_NATIVE_BRIDGE_NONCE,
              p.username || "",
              salt,
              hash,
            );
          }
          newAppPassword.value = "";
          confirmAppPassword.value = "";
          showToast("App Password updated.");
        } catch (error) {
          showToast(error?.message || "Could not update App Password.");
        }
      },
    });
    card.appendChild(el("div", { class: "card", style: "margin-top:12px;" }, [
      el("strong", { text: "App Password" }),
      el("div", { class: "muted", text: "Used with your G Code to unlock the Android app when you do not use fingerprint or device PIN." }),
      newAppPassword,
      confirmAppPassword,
      changeAppPasswordBtn,
    ]));

    if (window.GChatAndroid?.getDeviceSecuritySettings && window.__GCHAT_NATIVE_BRIDGE_NONCE) {
      let deviceSecurity = {};
      try {
        deviceSecurity = JSON.parse(
          window.GChatAndroid.getDeviceSecuritySettings(window.__GCHAT_NATIVE_BRIDGE_NONCE) || "{}"
        );
      } catch (_) {}

      const shieldToggle = el("input", { type: "checkbox" });
      shieldToggle.checked = deviceSecurity.screenShieldEnabled !== false;
      shieldToggle.addEventListener("change", () => {
        window.GChatAndroid.setScreenShieldEnabled(
          window.__GCHAT_NATIVE_BRIDGE_NONCE,
          shieldToggle.checked,
        );
        showToast(shieldToggle.checked ? "Screen Shield enabled." : "Screen Shield disabled.");
      });

      const lockTimeout = el("select", { class: "input" });
      [
        [-1, "Off"],
        [0, "Immediately when leaving app"],
        [1, "1 minute"],
        [5, "5 minutes"],
        [10, "10 minutes"],
        [15, "15 minutes"],
        [30, "30 minutes"],
      ].forEach(([value, label]) => {
        const option = el("option", { value: String(value), text: label });
        lockTimeout.appendChild(option);
      });
      lockTimeout.value = String(Number.isInteger(deviceSecurity.autoLockTimeoutMinutes) ? deviceSecurity.autoLockTimeoutMinutes : 10);
      lockTimeout.addEventListener("change", () => {
        window.GChatAndroid.setAutoLockTimeoutMinutes(
          window.__GCHAT_NATIVE_BRIDGE_NONCE,
          Number(lockTimeout.value),
        );
        showToast("Device auto-lock setting saved.");
      });

      card.appendChild(el("div", { class: "card", style: "margin-top:12px;" }, [
        el("strong", { text: "Android Device Security" }),
        el("label", { style: "display:flex;align-items:center;gap:10px;margin-top:10px;" }, [
          shieldToggle,
          el("span", { text: "Screen Shield (block screenshots and screen recording)" }),
        ]),
        el("label", { style: "display:block;margin-top:10px;" }, [
          el("span", { class: "muted", text: "Auto-lock when leaving G Chat" }),
          lockTimeout,
        ]),
      ]));
    }


    const saveBtn = el("button", {
      class: "btn btn-primary",
      text: "Save Profile",
      onclick: async () => {
        if (!state.isAdmin) {
          const val = nameInput.value.trim().slice(0, 60);
          if (!val) return showToast("Display name cannot be empty.");
          await updateDoc(doc(db, CONTRACT.collections.users, state.user.uid), { displayName: val, updatedAt: serverTimestamp() });
        }
        close();
        showToast("Settings updated.");
      },
    });

    const signoutBtn = el("button", {
      class: "btn btn-danger btn-sm",
      text: "Sign Out",
      onclick: async () => {
        close();
        if(state.activeMode==="private" && state.privateRoom) await exitAndClearPrivateRoom({signOutAfter:true});
        else await signOutEverywhere();
      },
    });

    card.appendChild(el("div", { style: "display:flex;justify-content:space-between;gap:8px;margin-top:8px;" }, [signoutBtn, saveBtn]));
  });
});

// -------------------- Admin Studio Modal (Primary Admin Only) --------------------
$("open-admin-btn").addEventListener("click", () => {
  if (!state.isAdmin) return;
  showModal((card, close) => {
    card.appendChild(el("h3", { text: "Admin Studio (G Chat Control)" }));
    card.appendChild(el("p", { class: "muted", text: "Manage Cloudflare R2 MP3 songs, Bulk upload, TURN ICE servers, and App APK Update link. Cloudflare TURN endpoint is prefilled." }));

    // 1. Single MP3 with Auto Title/Artist
    const urlInput = el("input", { class: "input", placeholder: "https://pub-xxx.r2.dev/Artist%20-%20Song.mp3" });
    const titleInput = el("input", { class: "input", placeholder: "Title (auto-filled from MP3 link)" });
    const artistInput = el("input", { class: "input", placeholder: "Artist (auto-filled)" });
    urlInput.addEventListener("input", () => {
      const meta = parseMp3Metadata(urlInput.value.trim());
      if (!titleInput.value.trim()) titleInput.value = meta.title;
      if (!artistInput.value.trim()) artistInput.value = meta.artist;
    });
    const addTrackBtn = el("button", {
      class: "btn btn-primary btn-sm",
      text: "Save Track",
      onclick: async () => {
        const mp3Url = urlInput.value.trim();
        if (!mp3Url.startsWith("https://")) return showToast("MP3 URL must start with https://");
        const meta = parseMp3Metadata(mp3Url);
        const id = generateId("trk");
        await setDoc(doc(db, "catalog_tracks", id), {
          trackId: id,
          title: (titleInput.value.trim() || meta.title).slice(0, 80),
          artist: (artistInput.value.trim() || meta.artist).slice(0, 80),
          mood: "Chill",
          mp3Url,
          audienceScope: "BOTH",
          active: true,
          addedByUid: state.user.uid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        urlInput.value = "";
        titleInput.value = "";
        artistInput.value = "";
        showToast("Track published to Android & Web!");
      },
    });
    card.appendChild(el("div", { class: "card" }, [
      el("strong", { text: "Add Cloudflare R2 / HTTPS MP3" }),
      urlInput,
      titleInput,
      artistInput,
      addTrackBtn,
    ]));

    // 2. Bulk MP3 URLs (one URL per line or JSON array)
    const bulkInput = el("textarea", { class: "textarea", placeholder: "Paste multiple https://...mp3 links (one per line) or JSON array" });
    const bulkBtn = el("button", {
      class: "btn btn-secondary btn-sm",
      text: "Bulk Import Songs",
      onclick: async () => {
        const raw = bulkInput.value.trim();
        if (!raw) return;
        let urls = [];
        try {
          if (raw.startsWith("[")) urls = JSON.parse(raw);
          else urls = raw.split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
        } catch {
          return showToast("Invalid bulk format.");
        }
        const batch = writeBatch(db);
        let count = 0;
        urls.forEach((item) => {
          const mp3Url = typeof item === "string" ? item : item.mp3Url || item.url;
          if (!mp3Url || !mp3Url.startsWith("https://")) return;
          const meta = parseMp3Metadata(mp3Url);
          const id = generateId("trk");
          batch.set(doc(db, "catalog_tracks", id), {
            trackId: id,
            title: (typeof item === "object" && item.title) || meta.title,
            artist: (typeof item === "object" && item.artist) || meta.artist,
            mood: "Chill",
            mp3Url,
            audienceScope: "BOTH",
            active: true,
            addedByUid: state.user.uid,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          count += 1;
        });
        if (count === 0) return showToast("No valid https:// MP3 URLs found.");
        await batch.commit();
        bulkInput.value = "";
        showToast(`Imported ${count} songs!`);
      },
    });
    card.appendChild(el("div", { class: "card" }, [
      el("strong", { text: "Bulk Upload MP3 Links" }),
      bulkInput,
      bulkBtn,
    ]));

    // 2b. Admin-curated shared room themes
    const themeName=el("input",{class:"input",placeholder:"Theme name"});
    const themeSubtitle=el("input",{class:"input",placeholder:"Theme subtitle"});
    const themeSeason=el("input",{class:"input",placeholder:"Season tag (e.g. Festival)"});
    const themeWallpaper=el("input",{class:"input",placeholder:"Optional HTTPS wallpaper URL"});
    const themeScope=el("select",{class:"input"},[el("option",{value:"BOTH",text:"All rooms"}),el("option",{value:"PRIVATE_ADULT",text:"Private adult rooms only"}),el("option",{value:"FAMILY_ONLY",text:"Family rooms only"})]);
    const themeAmbient=el("select",{class:"input"},["NONE","SPARKLES","FESTIVAL_LIGHTS","HEARTS","SNOW"].map(v=>el("option",{value:v,text:v.replaceAll("_"," ")})));
    const themeColors={bgHex:"#10121A",bgGlowHex:"#2A2136",primaryHex:"#E5B97E",secondaryHex:"#E87A90",myBubbleHex:"#422C0E",myTextHex:"#FFDBB2",partnerBubbleHex:"#262B3D",partnerTextHex:"#F3EFEA",inputBarHex:"#151822"};
    const colorInputs={};Object.entries(themeColors).forEach(([key,value])=>colorInputs[key]=el("input",{class:"input",value,placeholder:key+" #RRGGBB"}));
    const themeDark=el("input",{type:"checkbox"});themeDark.checked=true;
    const saveTheme=el("button",{class:"btn btn-primary btn-sm",text:"Publish Custom Theme",onclick:async()=>{
      const name=themeName.value.trim();if(!name)return showToast("Enter a theme name.");
      const wallpaper=themeWallpaper.value.trim();if(wallpaper&&!wallpaper.startsWith("https://"))return showToast("Wallpaper must use HTTPS.");
      const colors={};for(const [k,input] of Object.entries(colorInputs)){const v=input.value.trim();if(!/^#[0-9a-fA-F]{6}$/.test(v))return showToast("Every theme color must be a #RRGGBB value.");colors[k]=v;}
      const themeId=generateId("theme",8);
      await setDoc(doc(db, CONTRACT.collections.catalogThemes,themeId),{themeId,name:name.slice(0,60),subtitle:themeSubtitle.value.trim().slice(0,120),seasonTag:themeSeason.value.trim().slice(0,40)||"Custom",wallpaperUrl:wallpaper,ambientEffect:themeAmbient.value,audienceScope:themeScope.value,isDark:themeDark.checked,...colors,active:true,addedByUid:state.user.uid,createdAt:serverTimestamp(),updatedAt:serverTimestamp()});
      themeName.value="";themeSubtitle.value="";themeWallpaper.value="";showToast("Custom room theme published.");
    }});
    card.appendChild(el("div",{class:"card"},[
      el("strong",{text:"Create Shared Room Theme"}),
      themeName,themeSubtitle,themeSeason,themeWallpaper,themeScope,themeAmbient,
      ...Object.entries(colorInputs).map(([k,input])=>el("label",{class:"field-label"},[el("span",{class:"muted",text:k}),input])),
      el("label",{class:"card-row"},[el("span",{text:"Dark theme"}),themeDark]),saveTheme
    ]));

    // 3. Admin-curated games shared with Android and Web
    const gameTitleInput=el("input",{class:"input",placeholder:"Game title"});
    const gameDescInput=el("input",{class:"input",placeholder:"Short description"});
    const gameTypeSelect=el("select",{class:"input"});
    [["TRUTH_OR_DARE","Truth or Dare"],["COUPLE_QUIZ","Couple Quiz"],["WORD_SCRAMBLE","Word Scramble"],["HTML_WEB_GAME","HTML5 Web Game"]].forEach(([v,t])=>gameTypeSelect.appendChild(el("option",{value:v,text:t})));
    const gameAudience=el("select",{class:"input"},[el("option",{value:"BOTH",text:"All users"}),el("option",{value:"PRIVATE_ADULT",text:"Private adult rooms only"})]);
    const gamePrompts=el("textarea",{class:"textarea",placeholder:"One prompt per line.\nTruth/Dare: TRUTH||Prompt\nQuiz: Question||A||B||C||Correct index (0-2)\nWord: ANSWER||Hint\nHTML5: first line must be an https:// URL"});
    const saveGameBtn=el("button",{class:"btn btn-primary btn-sm",text:"Publish Custom Game",onclick:async()=>{
      const title=gameTitleInput.value.trim();const prompts=gamePrompts.value.split(/\r?\n/).map(x=>x.trim()).filter(Boolean);
      if(!title||!prompts.length)return showToast("Enter a game title and at least one prompt or URL.");
      if(gameTypeSelect.value==="HTML_WEB_GAME"&&!prompts[0].startsWith("https://"))return showToast("HTML5 game URL must start with https://");
      const gameId=generateId("game",8);
      await setDoc(doc(db, CONTRACT.collections.catalogGames,gameId),{gameId,title:title.slice(0,80),description:gameDescInput.value.trim().slice(0,240),templateType:gameTypeSelect.value,prompts,audienceScope:gameAudience.value,active:true,addedByUid:state.user.uid,createdAt:serverTimestamp(),updatedAt:serverTimestamp()});
      gameTitleInput.value="";gameDescInput.value="";gamePrompts.value="";showToast("Custom game published to the catalog.");
    }});
    card.appendChild(el("div",{class:"card"},[
      el("strong",{text:"Create Android + Web Custom Game"}),
      gameTitleInput,gameDescInput,gameTypeSelect,gameAudience,gamePrompts,saveGameBtn
    ]));

    // 3. App Update & TURN URL Quick Config
    const apkUrlInput = el("input", {
      class: "input",
      value: state.appUpdateConfig?.updateUrl || "",
      placeholder: "https://github.com/USER/REPO/releases/download/latest-apk/G-Private-Room.apk",
    });
    const meteredInput = el("input", {
      class: "input",
      value: state.iceConfig?.meteredApiUrl || "https://gchat-turn.kgranshi.workers.dev/turn-credentials",
      placeholder: "https://gchat-turn.kgranshi.workers.dev/turn-credentials",
    });
    const saveInfraBtn = el("button", {
      class: "btn btn-emerald btn-sm",
      text: "Save APK Update & TURN Config",
      onclick: async () => {
        await setDoc(doc(db, CONTRACT.collections.appConfig, "app_update"), {
          configId: "app_update",
          latestVersionCode: (state.appUpdateConfig?.latestVersionCode || 1) + 1,
          latestVersionName: "1.1",
          releaseNotes: "Latest APK build from GitHub Releases",
          updateUrl: apkUrlInput.value.trim(),
          githubRepo: "",
          forceUpdate: false,
          updatedByUid: state.user.uid,
          updatedAt: serverTimestamp(),
        });
        await setDoc(doc(db, CONTRACT.collections.appConfig, "webrtc_ice"), {
          configId: "webrtc_ice",
          turnUrls: state.iceConfig?.turnUrls || [],
          turnUsername: state.iceConfig?.turnUsername || "",
          turnCredential: state.iceConfig?.turnCredential || "",
          meteredApiUrl: meteredInput.value.trim(),
          usePublicOpenRelay: true,
          updatedByUid: state.user.uid,
          updatedAt: serverTimestamp(),
        });
        showToast("APK Update & TURN ICE saved!");
      },
    });
    card.appendChild(el("div", { class: "card" }, [
      el("strong", { text: "In-App APK Update & WebRTC TURN" }),
      apkUrlInput,
      meteredInput,
      saveInfraBtn,
    ]));

    card.appendChild(el("button", { class: "btn btn-secondary", text: "Close", onclick: close }));
  });
});
