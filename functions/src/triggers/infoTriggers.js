'use strict';

const { onDocumentCreated, onDocumentUpdated, onDocumentDeleted } = require('firebase-functions/v2/firestore');
const logger = require('firebase-functions/logger');
const { getFirestore, FieldValue } = require('firebase-admin/firestore');
const { getStorage } = require('firebase-admin/storage');

const PRODUCTION_STORAGE_BUCKET = 'infochain-d7ec7.firebasestorage.app';
const DELETE_BATCH_LIMIT = 450;
const {
  REWARD_POINTS,
  THRESHOLDS,
  CONTRIBUTION_TYPES,
  LIFECYCLE_STATUS,
  RESOLUTION_TYPE,
} = require('../config/rewards');
const {
  validateReportQuality,
  buildLedgerTx,
} = require('../engine/rewardEngine');
const {
  writeLedgerTxIdempotent,
  writeReversalTxIdempotent,
  checkReciprocalOrDailyCap,
  recomputeUserStatsAndAchievements,
} = require('../engine/userStatsSync');

function isActiveMarker(v) {
  return v === true || (typeof v === 'number' && v > 0);
}

function countTrueKeys(mapObj) {
  if (!mapObj || typeof mapObj !== 'object') return 0;
  return Object.values(mapObj).filter(isActiveMarker).length;
}

function newlyAddedKeys(beforeMap, afterMap) {
  const before = beforeMap && typeof beforeMap === 'object' ? beforeMap : {};
  const after = afterMap && typeof afterMap === 'object' ? afterMap : {};
  return Object.keys(after).filter((k) => isActiveMarker(after[k]) && !isActiveMarker(before[k]));
}

/**
 * Trigger 1: Report Created (infos/{infoId})
 * Runs server-side quality & duplicate validation and initializes auditable
 * lifecycle statusHistory. Does NOT award +10 points immediately (prevents spam
 * farming — creator receives +10 only once report is confirmed by community/official).
 */
