import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createRequire } from 'node:module';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const require = createRequire(import.meta.url);
const {
  REWARD_POINTS,
  LEVELS,
  CONTRIBUTION_TYPES,
  LIFECYCLE_STATUS,
} = require('../src/config/rewards');
const {
  DISPOSABLE_DOMAINS,
  validateRegistrationEmail,
  isDisposableEmail,
  isValidEmailSyntax,
} = require('../src/config/disposableDomains');
const {
  resolveRegistrationRateKey,
} = require('../src/auth/registrationGuard');
const {
  PRODUCTION_STORAGE_BUCKET,
  deleteRepliesInChunks,
  cleanupDeletedInfoMedia,
} = require('../src/triggers/infoTriggers');
const {
  toUserKey,
  isSpamText,
  validateReportQuality,
  validateCommentQuality,
  buildLedgerTx,
  getLevelForPoints,
  computeTrustReputation,
  computeUserMetrics,
  isReciprocalFarming,
  simulateCommunityBalance,
} = require('../src/engine/rewardEngine');

test('Central reward table matches Phase 4.2 specification', () => {
  assert.equal(REWARD_POINTS.VALID_REPORT, 10);
  assert.equal(REWARD_POINTS.VALID_COMMENT, 3);
  assert.equal(REWARD_POINTS.HELPFUL_COMMENT_BONUS, 5);
  assert.equal(REWARD_POINTS.VALID_CONFIRMATION, 3);
  assert.equal(REWARD_POINTS.VERIFIED_PROGRESS_UPDATE, 5);
  assert.equal(REWARD_POINTS.RESOLUTION_BONUS, 10);
  assert.equal(REWARD_POINTS.ORDINARY_POST_LIKE, 0);
  assert.equal(REWARD_POINTS.ORDINARY_COMMENT_LIKE, 0);
});

test('Report and comment quality validators reject spam, gibberish, and duplicates', () => {
  assert.equal(isSpamText('aaaaaaaaaaaa'), true);
  assert.equal(isSpamText('test test test test'), true);
  assert.equal(isSpamText('Jalan utama banjir setinggi 40cm dekat pasar.'), false);

  const goodReport = validateReportQuality({
    title: 'Flooding near Cikarang Main Gate',
    desc: 'Water level around 35cm blocking motorcycles; use North Ring Road detour.',
    location: 'Cikarang North',
  });
  assert.equal(goodReport.valid, true);

  const dupReport = validateReportQuality(
    {
      title: 'Flooding near Cikarang Main Gate',
      desc: 'Water level around 35cm blocking motorcycles; use North Ring Road detour.',
      location: 'Cikarang North',
    },
    ['flooding near cikarang main gate']
  );
  assert.equal(dupReport.valid, false);

  const shortComment = validateCommentQuality('ok thx');
  assert.equal(shortComment.valid, false);

  const goodComment = validateCommentQuality('Water has started receding on the east lane.');
  assert.equal(goodComment.valid, true);

  const dupComment = validateCommentQuality('Water has started receding on the east lane.', [
    'water has started receding on the east lane.',
  ]);
  assert.equal(dupComment.valid, false);
});

test('6-tier community levels and separate Trust Reputation work as designed', () => {
  assert.equal(LEVELS.length, 6);
  assert.equal(getLevelForPoints(0).name, 'New Neighbor');
  assert.equal(getLevelForPoints(50).name, 'Active Neighbor');
  assert.equal(getLevelForPoints(150).name, 'Helpful Neighbor');
  assert.equal(getLevelForPoints(350).name, 'Trusted Contributor');
  assert.equal(getLevelForPoints(700).name, 'Community Champion');
  assert.equal(getLevelForPoints(1200).name, 'Community Hero');

  const highTrust = computeTrustReputation({
    confirmedReportsCount: 4,
    resolvedReportsCount: 2,
    validConfirmationsCount: 3,
    helpfulCommentsReceived: 2,
    invalidReportsCount: 0,
    reversalsCount: 0,
  });
  assert.ok(highTrust.score >= 85);
  assert.ok(['Trusted Member', 'High-Trust Pillar'].includes(highTrust.tier));

  const lowTrust = computeTrustReputation({
    confirmedReportsCount: 0,
    invalidReportsCount: 2,
    reversalsCount: 1,
  });
  assert.ok(lowTrust.score <= 20);
  assert.equal(lowTrust.tier, 'Needs Review');
});

