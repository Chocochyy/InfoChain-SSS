import admin from "firebase-admin";

const PROJECT_ID = "demo-infochain-sss";
const AUTH_HOST = "127.0.0.1:9099";
const FS_HOST = "127.0.0.1:8080";
const STORAGE_HOST = "127.0.0.1:9199";

process.env.FIREBASE_AUTH_EMULATOR_HOST = AUTH_HOST;
process.env.FIRESTORE_EMULATOR_HOST = FS_HOST;
process.env.FIREBASE_STORAGE_EMULATOR_HOST = STORAGE_HOST;

if (!admin.apps.length) {
  admin.initializeApp({
    projectId: PROJECT_ID,
    storageBucket: `${PROJECT_ID}.appspot.com`,
  });
}

const auth = admin.auth();
const db = admin.firestore();

// Clear isolated local emulator only (NEVER touches production)
await fetch(`http://${AUTH_HOST}/emulator/v1/projects/${PROJECT_ID}/accounts`, { method: "DELETE" });
await fetch(`http://${FS_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`, { method: "DELETE" });

async function createVerifiedUser(email, password, displayName, location) {
  const userRecord = await auth.createUser({
    email,
    password,
    displayName,
    emailVerified: true,
  });
  const userKey = "u_" + email.trim().toLowerCase().replace(/[^a-z0-9]/g, "_");
  const now = Date.now();
  await db.collection("users").doc(userKey).set({
    userKey,
    uid: userRecord.uid,
    name: displayName,
    avatarUrl: null,
    location,
    categories: ["Road Closure", "Flood & Weather", "Accident", "Public Event"],
    timePreference: "Any time",
    joinedAt: now - 7 * 86400000,
    updatedAt: now,
    serverUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
  });
  return { uid: userRecord.uid, userKey, name: displayName, email };
}

const fmtIso = (ms) => {
  const d = new Date(ms);
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
};

const alice = await createVerifiedUser("alice.qa@example.com", "TestPass123!", "Alice Pratama", "Cikarang Pusat");
const bob = await createVerifiedUser("bob.qa@example.com", "TestPass123!", "Bob Santoso", "Cikarang Utara");
const cara = await createVerifiedUser("cara.qa@example.com", "TestPass123!", "Cara Wijaya", "Jababeka");

const now = Date.now();

// 1. Bob's urgent active road closure (OPEN — ready for Alice to confirm/reply/mark helpful during demo!)
await db.collection("infos").doc("i_bob_urgent_active").set({
  id: "i_bob_urgent_active",
  title: "Road closure on Merdeka Street",
  category: "Road Closure",
  icon: "\uD83D\uDEA7",
  location: "Merdeka Street, Cikarang",
  start: fmtIso(now - 3600_000),
  end: fmtIso(now + 6 * 3600_000),
  audience: "Drivers and commuters",
  description: "Main eastbound lane closed for water utility repair. Use alternative detour via Jl. Ahmad Yani.",
  source: "Community report",
  author: bob.name,
  authorKey: bob.userKey,
  authorUid: bob.uid,
  status: "Active",
  urgent: true,
  verified: false,
  verifiedBy: null,
  verifiedAt: 0,
  likes: {},
  helpfulBy: {},
  confirmedBy: {},
  resolutionConfirmedBy: {},
  invalidFlags: {},
  replies: {},
  replyCount: 0,
  helpfulAwarded: false,
  lifecycleStatus: "OPEN",
  resolutionType: "NONE",
  statusHistory: [],
  created: now - 1200_000,
  mediaUrl: null,
  audioUrl: null,
  videoUrl: null,
  serverCreatedAt: admin.firestore.FieldValue.serverTimestamp(),
  serverUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
});

// 2. Cara's active flood report (confirmed by Bob -> triggers real Cloud Function points!)
await db.collection("infos").doc("i_cara_flood_active").set({
  id: "i_cara_flood_active",
  title: "Standing water near Old Market Junction",
  category: "Flood & Weather",
  icon: "\uD83C\uDF27\uFE0F",
  location: "Old Market, Cikarang",
  start: fmtIso(now - 2 * 3600_000),
  end: fmtIso(now + 5 * 3600_000),
  audience: "Motorcyclists and pedestrians",
  description: "Water around 25cm after morning rain; right lane passable for cars, motorcycles advised to use Ring Road.",
  source: "Local witness",
  author: cara.name,
  authorKey: cara.userKey,
  authorUid: cara.uid,
  status: "Active",
  urgent: true,
  verified: false,
  verifiedBy: null,
  verifiedAt: 0,
  likes: {},
  helpfulBy: {},
  confirmedBy: {},
  resolutionConfirmedBy: {},
  invalidFlags: {},
  replies: {},
  replyCount: 0,
  helpfulAwarded: false,
  lifecycleStatus: "OPEN",
  resolutionType: "NONE",
  statusHistory: [],
  created: now - 2400_000,
  mediaUrl: null,
  audioUrl: null,
  videoUrl: null,
  serverCreatedAt: admin.firestore.FieldValue.serverTimestamp(),
  serverUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
});

// Wait briefly for onInfoCreated, then trigger peer confirmation & subcollection reply so Cloud Functions populate real leaderboard!
await new Promise((r) => setTimeout(r, 1500));

await db.collection("infos").doc("i_cara_flood_active").update({
  [`confirmedBy.${bob.userKey}`]: now - 1800_000,
  serverUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
});

await db.collection("infos").doc("i_bob_urgent_active").collection("replies").doc("r_cara_sub_1").set({
  id: "r_cara_sub_1",
  infoId: "i_bob_urgent_active",
  text: "Traffic officers are directing cars smoothly at the north junction detour.",
  author: cara.name,
  authorKey: cara.userKey,
  authorUid: cara.uid,
  created: now - 600_000,
  isValid: true,
  isProgressUpdate: false,
  likes: {},
  helpfulBy: {},
  helpfulAwarded: false,
  serverCreatedAt: admin.firestore.FieldValue.serverTimestamp(),
  serverUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
});

await new Promise((r) => setTimeout(r, 2000));
console.log("Presentation demo data & verified accounts seeded cleanly:", {
  alice: alice.email,
  bob: bob.email,
  cara: cara.email,
});
process.exit(0);