const onInfoCreated = onDocumentCreated('infos/{infoId}', async (event) => {
  const snap = event.data;
  if (!snap) return;
  const db = getFirestore();
  const infoId = event.params.infoId;
  const info = snap.data() || {};
  const nowIso = new Date().toISOString();

  // Check author's recent titles for duplicate-report spam
  const recentSnap = await db.collection('infos')
    .where('authorKey', '==', info.authorKey || '')
    .get();
  const otherTitles = [];
  recentSnap.forEach((doc) => {
    if (doc.id !== infoId) {
      const d = doc.data();
      if (d && d.title) otherTitles.push(d.title);
    }
  });

  const quality = validateReportQuality(info, otherTitles);
  const statusHistory = Array.isArray(info.statusHistory) && info.statusHistory.length > 0
    ? info.statusHistory
    : [{
      status: LIFECYCLE_STATUS.OPEN,
      actorKey: info.authorKey || '',
      note: quality.valid ? 'Report submitted and awaiting community confirmation.' : `Flagged by quality check: ${quality.reason}`,
      timestamp: nowIso,
    }];

  await snap.ref.set(
    {
      lifecycleStatus: info.lifecycleStatus || LIFECYCLE_STATUS.OPEN,
      resolutionType: info.resolutionType || RESOLUTION_TYPE.NONE,
      validationStatus: quality.valid ? 'PENDING_CONFIRMATION' : 'QUALITY_REJECTED',
      validationNote: quality.reason,
      replyCount: typeof info.replyCount === 'number' ? info.replyCount : 0,
      statusHistory,
      serverUpdatedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );
});

/**
 * Trigger 2: Report Updated (infos/{infoId})
 * Handles:
 *  - Peer report confirmation (`confirmedBy`) -> verifier +3, transitions OPEN -> CONFIRMED,
 *    and releases creator's +10 valid report reward idempotently!
 *  - Peer resolution confirmation (`resolutionConfirmedBy`) -> transitions to RESOLVED
 *    with COMMUNITY_CONFIRMED and releases creator's +10 resolution bonus idempotently!
 *  - Invalid flags (`invalidFlags`) -> when threshold met, transitions to INVALID and
 *    reverses creator's report & resolution rewards safely with `reversalRef`!
 *  - Author manual status update (`IN_PROGRESS` / self `RESOLVED`) -> recorded in statusHistory
 *    without granting unverified resolution bonus!
 */
const onInfoUpdated = onDocumentUpdated('infos/{infoId}', async (event) => {
  const beforeSnap = event.data && event.data.before;
  const afterSnap = event.data && event.data.after;
  if (!beforeSnap || !afterSnap) return;

  const db = getFirestore();
  const infoId = event.params.infoId;
  const before = beforeSnap.data() || {};
  const after = afterSnap.data() || {};
  const authorKey = after.authorKey || '';
  const authorUid = after.authorUid || '';
  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();

  const affectedUsers = new Set();
  const patch = {};
  const history = Array.isArray(after.statusHistory) ? [...after.statusHistory] : [];
  let historyChanged = false;

  // 1. Check new peer confirmations (`confirmedBy`)
  const addedConfirmers = newlyAddedKeys(before.confirmedBy, after.confirmedBy)
    .filter((k) => k && k !== authorKey);

  if (addedConfirmers.length > 0 && after.lifecycleStatus !== LIFECYCLE_STATUS.INVALID) {
    for (const actorKey of addedConfirmers) {
      // H3: Enforce BOTH the confirmer's daily cap AND reciprocal pair guard against the actual report author
      const guard = await checkReciprocalOrDailyCap(db, {
        actorKey,
        targetKey: actorKey,
        counterpartyKey: authorKey,
        contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
        dailyCap: THRESHOLDS.DAILY_CONFIRM_REWARD_CAP,
        excludeReportId: infoId,
        nowMs,
      });

      if (!guard.blocked) {
        const confirmTx = buildLedgerTx({
          txId: `tx_confirm_${infoId}_${actorKey}`,
          userKey: actorKey,
          actorKey,
          counterpartyKey: authorKey,
          reportId: infoId,
          contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
          points: REWARD_POINTS.VALID_CONFIRMATION,
          reason: `Confirmed local report: ${after.title || infoId}`,
          validationSource: 'peer_confirmation',
          nowMs,
        });
        await writeLedgerTxIdempotent(db, confirmTx);
        affectedUsers.add(actorKey);
      }
    }

    const totalConfirmations = countTrueKeys(after.confirmedBy);
    if (totalConfirmations >= THRESHOLDS.CONFIRMATION_TO_CONFIRM_REPORT) {
      const firstConfirmer = addedConfirmers[0];
      if (!after.verified) {
        patch.verified = true;
        patch.verifiedBy = after.verifiedBy || firstConfirmer;
        patch.verifiedAt = after.verifiedAt || nowMs;
      }
      if (!after.lifecycleStatus || after.lifecycleStatus === LIFECYCLE_STATUS.OPEN) {
        patch.lifecycleStatus = LIFECYCLE_STATUS.CONFIRMED;
        history.push({
          status: LIFECYCLE_STATUS.CONFIRMED,
          actorKey: firstConfirmer,
          note: 'Confirmed by community peer.',
          timestamp: nowIso,
        });
        historyChanged = true;
      }

      // Award creator +10 VALID_REPORT only if quality passed and not reciprocal farming
      const quality = after.validationStatus === 'QUALITY_REJECTED'
        ? { valid: false, reason: after.validationNote || 'Quality check failed' }
        : validateReportQuality(after, []);

      if (quality.valid && authorKey) {
        const pairGuard = await checkReciprocalOrDailyCap(db, {
          actorKey: firstConfirmer,
          targetKey: authorKey,
          counterpartyKey: firstConfirmer,
          contributionType: CONTRIBUTION_TYPES.VALID_REPORT,
          excludeReportId: infoId,
          nowMs,
        });
        if (!pairGuard.blocked) {
          const creatorTx = buildLedgerTx({
            txId: `tx_report_valid_${infoId}`,
            userId: authorUid,
            userKey: authorKey,
            userName: after.author || '',
            actorKey: firstConfirmer,
            counterpartyKey: firstConfirmer,
            reportId: infoId,
            contributionType: CONTRIBUTION_TYPES.VALID_REPORT,
            points: REWARD_POINTS.VALID_REPORT,
            reason: `Validated & community-confirmed report: ${after.title || infoId}`,
            validationSource: 'community_confirmed',
            nowMs,
          });
          await writeLedgerTxIdempotent(db, creatorTx);
          affectedUsers.add(authorKey);
        }
      }
    }
  }

  // 2. Check peer resolution confirmations (`resolutionConfirmedBy`)
  const addedResolvers = newlyAddedKeys(before.resolutionConfirmedBy, after.resolutionConfirmedBy)
    .filter((k) => k && k !== authorKey);

  if (addedResolvers.length > 0 && after.lifecycleStatus !== LIFECYCLE_STATUS.INVALID) {
    const resCount = countTrueKeys(after.resolutionConfirmedBy);
    if (resCount >= THRESHOLDS.RESOLUTION_CONFIRM_THRESHOLD) {
      const resolverKey = addedResolvers[0];
      if (after.lifecycleStatus !== LIFECYCLE_STATUS.RESOLVED) {
        patch.lifecycleStatus = LIFECYCLE_STATUS.RESOLVED;
      }
      if (after.resolutionType !== RESOLUTION_TYPE.OFFICIAL_VERIFIED) {
        patch.resolutionType = RESOLUTION_TYPE.COMMUNITY_CONFIRMED;
      }
      history.push({
        status: LIFECYCLE_STATUS.RESOLVED,
        actorKey: resolverKey,
        note: 'Resolution confirmed by community peer.',
        timestamp: nowIso,
      });
      historyChanged = true;

      // Award creator +10 resolution bonus idempotently
      if (authorKey) {
        const resGuard = await checkReciprocalOrDailyCap(db, {
          actorKey: resolverKey,
          targetKey: authorKey,
          contributionType: CONTRIBUTION_TYPES.RESOLUTION_BONUS,
          nowMs,
        });
        if (!resGuard.blocked) {
          const resTx = buildLedgerTx({
            txId: `tx_resolve_${infoId}`,
            userId: authorUid,
            userKey: authorKey,
            userName: after.author || '',
            actorKey: resolverKey,
            reportId: infoId,
            contributionType: CONTRIBUTION_TYPES.RESOLUTION_BONUS,
            points: REWARD_POINTS.RESOLUTION_BONUS,
            reason: `Community-confirmed resolution: ${after.title || infoId}`,
            validationSource: 'community_confirmed_resolution',
            nowMs,
          });
          await writeLedgerTxIdempotent(db, resTx);
          affectedUsers.add(authorKey);
        }
      }
    }
  }

  // 3. Check official verified resolution transition (set by admin/moderator SDK)
  if (
    before.resolutionType !== RESOLUTION_TYPE.OFFICIAL_VERIFIED
    && after.resolutionType === RESOLUTION_TYPE.OFFICIAL_VERIFIED
    && after.lifecycleStatus === LIFECYCLE_STATUS.RESOLVED
    && authorKey
  ) {
    const officialTx = buildLedgerTx({
      txId: `tx_resolve_${infoId}`,
      userId: authorUid,
      userKey: authorKey,
      actorKey: 'official_moderator',
      reportId: infoId,
      contributionType: CONTRIBUTION_TYPES.RESOLUTION_BONUS,
      points: REWARD_POINTS.RESOLUTION_BONUS,
      reason: `Officially verified resolution: ${after.title || infoId}`,
      validationSource: 'official_verified_resolution',
      nowMs,
    });
    await writeLedgerTxIdempotent(db, officialTx);
    affectedUsers.add(authorKey);
  }

  // 4. Track author manual status changes (IN_PROGRESS / self-marked RESOLVED without bonus)
  if (
    before.lifecycleStatus !== after.lifecycleStatus
    && addedConfirmers.length === 0
    && addedResolvers.length === 0
    && (after.lifecycleStatus === LIFECYCLE_STATUS.IN_PROGRESS || after.lifecycleStatus === LIFECYCLE_STATUS.RESOLVED)
    && after.resolutionType !== RESOLUTION_TYPE.OFFICIAL_VERIFIED
  ) {
    history.push({
      status: after.lifecycleStatus,
      actorKey: authorKey,
      note: after.lifecycleStatus === LIFECYCLE_STATUS.RESOLVED
        ? 'Marked resolved by reporter (awaiting peer or official confirmation for bonus).'
        : 'Marked in progress by reporter.',
      timestamp: nowIso,
    });
    historyChanged = true;
  }

  // 5. Check invalid flags (`invalidFlags`) -> transition to INVALID & reverse report rewards
  const addedFlags = newlyAddedKeys(before.invalidFlags, after.invalidFlags)
    .filter((k) => k && k !== authorKey);
  if (addedFlags.length > 0) {
    const flagCount = countTrueKeys(after.invalidFlags);
    if (flagCount >= THRESHOLDS.INVALID_FLAG_THRESHOLD && after.lifecycleStatus !== LIFECYCLE_STATUS.INVALID) {
      patch.lifecycleStatus = LIFECYCLE_STATUS.INVALID;
      patch.verified = false;
      history.push({
        status: LIFECYCLE_STATUS.INVALID,
        actorKey: addedFlags[0],
        note: `Flagged invalid by ${flagCount} community members. Report rewards reversed.`,
        timestamp: nowIso,
      });
      historyChanged = true;

      const revReport = await writeReversalTxIdempotent(db, {
        originalTxId: `tx_report_valid_${infoId}`,
        reversalTxId: `tx_rev_invalid_report_${infoId}`,
        reason: `Report marked invalid by community: ${after.title || infoId}`,
        validationSource: 'invalid_flag_reversal',
        nowMs,
      });
      if (revReport.created && revReport.userKey) affectedUsers.add(revReport.userKey);

      const revResolve = await writeReversalTxIdempotent(db, {
        originalTxId: `tx_resolve_${infoId}`,
        reversalTxId: `tx_rev_invalid_resolve_${infoId}`,
        reason: `Resolution bonus reversed (report marked invalid): ${after.title || infoId}`,
        validationSource: 'invalid_flag_reversal',
        nowMs,
      });
      if (revResolve.created && revResolve.userKey) affectedUsers.add(revResolve.userKey);

      if (authorKey) affectedUsers.add(authorKey);
    }
  }

  if (historyChanged) {
    patch.statusHistory = history;
  }

  if (Object.keys(patch).length > 0) {
    patch.serverUpdatedAt = FieldValue.serverTimestamp();
    await afterSnap.ref.set(patch, { merge: true });
  }

  for (const uk of affectedUsers) {
    await recomputeUserStatsAndAchievements(db, uk, nowMs);
  }
});

/**
 * M3: Deletes all documents in `infos/{infoId}/replies` in safe chunks (<= 450 docs per batch)
 * and logs failures instead of silently swallowing them.
 */
async function deleteRepliesInChunks(
  db,
  infoId,
  { batchLimit = DELETE_BATCH_LIMIT, loggerObj = logger, parentCollection = 'infos' } = {}
) {
  let deletedCount = 0;
  let batches = 0;
  try {
    const repliesCol = db.collection(parentCollection).doc(infoId).collection('replies');
    while (true) {
      const chunkSnap = await repliesCol.limit(batchLimit).get();
      if (chunkSnap.empty) break;
      const batch = db.batch();
      chunkSnap.forEach((doc) => batch.delete(doc.ref));
      await batch.commit();
      deletedCount += chunkSnap.size;
      batches += 1;
      if (chunkSnap.size < batchLimit) break;
    }
    return { deletedCount, batches, error: null };
  } catch (err) {
    const msg = err && err.message ? err.message : String(err);
    loggerObj.error('onInfoDeleted: failed to clean up replies subcollection', {
      infoId,
      deletedCount,
      batches,
      error: msg,
    });
    return { deletedCount, batches, error: msg };
  }
}

/**
 * M3: Deletes orphaned Storage attachments under `updates/{authorUid}/{infoId}/`
 * using the verified production bucket (`infochain-d7ec7.firebasestorage.app`)
 * and logs failures without aborting userStats recomputation.
 */
async function cleanupDeletedInfoMedia(infoId, authorUid, { storageGetter = getStorage, loggerObj = logger } = {}) {
  if (!authorUid) return { cleaned: false, error: null };
  try {
    const isEmulator = Boolean(process.env.FIREBASE_STORAGE_EMULATOR_HOST || process.env.FUNCTIONS_EMULATOR);
    const bucketName = process.env.STORAGE_BUCKET || (isEmulator ? undefined : PRODUCTION_STORAGE_BUCKET);
    const bucket = bucketName ? storageGetter().bucket(bucketName) : storageGetter().bucket();
    await bucket.deleteFiles({ prefix: `updates/${authorUid}/${infoId}/` });
    return { cleaned: true, bucketName: bucketName || 'default', error: null };
  } catch (err) {
    const msg = err && err.message ? err.message : String(err);
    loggerObj.error('onInfoDeleted: failed to clean up Storage attachments', {
      infoId,
      authorUid,
      error: msg,
    });
    return { cleaned: false, error: msg };
  }
}

/**
 * Trigger 3: Report Deleted (infos/{infoId})
 * Prevents create/delete point farming by reversing report rewards when deleted
 * within the farming window, and cleans up subcollection replies & Storage files.
 */
const onInfoDeleted = onDocumentDeleted('infos/{infoId}', async (event) => {
  const snap = event.data;
  if (!snap) return;

  const db = getFirestore();
  const infoId = event.params.infoId;
  const info = snap.data() || {};
  const authorKey = info.authorKey || '';
  const authorUid = info.authorUid || '';
  const nowMs = Date.now();

  const createdMs = typeof info.created === 'number'
    ? info.created
    : (Date.parse(info.created || '') || 0);
  const ageMs = createdMs > 0 ? nowMs - createdMs : 0;

  // Anti create/delete farming reversal
  if (ageMs <= THRESHOLDS.DELETE_FARMING_WINDOW_MS) {
    await writeReversalTxIdempotent(db, {
      originalTxId: `tx_report_valid_${infoId}`,
      reversalTxId: `tx_rev_delete_report_${infoId}`,
      reason: `Report deleted within anti-farming window: ${info.title || infoId}`,
      validationSource: 'delete_farming_reversal',
      nowMs,
    });
    await writeReversalTxIdempotent(db, {
      originalTxId: `tx_resolve_${infoId}`,
      reversalTxId: `tx_rev_delete_resolve_${infoId}`,
      reason: `Resolution bonus reversed after report deletion: ${info.title || infoId}`,
      validationSource: 'delete_farming_reversal',
      nowMs,
    });
  }

  await deleteRepliesInChunks(db, infoId);
  await cleanupDeletedInfoMedia(infoId, authorUid);

  if (authorKey) {
    await recomputeUserStatsAndAchievements(db, authorKey, nowMs);
  }
});

module.exports = {
  PRODUCTION_STORAGE_BUCKET,
  DELETE_BATCH_LIMIT,
  deleteRepliesInChunks,
  cleanupDeletedInfoMedia,
  onInfoCreated,
  onInfoUpdated,
  onInfoDeleted,
};
