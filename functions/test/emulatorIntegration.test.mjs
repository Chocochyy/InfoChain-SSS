/**
 * Live Firebase Emulator Integration Test for InfoChain-SSS Cloud Functions & Migration:
 * Tests:
 * 1. Report creation quality validation (no premature +10 points)
 * 2. Peer confirmation (+3 verifier, OPEN -> CONFIRMED, +10 valid report creator, First Reporter badge)
 * 3. Reply subcollection creation (replyCount sync, +3 valid comment, spam comment = 0 pts)
 * 4. Peer helpful comment (+5 bonus) and unmark helpful (safe negative reversal tx with reversalRef)
 * 5. Peer resolution confirmation (RESOLVED + COMMUNITY_CONFIRMED + +10 resolution bonus)
 * 6. Invalid report flagging by 2 peers (INVALID status + reversal of report rewards + trust drop)
 * 7. Idempotent legacy migration script (embedded replies -> subcollection, legacy ledger reconciled, 2nd run creates 0 duplicates)
 * 8. Server-side disposable email blocking via Auth Blocking Function (`beforeUserCreated`)
 */

import assert from 'node:assert/strict';
import admin from 'firebase-admin';
import { createRequire } from 'node:module';
import { runMigration } from '../scripts/migrateRepliesAndLedger.mjs';

const require = createRequire(import.meta.url);
const { checkAndRecordRegistrationRate } = require('../src/auth/registrationGuard');
const { deleteRepliesInChunks } = require('../src/triggers/infoTriggers');
const { refreshStaleRollingUserStats } = require('../src/triggers/scheduledStats');

const PROJECT_ID = process.env.GCLOUD_PROJECT || 'demo-infochain-sss';
const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST || '127.0.0.1:19099';
const FS_HOST = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:18080';

process.env.FIREBASE_AUTH_EMULATOR_HOST = AUTH_HOST;
process.env.FIRESTORE_EMULATOR_HOST = FS_HOST;

if (!admin.apps.length) {
  admin.initializeApp({ projectId: PROJECT_ID });
}

const db = admin.firestore();

async function waitForCondition(label, checkFn, timeoutMs = 12000, intervalMs = 300) {
  const start = Date.now();
  let lastVal;
  while (Date.now() - start < timeoutMs) {
    lastVal = await checkFn();
    if (lastVal) return lastVal;
    await new Promise((r) => setTimeout(r, intervalMs));
  }
  throw new Error(`Timed out waiting for: ${label} (last=${JSON.stringify(lastVal)})`);
}

async function clearEmulatorData() {
  await fetch(`http://${FS_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`, {
    method: 'DELETE',
  });
  await fetch(`http://${AUTH_HOST}/emulator/v1/projects/${PROJECT_ID}/accounts`, {
    method: 'DELETE',
  });
}

