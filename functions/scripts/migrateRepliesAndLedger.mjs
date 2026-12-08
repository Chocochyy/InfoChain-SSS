#!/usr/bin/env node
/**
 * Idempotent Migration Script for InfoChain-SSS:
 * 1. Migrates legacy embedded `infos/{infoId}.replies` maps into
 *    `infos/{infoId}/replies/{replyId}` without creating duplicates or breaking reads.
 * 2. Initializes lifecycle fields (`lifecycleStatus`, `resolutionType`, `replyCount`,
 *    `confirmedBy`, `resolutionConfirmedBy`, `invalidFlags`) on legacy reports.
 * 3. Reconciles historical `ledger/{txId}` entries (marking old like/helpful/verified/reply
 *    entries with `legacy: true` without deleting history or double-awarding).
 * 4. Recomputes server-owned `userStats/{userKey}` and `achievements/{userKey}` for all users.
 *
 * Usage:
 *   # Against local emulator:
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:18080 GCLOUD_PROJECT=demo-infochain-sss node scripts/migrateRepliesAndLedger.mjs
 *   # Dry run:
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:18080 GCLOUD_PROJECT=demo-infochain-sss node scripts/migrateRepliesAndLedger.mjs --dry-run
 */

import admin from 'firebase-admin';
import { createRequire } from 'module';

const require = createRequire(import.meta.url);
const { recomputeUserStatsAndAchievements } = require('../src/engine/userStatsSync');
const { LIFECYCLE_STATUS, RESOLUTION_TYPE } = require('../src/config/rewards');

const LEGACY_TYPES = new Set(['like', 'helpful', 'verified', 'reply', 'reply_like', 'reply_helpful']);

