import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  serverTimestamp,
  deleteField,
} from 'firebase/firestore';
import {
  ref as storageRef,
  uploadString,
  getBytes,
  deleteObject,
} from 'firebase/storage';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, '..');

const PROJECT_ID = 'demo-infochain-sss';

const ALICE = { uid: 'uid-alice', email: 'alice@example.com', key: 'u_alice_example_com' };
const BOB = { uid: 'uid-bob', email: 'bob@example.com', key: 'u_bob_example_com' };
const CHARLIE = { uid: 'uid-charlie', email: 'charlie@example.com', key: 'u_charlie_example_com' };
const UNVERIFIED = { uid: 'uid-unverified', email: 'unverified@example.com', key: 'u_unverified_example_com' };
const GOOGLE_USER = { uid: 'uid-google', email: 'googleuser@gmail.com', key: 'u_googleuser_gmail_com' };

const results = [];

async function runCase(id, description, fn) {
  try {
    await fn();
    results.push({ id, description, status: 'PASS' });
    console.log(`[PASS] ${id}: ${description}`);
  } catch (err) {
    results.push({ id, description, status: 'FAIL', error: err.message });
    console.error(`[FAIL] ${id}: ${description}\n   ${err.message}`);
  }
}

function validInfoPayload(infoId, author) {
  return {
    id: infoId,
    title: 'Flooding near Main Road',
    category: 'Road Closure',
    icon: '\uD83D\uDEA7',
    location: 'Cikarang North',
    description: 'Water level around 35cm blocking motorcycles; detour via Ring Road.',
    audience: 'Drivers & commuters',
    source: 'Community report',
    start: '2026-12-08 08:00',
    end: '2026-12-08 18:00',
    status: 'Active',
    urgent: true,
    mediaUrl: `https://firebasestorage.googleapis.com/v0/b/infochain-d7ec7.firebasestorage.app/o/updates%2F${author.uid}%2F${infoId}%2Fphoto_1.jpg?alt=media`,
    videoUrl: null,
    audioUrl: null,
    author: 'Alice',
    authorKey: author.key,
    authorUid: author.uid,
    created: Date.now(),
    likes: {},
    helpfulBy: {},
    confirmedBy: {},
    resolutionConfirmedBy: {},
    invalidFlags: {},
    replies: {},
    replyCount: 0,
    verified: false,
    verifiedBy: null,
    verifiedAt: 0,
    helpfulAwarded: false,
    lifecycleStatus: 'OPEN',
    resolutionType: 'NONE',
    statusHistory: [],
    serverCreatedAt: serverTimestamp(),
    serverUpdatedAt: serverTimestamp(),
  };
}

function validReplyPayload(infoId, replyId, author, text = 'Detour through East Street is open and dry.') {
  return {
    id: replyId,
    infoId,
    text,
    author: author.uid === ALICE.uid ? 'Alice' : 'Bob',
    authorKey: author.key,
    authorUid: author.uid,
    created: Date.now(),
    isValid: true,
    isProgressUpdate: false,
    likes: {},
    helpfulBy: {},
    helpfulAwarded: false,
    serverCreatedAt: serverTimestamp(),
    serverUpdatedAt: serverTimestamp(),
  };
}