async function signUpViaAuthEmulator(email, password) {
  const res = await fetch(
    `http://${AUTH_HOST}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password, returnSecureToken: true }),
    }
  );
  const body = await res.json();
  return { ok: res.ok, status: res.status, body };
}

async function run() {
  console.log(`Running Cloud Functions Emulator Integration Suite (Auth=${AUTH_HOST}, Firestore=${FS_HOST})...`);
  await clearEmulatorData();

  const aliceKey = 'u_alice_gmail_com';
  const bobKey = 'u_bob_gmail_com';
  const charlieKey = 'u_charlie_gmail_com';

  // --- TEST 1: Report created -> quality validated, 0 points until confirmed ---
  const infoId = 'info_emu_1';
  const infoRef = db.collection('infos').doc(infoId);
  await infoRef.set({
    id: infoId,
    title: 'Fallen tree blocking Jl. Merdeka',
    category: 'Road Closure',
    location: 'Cikarang Pusat',
    description: 'Large tree fell across eastbound lane after storm; use south bypass.',
    audience: 'All commuters',
    source: 'Community report',
    start: '2026-12-08 08:00',
    end: '2026-12-08 18:00',
    urgent: true,
    mediaUrl: null,
    videoUrl: null,
    audioUrl: null,
    author: 'Alice',
    authorKey: aliceKey,
    authorUid: 'uid-alice',
    created: Date.now(),
    likes: {},
    helpfulBy: {},
    confirmedBy: {},
    resolutionConfirmedBy: {},
    invalidFlags: {},
    replies: {},
    replyCount: 0,
    verified: false,
    verifiedBy: '',
    verifiedByUid: '',
    helpfulAwarded: false,
    lifecycleStatus: 'OPEN',
    resolutionType: 'NONE',
    statusHistory: [],
  });

  const createdDoc = await waitForCondition('onInfoCreated validationStatus', async () => {
    const s = await infoRef.get();
    return s.data()?.validationStatus === 'PENDING_CONFIRMATION' ? s.data() : null;
  });
  assert.equal(createdDoc.lifecycleStatus, 'OPEN');
  const premTx = await db.collection('ledger').doc(`tx_report_valid_${infoId}`).get();
  assert.equal(premTx.exists, false, 'Creator must NOT receive +10 before peer confirmation');
  console.log('[PASS] F1: onInfoCreated validates report without premature +10 reward');

  // --- TEST 2: Peer Bob confirms -> Bob +3, Alice +10, status CONFIRMED, First Reporter unlocked ---
  await infoRef.update({ [`confirmedBy.${bobKey}`]: Date.now() });

  await waitForCondition('peer confirmation rewards & CONFIRMED status', async () => {
    const [iSnap, aliceTx, bobTx, aliceAch] = await Promise.all([
      infoRef.get(),
      db.collection('ledger').doc(`tx_report_valid_${infoId}`).get(),
      db.collection('ledger').doc(`tx_confirm_${infoId}_${bobKey}`).get(),
      db.collection('achievements').doc(aliceKey).get(),
    ]);
    return iSnap.data()?.lifecycleStatus === 'CONFIRMED'
      && aliceTx.exists
      && bobTx.exists
      && Boolean(aliceAch.data()?.first_reporter)
      ? { i: iSnap.data(), aliceTx: aliceTx.data(), bobTx: bobTx.data() }
      : null;
  });
  console.log('[PASS] F2: Peer confirmation awards Bob +3, Alice +10, transitions OPEN->CONFIRMED, unlocks First Reporter');

  // --- TEST 3: Reply subcollection -> valid comment (+3), spam comment (0), replyCount synced ---
  const repGoodRef = infoRef.collection('replies').doc('rep_bob_1');
  await repGoodRef.set({
    id: 'rep_bob_1',
    infoId,
    text: 'Crew with chainsaws just arrived on the east side, expect 20 minutes.',
    author: 'Bob',
    authorKey: bobKey,
    authorUid: 'uid-bob',
    created: new Date().toISOString(),
    isProgressUpdate: false,
    likes: {},
    helpfulBy: {},
    helpfulAwarded: false,
  });

  const repSpamRef = infoRef.collection('replies').doc('rep_charlie_spam');
  await repSpamRef.set({
    id: 'rep_charlie_spam',
    infoId,
    text: 'aaaaaaaaaa',
    author: 'Charlie',
    authorKey: charlieKey,
    authorUid: 'uid-charlie',
    created: new Date().toISOString(),
    isProgressUpdate: false,
    likes: {},
    helpfulBy: {},
    helpfulAwarded: false,
  });

  await waitForCondition('reply rewards and replyCount=2', async () => {
    const [iSnap, goodTx, spamSnap] = await Promise.all([
      infoRef.get(),
      db.collection('ledger').doc(`tx_comment_${infoId}_${bobKey}`).get(),
      repSpamRef.get(),
    ]);
    return iSnap.data()?.replyCount === 2
      && goodTx.exists
      && goodTx.data()?.points === 3
      && spamSnap.data()?.commentValid === false
      ? true
      : null;
  });
  const spamTx = await db.collection('ledger').doc(`tx_comment_${infoId}_${charlieKey}`).get();
  assert.equal(spamTx.exists, false, 'Spam comment must earn 0 points');

  // L3: Second reply by same author (Bob) on same report MUST NOT double-award +3
  const repBob2Ref = infoRef.collection('replies').doc('rep_bob_2');
  await repBob2Ref.set({
    id: 'rep_bob_2',
    infoId,
    text: 'Update: east lane is nearly cleared now, traffic moving slowly.',
    author: 'Bob',
    authorKey: bobKey,
    authorUid: 'uid-bob',
    created: Date.now() + 1000,
    isProgressUpdate: false,
    likes: {},
    helpfulBy: {},
    helpfulAwarded: false,
  });
  await waitForCondition('second Bob reply processed with commentRewarded=false', async () => {
    const s = await repBob2Ref.get();
    return s.data()?.commentValid === true && s.data()?.commentRewarded === false ? true : null;
  });
  const bobCommentTxs = await db.collection('ledger')
    .where('userKey', '==', bobKey)
    .where('contributionType', '==', 'valid_comment')
    .get();
  assert.equal(bobCommentTxs.size, 1, 'Author must earn at most ONE +3 base comment reward per report');
  console.log('[PASS] F3 (incl. L3): Valid reply earns +3 once per (report, author), spam reply earns 0, replyCount synced');

  // --- TEST 4 (H2): Multi-cycle Helpful (+5) -> Unmark (-5) -> Helpful (+5) -> Unmark (-5) -> Helpful (+5) + Trust Stability ---
  // Capture Bob's pre-helpful Trust Score (50 base + 3 from 1 valid confirmation = 53)
  const bobPreHelpful = await waitForCondition('Bob pre-helpful stats ready', async () => {
    const s = await db.collection('userStats').doc(bobKey).get();
    return s.exists && typeof s.data()?.trustScore === 'number' ? s.data() : null;
  });
  const bobBaseTrust = bobPreHelpful.trustScore;

  // Cycle 1: Mark helpful -> +5, trustScore = bobBaseTrust + 3
  await repGoodRef.update({ [`helpfulBy.${charlieKey}`]: Date.now() });
  await waitForCondition('helpful bonus +5 cycle 1', async () => {
    const [rSnap, hTx, bobStats] = await Promise.all([
      repGoodRef.get(),
      db.collection('ledger').doc(`tx_comment_helpful_${infoId}_rep_bob_1_c1`).get(),
      db.collection('userStats').doc(bobKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === true
      && rSnap.data()?.helpfulRewardCycle === 1
      && hTx.exists
      && hTx.data()?.points === 5
      && bobStats.data()?.totalPoints === 11
      && bobStats.data()?.trustScore === bobBaseTrust + 3
      ? true
      : null;
  });

  // Cycle 1 unmark -> -5 reversal, trustScore returns cleanly to bobBaseTrust (NO -10 penalty!)
  await repGoodRef.update({ [`helpfulBy.${charlieKey}`]: admin.firestore.FieldValue.delete() });
  await waitForCondition('helpful bonus reversal cycle 1 & trust stability', async () => {
    const [rSnap, revTx, bobStats] = await Promise.all([
      repGoodRef.get(),
      db.collection('ledger').doc(`tx_rev_helpful_unmarked_${infoId}_rep_bob_1_c1`).get(),
      db.collection('userStats').doc(bobKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === false
      && revTx.exists
      && revTx.data()?.points === -5
      && revTx.data()?.validationSource === 'helpful_unmark_reversal'
      && revTx.data()?.reversalRef === `tx_comment_helpful_${infoId}_rep_bob_1_c1`
      && bobStats.data()?.totalPoints === 6
      && bobStats.data()?.trustScore === bobBaseTrust
      && bobStats.data()?.reversalsCount === 0
      ? true
      : null;
  });

  // Cycle 2: Mark helpful again -> +5 (_c2)
  await repGoodRef.update({ [`helpfulBy.${charlieKey}`]: Date.now() + 2000 });
  await waitForCondition('helpful bonus +5 cycle 2', async () => {
    const [rSnap, hTx2, bobStats] = await Promise.all([
      repGoodRef.get(),
      db.collection('ledger').doc(`tx_comment_helpful_${infoId}_rep_bob_1_c2`).get(),
      db.collection('userStats').doc(bobKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === true
      && rSnap.data()?.helpfulRewardCycle === 2
      && hTx2.exists
      && hTx2.data()?.points === 5
      && bobStats.data()?.totalPoints === 11
      && bobStats.data()?.trustScore === bobBaseTrust + 3
      ? true
      : null;
  });

  // Cycle 2 unmark -> -5 (_c2), trustScore STILL bobBaseTrust (multiple unmark cycles never penalize!)
  await repGoodRef.update({ [`helpfulBy.${charlieKey}`]: admin.firestore.FieldValue.delete() });
  await waitForCondition('helpful bonus reversal cycle 2 & trust stability', async () => {
    const [rSnap, revTx2, bobStats] = await Promise.all([
      repGoodRef.get(),
      db.collection('ledger').doc(`tx_rev_helpful_unmarked_${infoId}_rep_bob_1_c2`).get(),
      db.collection('userStats').doc(bobKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === false
      && revTx2.exists
      && revTx2.data()?.points === -5
      && bobStats.data()?.totalPoints === 6
      && bobStats.data()?.trustScore === bobBaseTrust
      && bobStats.data()?.reversalsCount === 0
      ? true
      : null;
  });

  // Cycle 3: Mark helpful a third time -> +5 (_c3), ledger & balance consistent
  await repGoodRef.update({ [`helpfulBy.${charlieKey}`]: Date.now() + 4000 });
  await waitForCondition('helpful bonus +5 cycle 3', async () => {
    const [rSnap, hTx3, bobStats] = await Promise.all([
      repGoodRef.get(),
      db.collection('ledger').doc(`tx_comment_helpful_${infoId}_rep_bob_1_c3`).get(),
      db.collection('userStats').doc(bobKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === true
      && rSnap.data()?.helpfulRewardCycle === 3
      && hTx3.exists
      && hTx3.data()?.points === 5
      && bobStats.data()?.totalPoints === 11
      && bobStats.data()?.trustScore === bobBaseTrust + 3
      && bobStats.data()?.reversalsCount === 0
      ? true
      : null;
  });
  console.log('[PASS] F4 (H2): Multi-cycle Helpful->Unmark->Helpful (c1/c2/c3) preserves exact balance (11) & Trust Score stability');

  // --- TEST 5: Peer resolution confirmation -> RESOLVED + COMMUNITY_CONFIRMED + +10 bonus ---
  await infoRef.update({ [`resolutionConfirmedBy.${charlieKey}`]: Date.now() });
  await waitForCondition('resolution bonus +10', async () => {
    const [iSnap, resTx] = await Promise.all([
      infoRef.get(),
      db.collection('ledger').doc(`tx_resolve_${infoId}`).get(),
    ]);
    return iSnap.data()?.lifecycleStatus === 'RESOLVED'
      && iSnap.data()?.resolutionType === 'COMMUNITY_CONFIRMED'
      && resTx.exists
      && resTx.data()?.points === 10
      ? true
      : null;
  });
  console.log('[PASS] F5: Peer resolution confirmation transitions to RESOLVED (COMMUNITY_CONFIRMED) and awards +10');

  // --- TEST 6: Invalid flagging by 2 peers -> INVALID + reversal of creator rewards + trust drop ---
  const badId = 'info_emu_invalid';
  const badRef = db.collection('infos').doc(badId);
  await badRef.set({
    id: badId,
    title: 'False alarm road closure report',
    category: 'Road Closure',
    location: 'Cikarang South',
    description: 'Someone reported road closed here earlier today near station.',
    audience: 'Drivers',
    source: 'Community report',
    start: '2026-12-08 08:00',
    end: '2026-12-08 18:00',
    urgent: false,
    mediaUrl: null,
    videoUrl: null,
    audioUrl: null,
    author: 'Charlie',
    authorKey: charlieKey,
    authorUid: 'uid-charlie',
    created: Date.now(),
    likes: {},
    helpfulBy: {},
    confirmedBy: {},
    resolutionConfirmedBy: {},
    invalidFlags: {},
    replies: {},
    replyCount: 0,
    verified: false,
    verifiedBy: '',
    verifiedByUid: '',
    helpfulAwarded: false,
    lifecycleStatus: 'OPEN',
    resolutionType: 'NONE',
    statusHistory: [],
  });
  await waitForCondition('bad report created', async () => (await badRef.get()).data()?.validationStatus);
  await badRef.update({ [`confirmedBy.${bobKey}`]: true });
  await waitForCondition('bad report initially confirmed', async () => (await db.collection('ledger').doc(`tx_report_valid_${badId}`).get()).exists);
  // 2 peers flag invalid
  await badRef.update({ [`invalidFlags.${aliceKey}`]: Date.now(), [`invalidFlags.${bobKey}`]: Date.now() });
  await waitForCondition('invalid report reversal', async () => {
    const [bSnap, revSnap, statsSnap] = await Promise.all([
      badRef.get(),
      db.collection('ledger').doc(`tx_rev_invalid_report_${badId}`).get(),
      db.collection('userStats').doc(charlieKey).get(),
    ]);
    return bSnap.data()?.lifecycleStatus === 'INVALID'
      && revSnap.exists
      && revSnap.data()?.points === -10
      && (statsSnap.data()?.trustScore ?? 100) < 50
      ? true
      : null;
  });
  console.log('[PASS] F6: 2 invalid flags mark report INVALID, reverse +10 reward, and reduce Trust Reputation');

  // --- TEST 7 (incl. L4): Idempotent legacy reply & ledger migration with authorUid backfill ---
  await db.collection('users').doc(charlieKey).set({
    userKey: charlieKey,
    uid: 'uid-charlie',
    name: 'Charlie',
  });
  const legacyId = 'info_legacy_mig';
  await db.collection('infos').doc(legacyId).set({
    id: legacyId,
    title: 'Legacy community report with embedded replies',
    category: 'community',
    location: 'Cikarang',
    desc: 'Legacy document created before subcollection reply migration.',
    author: 'Alice',
    authorKey: aliceKey,
    authorUid: 'uid-alice',
    created: '2026-11-01T08:00:00Z',
    verified: true,
    verifiedBy: bobKey,
    replies: {
      leg_r1: {
        text: 'Legacy embedded reply preserved safely.',
        author: 'Bob',
        authorKey: bobKey,
        authorUid: 'uid-bob',
        created: '2026-11-01T08:10:00Z',
        likes: { [aliceKey]: true },
        helpfulBy: {},
      },
      leg_r2_missing_uid: {
        text: 'Legacy reply missing authorUid should backfill from users collection.',
        author: 'Charlie',
        authorKey: charlieKey,
        created: '2026-11-01T08:15:00Z',
        likes: {},
        helpfulBy: {},
      },
    },
  });
  await db.collection('ledger').doc('tx_legacy_like_1').set({
    userKey: aliceKey,
    type: 'like',
    infoId: legacyId,
    points: 2,
    created: '2026-11-01T08:20:00Z',
  });

  const mig1 = await runMigration(db, { dryRun: false });
  assert.equal(mig1.repliesCreated, 2);
  assert.equal(mig1.repliesBackfilledAuthorUid, 1);
  assert.equal(mig1.ledgerMarkedLegacy, 1);

  const mig2 = await runMigration(db, { dryRun: false });
  assert.equal(mig2.repliesCreated, 0, 'Second migration run must be 100% idempotent (0 duplicates)');
  assert.equal(mig2.repliesSkippedExisting, 2);
  assert.equal(mig2.ledgerMarkedLegacy, 0);

  const migratedReply = await db.collection('infos').doc(legacyId).collection('replies').doc('leg_r1').get();
  assert.equal(migratedReply.exists, true);
  assert.equal(migratedReply.data().text, 'Legacy embedded reply preserved safely.');
  const backfilledReply = await db.collection('infos').doc(legacyId).collection('replies').doc('leg_r2_missing_uid').get();
  assert.equal(backfilledReply.exists, true);
  assert.equal(backfilledReply.data().authorUid, 'uid-charlie');
  const legacyTx = await db.collection('ledger').doc('tx_legacy_like_1').get();
  assert.equal(legacyTx.data().legacy, true);
  console.log('[PASS] F7 (incl. L4): Legacy reply & ledger migration is idempotent and backfills missing authorUid');

  // --- TEST 8: Server-side disposable email blocking via Auth Blocking Function ---
  const blockedSignup = await signUpViaAuthEmulator('botuser@mailinator.com', 'StrongPass123!');
  assert.equal(blockedSignup.ok, false, `Expected disposable email signup to be rejected, got ${JSON.stringify(blockedSignup)}`);

  const validSignup = await signUpViaAuthEmulator('real.resident@gmail.com', 'StrongPass123!');
  assert.equal(validSignup.ok, true, `Expected real email signup to succeed, got ${JSON.stringify(validSignup)}`);
  console.log('[PASS] F8: Auth Blocking Function (beforeUserCreated) blocks disposable email and allows real email');

  // --- TEST 9 (H3): Mutual confirmation farming blocked for BOTH confirmer (+3) and creator (+10) ---
  const farmA = 'u_farma_example_com';
  const farmB = 'u_farmb_example_com';
  const farmC = 'u_farmc_example_com';

  async function createAndConfirmReport(repId, authorKey, authorUid, confirmerKey) {
    const ref = db.collection('infos').doc(repId);
    await ref.set({
      id: repId,
      title: `Valid road report ${repId}`,
      category: 'Road Closure',
      location: 'Cikarang North',
      description: `Detailed traffic hazard description for report ${repId} near main junction.`,
      audience: 'Commuters',
      source: 'Community report',
      start: '2026-12-08 08:00',
      end: '2026-12-08 18:00',
      urgent: false,
      author: authorKey,
      authorKey,
      authorUid,
      created: Date.now(),
      likes: {},
      helpfulBy: {},
      confirmedBy: {},
      resolutionConfirmedBy: {},
      invalidFlags: {},
      replies: {},
      replyCount: 0,
      verified: false,
      helpfulAwarded: false,
      lifecycleStatus: 'OPEN',
      resolutionType: 'NONE',
      statusHistory: [],
    });
    await waitForCondition(`${repId} created`, async () => (await ref.get()).data()?.validationStatus === 'PENDING_CONFIRMATION');
    await ref.update({ [`confirmedBy.${confirmerKey}`]: Date.now() });
    await waitForCondition(`${repId} confirmed`, async () => (await ref.get()).data()?.lifecycleStatus === 'CONFIRMED');
  }

  // 2 confirmations each way (A->B x2, B->A x2) succeed legitimately
  await createAndConfirmReport('farm_b1', farmB, 'uid-farmb', farmA);
  await createAndConfirmReport('farm_a1', farmA, 'uid-farma', farmB);
  await createAndConfirmReport('farm_b2', farmB, 'uid-farmb', farmA);
  await createAndConfirmReport('farm_a2', farmA, 'uid-farma', farmB);

  await waitForCondition('first 4 mutual confirmations rewarded', async () => {
    const [t1, t2, t3, t4] = await Promise.all([
      db.collection('ledger').doc(`tx_confirm_farm_b1_${farmA}`).get(),
      db.collection('ledger').doc(`tx_confirm_farm_a1_${farmB}`).get(),
      db.collection('ledger').doc(`tx_confirm_farm_b2_${farmA}`).get(),
      db.collection('ledger').doc(`tx_confirm_farm_a2_${farmB}`).get(),
    ]);
    return t1.exists && t2.exists && t3.exists && t4.exists;
  });

  // 5th mutual confirmation (A confirms B's farm_b3) MUST be blocked by reciprocal farming guard!
  await createAndConfirmReport('farm_b3', farmB, 'uid-farmb', farmA);
  // Wait briefly for trigger completion then assert neither +3 nor +10 was awarded
  await new Promise((r) => setTimeout(r, 1200));
  const blockedConfirmTx = await db.collection('ledger').doc(`tx_confirm_farm_b3_${farmA}`).get();
  const blockedReportTx = await db.collection('ledger').doc('tx_report_valid_farm_b3').get();
  assert.equal(blockedConfirmTx.exists, false, 'H3: Reciprocal confirmer +3 MUST be blocked');
  assert.equal(blockedReportTx.exists, false, 'H3: Reciprocal report author +10 MUST be blocked');

  // Confirming an unrelated author (farmC) still works (daily cap not falsely tripped!)
  await createAndConfirmReport('farm_c1', farmC, 'uid-farmc', farmA);
  await waitForCondition('unrelated confirmation still rewarded', async () => {
    const tx = await db.collection('ledger').doc(`tx_confirm_farm_c1_${farmA}`).get();
    return tx.exists && tx.data()?.points === 3;
  });
  console.log('[PASS] F9 (H3): Mutual confirmation farming blocks BOTH confirmer (+3) & author (+10) while allowing unrelated confirmations');

  // --- TEST 10 (M1): Registration rate-limit exhaustion (10 allowed, 11th rejected) + Firestore TTL expireAt ---
  const rateBucketKey = 'email:exhaust.test@gmail.com';
  for (let attempt = 1; attempt <= 10; attempt++) {
    const r = await checkAndRecordRegistrationRate(db, rateBucketKey);
    assert.equal(r.allowed, true, `M1: Attempt ${attempt} of 10 should be allowed`);
    assert.equal(r.count, attempt);
  }
  const eleventh = await checkAndRecordRegistrationRate(db, rateBucketKey);
  assert.equal(eleventh.allowed, false, 'M1: 11th attempt within 15m window MUST be rejected');
  assert.equal(eleventh.count, 10);

  // Separate public Gmail user is NOT blocked by exhaust.test@gmail.com exhaustion
  const otherGmailUser = await checkAndRecordRegistrationRate(db, 'email:innocent.neighbor@gmail.com');
  assert.equal(otherGmailUser.allowed, true, 'M1: Distinct public Gmail user must not be globally throttled');

  const rateSnap = await db.collection('registrationRateLimits').get();
  assert.ok(!rateSnap.empty, 'Expected registrationRateLimits doc to be created');
  const hasExpireAt = rateSnap.docs.some((d) => {
    const exp = d.data()?.expireAt;
    return exp && typeof exp.toMillis === 'function' && exp.toMillis() > Date.now();
  });
  assert.equal(hasExpireAt, true, 'M1: registrationRateLimits doc must include future expireAt Timestamp for TTL');
  console.log('[PASS] F10 (M1): Rate-limit allows 10 attempts, rejects 11th, isolates public Gmail users, and persists expireAt TTL');

  // --- TEST 11 (H2-Legacy): Migrated legacy helpfulAwarded=true reply reverses unsuffixed tx & advances to _c1 ---
  const legHelpfulInfoId = 'info_legacy_helpful_rev';
  const legAuthorKey = 'u_legauthor_example_com';
  await db.collection('infos').doc(legHelpfulInfoId).set({
    id: legHelpfulInfoId,
    title: 'Legacy report with pre-cycle helpful reply',
    category: 'Road Closure',
    location: 'Cikarang',
    description: 'Legacy report containing an already-awarded helpful embedded reply.',
    author: 'Alice',
    authorKey: aliceKey,
    authorUid: 'uid-alice',
    created: Date.now() - 100_000,
    lifecycleStatus: 'CONFIRMED',
    resolutionType: 'NONE',
    replies: {
      leg_help_r1: {
        text: 'Legacy helpful comment with unsuffixed reward transaction.',
        author: 'LegAuthor',
        authorKey: legAuthorKey,
        authorUid: 'uid-legauthor',
        created: Date.now() - 90_000,
        likes: {},
        helpfulBy: { [aliceKey]: Date.now() - 80_000 },
        helpfulAwarded: true,
      },
    },
  });
  // Seed the pre-existing unsuffixed legacy reward tx (+5)
  await db.collection('ledger').doc(`tx_comment_helpful_${legHelpfulInfoId}_leg_help_r1`).set({
    id: `tx_comment_helpful_${legHelpfulInfoId}_leg_help_r1`,
    txId: `tx_comment_helpful_${legHelpfulInfoId}_leg_help_r1`,
    userKey: legAuthorKey,
    actorKey: aliceKey,
    reportId: legHelpfulInfoId,
    replyId: 'leg_help_r1',
    type: 'helpful_comment_bonus',
    contributionType: 'helpful_comment_bonus',
    points: 5,
    createdAt: Date.now() - 80_000,
    timestamp: Date.now() - 80_000,
  });

  await runMigration(db, { dryRun: false });
  const legSubRef = db.collection('infos').doc(legHelpfulInfoId).collection('replies').doc('leg_help_r1');
  const legSubSnap = await legSubRef.get();
  assert.equal(legSubSnap.data()?.helpfulAwarded, true);
  assert.equal(legSubSnap.data()?.helpfulRewardCycle, 0, 'H2: Migrated legacy helpful reply must keep helpfulRewardCycle === 0');

  // Unmark helpful -> must reverse the legacy UNSUFFIXED tx and preserve Trust Score = 50
  await legSubRef.update({ [`helpfulBy.${aliceKey}`]: admin.firestore.FieldValue.delete() });
  await waitForCondition('legacy unsuffixed helpful reward reversed cleanly', async () => {
    const [rSnap, revSnap, statsSnap] = await Promise.all([
      legSubRef.get(),
      db.collection('ledger').doc(`tx_rev_helpful_unmarked_${legHelpfulInfoId}_leg_help_r1`).get(),
      db.collection('userStats').doc(legAuthorKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === false
      && revSnap.exists
      && revSnap.data()?.points === -5
      && revSnap.data()?.reversalRef === `tx_comment_helpful_${legHelpfulInfoId}_leg_help_r1`
      && statsSnap.data()?.totalPoints === 0
      && statsSnap.data()?.trustScore === 50
      && statsSnap.data()?.reversalsCount === 0
      ? true
      : null;
  });

  // Mark helpful again -> advances cleanly to _c1 (+5)
  await legSubRef.update({ [`helpfulBy.${aliceKey}`]: Date.now() });
  await waitForCondition('legacy reply re-marked advances cleanly to _c1', async () => {
    const [rSnap, c1Snap, statsSnap] = await Promise.all([
      legSubRef.get(),
      db.collection('ledger').doc(`tx_comment_helpful_${legHelpfulInfoId}_leg_help_r1_c1`).get(),
      db.collection('userStats').doc(legAuthorKey).get(),
    ]);
    return rSnap.data()?.helpfulAwarded === true
      && rSnap.data()?.helpfulRewardCycle === 1
      && c1Snap.exists
      && c1Snap.data()?.points === 5
      && statsSnap.data()?.totalPoints === 5
      && statsSnap.data()?.trustScore === 53
      ? true
      : null;
  });
  console.log('[PASS] F11 (H2-Legacy): Migrated legacy helpfulAwarded=true reply reverses unsuffixed tx cleanly & advances to _c1 without Trust penalty');

  // --- TEST 12 (M2): validateEmailEligibility live callable validation ---
  const callableUrl = `http://127.0.0.1:5001/${PROJECT_ID}/us-central1/validateEmailEligibility`;
  async function invokeValidateEmail(email) {
    const res = await fetch(callableUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ data: { email } }),
    });
    assert.equal(res.ok, true, `Callable HTTP status should be 200, got ${res.status}`);
    const json = await res.json();
    return json.result;
  }

  const okEmailRes = await invokeValidateEmail('resident.valid@gmail.com');
  assert.equal(okEmailRes.allowed, true);
  assert.equal(okEmailRes.code, 'ok');

  const dispEmailRes = await invokeValidateEmail('spammer@inboxkitten.com');
  assert.equal(dispEmailRes.allowed, false);
  assert.equal(dispEmailRes.code, 'disposable-email-blocked');

  const badSyntaxRes = await invokeValidateEmail('bad..dots@gmail.com');
  assert.equal(badSyntaxRes.allowed, false);
  assert.equal(badSyntaxRes.code, 'invalid-email-syntax');
  console.log('[PASS] F12 (M2): validateEmailEligibility callable accepts valid emails and rejects disposable & malformed emails');

  // --- TEST 13 (M3): >500-reply chunked cleanup (520 docs = 450 + 70 batches) + live onInfoDeleted trigger ---
  // Part A: Seed 520 real Firestore Emulator subcollection docs under a non-triggered parent to test >500 chunking cleanly
  const bulkChunkId = 'bulk_chunk_520';
  const bulkChunkRef = db.collection('testBulkCleanup').doc(bulkChunkId);
  for (let start = 0; start < 520; start += 260) {
    const batch = db.batch();
    for (let i = start; i < start + 260; i++) {
      batch.set(bulkChunkRef.collection('replies').doc(`bulk_r_${i}`), {
        id: `bulk_r_${i}`,
        text: `Bulk reply ${i}`,
      });
    }
    await batch.commit();
  }
  const preChunkCount = (await bulkChunkRef.collection('replies').count().get()).data().count;
  assert.equal(preChunkCount, 520, 'Expected 520 seeded replies prior to chunked cleanup');

  const chunkResult = await deleteRepliesInChunks(db, bulkChunkId, { parentCollection: 'testBulkCleanup' });
  assert.equal(chunkResult.error, null);
  assert.equal(chunkResult.deletedCount, 520);
  assert.equal(chunkResult.batches, 2, 'Expected 2 batches (450 + 70) for 520 replies');
  const postChunkCount = (await bulkChunkRef.collection('replies').count().get()).data().count;
  assert.equal(postChunkCount, 0, 'All 520 subcollection replies must be deleted');

  // Part B: Verify live `onInfoDeleted` Firestore trigger deletes subcollection replies automatically
  const liveDelId = 'info_live_del_cleanup';
  const liveDelRef = db.collection('infos').doc(liveDelId);
  await liveDelRef.set({
    id: liveDelId,
    title: 'Live deletion cleanup report',
    category: 'Public Event',
    location: 'Cikarang',
    description: 'Testing live onInfoDeleted reply subcollection cleanup.',
    author: 'Alice',
    authorKey: aliceKey,
    authorUid: 'uid-alice',
    created: Date.now() - 48 * 60 * 60 * 1000,
    lifecycleStatus: 'OPEN',
    resolutionType: 'NONE',
  });
  await waitForCondition('live delete report created', async () => (await liveDelRef.get()).data()?.validationStatus);
  const liveBatch = db.batch();
  for (let i = 0; i < 6; i++) {
    liveBatch.set(liveDelRef.collection('replies').doc(`live_r_${i}`), {
      id: `live_r_${i}`,
      infoId: liveDelId,
      text: `Live cleanup reply ${i} with enough detail.`,
      author: 'Bob',
      authorKey: '',
      authorUid: '',
      created: Date.now() - 48 * 60 * 60 * 1000,
    });
  }
  await liveBatch.commit();
  await liveDelRef.delete();
  await waitForCondition('live onInfoDeleted removed all 6 replies', async () => {
    const remaining = (await liveDelRef.collection('replies').count().get()).data().count;
    return remaining === 0;
  }, 15000, 300);
  console.log('[PASS] F13 (M3): Chunked deleteRepliesInChunks removed all 520 docs (2 batches) & live onInfoDeleted cleaned subcollection');

  // --- TEST 14 (M6): Scheduled rolling stats rollover clears stale weeklyPoints after 7-day expiry ---
  const rolloverUser = 'u_rollover_example_com';
  const tenDaysAgo = Date.now() - 10 * 24 * 60 * 60 * 1000;
  const twoDaysAgoIso = new Date(Date.now() - 2 * 24 * 60 * 60 * 1000).toISOString();
  await db.collection('ledger').doc('tx_report_valid_rollover_1').set({
    id: 'tx_report_valid_rollover_1',
    txId: 'tx_report_valid_rollover_1',
    userKey: rolloverUser,
    actorKey: bobKey,
    reportId: 'rollover_1',
    type: 'valid_report',
    contributionType: 'valid_report',
    points: 10,
    createdAt: tenDaysAgo,
    timestamp: tenDaysAgo,
    created: new Date(tenDaysAgo).toISOString(),
  });
  // Simulate stale server userStats that still claims weeklyPoints = 10 from 2 days ago
  await db.collection('userStats').doc(rolloverUser).set({
    userKey: rolloverUser,
    totalPoints: 10,
    weeklyPoints: 10,
    monthlyPoints: 10,
    updatedAt: twoDaysAgoIso,
  });

  const rolloverRes = await refreshStaleRollingUserStats(db, Date.now());
  assert.ok(rolloverRes.refreshed >= 1, 'Expected stale userStats doc to be refreshed');
  const refreshedStats = (await db.collection('userStats').doc(rolloverUser).get()).data();
  assert.equal(refreshedStats.totalPoints, 10, 'M6: All-time totalPoints must remain 10');
  assert.equal(refreshedStats.monthlyPoints, 10, 'M6: 10-day-old tx stays inside 30-day monthlyPoints');
  assert.equal(refreshedStats.weeklyPoints, 0, 'M6: 10-day-old tx MUST roll off 7-day weeklyPoints');
  console.log('[PASS] F14 (M6): refreshStaleRollingUserStats rolled over expired 10-day-old tx (weekly=0, monthly=10, total=10)');

  console.log('\n=== ALL 14 CLOUD FUNCTIONS & MIGRATION INTEGRATION TESTS PASSED ===');
}

run().catch((err) => {
  console.error('INTEGRATION TEST FAILED:', err);
  process.exit(1);
});
