'use strict';

const { FieldValue } = require('firebase-admin/firestore');
const {
  CONTRIBUTION_TYPES,
  THRESHOLDS,
} = require('../config/rewards');
const {
  buildLedgerTx,
  computeUserMetrics,
  isReciprocalFarming,
} = require('./rewardEngine');

async function writeLedgerTxIdempotent(db, tx) {
  if (!tx || !tx.txId || !tx.userKey) {
    return { created: false };
  }
  const ref = db.collection('ledger').doc(tx.txId);
  return db.runTransaction(async (t) => {
    const snap = await t.get(ref);
    if (snap.exists) {
      return { created: false, tx: snap.data() };
    }
    t.set(ref, {
      ...tx,
      serverCreatedAt: FieldValue.serverTimestamp(),
    });
    return { created: true, tx };
  });
}

async function writeReversalTxIdempotent(db, {
  originalTxId,
  reversalTxId,
  reason,
  validationSource = 'server_reversal',
  nowMs = Date.now(),
}) {
  const origRef = db.collection('ledger').doc(originalTxId);
  const revRef = db.collection('ledger').doc(reversalTxId);
  return db.runTransaction(async (t) => {
    const [origSnap, revSnap] = await Promise.all([t.get(origRef), t.get(revRef)]);
    if (!origSnap.exists || revSnap.exists) {
      return { created: false };
    }
    const orig = origSnap.data() || {};
    const origPts = Number(orig.points) || 0;
    if (origPts <= 0) {
      return { created: false };
    }
    const revTx = buildLedgerTx({
      txId: reversalTxId,
      userId: orig.userId || '',
      userKey: orig.userKey,
      actorKey: 'system',
      reportId: orig.reportId || orig.infoId || '',
      replyId: orig.replyId || '',
      contributionType: CONTRIBUTION_TYPES.REVERSAL,
      points: -origPts,
      reason: reason || `Reversal of ${orig.contributionType || orig.type || 'reward'}`,
      validationSource,
      reversalRef: originalTxId,
      nowMs,
    });
    t.set(revRef, {
      ...revTx,
      serverCreatedAt: FieldValue.serverTimestamp(),
    });
    return { created: true, tx: revTx, userKey: orig.userKey };
  });
}

async function checkReciprocalOrDailyCap(db, {
  actorKey,
  targetKey,
  counterpartyKey = '',
  contributionType,
  dailyCap = null,
  excludeReportId = '',
  nowMs = Date.now(),
}) {
  const cutoff = nowMs - THRESHOLDS.RECIPROCAL_WINDOW_MS;
  const snap = await db.collection('ledger')
    .where('userKey', '==', targetKey)
    .get();

  const targetRecent = [];
  let dailyTypeCount = 0;
  snap.forEach((doc) => {
    const data = doc.data();
    const ts = typeof data.timestamp === 'number' ? data.timestamp : Date.parse(data.created || '');
    if (!Number.isNaN(ts) && ts >= cutoff) {
      targetRecent.push({ id: doc.id, ...data });
      const t = data.contributionType || data.type;
      if (t === contributionType && (Number(data.points) || 0) > 0) {
        dailyTypeCount += 1;
      }
    }
  });

  if (dailyCap != null && dailyTypeCount >= dailyCap) {
    return { blocked: true, reason: 'Daily reward cap reached for this contribution type.' };
  }

  // H3: Always resolve the distinct peer counterparty (either actorKey or explicit counterpartyKey)
  // so confirmation rewards (where actorKey === targetKey) still enforce reciprocal farming checks.
  const peerKey = counterpartyKey && counterpartyKey !== targetKey
    ? counterpartyKey
    : (actorKey && actorKey !== targetKey ? actorKey : '');

  if (peerKey) {
    const peerSnap = await db.collection('ledger')
      .where('userKey', '==', peerKey)
      .get();
    const combined = [...targetRecent];
    peerSnap.forEach((doc) => {
      const data = doc.data();
      const ts = typeof data.timestamp === 'number' ? data.timestamp : Date.parse(data.created || '');
      if (!Number.isNaN(ts) && ts >= cutoff) {
        combined.push({ id: doc.id, ...data });
      }
    });
    const pairActor = actorKey || targetKey;
    const pairTarget = pairActor === targetKey ? peerKey : targetKey;
    if (isReciprocalFarming(pairActor, pairTarget, combined, nowMs, { excludeReportId })) {
      return { blocked: true, reason: 'Reciprocal reward farming guard triggered.' };
    }
  }

  return { blocked: false, reason: '' };
}

async function recomputeUserStatsAndAchievements(db, userKey, nowMs = Date.now()) {
  if (!userKey) return null;

  const [ledgerSnap, infosSnap, achSnap] = await Promise.all([
    db.collection('ledger').where('userKey', '==', userKey).get(),
    db.collection('infos').where('authorKey', '==', userKey).get(),
    db.collection('achievements').doc(userKey).get(),
  ]);

  const ledgerEntries = [];
  ledgerSnap.forEach((d) => ledgerEntries.push({ id: d.id, ...d.data() }));

  const userInfos = [];
  infosSnap.forEach((d) => userInfos.push({ id: d.id, ...d.data() }));

  const metrics = computeUserMetrics(userKey, ledgerEntries, userInfos, nowMs);

  // Persist server-owned userStats/{userKey}
  const { unlockedAchievements, ...statsDoc } = metrics;
  await db.collection('userStats').doc(userKey).set(
    {
      ...statsDoc,
      updatedAt: new Date(nowMs).toISOString(),
      serverUpdatedAt: FieldValue.serverTimestamp(),
    },
    { merge: true }
  );

  // Persist server-evaluated achievements/{userKey}, preserving existing unlock timestamps
  const existingAch = achSnap.exists ? achSnap.data() || {} : {};
  const nextAch = { ...existingAch };
  let achChanged = false;

  for (const [achId, isUnlocked] of Object.entries(unlockedAchievements)) {
    if (isUnlocked && !existingAch[achId]) {
      nextAch[achId] = {
        unlockedAt: new Date(nowMs).toISOString(),
        notified: false,
      };
      achChanged = true;
    }
  }

  if (achChanged || !achSnap.exists) {
    await db.collection('achievements').doc(userKey).set(nextAch, { merge: true });
  }

  return metrics;
}

module.exports = {
  writeLedgerTxIdempotent,
  writeReversalTxIdempotent,
  checkReciprocalOrDailyCap,
  recomputeUserStatsAndAchievements,
};