test('Reversals deduct points, update counts, and reduce Trust Reputation', () => {
  const now = Date.now();
  const tx1 = buildLedgerTx({
    txId: 'tx_report_valid_r1',
    userKey: 'alice_gmail_com',
    reportId: 'r1',
    contributionType: CONTRIBUTION_TYPES.VALID_REPORT,
    points: 10,
    nowMs: now - 1000,
  });
  const rev1 = buildLedgerTx({
    txId: 'tx_rev_invalid_report_r1',
    userKey: 'alice_gmail_com',
    reportId: 'r1',
    contributionType: CONTRIBUTION_TYPES.REVERSAL,
    points: -10,
    reversalRef: 'tx_report_valid_r1',
    nowMs: now,
  });

  const metrics = computeUserMetrics(
    'alice_gmail_com',
    [tx1, rev1],
    [{ authorKey: 'alice_gmail_com', lifecycleStatus: LIFECYCLE_STATUS.INVALID }],
    now
  );
  assert.equal(metrics.totalPoints, 0);
  assert.equal(metrics.validReportsCount, 0);
  assert.equal(metrics.invalidReportsCount, 1);
  assert.equal(metrics.reversalsCount, 1);
  assert.ok(metrics.trustScore < 50);
  assert.equal(Boolean(metrics.unlockedAchievements.first_reporter), false);
});

test('H2: Multiple helpful->unmark->helpful cycles preserve balance consistency and Trust Score stability', () => {
  const now = Date.now();
  const baseComment = buildLedgerTx({
    txId: 'tx_comment_i1_u_bob',
    userKey: 'u_bob',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.VALID_COMMENT,
    points: 3,
    nowMs: now - 10_000,
  });
  const c1 = buildLedgerTx({
    txId: 'tx_comment_helpful_i1_r1_c1',
    userKey: 'u_bob',
    actorKey: 'u_alice',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
    points: 5,
    nowMs: now - 9_000,
  });
  const revC1 = buildLedgerTx({
    txId: 'tx_rev_helpful_unmarked_i1_r1_c1',
    userKey: 'u_bob',
    actorKey: 'system',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.REVERSAL,
    points: -5,
    validationSource: 'helpful_unmark_reversal',
    reversalRef: 'tx_comment_helpful_i1_r1_c1',
    nowMs: now - 8_000,
  });
  const c2 = buildLedgerTx({
    txId: 'tx_comment_helpful_i1_r1_c2',
    userKey: 'u_bob',
    actorKey: 'u_alice',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
    points: 5,
    nowMs: now - 7_000,
  });
  const revC2 = buildLedgerTx({
    txId: 'tx_rev_helpful_unmarked_i1_r1_c2',
    userKey: 'u_bob',
    actorKey: 'system',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.REVERSAL,
    points: -5,
    validationSource: 'helpful_unmark_reversal',
    reversalRef: 'tx_comment_helpful_i1_r1_c2',
    nowMs: now - 6_000,
  });
  const c3 = buildLedgerTx({
    txId: 'tx_comment_helpful_i1_r1_c3',
    userKey: 'u_bob',
    actorKey: 'u_charlie',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
    points: 5,
    nowMs: now - 5_000,
  });

  // After 2 full unmark cycles (net 0 helpful active): points=3, trustScore stays at baseline 50 (NO -10 penalty!)
  const afterTwoUnmarks = computeUserMetrics('u_bob', [baseComment, c1, revC1, c2, revC2], [], now);
  assert.equal(afterTwoUnmarks.totalPoints, 3);
  assert.equal(afterTwoUnmarks.helpfulCommentsReceived, 0);
  assert.equal(afterTwoUnmarks.categoryScores.helper, 3);
  assert.equal(afterTwoUnmarks.reversalsCount, 0);
  assert.equal(afterTwoUnmarks.trustScore, 50);

  // After 3rd helpful mark: points=8 (+3 comment +5 helpful), trustScore=53 (+3 weight), reversalsCount still 0
  const afterThirdMark = computeUserMetrics('u_bob', [baseComment, c1, revC1, c2, revC2, c3], [], now);
  assert.equal(afterThirdMark.totalPoints, 8);
  assert.equal(afterThirdMark.helpfulCommentsReceived, 1);
  assert.equal(afterThirdMark.categoryScores.helper, 8);
  assert.equal(afterThirdMark.reversalsCount, 0);
  assert.equal(afterThirdMark.trustScore, 53);

  // Legacy unsuffixed helpful award + reversal also preserves Trust Score stability & exact 0 balance
  const legacyAward = buildLedgerTx({
    txId: 'tx_comment_helpful_leg_r9',
    userKey: 'u_leg',
    actorKey: 'u_alice',
    reportId: 'leg',
    replyId: 'r9',
    contributionType: CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
    points: 5,
    nowMs: now - 4_000,
  });
  const legacyRev = buildLedgerTx({
    txId: 'tx_rev_helpful_unmarked_leg_r9',
    userKey: 'u_leg',
    actorKey: 'system',
    reportId: 'leg',
    replyId: 'r9',
    contributionType: CONTRIBUTION_TYPES.REVERSAL,
    points: -5,
    validationSource: 'helpful_unmark_reversal',
    reversalRef: 'tx_comment_helpful_leg_r9',
    nowMs: now - 3_000,
  });
  const legMetrics = computeUserMetrics('u_leg', [legacyAward, legacyRev], [], now);
  assert.equal(legMetrics.totalPoints, 0);
  assert.equal(legMetrics.helpfulCommentsReceived, 0);
  assert.equal(legMetrics.reversalsCount, 0);
  assert.equal(legMetrics.trustScore, 50);

  // Contrast: abuse reversal (delete_farming_reversal) STILL penalizes Trust Score (-10)
  const abuseRev = buildLedgerTx({
    txId: 'tx_rev_comment_del_i1_r1',
    userKey: 'u_bob',
    actorKey: 'system',
    reportId: 'i1',
    replyId: 'r1',
    contributionType: CONTRIBUTION_TYPES.REVERSAL,
    points: -3,
    validationSource: 'delete_farming_reversal',
    reversalRef: 'tx_comment_i1_u_bob',
    nowMs: now - 2_000,
  });
  const afterAbuse = computeUserMetrics('u_bob', [baseComment, abuseRev], [], now);
  assert.equal(afterAbuse.totalPoints, 0);
  assert.equal(afterAbuse.reversalsCount, 1);
  assert.equal(afterAbuse.trustScore, 40);
});

