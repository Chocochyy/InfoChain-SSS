'use strict';

const { onDocumentWritten } = require('firebase-functions/v2/firestore');
const { getFirestore, FieldValue } = require('firebase-admin/firestore');
const {
  REWARD_POINTS,
  THRESHOLDS,
  CONTRIBUTION_TYPES,
  LIFECYCLE_STATUS,
} = require('../config/rewards');
const {
  validateCommentQuality,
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

function countEligibleHelpful(helpfulBy, authorKey) {
  if (!helpfulBy || typeof helpfulBy !== 'object') return [];
  return Object.keys(helpfulBy).filter((k) => k && k !== authorKey && isActiveMarker(helpfulBy[k]));
}

/**
 * Trigger: Replies Subcollection (`infos/{infoId}/replies/{replyId}`)
 * Handles:
 *  - Syncing `infos/{infoId}.replyCount`
 *  - Comment quality validation & +3 VALID_COMMENT award (anti-spam, anti-duplicate, daily cap)
 *  - Threshold-based +5 HELPFUL_COMMENT_BONUS (or +5 VERIFIED_PROGRESS_UPDATE for progress replies)
 *  - Safe reversal if helpful marks drop below threshold or reply is deleted within farming window
 *  - Updating server-owned `userStats` and `achievements`
 */
const onReplyWritten = onDocumentWritten('infos/{infoId}/replies/{replyId}', async (event) => {
  const db = getFirestore();
  const infoId = event.params.infoId;
  const replyId = event.params.replyId;
  const beforeSnap = event.data && event.data.before;
  const afterSnap = event.data && event.data.after;
  const before = beforeSnap && beforeSnap.exists ? beforeSnap.data() : null;
  const after = afterSnap && afterSnap.exists ? afterSnap.data() : null;
  const nowMs = Date.now();

  const infoRef = db.collection('infos').doc(infoId);
  const infoSnap = await infoRef.get();
  const info = infoSnap.exists ? infoSnap.data() || {} : null;

  // 1. Keep parent `replyCount` synchronized whenever created or deleted (aggregation count)
  if (infoSnap.exists && ((!before && after) || (before && !after))) {
    const countSnap = await infoRef.collection('replies').count().get();
    await infoRef.set(
      {
        replyCount: countSnap.data().count,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  }

  // Case A: Reply deleted -> reverse recent comment reward (anti create/delete farming)
  if (before && !after) {
    const authorKey = before.authorKey || '';
    const createdMs = typeof before.created === 'number'
      ? before.created
      : (Date.parse(before.created || '') || 0);
    const ageMs = createdMs > 0 ? nowMs - createdMs : 0;
    if (ageMs <= THRESHOLDS.DELETE_FARMING_WINDOW_MS) {
      // L3: Base comment reward is keyed per (infoId, authorKey) to prevent concurrent double-awarding.
      // Only reverse it if this deleted reply was the rewarded one (or fallback to legacy per-reply txId).
      if (before.commentRewarded && authorKey) {
        const revByAuthor = await writeReversalTxIdempotent(db, {
          originalTxId: `tx_comment_${infoId}_${authorKey}`,
          reversalTxId: `tx_rev_comment_del_${infoId}_${replyId}`,
          reason: 'Comment deleted within anti-farming window.',
          validationSource: 'delete_farming_reversal',
          nowMs,
        });
        if (!revByAuthor.created) {
          await writeReversalTxIdempotent(db, {
            originalTxId: `tx_comment_${infoId}_${replyId}`,
            reversalTxId: `tx_rev_comment_del_${infoId}_${replyId}`,
            reason: 'Comment deleted within anti-farming window.',
            validationSource: 'delete_farming_reversal',
            nowMs,
          });
        }
      } else {
        await writeReversalTxIdempotent(db, {
          originalTxId: `tx_comment_${infoId}_${replyId}`,
          reversalTxId: `tx_rev_comment_del_${infoId}_${replyId}`,
          reason: 'Comment deleted within anti-farming window.',
          validationSource: 'delete_farming_reversal',
          nowMs,
        });
      }

      // H2: Reverse the active helpful/progress bonus cycle if currently awarded
      // (with fallback to legacy unsuffixed txId for pre-cycle documents).
      if (before.helpfulAwarded) {
        const curCycle = Number(before.helpfulRewardCycle) || 0;
        const suffix = curCycle > 0 ? `_c${curCycle}` : '';
        const revHelpful = await writeReversalTxIdempotent(db, {
          originalTxId: `tx_comment_helpful_${infoId}_${replyId}${suffix}`,
          reversalTxId: `tx_rev_helpful_del_${infoId}_${replyId}${suffix}`,
          reason: 'Helpful bonus reversed after comment deletion.',
          validationSource: 'delete_farming_reversal',
          nowMs,
        });
        if (curCycle > 0 && !revHelpful.created) {
          await writeReversalTxIdempotent(db, {
            originalTxId: `tx_comment_helpful_${infoId}_${replyId}`,
            reversalTxId: `tx_rev_helpful_del_${infoId}_${replyId}`,
            reason: 'Legacy helpful bonus reversed after comment deletion.',
            validationSource: 'delete_farming_reversal',
            nowMs,
          });
        }
        const revProgress = await writeReversalTxIdempotent(db, {
          originalTxId: `tx_progress_${infoId}_${replyId}${suffix}`,
          reversalTxId: `tx_rev_progress_del_${infoId}_${replyId}${suffix}`,
          reason: 'Progress update bonus reversed after deletion.',
          validationSource: 'delete_farming_reversal',
          nowMs,
        });
        if (curCycle > 0 && !revProgress.created) {
          await writeReversalTxIdempotent(db, {
            originalTxId: `tx_progress_${infoId}_${replyId}`,
            reversalTxId: `tx_rev_progress_del_${infoId}_${replyId}`,
            reason: 'Legacy progress update bonus reversed after deletion.',
            validationSource: 'delete_farming_reversal',
            nowMs,
          });
        }
      }
    }
    if (authorKey) {
      await recomputeUserStatsAndAchievements(db, authorKey, nowMs);
    }
    return;
  }

  if (!after) return;

  const authorKey = after.authorKey || '';
  const authorUid = after.authorUid || '';
  const isReportInvalid = info && info.lifecycleStatus === LIFECYCLE_STATUS.INVALID;

  // Case B: New Reply Created -> validate quality & award +3 VALID_COMMENT
  // Skip migrated legacy embedded replies (`migratedFromEmbedded === true`) so running
  // the migration script never double-awards historical replies.
  if (!before && after && !after.migratedFromEmbedded && !isReportInvalid && authorKey) {
    // Check existing replies by same author on this report to block duplicates & limit to 1 base comment reward per post
    const existingSnap = await infoRef.collection('replies')
      .where('authorKey', '==', authorKey)
      .get();

    const otherTexts = [];
    let alreadyRewardedOnReport = false;
    existingSnap.forEach((doc) => {
      if (doc.id !== replyId) {
        const d = doc.data() || {};
        if (d.text) otherTexts.push(d.text);
        if (d.commentRewarded === true) alreadyRewardedOnReport = true;
      }
    });

    const quality = validateCommentQuality(after.text, otherTexts);
    const isSelfComment = info && info.authorKey === authorKey;
    // Authors cannot farm +3 by commenting on their own reports unless it's a verified progress update later confirmed by a peer
    let rewardAwarded = false;
    let validationNote = quality.reason;

    if (quality.valid && !isSelfComment && !alreadyRewardedOnReport) {
      const capGuard = await checkReciprocalOrDailyCap(db, {
        actorKey: authorKey,
        targetKey: authorKey,
        contributionType: CONTRIBUTION_TYPES.VALID_COMMENT,
        dailyCap: THRESHOLDS.DAILY_COMMENT_REWARD_CAP,
        nowMs,
      });

      if (!capGuard.blocked) {
        // L3: Deterministic per-(infoId, authorKey) transaction ID prevents concurrent
        // replies from the same user on the same report from racing to double-award +3.
        const tx = buildLedgerTx({
          txId: `tx_comment_${infoId}_${authorKey}`,
          userId: authorUid,
          userKey: authorKey,
          userName: after.author || '',
          actorKey: authorKey,
          reportId: infoId,
          replyId,
          contributionType: CONTRIBUTION_TYPES.VALID_COMMENT,
          points: REWARD_POINTS.VALID_COMMENT,
          reason: `Informative community comment on ${(info && info.title) || infoId}`,
          validationSource: 'comment_quality_validator',
          nowMs,
        });
        const res = await writeLedgerTxIdempotent(db, tx);
        rewardAwarded = res.created;
        if (!res.created) {
          validationNote = 'Additional reply recorded (base comment points awarded once per report).';
        }
      } else {
        validationNote = capGuard.reason;
      }
    } else if (isSelfComment && after.isProgressUpdate) {
      validationNote = 'Progress update submitted; +5 bonus unlocks once confirmed helpful by a peer.';
    } else if (isSelfComment) {
      validationNote = 'Self-reply recorded (no self-comment points awarded).';
    } else if (alreadyRewardedOnReport) {
      validationNote = 'Additional reply recorded (base comment points awarded once per report).';
    }

    await afterSnap.ref.set(
      {
        commentValid: quality.valid,
        commentRewarded: rewardAwarded,
        validationNote,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  }

  // Case C: Helpful Marks Updated -> evaluate cycle-safe threshold-based +5 bonus (or reversal)
  const beforeHelpful = countEligibleHelpful(before && before.helpfulBy, authorKey);
  const afterHelpful = countEligibleHelpful(after.helpfulBy, authorKey);
  const helpfulChanged = beforeHelpful.length !== afterHelpful.length
    || afterHelpful.some((k) => !beforeHelpful.includes(k));

  if (helpfulChanged && !isReportInvalid && authorKey) {
    const isProgress = after.isProgressUpdate === true;
    const curCycle = Number(after.helpfulRewardCycle) || 0;

    if (afterHelpful.length >= THRESHOLDS.HELPFUL_COMMENT_THRESHOLD && !after.helpfulAwarded) {
      const latestPeer = afterHelpful.find((k) => !beforeHelpful.includes(k)) || afterHelpful[0];
      const pairGuard = await checkReciprocalOrDailyCap(db, {
        actorKey: latestPeer,
        targetKey: authorKey,
        counterpartyKey: latestPeer,
        contributionType: isProgress
          ? CONTRIBUTION_TYPES.VERIFIED_PROGRESS_UPDATE
          : CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
        nowMs,
      });

      if (!pairGuard.blocked) {
        // H2: Deterministic cycle-safe txId ensures Helpful -> Unmark -> Helpful-again
        // keeps ledger balance and helpfulAwarded state 100% consistent across cycles.
        const nextCycle = curCycle + 1;
        const bonusTxId = isProgress
          ? `tx_progress_${infoId}_${replyId}_c${nextCycle}`
          : `tx_comment_helpful_${infoId}_${replyId}_c${nextCycle}`;

        const tx = buildLedgerTx({
          txId: bonusTxId,
          userId: authorUid,
          userKey: authorKey,
          userName: after.author || '',
          actorKey: latestPeer,
          counterpartyKey: latestPeer,
          reportId: infoId,
          replyId,
          contributionType: isProgress
            ? CONTRIBUTION_TYPES.VERIFIED_PROGRESS_UPDATE
            : CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
          points: isProgress
            ? REWARD_POINTS.VERIFIED_PROGRESS_UPDATE
            : REWARD_POINTS.HELPFUL_COMMENT_BONUS,
          reason: isProgress
            ? `Verified progress update on ${(info && info.title) || infoId}`
            : `Helpful comment bonus on ${(info && info.title) || infoId}`,
          validationSource: 'peer_helpful_threshold',
          nowMs,
        });
        const res = await writeLedgerTxIdempotent(db, tx);
        if (res.created) {
          await afterSnap.ref.set(
            {
              helpfulAwarded: true,
              helpfulRewardCycle: nextCycle,
              serverUpdatedAt: FieldValue.serverTimestamp(),
            },
            { merge: true }
          );
        }
      }
    } else if (afterHelpful.length < THRESHOLDS.HELPFUL_COMMENT_THRESHOLD && after.helpfulAwarded) {
      const suffix = curCycle > 0 ? `_c${curCycle}` : '';
      const bonusTxId = isProgress
        ? `tx_progress_${infoId}_${replyId}${suffix}`
        : `tx_comment_helpful_${infoId}_${replyId}${suffix}`;
      const revTxId = isProgress
        ? `tx_rev_progress_unhelpful_${infoId}_${replyId}${suffix}`
        : `tx_rev_helpful_unmarked_${infoId}_${replyId}${suffix}`;

      const revRes = await writeReversalTxIdempotent(db, {
        originalTxId: bonusTxId,
        reversalTxId: revTxId,
        reason: 'Helpful marks fell below threshold; bonus reversed.',
        validationSource: 'helpful_unmark_reversal',
        nowMs,
      });

      // H2: Fallback for legacy unsuffixed rewards if a pre-cycle document had curCycle > 0
      if (curCycle > 0 && !revRes.created) {
        const legacyBonusTxId = isProgress
          ? `tx_progress_${infoId}_${replyId}`
          : `tx_comment_helpful_${infoId}_${replyId}`;
        const legacyRevTxId = isProgress
          ? `tx_rev_progress_unhelpful_${infoId}_${replyId}`
          : `tx_rev_helpful_unmarked_${infoId}_${replyId}`;
        await writeReversalTxIdempotent(db, {
          originalTxId: legacyBonusTxId,
          reversalTxId: legacyRevTxId,
          reason: 'Legacy helpful marks fell below threshold; bonus reversed.',
          validationSource: 'helpful_unmark_reversal',
          nowMs,
        });
      }

      await afterSnap.ref.set(
        {
          helpfulAwarded: false,
          serverUpdatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
    }
  }

  if (authorKey) {
    await recomputeUserStatsAndAchievements(db, authorKey, nowMs);
  }
});

module.exports = {
  onReplyWritten,
};