export async function runMigration(db, { dryRun = false } = {}) {
  const summary = {
    dryRun,
    infosScanned: 0,
    infosUpdated: 0,
    embeddedRepliesFound: 0,
    repliesCreated: 0,
    repliesSkippedExisting: 0,
    repliesBackfilledAuthorUid: 0,
    repliesMissingAuthorUid: 0,
    ledgerScanned: 0,
    ledgerMarkedLegacy: 0,
    usersRecomputed: 0,
  };

  const nowIso = new Date().toISOString();
  const userKeys = new Set();
  const uidByUserKey = new Map();

  // Pre-load users collection to resolve missing authorUid values on legacy embedded replies (L4)
  const usersSnap = await db.collection('users').get();
  usersSnap.forEach((doc) => {
    userKeys.add(doc.id);
    const u = doc.data() || {};
    if (typeof u.uid === 'string' && u.uid.trim()) {
      uidByUserKey.set(doc.id, u.uid.trim());
    }
  });

  // 1. Scan & migrate infos + embedded replies
  const infosSnap = await db.collection('infos').get();
  summary.infosScanned = infosSnap.size;

  for (const infoDoc of infosSnap.docs) {
    const infoId = infoDoc.id;
    const data = infoDoc.data() || {};
    if (data.authorKey) userKeys.add(data.authorKey);

    const legacyReplies = data.replies && typeof data.replies === 'object' ? data.replies : {};
    const replyEntries = Object.entries(legacyReplies);
    summary.embeddedRepliesFound += replyEntries.length;

    const repliesCol = infoDoc.ref.collection('replies');
    for (const [replyId, replyVal] of replyEntries) {
      if (!replyVal || typeof replyVal !== 'object') continue;
      if (replyVal.authorKey) userKeys.add(replyVal.authorKey);

      const targetRef = repliesCol.doc(replyId);
      const existing = await targetRef.get();
      if (existing.exists) {
        summary.repliesSkippedExisting += 1;
        continue;
      }

      const replyAuthorKey = String(replyVal.authorKey || '');
      let resolvedAuthorUid = String(replyVal.authorUid || '').trim();
      if (!resolvedAuthorUid && replyAuthorKey && uidByUserKey.has(replyAuthorKey)) {
        resolvedAuthorUid = uidByUserKey.get(replyAuthorKey);
        summary.repliesBackfilledAuthorUid += 1;
      } else if (!resolvedAuthorUid) {
        summary.repliesMissingAuthorUid += 1;
      }

      const migratedReply = {
        id: replyId,
        infoId,
        text: String(replyVal.text || ''),
        author: String(replyVal.author || 'Community Member'),
        authorKey: replyAuthorKey,
        authorUid: resolvedAuthorUid,
        created: typeof replyVal.created === 'number' ? replyVal.created : (Date.parse(replyVal.created || '') || Date.now()),
        isValid: replyVal.isValid !== false,
        isProgressUpdate: Boolean(replyVal.isProgressUpdate),
        likes: replyVal.likes && typeof replyVal.likes === 'object' ? replyVal.likes : {},
        helpfulBy: replyVal.helpfulBy && typeof replyVal.helpfulBy === 'object' ? replyVal.helpfulBy : {},
        helpfulAwarded: Boolean(replyVal.helpfulAwarded),
        // H2: Keep cycle at 0 for migrated legacy replies so existing unsuffixed
        // `tx_comment_helpful_{infoId}_{replyId}` transactions reverse cleanly on unmark
        // and subsequent re-awards advance cleanly to `_c1`.
        helpfulRewardCycle: 0,
        migratedFromEmbedded: true,
        migratedAt: nowIso,
      };

      if (!dryRun) {
        await targetRef.set(migratedReply);
      }
      summary.repliesCreated += 1;
    }

    // Recompute accurate subcollection reply count + backfill lifecycle fields
    const subSnap = await repliesCol.get();
    const expectedCount = dryRun
      ? Math.max(subSnap.size, replyEntries.length)
      : subSnap.size;

    const patch = {};
    if (!data.lifecycleStatus) {
      patch.lifecycleStatus = data.verified ? LIFECYCLE_STATUS.CONFIRMED : LIFECYCLE_STATUS.OPEN;
    }
    if (!data.resolutionType) {
      patch.resolutionType = RESOLUTION_TYPE.NONE;
    }
    if (!data.confirmedBy) {
      patch.confirmedBy = data.verified && data.verifiedBy
        ? { [data.verifiedBy]: true }
        : {};
    }
    if (!data.resolutionConfirmedBy) patch.resolutionConfirmedBy = {};
    if (!data.invalidFlags) patch.invalidFlags = {};
    if (data.replyCount !== expectedCount) patch.replyCount = expectedCount;
    if (replyEntries.length > 0 && !data.repliesMigratedAt) {
      patch.repliesMigratedAt = nowIso;
    }

    if (Object.keys(patch).length > 0) {
      if (!dryRun) {
        await infoDoc.ref.set(patch, { merge: true });
      }
      summary.infosUpdated += 1;
    }
  }

  // 2. Reconcile legacy ledger entries without deleting or double-awarding
  const ledgerSnap = await db.collection('ledger').get();
  summary.ledgerScanned = ledgerSnap.size;

  for (const txDoc of ledgerSnap.docs) {
    const tx = txDoc.data() || {};
    if (tx.userKey) userKeys.add(tx.userKey);
    const typeVal = tx.contributionType || tx.type || '';
    const isLegacy = LEGACY_TYPES.has(typeVal) && !tx.validationSource;
    if (isLegacy && tx.legacy !== true) {
      if (!dryRun) {
        await txDoc.ref.set(
          {
            legacy: true,
            contributionType: tx.contributionType || typeVal,
            reportId: tx.reportId || tx.infoId || '',
            validationSource: 'legacy_client_reconciled',
            reconciledAt: nowIso,
          },
          { merge: true }
        );
      }
      summary.ledgerMarkedLegacy += 1;
    }
  }

  // 3. Recompute server-owned userStats & achievements (userKeys already includes users collection)
  if (!dryRun) {
    for (const uk of userKeys) {
      if (!uk) continue;
      await recomputeUserStatsAndAchievements(db, uk);
      summary.usersRecomputed += 1;
    }
  } else {
    summary.usersRecomputed = userKeys.size;
  }

  return summary;
}

const isMain = process.argv[1] && process.argv[1].endsWith('migrateRepliesAndLedger.mjs');
if (isMain) {
  const dryRun = process.argv.includes('--dry-run');
  const projectId = process.env.GCLOUD_PROJECT || process.env.FIREBASE_PROJECT || 'demo-infochain-sss';

  if (!admin.apps.length) {
    admin.initializeApp({ projectId });
  }
  const db = admin.firestore();
  runMigration(db, { dryRun })
    .then((summary) => {
      console.log('Migration complete:', JSON.stringify(summary, null, 2));
      process.exit(0);
    })
    .catch((err) => {
      console.error('Migration failed:', err);
      process.exit(1);
    });
}