test('Reciprocal farming guard detects mutual pair farming within 24h window', () => {
  const now = Date.now();
  const ledger = [
    { actorKey: 'a', userKey: 'b', points: 5, timestamp: now - 1000 },
    { actorKey: 'a', userKey: 'b', points: 5, timestamp: now - 2000 },
    { actorKey: 'b', userKey: 'a', points: 5, timestamp: now - 3000 },
    { actorKey: 'b', userKey: 'a', points: 5, timestamp: now - 4000 },
  ];
  assert.equal(isReciprocalFarming('a', 'b', ledger, now), true);
  assert.equal(isReciprocalFarming('a', 'c', ledger, now), false);
  assert.equal(isReciprocalFarming('a', 'a', ledger, now), true);
});

test('H3: Reciprocal confirmation farming detects mutual VALID_CONFIRMATION via counterpartyKey', () => {
  const now = Date.now();
  // Alice confirms Bob's B1 & B2; Bob confirms Alice's A1 & A2
  const ledger = [
    buildLedgerTx({
      txId: 'tx_confirm_B1_alice',
      userKey: 'alice',
      actorKey: 'alice',
      counterpartyKey: 'bob',
      reportId: 'B1',
      contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
      points: 3,
      nowMs: now - 5000,
    }),
    buildLedgerTx({
      txId: 'tx_report_valid_B1',
      userKey: 'bob',
      actorKey: 'alice',
      counterpartyKey: 'alice',
      reportId: 'B1',
      contributionType: CONTRIBUTION_TYPES.VALID_REPORT,
      points: 10,
      nowMs: now - 4900,
    }),
    buildLedgerTx({
      txId: 'tx_confirm_A1_bob',
      userKey: 'bob',
      actorKey: 'bob',
      counterpartyKey: 'alice',
      reportId: 'A1',
      contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
      points: 3,
      nowMs: now - 4000,
    }),
    buildLedgerTx({
      txId: 'tx_confirm_B2_alice',
      userKey: 'alice',
      actorKey: 'alice',
      counterpartyKey: 'bob',
      reportId: 'B2',
      contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
      points: 3,
      nowMs: now - 3000,
    }),
    buildLedgerTx({
      txId: 'tx_confirm_A2_bob',
      userKey: 'bob',
      actorKey: 'bob',
      counterpartyKey: 'alice',
      reportId: 'A2',
      contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
      points: 3,
      nowMs: now - 2000,
    }),
  ];
  // Mutual 2<->2 confirmations between alice and bob MUST trigger farming guard
  assert.equal(isReciprocalFarming('alice', 'bob', ledger, now, { excludeReportId: 'B3' }), true);
  assert.equal(isReciprocalFarming('bob', 'alice', ledger, now, { excludeReportId: 'A3' }), true);
  // Confirming an unrelated user charlie is still allowed
  assert.equal(isReciprocalFarming('alice', 'charlie', ledger, now, { excludeReportId: 'C1' }), false);
});

