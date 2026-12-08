import {
  collection,
  doc,
  setDoc,
  updateDoc,
  deleteDoc,
  deleteField,
  serverTimestamp,
  onSnapshot,
  query,
  orderBy,
} from "firebase/firestore";
import { db } from "@/lib/firebase";

const INFOS_COLLECTION = "infos";
const USERS_COLLECTION = "users";
const USER_STATS_COLLECTION = "userStats";
const LEDGER_COLLECTION = "ledger";
const ACHIEVEMENTS_COLLECTION = "achievements";

export { deleteField, serverTimestamp };

export function subscribeToInfos(onData, onError) {
  if (!db) return () => {};
  const q = query(collection(db, INFOS_COLLECTION), orderBy("created", "desc"));
  return onSnapshot(
    q,
    (snapshot) => {
      const items = snapshot.docs.map((d) => ({ id: d.id, ...d.data() }));
      onData(items);
    },
    (err) => {
      if (onError) onError(err);
    }
  );
}

/**
 * H4: Aligned with hardened firestore.rules `validNewInfo` contract:
 * includes `serverCreatedAt`/`serverUpdatedAt`, initializes lifecycle fields,
 * and keeps embedded `replies` empty (replies live in `infos/{infoId}/replies`).
 */
export async function saveInfoDocument(item) {
  if (!db || !item?.id) return;
  const ref = doc(db, INFOS_COLLECTION, item.id);
  const { replies: _ignoredReplies, ...rest } = item;
  await setDoc(ref, {
    ...rest,
    replies: {},
    replyCount: 0,
    verified: false,
    helpfulAwarded: false,
    lifecycleStatus: "OPEN",
    resolutionType: "NONE",
    serverCreatedAt: serverTimestamp(),
    serverUpdatedAt: serverTimestamp(),
  });
}

export async function updateInfoFields(infoId, fields) {
  if (!db || !infoId || !fields) return;
  const sanitized = { ...fields };
  // Never write legacy embedded replies map; replies live in subcollection
  delete sanitized.replies;
  sanitized.serverUpdatedAt = serverTimestamp();
  const ref = doc(db, INFOS_COLLECTION, infoId);
  await updateDoc(ref, sanitized);
}

export async function deleteInfoDocument(id) {
  if (!db || !id) return;
  const ref = doc(db, INFOS_COLLECTION, id);
  await deleteDoc(ref);
}

/**
 * H4: Secure replies subcollection (`infos/{infoId}/replies/{replyId}`)
 */
export function subscribeToReplies(infoId, onData, onError) {
  if (!db || !infoId) return () => {};
  const q = query(collection(db, INFOS_COLLECTION, infoId, "replies"), orderBy("created", "asc"));
  return onSnapshot(
    q,
    (snapshot) => {
      const items = snapshot.docs.map((d) => ({ id: d.id, ...d.data() }));
      onData(items);
    },
    (err) => {
      if (onError) onError(err);
    }
  );
}

export async function createReplyDocument(infoId, reply) {
  if (!db || !infoId || !reply?.id) return;
  const ref = doc(db, INFOS_COLLECTION, infoId, "replies", reply.id);
  await setDoc(ref, {
    ...reply,
    infoId,
    likes: {},
    helpfulBy: {},
    helpfulAwarded: false,
    serverCreatedAt: serverTimestamp(),
    serverUpdatedAt: serverTimestamp(),
  });
}

export async function updateReplyFields(infoId, replyId, fields) {
  if (!db || !infoId || !replyId || !fields) return;
  const ref = doc(db, INFOS_COLLECTION, infoId, "replies", replyId);
  await updateDoc(ref, { ...fields, serverUpdatedAt: serverTimestamp() });
}

export async function deleteReplyDocument(infoId, replyId) {
  if (!db || !infoId || !replyId) return;
  const ref = doc(db, INFOS_COLLECTION, infoId, "replies", replyId);
  await deleteDoc(ref);
}

export function subscribeToPublicUsers(onData, onError) {
  if (!db) return () => {};
  return onSnapshot(
    collection(db, USERS_COLLECTION),
    (snapshot) => {
      const usersMap = {};
      snapshot.docs.forEach((d) => {
        usersMap[d.id] = { ...d.data(), userKey: d.id };
      });
      onData(usersMap);
    },
    (err) => {
      if (onError) onError(err);
    }
  );
}

export async function savePublicUserDocument(userKey, data) {
  if (!db || !userKey || !data) return;
  // M5: Strictly disallow `email` on public user profiles and scrub any legacy field
  const { email: _ignoredEmail, ...safeProfile } = data;
  const ref = doc(db, USERS_COLLECTION, userKey);
  await setDoc(
    ref,
    {
      ...safeProfile,
      userKey,
      email: deleteField(),
      serverUpdatedAt: serverTimestamp(),
    },
    { merge: true }
  );
}

export function subscribeToUserStats(onData, onError) {
  if (!db) return () => {};
  return onSnapshot(
    collection(db, USER_STATS_COLLECTION),
    (snapshot) => {
      const statsMap = {};
      snapshot.docs.forEach((d) => {
        statsMap[d.id] = { ...d.data(), userKey: d.id };
      });
      onData(statsMap);
    },
    (err) => {
      if (onError) onError(err);
    }
  );
}

export function subscribeToLedger(onData, onError) {
  if (!db) return () => {};
  return onSnapshot(
    collection(db, LEDGER_COLLECTION),
    (snapshot) => {
      const ledger = {};
      snapshot.docs.forEach((d) => {
        ledger[d.id] = { id: d.id, ...d.data() };
      });
      onData(ledger);
    },
    (err) => {
      if (onError) onError(err);
    }
  );
}

/**
 * H4: `ledger/{txId}` is strictly server-written by Cloud Functions.
 * Retained as a guarded no-op so legacy web callers do not trigger PERMISSION_DENIED.
 */
export async function saveLedgerTransaction() {
  console.warn("saveLedgerTransaction is deprecated: ledger entries are strictly server-owned by Cloud Functions.");
}

export async function deleteLedgerTransaction() {
  console.warn("deleteLedgerTransaction is deprecated: ledger entries are strictly server-owned by Cloud Functions.");
}

export function subscribeToAchievements(onData, onError) {
  if (!db) return () => {};
  return onSnapshot(
    collection(db, ACHIEVEMENTS_COLLECTION),
    (snapshot) => {
      const map = {};
      snapshot.docs.forEach((d) => {
        map[d.id] = d.data() || {};
      });
      onData(map);
    },
    (err) => {
      if (onError) onError(err);
    }
  );
}

/**
 * H4: `achievements/{userKey}` is strictly server-written by Cloud Functions.
 * Retained as a guarded no-op so legacy web callers do not trigger PERMISSION_DENIED.
 */
export async function saveUserAchievement() {
  console.warn("saveUserAchievement is deprecated: achievements are strictly server-owned by Cloud Functions.");
}
