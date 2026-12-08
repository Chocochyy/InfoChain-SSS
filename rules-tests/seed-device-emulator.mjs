import { initializeApp } from "firebase/app";
import {
  getAuth,
  connectAuthEmulator,
  createUserWithEmailAndPassword,
  signInWithEmailAndPassword,
  updateProfile,
} from "firebase/auth";
import {
  getFirestore,
  connectFirestoreEmulator,
  doc,
  setDoc,
  updateDoc,
  writeBatch,
  serverTimestamp,
} from "firebase/firestore";

const PROJECT_ID = "demo-infochain-sss";

// Clear local Emulator state cleanly (never touches production)
await fetch(`http://127.0.0.1:9099/emulator/v1/projects/${PROJECT_ID}/accounts`, { method: "DELETE" });
await fetch(`http://127.0.0.1:8080/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`, { method: "DELETE" });

const app = initializeApp({
  apiKey: "demo-api-key",
  authDomain: `${PROJECT_ID}.firebaseapp.com`,
  projectId: PROJECT_ID,
});

const auth = getAuth(app);
const db = getFirestore(app);
connectAuthEmulator(auth, "http://127.0.0.1:9099", { disableWarnings: true });
connectFirestoreEmulator(db, "127.0.0.1", 8080);

const bobEmail = "bob.peer@example.com";
const bobPassword = "Password123!";
const bobName = "Bob Peer";
const bobKey = "u_bob_peer_example_com";

const cred = await createUserWithEmailAndPassword(auth, bobEmail, bobPassword);
await updateProfile(cred.user, { displayName: bobName });
const bobUid = cred.user.uid;

await fetch(`http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:update?key=demo-api-key`, {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ localId: bobUid, emailVerified: true }),
});
await cred.user.getIdToken(true);

const now = Date.now();
const fmtLocal = (ms) => {
  const d = new Date(ms);
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
};

console.log("Step 2: saving Bob profile...");
await setDoc(doc(db, "users", bobKey), {
  userKey: bobKey,
  uid: bobUid,
  name: bobName,
  avatarUrl: null,
  location: "Cikarang",
  categories: ["Road Closure", "Flood & Weather", "Accident"],
  timePreference: "Any time",
  joinedAt: now - 86400000,
  updatedAt: now,
  serverUpdatedAt: serverTimestamp(),
});

console.log("Step 3: creating Bob active post...");
const activeId = "i_peer_active_1";
await setDoc(doc(db, "infos", activeId), {
  id: activeId,
  title: "Road closure on Merdeka Street",
  category: "Road Closure",
  icon: "🚧",
  location: "Merdeka Street, Cikarang",
  start: fmtLocal(now - 3600000),
  end: fmtLocal(now + 4 * 3600000),
  audience: "Drivers and commuters",
  description: "Main lane closed for utility repair. Use alternative route via Ahmad Yani.",
  source: "Official public notice",
  author: bobName,
  authorKey: bobKey,
  authorUid: bobUid,
  status: "Active",
  urgent: true,
  verified: false,
  likes: {},
  helpfulBy: {},
  helpfulAwarded: false,
  replies: {},
  created: now - 1800000,
  mediaUrl: null,
  audioUrl: null,
  videoUrl: null,
  serverCreatedAt: serverTimestamp(),
  serverUpdatedAt: serverTimestamp(),
});

console.log("Step 4: creating Cara and reply...");
const caraCred = await createUserWithEmailAndPassword(auth, "cara.peer@example.com", "Password123!");
await updateProfile(caraCred.user, { displayName: "Cara Peer" });
const caraUid = caraCred.user.uid;
const caraKey = "u_cara_peer_example_com";
await fetch(`http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:update?key=demo-api-key`, {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ localId: caraUid, emailVerified: true }),
});
await caraCred.user.getIdToken(true);

await setDoc(doc(db, "users", caraKey), {
  userKey: caraKey,
  uid: caraUid,
  name: "Cara Peer",
  avatarUrl: null,
  location: "Cikarang",
  categories: ["Road Closure"],
  timePreference: "Any time",
  joinedAt: now - 86400000,
  updatedAt: now,
  serverUpdatedAt: serverTimestamp(),
});

const replyId = "r_cara_seed_1";
await updateDoc(doc(db, "infos", activeId), {
  [`replies.${replyId}`]: {
    id: replyId,
    text: "Traffic diversion at the north junction is moving smoothly now.",
    author: "Cara Peer",
    authorKey: caraKey,
    authorUid: caraUid,
    created: now - 900000,
    isValid: true,
    likes: {},
    helpfulBy: {},
    helpfulAwarded: false,
  },
  serverUpdatedAt: serverTimestamp(),
});

console.log("Step 5: creating Cara expired post...");
const expiredId = "i_peer_expired_1";
await setDoc(doc(db, "infos", expiredId), {
  id: expiredId,
  title: "Morning rain alert near Jababeka",
  category: "Flood & Weather",
  icon: "🌧️",
  location: "Jababeka, Cikarang",
  start: fmtLocal(now - 8 * 3600000),
  end: fmtLocal(now - 2 * 3600000),
  audience: "Local residents",
  description: "Heavy morning rain cleared out; drainage back to normal.",
  source: "Weather authority",
  author: "Cara Peer",
  authorKey: caraKey,
  authorUid: caraUid,
  status: "Active",
  urgent: false,
  verified: false,
  likes: {},
  helpfulBy: {},
  helpfulAwarded: false,
  replies: {},
  created: now - 7 * 3600000,
  mediaUrl: null,
  audioUrl: null,
  videoUrl: null,
  serverCreatedAt: serverTimestamp(),
  serverUpdatedAt: serverTimestamp(),
});

// Have Bob verify Cara's expired post via real WriteBatch so Verified badge is tested too
await signInWithEmailAndPassword(auth, bobEmail, bobPassword);
const vBatch = writeBatch(db);
const vTxId = `tx_verified_info_${expiredId}`;
vBatch.update(doc(db, "infos", expiredId), {
  verified: true,
  verifiedBy: bobKey,
  verifiedAt: now - 3600000,
  serverUpdatedAt: serverTimestamp(),
});
vBatch.set(doc(db, "ledger", vTxId), {
  id: vTxId,
  userKey: caraKey,
  userName: "Cara Peer",
  type: "verified",
  points: 15,
  targetType: "info",
  targetId: expiredId,
  actorKey: bobKey,
  actorUid: bobUid,
  createdAt: now - 3600000,
  serverCreatedAt: serverTimestamp(),
});
await vBatch.commit();

console.log(`Seeded Bob (${bobUid}) and Cara (${caraUid}) with active + expired posts into local Emulator.`);
process.exit(0);