test('M1: Missing-IP registration rate-limit fallback never globally throttles public email domains', () => {
  assert.equal(resolveRegistrationRateKey('203.0.113.10', 'user@gmail.com'), 'ip:203.0.113.10');
  // Missing IP on public providers falls back to individual email key, NOT dom:gmail.com
  assert.equal(resolveRegistrationRateKey('', 'alice@gmail.com'), 'email:alice@gmail.com');
  assert.equal(resolveRegistrationRateKey(undefined, 'bob@outlook.com'), 'email:bob@outlook.com');
  assert.equal(resolveRegistrationRateKey(null, 'carol@yahoo.com'), 'email:carol@yahoo.com');
  assert.notEqual(
    resolveRegistrationRateKey('', 'alice@gmail.com'),
    resolveRegistrationRateKey('', 'bob@gmail.com')
  );
  // Missing IP on private/custom domain falls back to dom:<domain>
  assert.equal(resolveRegistrationRateKey('', 'staff@custom-org.example'), 'dom:custom-org.example');
});

test('M2: Disposable domain blocklist is 100% synchronized between Cloud Functions and Android AuthRepository', () => {
  assert.equal(isDisposableEmail('temp@inboxkitten.com'), true);
  const androidAuthPath = path.resolve(
    __dirname,
    '../../android/app/src/main/java/com/infochain/sss/data/repository/AuthRepository.java'
  );
  const javaSrc = fs.readFileSync(androidAuthPath, 'utf8');
  const blockMatch = javaSrc.match(/DISPOSABLE_DOMAINS\s*=\s*new HashSet<>\(Arrays\.asList\(([\s\S]*?)\)\);/);
  assert.ok(blockMatch, 'Expected DISPOSABLE_DOMAINS block in AuthRepository.java');
  const androidDomains = new Set(
    [...blockMatch[1].matchAll(/"([^"]+)"/g)].map((m) => m[1])
  );
  const onlyInServer = [...DISPOSABLE_DOMAINS].filter((d) => !androidDomains.has(d));
  const onlyInAndroid = [...androidDomains].filter((d) => !DISPOSABLE_DOMAINS.has(d));
  assert.deepEqual(onlyInServer, [], `Domains only in server: ${onlyInServer.join(', ')}`);
  assert.deepEqual(onlyInAndroid, [], `Domains only in Android: ${onlyInAndroid.join(', ')}`);
});

test('M3: onInfoDeleted cleanup helpers log errors gracefully and target verified production Storage bucket', async () => {
  assert.equal(PRODUCTION_STORAGE_BUCKET, 'infochain-d7ec7.firebasestorage.app');

  const loggedErrors = [];
  const fakeLogger = {
    error: (msg, meta) => loggedErrors.push({ msg, meta }),
  };

  // Simulated Firestore failure during chunked reply cleanup must log and NOT throw
  const failingDb = {
    collection: () => ({
      doc: () => ({
        collection: () => ({
          limit: () => ({
            get: async () => {
              throw new Error('simulated-firestore-unavailable');
            },
          }),
        }),
      }),
    }),
  };
  const replyRes = await deleteRepliesInChunks(failingDb, 'info_err_1', { loggerObj: fakeLogger });
  assert.equal(replyRes.deletedCount, 0);
  assert.equal(replyRes.error, 'simulated-firestore-unavailable');
  assert.equal(loggedErrors.length, 1);
  assert.match(loggedErrors[0].msg, /replies subcollection/);

  // Simulated Storage failure must log and NOT throw; also verify production bucket name resolution
  const requestedBuckets = [];
  const savedEmu = process.env.FIREBASE_STORAGE_EMULATOR_HOST;
  const savedFnEmu = process.env.FUNCTIONS_EMULATOR;
  const savedBucket = process.env.STORAGE_BUCKET;
  try {
    delete process.env.FIREBASE_STORAGE_EMULATOR_HOST;
    delete process.env.FUNCTIONS_EMULATOR;
    delete process.env.STORAGE_BUCKET;

    const failingStorageGetter = () => ({
      bucket: (name) => {
        requestedBuckets.push(name);
        return {
          deleteFiles: async () => {
            throw new Error('simulated-storage-permission-error');
          },
        };
      },
    });
    const mediaRes = await cleanupDeletedInfoMedia('info_err_1', 'uid-alice', {
      storageGetter: failingStorageGetter,
      loggerObj: fakeLogger,
    });
    assert.equal(mediaRes.cleaned, false);
    assert.equal(mediaRes.error, 'simulated-storage-permission-error');
    assert.deepEqual(requestedBuckets, ['infochain-d7ec7.firebasestorage.app']);
    assert.equal(loggedErrors.length, 2);
    assert.match(loggedErrors[1].msg, /Storage attachments/);
  } finally {
    if (savedEmu !== undefined) process.env.FIREBASE_STORAGE_EMULATOR_HOST = savedEmu;
    if (savedFnEmu !== undefined) process.env.FUNCTIONS_EMULATOR = savedFnEmu;
    if (savedBucket !== undefined) process.env.STORAGE_BUCKET = savedBucket;
  }
});