async function main() {
  const firestoreRules = fs.readFileSync(path.join(ROOT, 'firestore.rules'), 'utf8');
  const storageRules = fs.readFileSync(path.join(ROOT, 'storage.rules'), 'utf8');

  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: firestoreRules },
    storage: { rules: storageRules },
  });

  await testEnv.clearFirestore();
  await testEnv.clearStorage();

  const anonDb = testEnv.unauthenticatedContext().firestore();
  const unverifiedDb = testEnv.authenticatedContext(UNVERIFIED.uid, {
    email: UNVERIFIED.email,
    email_verified: false,
  }).firestore();
  const googleDb = testEnv.authenticatedContext(GOOGLE_USER.uid, {
    email: GOOGLE_USER.email,
    email_verified: false,
    firebase: { sign_in_provider: 'google.com' },
  }).firestore();

  const aliceCtx = testEnv.authenticatedContext(ALICE.uid, {
    email: ALICE.email,
    email_verified: true,
  });
  const bobCtx = testEnv.authenticatedContext(BOB.uid, {
    email: BOB.email,
    email_verified: true,
  });
  const charlieCtx = testEnv.authenticatedContext(CHARLIE.uid, {
    email: CHARLIE.email,
    email_verified: true,
  });

  const aliceDb = aliceCtx.firestore();
  const bobDb = bobCtx.firestore();
  const charlieDb = charlieCtx.firestore();

  const aliceStorage = aliceCtx.storage();
  const bobStorage = bobCtx.storage();
  const unverifiedStorage = testEnv.authenticatedContext(UNVERIFIED.uid, {
    email: UNVERIFIED.email,
    email_verified: false,
  }).storage();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'infos', 'info_seed'), {
      ...validInfoPayload('info_seed', ALICE),
      serverCreatedAt: new Date(),
      serverUpdatedAt: new Date(),
    });
    await setDoc(doc(db, 'infos', 'info_invalid_seed'), {
      ...validInfoPayload('info_invalid_seed', ALICE),
      lifecycleStatus: 'INVALID',
      serverCreatedAt: new Date(),
      serverUpdatedAt: new Date(),
    });
    await setDoc(doc(db, 'infos', 'info_confirmed_seed'), {
      ...validInfoPayload('info_confirmed_seed', ALICE),
      lifecycleStatus: 'CONFIRMED',
      verified: true,
      serverCreatedAt: new Date(),
      serverUpdatedAt: new Date(),
    });
    await setDoc(doc(db, 'infos', 'info_resolved_seed'), {
      ...validInfoPayload('info_resolved_seed', ALICE),
      lifecycleStatus: 'RESOLVED',
      verified: true,
      serverCreatedAt: new Date(),
      serverUpdatedAt: new Date(),
    });
    await setDoc(doc(db, 'infos', 'info_seed', 'replies', 'rep_seed_bob'), {
      ...validReplyPayload('info_seed', 'rep_seed_bob', BOB),
      serverCreatedAt: new Date(),
      serverUpdatedAt: new Date(),
    });
    await setDoc(doc(db, 'userStats', ALICE.key), { totalPoints: 25, trustScore: 70 });
    await setDoc(doc(db, 'ledger', 'tx_seed_1'), { userKey: ALICE.key, points: 10, contributionType: 'valid_report' });
    await setDoc(doc(db, 'achievements', ALICE.key), { first_reporter: { unlockedAt: '2026-12-08T08:00:00Z' } });
  });

  // --- SECTION 1: AUTH & EMAIL VERIFICATION GATING ---
  await runCase('A1', 'Unauthenticated read on infos is DENIED', async () => {
    await assertFails(getDoc(doc(anonDb, 'infos', 'info_seed')));
  });

  await runCase('A2', 'Unverified email user read on infos is DENIED', async () => {
    await assertFails(getDoc(doc(unverifiedDb, 'infos', 'info_seed')));
  });

  await runCase('A3', 'Unverified email user write on infos is DENIED', async () => {
    await assertFails(setDoc(doc(unverifiedDb, 'infos', 'info_unver'), validInfoPayload('info_unver', UNVERIFIED)));
  });

  await runCase('A4', 'Verified email user read on infos is ALLOWED', async () => {
    await assertSucceeds(getDoc(doc(bobDb, 'infos', 'info_seed')));
  });

  await runCase('A5', 'Google Sign-In OAuth user read on infos is ALLOWED', async () => {
    await assertSucceeds(getDoc(doc(googleDb, 'infos', 'info_seed')));
  });

  // --- SECTION 2: USER PROFILES & SERVER STATS ---
  await runCase('U1', 'Verified user can create/update own user profile', async () => {
    await assertSucceeds(setDoc(doc(aliceDb, 'users', ALICE.key), {
      userKey: ALICE.key,
      uid: ALICE.uid,
      name: 'Alice',
      location: 'Cikarang',
      timePreference: 'Any time',
      categories: ['Road Closure', 'Flood & Weather'],
      avatarUrl: null,
      joinedAt: Date.now(),
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('U2', 'Verified user can read another user permitted public profile', async () => {
    await assertSucceeds(getDoc(doc(bobDb, 'users', ALICE.key)));
  });

  await runCase('U3', 'User cannot overwrite another user profile', async () => {
    await assertFails(setDoc(doc(bobDb, 'users', ALICE.key), {
      userKey: ALICE.key,
      uid: BOB.uid,
      name: 'Hijacked',
    }));
  });

  await runCase('U4', 'User cannot inject privileged trustScore/totalPoints fields into users doc', async () => {
    await assertFails(setDoc(doc(aliceDb, 'users', ALICE.key), {
      userKey: ALICE.key,
      uid: ALICE.uid,
      name: 'Alice',
      trustScore: 100,
      totalPoints: 9999,
    }));
  });

  await runCase('U5', 'Verified user can read userStats, but client write to userStats is DENIED', async () => {
    await assertSucceeds(getDoc(doc(bobDb, 'userStats', ALICE.key)));
    await assertFails(setDoc(doc(aliceDb, 'userStats', ALICE.key), { totalPoints: 99999 }));
  });

  await runCase('U6', 'Google Sign-In user can save lh3.googleusercontent.com avatarUrl; arbitrary third-party URL DENIED', async () => {
    await assertSucceeds(setDoc(doc(googleDb, 'users', GOOGLE_USER.key), {
      userKey: GOOGLE_USER.key,
      uid: GOOGLE_USER.uid,
      name: 'Google User',
      avatarUrl: 'https://lh3.googleusercontent.com/a/ACg8ocTestAvatar=s96-c',
      location: 'Cikarang',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(googleDb, 'users', GOOGLE_USER.key), {
      userKey: GOOGLE_USER.key,
      uid: GOOGLE_USER.uid,
      name: 'Google User',
      avatarUrl: 'https://evil.example.com/spoof.jpg',
      location: 'Cikarang',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('M5-1', 'M5: Public profile creation containing email field is DENIED', async () => {
    await assertFails(setDoc(doc(charlieDb, 'users', CHARLIE.key), {
      userKey: CHARLIE.key,
      uid: CHARLIE.uid,
      name: 'Charlie',
      email: CHARLIE.email,
      location: 'Cikarang',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    // Legitimate profile creation without email succeeds
    await assertSucceeds(setDoc(doc(charlieDb, 'users', CHARLIE.key), {
      userKey: CHARLIE.key,
      uid: CHARLIE.uid,
      name: 'Charlie',
      location: 'Cikarang',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('M5-2', 'M5: Public profile update adding email field is DENIED; scrubbing legacy email via deleteField ALLOWED', async () => {
    await assertFails(updateDoc(doc(charlieDb, 'users', CHARLIE.key), {
      email: CHARLIE.email,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    // Seed a legacy doc with an existing email field, verify update with deleteField() scrubs it cleanly
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'users', CHARLIE.key), {
        userKey: CHARLIE.key,
        uid: CHARLIE.uid,
        name: 'Charlie Legacy',
        email: CHARLIE.email,
        location: 'Cikarang',
        updatedAt: Date.now(),
      });
    });
    // Updating without scrubbing legacy email is DENIED because post-write doc still contains email
    await assertFails(updateDoc(doc(charlieDb, 'users', CHARLIE.key), {
      name: 'Charlie Still Exposed',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    // Scrubbing legacy email with deleteField() during profile update is ALLOWED
    await assertSucceeds(updateDoc(doc(charlieDb, 'users', CHARLIE.key), {
      name: 'Charlie Scrubbed',
      email: deleteField(),
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  // --- SECTION 3: COMMUNITY REPORTS (INFOS) & LIFECYCLE ---
  await runCase('I1', 'Verified user creates valid report with own identity', async () => {
    await assertSucceeds(setDoc(doc(aliceDb, 'infos', 'info_new'), validInfoPayload('info_new', ALICE)));
  });

  await runCase('I2', 'Forged authorUid/authorKey on report create is DENIED', async () => {
    await assertFails(setDoc(doc(bobDb, 'infos', 'info_forged'), validInfoPayload('info_forged', ALICE)));
  });

  await runCase('I3', 'Author can edit own report content and mark IN_PROGRESS', async () => {
    await assertSucceeds(updateDoc(doc(aliceDb, 'infos', 'info_new'), {
      title: 'Flooding near Main Road (Updated)',
      lifecycleStatus: 'IN_PROGRESS',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('I4', 'Author CANNOT self-forge verified=true or OFFICIAL_VERIFIED resolution', async () => {
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_new'), {
      verified: true,
      resolutionType: 'OFFICIAL_VERIFIED',
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('I5', 'Another user CANNOT edit or delete Alice report', async () => {
    await assertFails(updateDoc(doc(bobDb, 'infos', 'info_new'), {
      title: 'Tampered by Bob',
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(deleteDoc(doc(bobDb, 'infos', 'info_new')));
  });

  await runCase('I6', 'Peer Bob can confirm Alice report (confirmedBy) ONCE; duplicate or self-confirm DENIED', async () => {
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_new'), {
      [`confirmedBy.${ALICE.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(bobDb, 'infos', 'info_new'), {
      [`confirmedBy.${BOB.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(bobDb, 'infos', 'info_new'), {
      [`confirmedBy.${BOB.key}`]: Date.now() + 1000,
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('I7', 'Peer Bob can toggle likes, helpfulBy, invalidFlags, and confirm resolution', async () => {
    await assertSucceeds(updateDoc(doc(bobDb, 'infos', 'info_new'), {
      [`likes.${BOB.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(bobDb, 'infos', 'info_new'), {
      [`likes.${BOB.key}`]: deleteField(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(bobDb, 'infos', 'info_new'), {
      [`resolutionConfirmedBy.${BOB.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(charlieDb, 'infos', 'info_new'), {
      [`invalidFlags.${CHARLIE.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('I8', 'Author can delete own report', async () => {
    await assertSucceeds(deleteDoc(doc(aliceDb, 'infos', 'info_new')));
  });

  // --- SECTION 3b: H1 LIFECYCLE TRANSITION & LEGACY STATUS REGRESSION ---
  await runCase('H1-1', 'H1: Author CANNOT revive INVALID report to OPEN, IN_PROGRESS, or RESOLVED', async () => {
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_invalid_seed'), {
      lifecycleStatus: 'OPEN',
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_invalid_seed'), {
      lifecycleStatus: 'IN_PROGRESS',
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_invalid_seed'), {
      lifecycleStatus: 'RESOLVED',
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('H1-2', 'H1: Author CANNOT downgrade CONFIRMED or RESOLVED reports back to OPEN', async () => {
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_confirmed_seed'), {
      lifecycleStatus: 'OPEN',
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_resolved_seed'), {
      lifecycleStatus: 'OPEN',
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_resolved_seed'), {
      lifecycleStatus: 'IN_PROGRESS',
      serverUpdatedAt: serverTimestamp(),
    }));
    // Forward transition CONFIRMED -> IN_PROGRESS remains allowed
    await assertSucceeds(updateDoc(doc(aliceDb, 'infos', 'info_confirmed_seed'), {
      lifecycleStatus: 'IN_PROGRESS',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('H1-3', 'H1: Invalid legacy status field value is DENIED on create and update', async () => {
    await assertFails(setDoc(doc(aliceDb, 'infos', 'info_bad_status'), {
      ...validInfoPayload('info_bad_status', ALICE),
      status: 'InjectedArbitraryStatus',
    }));
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_seed'), {
      status: 'Spoofed',
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  // --- SECTION 3c: H5 MEDIA & AVATAR URL OWNERSHIP REGRESSION ---
  await runCase('H5-1', 'H5: External Firebase Storage bucket URL on report is DENIED', async () => {
    await assertFails(setDoc(doc(aliceDb, 'infos', 'info_ext_bucket'), {
      ...validInfoPayload('info_ext_bucket', ALICE),
      mediaUrl: `https://firebasestorage.googleapis.com/v0/b/evil-bucket.appspot.com/o/updates%2F${ALICE.uid}%2Finfo_ext_bucket%2Fphoto_1.jpg?alt=media`,
    }));
  });

  await runCase('H5-2', 'H5: Cross-user media URL reference (Bob referencing Alice Storage UID path) is DENIED', async () => {
    await assertFails(setDoc(doc(bobDb, 'infos', 'info_cross_uid'), {
      ...validInfoPayload('info_cross_uid', BOB),
      mediaUrl: `https://firebasestorage.googleapis.com/v0/b/infochain-d7ec7.firebasestorage.app/o/updates%2F${ALICE.uid}%2Finfo_cross_uid%2Fphoto_1.jpg?alt=media`,
    }));
  });

  await runCase('H5-3', 'H5: Mismatched infoId path is DENIED; own emulator/prod bucket+UID+infoId ALLOWED', async () => {
    await assertFails(setDoc(doc(aliceDb, 'infos', 'info_wrong_path'), {
      ...validInfoPayload('info_wrong_path', ALICE),
      mediaUrl: `https://firebasestorage.googleapis.com/v0/b/infochain-d7ec7.firebasestorage.app/o/updates%2F${ALICE.uid}%2Fother_info%2Fphoto_1.jpg?alt=media`,
    }));
    await assertSucceeds(setDoc(doc(aliceDb, 'infos', 'info_emu_bucket'), {
      ...validInfoPayload('info_emu_bucket', ALICE),
      mediaUrl: `https://firebasestorage.googleapis.com/v0/b/demo-infochain-sss.appspot.com/o/updates%2F${ALICE.uid}%2Finfo_emu_bucket%2Fphoto_12345.jpg?alt=media`,
    }));
  });

  await runCase('H5-4', 'H5: Cross-user or foreign-bucket avatarUrl is DENIED; own Storage avatarUrl ALLOWED', async () => {
    await assertFails(setDoc(doc(bobDb, 'users', BOB.key), {
      userKey: BOB.key,
      uid: BOB.uid,
      name: 'Bob',
      avatarUrl: `https://firebasestorage.googleapis.com/v0/b/infochain-d7ec7.firebasestorage.app/o/avatars%2F${ALICE.uid}%2Fprofile.jpg?alt=media`,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(bobDb, 'users', BOB.key), {
      userKey: BOB.key,
      uid: BOB.uid,
      name: 'Bob',
      avatarUrl: `https://firebasestorage.googleapis.com/v0/b/evil-bucket.appspot.com/o/avatars%2F${BOB.uid}%2Fprofile.jpg?alt=media`,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(setDoc(doc(bobDb, 'users', BOB.key), {
      userKey: BOB.key,
      uid: BOB.uid,
      name: 'Bob',
      avatarUrl: `https://firebasestorage.googleapis.com/v0/b/infochain-d7ec7.firebasestorage.app/o/avatars%2F${BOB.uid}%2Fprofile.jpg?alt=media`,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('H5-5', 'H5: Cloudinary report media URL allows own cloud+UID+infoId and DENIES foreign cloud/UID/infoId', async () => {
    await assertFails(setDoc(doc(aliceDb, 'infos', 'info_cld_bad_cloud'), {
      ...validInfoPayload('info_cld_bad_cloud', ALICE),
      mediaUrl: `https://res.cloudinary.com/evilcloud/image/upload/v1796707009/infochain/updates/${ALICE.uid}/info_cld_bad_cloud/photo_12345.jpg`,
    }));
    await assertFails(setDoc(doc(bobDb, 'infos', 'info_cld_cross_uid'), {
      ...validInfoPayload('info_cld_cross_uid', BOB),
      mediaUrl: `https://res.cloudinary.com/q1yj0iqg/image/upload/v1796707009/infochain/updates/${ALICE.uid}/info_cld_cross_uid/photo_12345.jpg`,
    }));
    await assertFails(setDoc(doc(aliceDb, 'infos', 'info_cld_wrong_info'), {
      ...validInfoPayload('info_cld_wrong_info', ALICE),
      mediaUrl: `https://res.cloudinary.com/q1yj0iqg/image/upload/v1796707009/infochain/updates/${ALICE.uid}/other_info/photo_12345.jpg`,
    }));
    await assertSucceeds(setDoc(doc(aliceDb, 'infos', 'info_cld_ok'), {
      ...validInfoPayload('info_cld_ok', ALICE),
      mediaUrl: `https://res.cloudinary.com/q1yj0iqg/image/upload/v1796707009/infochain/updates/${ALICE.uid}/info_cld_ok/photo_12345.jpg`,
      videoUrl: `https://res.cloudinary.com/q1yj0iqg/video/upload/v1796707009/infochain/updates/${ALICE.uid}/info_cld_ok/video_12346.mp4`,
      audioUrl: `https://res.cloudinary.com/q1yj0iqg/video/upload/v1796707009/infochain/updates/${ALICE.uid}/info_cld_ok/audio_12347.m4a`,
    }));
  });

  await runCase('H5-6', 'H5: Cloudinary avatar URL allows own cloud+UID and DENIES foreign cloud/UID', async () => {
    await assertFails(setDoc(doc(bobDb, 'users', BOB.key), {
      userKey: BOB.key,
      uid: BOB.uid,
      name: 'Bob',
      avatarUrl: `https://res.cloudinary.com/evilcloud/image/upload/v1796707009/infochain/avatars/${BOB.uid}/profile_12345.jpg`,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(bobDb, 'users', BOB.key), {
      userKey: BOB.key,
      uid: BOB.uid,
      name: 'Bob',
      avatarUrl: `https://res.cloudinary.com/q1yj0iqg/image/upload/v1796707009/infochain/avatars/${ALICE.uid}/profile_12345.jpg`,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(setDoc(doc(bobDb, 'users', BOB.key), {
      userKey: BOB.key,
      uid: BOB.uid,
      name: 'Bob',
      avatarUrl: `https://res.cloudinary.com/q1yj0iqg/image/upload/v1796707009/infochain/avatars/${BOB.uid}/profile_12345.jpg`,
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  // --- SECTION 4: REPAIRED REPLY SECURITY (Closing S6 & T6f!) ---
  await runCase('R1-LEGACY', 'Legacy embedded infos.replies client write is now DENIED', async () => {
    await assertFails(updateDoc(doc(bobDb, 'infos', 'info_seed'), {
      replies: {
        forged_rep: {
          text: 'Impersonated via legacy map',
          authorUid: ALICE.uid,
          authorKey: ALICE.key,
        },
      },
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('R2-S6', 'S6 CLOSED: Reply impersonation in subcollection (forged authorUid/authorKey) is DENIED', async () => {
    await assertFails(setDoc(
      doc(bobDb, 'infos', 'info_seed', 'replies', 'rep_impersonated'),
      validReplyPayload('info_seed', 'rep_impersonated', ALICE, 'Impersonated reply')
    ));
  });

  await runCase('R3', 'Authenticated verified user can create reply in subcollection with own identity', async () => {
    await assertSucceeds(setDoc(
      doc(aliceDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'),
      validReplyPayload('info_seed', 'rep_alice_1', ALICE, 'Road is now cleared for motorcycles.')
    ));
  });

  await runCase('R4', 'Reply author can edit own reply text', async () => {
    await assertSucceeds(updateDoc(doc(aliceDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'), {
      text: 'Road is now cleared for both motorcycles and cars.',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('R5-T6f', 'T6f CLOSED: Another user CANNOT overwrite or delete Alice reply', async () => {
    await assertFails(updateDoc(doc(bobDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'), {
      text: 'Overwritten by Bob',
      updatedAt: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(deleteDoc(doc(bobDb, 'infos', 'info_seed', 'replies', 'rep_alice_1')));
  });

  await runCase('R6', 'Peer Bob can independently like & mark Alice reply helpful; Alice self-like/helpful DENIED', async () => {
    await assertFails(updateDoc(doc(aliceDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'), {
      [`helpfulBy.${ALICE.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(bobDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'), {
      [`likes.${BOB.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(doc(bobDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'), {
      [`helpfulBy.${BOB.key}`]: Date.now(),
      serverUpdatedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(charlieDb, 'infos', 'info_seed', 'replies', 'rep_alice_1'), {
      helpfulBy: { [CHARLIE.key]: Date.now() },
      serverUpdatedAt: serverTimestamp(),
    }));
  });

  await runCase('R7', 'Reply author can delete own reply', async () => {
    await assertSucceeds(deleteDoc(doc(aliceDb, 'infos', 'info_seed', 'replies', 'rep_alice_1')));
  });

  // --- SECTION 5: LOCKED LEDGER & ACHIEVEMENTS ---
  await runCase('L1', 'Verified user can read ledger, but client create/update/delete on ledger is DENIED', async () => {
    await assertSucceeds(getDoc(doc(aliceDb, 'ledger', 'tx_seed_1')));
    await assertFails(setDoc(doc(aliceDb, 'ledger', 'tx_forged'), {
      userKey: ALICE.key,
      points: 500,
      contributionType: 'valid_report',
    }));
    await assertFails(updateDoc(doc(aliceDb, 'ledger', 'tx_seed_1'), { points: 9999 }));
    await assertFails(deleteDoc(doc(aliceDb, 'ledger', 'tx_seed_1')));
  });

  await runCase('L2', 'Verified user can read achievements, but client create/update/delete on achievements is DENIED', async () => {
    await assertSucceeds(getDoc(doc(aliceDb, 'achievements', ALICE.key)));
    await assertFails(setDoc(doc(aliceDb, 'achievements', BOB.key), {
      community_hero: { unlockedAt: '2026-12-08T08:00:00Z' },
    }));
    await assertFails(updateDoc(doc(aliceDb, 'achievements', ALICE.key), {
      community_hero: { unlockedAt: '2026-12-08T08:00:00Z' },
    }));
  });

  // --- SECTION 6: STORAGE RULES (Cross-Account Media) ---
  await runCase('ST1', 'Alice can upload photo, video, audio & avatar under her own UID path', async () => {
    await assertSucceeds(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/photo_1001.jpg`),
      'fake-jpeg-bytes',
      'raw',
      { contentType: 'image/jpeg' }
    ));
    await assertSucceeds(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/video_1002.mp4`),
      'fake-mp4-bytes',
      'raw',
      { contentType: 'video/mp4' }
    ));
    await assertSucceeds(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/audio_1003.m4a`),
      'fake-m4a-bytes',
      'raw',
      { contentType: 'audio/mp4' }
    ));
    await assertSucceeds(uploadString(
      storageRef(aliceStorage, `avatars/${ALICE.uid}/profile.jpg`),
      'fake-avatar-bytes',
      'raw',
      { contentType: 'image/jpeg' }
    ));
  });

  await runCase('ST2', 'Verified User Bob CAN read Alice photo, video, audio & avatar', async () => {
    await assertSucceeds(getBytes(storageRef(bobStorage, `updates/${ALICE.uid}/info_seed/photo_1001.jpg`)));
    await assertSucceeds(getBytes(storageRef(bobStorage, `updates/${ALICE.uid}/info_seed/video_1002.mp4`)));
    await assertSucceeds(getBytes(storageRef(bobStorage, `updates/${ALICE.uid}/info_seed/audio_1003.m4a`)));
    await assertSucceeds(getBytes(storageRef(bobStorage, `avatars/${ALICE.uid}/profile.jpg`)));
  });

  await runCase('ST3', 'Unverified email user CANNOT read or upload Storage media', async () => {
    await assertFails(getBytes(storageRef(unverifiedStorage, `updates/${ALICE.uid}/info_seed/photo_1001.jpg`)));
    await assertFails(uploadString(
      storageRef(unverifiedStorage, `updates/${UNVERIFIED.uid}/info_seed/photo_999.jpg`),
      'unverified-upload',
      'raw',
      { contentType: 'image/jpeg' }
    ));
  });

  await runCase('ST4', 'Bob CANNOT upload into or delete Alice Storage media path', async () => {
    await assertFails(uploadString(
      storageRef(bobStorage, `updates/${ALICE.uid}/info_seed/photo_2000.jpg`),
      'spoofed',
      'raw',
      { contentType: 'image/jpeg' }
    ));
    await assertFails(deleteObject(storageRef(bobStorage, `updates/${ALICE.uid}/info_seed/photo_1001.jpg`)));
  });

  await runCase('ST5', 'Alice CAN delete her own Storage media; invalid MIME upload DENIED', async () => {
    await assertFails(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/photo_bad.jpg`),
      'script-payload',
      'raw',
      { contentType: 'text/html' }
    ));
    await assertSucceeds(deleteObject(storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/photo_1001.jpg`)));
  });

  await runCase('ST6-L2', 'L2: Forged ownerUid/infoId Storage custom metadata is DENIED; matching metadata ALLOWED', async () => {
    await assertFails(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/photo_3001.jpg`),
      'fake-jpeg',
      'raw',
      { contentType: 'image/jpeg', customMetadata: { ownerUid: BOB.uid, infoId: 'info_seed' } }
    ));
    await assertFails(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/photo_3002.jpg`),
      'fake-jpeg',
      'raw',
      { contentType: 'image/jpeg', customMetadata: { ownerUid: ALICE.uid, infoId: 'other_info' } }
    ));
    await assertSucceeds(uploadString(
      storageRef(aliceStorage, `updates/${ALICE.uid}/info_seed/photo_3003.jpg`),
      'fake-jpeg',
      'raw',
      { contentType: 'image/jpeg', customMetadata: { ownerUid: ALICE.uid, infoId: 'info_seed' } }
    ));
  });

  await testEnv.cleanup();

  const passed = results.filter((r) => r.status === 'PASS').length;
  const failed = results.filter((r) => r.status === 'FAIL').length;
  console.log(`\n=== SECURITY RULES SUMMARY: ${passed} PASS, ${failed} FAIL (TOTAL ${results.length}) ===`);
  if (failed > 0) process.exit(1);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