test('Multi-scenario community balance simulation favors genuine value over spam/like farming', () => {
  const sim = simulateCommunityBalance();

  // Genuine reporter (3 confirmed reports + 2 resolved + 2 confirmations = 30 + 20 + 6 = 56 pts)
  assert.equal(sim.genuineReporter.totalPoints, 56);
  assert.equal(sim.genuineReporter.levelName, 'Active Neighbor');
  assert.equal(sim.genuineReporter.unlockedAchievements.first_reporter, true);
  assert.equal(sim.genuineReporter.unlockedAchievements.problem_solver, true);
  assert.equal(sim.genuineReporter.unlockedAchievements.trusted_reporter, true);

  // Helpful neighbor (6 valid comments + 4 helpful bonuses + 1 verified progress = 18 + 20 + 5 = 43 pts)
  assert.equal(sim.helpfulNeighbor.totalPoints, 43);
  assert.equal(sim.helpfulNeighbor.unlockedAchievements.helpful_neighbor, true);

  // Community verifier (8 confirmations = 24 pts)
  assert.equal(sim.communityVerifier.totalPoints, 24);
  assert.equal(sim.communityVerifier.unlockedAchievements.community_verifier, true);

  // Spam / like farmer earns 0 pts and drops to low trust
  assert.equal(sim.spamFarmer.totalPoints, 0);
  assert.ok(sim.spamFarmer.trustScore <= 30);
  assert.equal(sim.spamFarmer.trustTier, 'Needs Review');
  assert.ok(sim.genuineReporter.totalPoints > sim.spamFarmer.totalPoints);
  assert.ok(sim.helpfulNeighbor.totalPoints > sim.spamFarmer.totalPoints);
  assert.ok(sim.communityVerifier.totalPoints > sim.spamFarmer.totalPoints);
});

test('Server disposable email and syntax validator covers Phase 5 registration matrix', () => {
  assert.equal(validateRegistrationEmail('resident@gmail.com').allowed, true);
  assert.equal(validateRegistrationEmail('worker@outlook.com').allowed, true);
  assert.equal(validateRegistrationEmail('admin@myneighborhood.org').allowed, true);

  assert.equal(isValidEmailSyntax('not-an-email'), false);
  assert.equal(isValidEmailSyntax('bad..dots@gmail.com'), false);
  assert.equal(isValidEmailSyntax('user@localhost'), false);

  const disposableSamples = [
    'temp@mailinator.com',
    'sub@inbox.mailinator.com',
    'fake@10minutemail.com',
    'anon@guerrillamail.com',
    'throw@yopmail.com',
    'burner@sharklasers.com',
    'test@temp-mail.org',
    'bot@dispostable.com',
  ];
  for (const email of disposableSamples) {
    assert.equal(isDisposableEmail(email), true, `Expected disposable block for ${email}`);
    const res = validateRegistrationEmail(email);
    assert.equal(res.allowed, false);
    assert.equal(res.code, 'disposable-email-blocked');
  }
  assert.equal(toUserKey('Alice.Smith@Gmail.com'), 'u_alice_smith_gmail_com');
});
