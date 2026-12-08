'use strict';

const {
  REWARD_POINTS,
  THRESHOLDS,
  LEVELS,
  TRUST_CONFIG,
  ACHIEVEMENTS,
  CONTRIBUTION_TYPES,
  LIFECYCLE_STATUS,
} = require('../config/rewards');

function toUserKey(email) {
  if (!email || typeof email !== 'string') return '';
  return 'u_' + email.trim().toLowerCase().replace(/[^a-z0-9]/g, '_');
}

function normalizeText(text) {
  if (!text || typeof text !== 'string') return '';
  return text.trim().replace(/\s+/g, ' ');
}

function isSpamText(raw) {
  const text = normalizeText(raw);
  if (!text) return true;
  // Repeated single character runs like "aaaaaaaaaa" or "!!!!!!"
  if (/(.)\1{5,}/i.test(text)) return true;
  // Less than 3 distinct alphanumeric characters
  const alphaNum = text.toLowerCase().replace(/[^a-z0-9]/g, '');
  if (alphaNum.length < 4) return true;
  const distinctChars = new Set(alphaNum.split(''));
  if (distinctChars.size < 3) return true;
  // Repeated same short word ("test test test test")
  const words = text.toLowerCase().split(/\s+/).filter(Boolean);
  if (words.length >= 3 && new Set(words).size === 1) return true;
  return false;
}

function validateReportQuality(info, recentAuthorTitles = []) {
  if (!info || typeof info !== 'object') {
    return { valid: false, reason: 'Missing report payload' };
  }
  const title = normalizeText(info.title);
  const desc = normalizeText(info.description || info.desc);
  const location = normalizeText(info.location);

  if (title.length < THRESHOLDS.MIN_REPORT_TITLE_LEN) {
    return { valid: false, reason: 'Report title is too short to qualify.' };
  }
  if (desc.length < THRESHOLDS.MIN_REPORT_DESC_LEN) {
    return { valid: false, reason: 'Report description needs more detail to qualify.' };
  }
  if (location.length < 2) {
    return { valid: false, reason: 'Report location is required.' };
  }
  if (isSpamText(title) || isSpamText(desc)) {
    return { valid: false, reason: 'Report appears to be spam or repetitive gibberish.' };
  }
  const normalizedTitleLower = title.toLowerCase();
  if (recentAuthorTitles.some((t) => normalizeText(t).toLowerCase() === normalizedTitleLower)) {
    return { valid: false, reason: 'Duplicate report title detected.' };
  }
  return { valid: true, reason: 'Passed report quality validation.' };
}

function validateCommentQuality(text, existingAuthorReplies = []) {
  const clean = normalizeText(text);
  if (clean.length < THRESHOLDS.MIN_COMMENT_LEN) {
    return { valid: false, reason: `Comment must be at least ${THRESHOLDS.MIN_COMMENT_LEN} characters.` };
  }
  const words = clean.split(/\s+/).filter((w) => w.replace(/[^a-zA-Z0-9]/g, '').length >= 2);
  if (words.length < THRESHOLDS.MIN_COMMENT_WORDS) {
    return { valid: false, reason: `Comment must contain at least ${THRESHOLDS.MIN_COMMENT_WORDS} meaningful words.` };
  }
  if (isSpamText(clean)) {
    return { valid: false, reason: 'Comment flagged as low-effort or repetitive spam.' };
  }
  const lower = clean.toLowerCase();
  if (existingAuthorReplies.some((r) => normalizeText(r).toLowerCase() === lower)) {
    return { valid: false, reason: 'Duplicate comment text already posted on this report.' };
  }
  return { valid: true, reason: 'Passed comment quality validation.' };
}

function buildLedgerTx({
  txId,
  userId = '',
  userKey,
  userName = '',
  actorKey = '',
  counterpartyKey = '',
  reportId = '',
  replyId = '',
  contributionType,
  points,
  reason = '',
  validationSource = 'server_trigger',
  reversalRef = '',
  nowMs = Date.now(),
}) {
  const iso = new Date(nowMs).toISOString();
  return {
    id: txId,
    txId,
    userId,
    userKey,
    userName,
    actorKey,
    counterpartyKey,
    type: contributionType,
    contributionType,
    targetType: replyId ? 'reply' : 'info',
    targetId: reportId,
    infoId: reportId,
    reportId,
    replyId,
    points,
    reason,
    validationSource,
    reversalRef,
    legacy: false,
    createdAt: nowMs,
    timestamp: nowMs,
    created: iso,
  };
}

function getLevelForPoints(points) {
  const safe = Math.max(0, Number(points) || 0);
  let current = LEVELS[0];
  let next = LEVELS[1] || null;
  for (let i = 0; i < LEVELS.length; i++) {
    if (safe >= LEVELS[i].minPoints) {
      current = LEVELS[i];
      next = LEVELS[i + 1] || null;
    }
  }
  const progressPct = next
    ? Math.min(100, Math.round(((safe - current.minPoints) / Math.max(1, next.minPoints - current.minPoints)) * 100))
    : 100;
  return {
    id: current.id,
    name: current.name,
    minPoints: current.minPoints,
    nextName: next ? next.name : null,
    nextMinPoints: next ? next.minPoints : current.minPoints,
    pointsToNext: next ? Math.max(0, next.minPoints - safe) : 0,
    progressPct,
  };
}

function getTrustTier(score) {
  const clamped = Math.max(TRUST_CONFIG.MIN_SCORE, Math.min(TRUST_CONFIG.MAX_SCORE, Math.round(score)));
  for (const tier of TRUST_CONFIG.TIERS) {
    if (clamped >= tier.min) return tier.label;
  }
  return 'Needs Review';
}

function computeTrustReputation({
  confirmedReportsCount = 0,
  resolvedReportsCount = 0,
  validConfirmationsCount = 0,
  helpfulCommentsReceived = 0,
  verifiedProgressCount = 0,
  invalidReportsCount = 0,
  reversalsCount = 0,
}) {
  const raw =
    TRUST_CONFIG.BASE_SCORE
    + confirmedReportsCount * TRUST_CONFIG.WEIGHT_CONFIRMED_REPORT
    + resolvedReportsCount * TRUST_CONFIG.WEIGHT_RESOLVED_REPORT
    + validConfirmationsCount * TRUST_CONFIG.WEIGHT_VALID_CONFIRMATION
    + helpfulCommentsReceived * TRUST_CONFIG.WEIGHT_HELPFUL_COMMENT
    + verifiedProgressCount * TRUST_CONFIG.WEIGHT_VERIFIED_PROGRESS
    + invalidReportsCount * TRUST_CONFIG.PENALTY_INVALID_REPORT
    + reversalsCount * TRUST_CONFIG.PENALTY_REVERSAL;

  const score = Math.max(TRUST_CONFIG.MIN_SCORE, Math.min(TRUST_CONFIG.MAX_SCORE, Math.round(raw)));
  return {
    score,
    tier: getTrustTier(score),
  };
}

function evaluateAchievements(metrics) {
  const unlocked = {};
  const totalValidContributions =
    (metrics.confirmedReportsCount || 0)
    + (metrics.validCommentsCount || 0)
    + (metrics.validConfirmationsCount || 0)
    + (metrics.verifiedProgressCount || 0);

  if ((metrics.confirmedReportsCount || 0) >= 1) {
    unlocked.first_reporter = true;
  }
  if ((metrics.helpfulCommentsReceived || 0) >= 3) {
    unlocked.helpful_neighbor = true;
  }
  if ((metrics.validConfirmationsCount || 0) >= 5) {
    unlocked.community_verifier = true;
  }
  if (((metrics.resolvedReportsCount || 0) + (metrics.verifiedProgressCount || 0)) >= 2) {
    unlocked.problem_solver = true;
  }
  if (totalValidContributions >= 10) {
    unlocked.active_contributor = true;
  }
  if (
    (metrics.confirmedReportsCount || 0) >= 3
    && (metrics.trustScore || 0) >= 75
    && (metrics.invalidReportsCount || 0) === 0
  ) {
    unlocked.trusted_reporter = true;
  }
  if ((metrics.totalPoints || 0) >= 1200 && (metrics.trustScore || 0) >= 75) {
    unlocked.community_hero = true;
  }
  return unlocked;
}

function getTxTimestampMs(tx) {
  if (typeof tx.createdAt === 'number' && Number.isFinite(tx.createdAt)) return tx.createdAt;
  if (typeof tx.timestamp === 'number' && Number.isFinite(tx.timestamp)) return tx.timestamp;
  if (typeof tx.created === 'number' && Number.isFinite(tx.created)) return tx.created;
  if (tx.created) {
    const parsed = Date.parse(tx.created);
    if (!Number.isNaN(parsed)) return parsed;
  }
  return 0;
}

function computeUserMetrics(userKey, ledgerEntries = [], userInfos = [], nowMs = Date.now()) {
  const weekCutoff = nowMs - 7 * 24 * 60 * 60 * 1000;
  const monthCutoff = nowMs - 30 * 24 * 60 * 60 * 1000;

  let totalPoints = 0;
  let weeklyPoints = 0;
  let monthlyPoints = 0;

  let reporterPoints = 0;
  let helperPoints = 0;
  let verifierPoints = 0;

  let validReportsCount = 0;
  let validCommentsCount = 0;
  let helpfulCommentsReceived = 0;
  let validConfirmationsCount = 0;
  let verifiedProgressCount = 0;
  let resolvedReportsCount = 0;
  let reversalsCount = 0;

  // Track reversed original transaction IDs so counts stay accurate after reversals
  const reversedIds = new Set();
  for (const tx of ledgerEntries) {
    if (tx.userKey !== userKey) continue;
    if (tx.reversalRef) reversedIds.add(tx.reversalRef);
  }

  for (const tx of ledgerEntries) {
    if (tx.userKey !== userKey) continue;
    const pts = Number(tx.points) || 0;
    const ts = getTxTimestampMs(tx);

    totalPoints += pts;
    if (ts >= weekCutoff) weeklyPoints += pts;
    if (ts >= monthCutoff) monthlyPoints += pts;

    const cType = tx.contributionType || tx.type || '';
    const txId = tx.txId || tx.id || '';
    const isReversed = Boolean(txId && reversedIds.has(txId));

    if (pts < 0 || cType === CONTRIBUTION_TYPES.REVERSAL) {
      // H2: Benign peer helpful unmarks reverse the bonus point balance without
      // unfairly deducting Trust Reputation from the reply author.
      const nonPenalizing = Array.isArray(TRUST_CONFIG.NON_PENALIZING_REVERSAL_SOURCES)
        && TRUST_CONFIG.NON_PENALIZING_REVERSAL_SOURCES.includes(tx.validationSource);
      if (!nonPenalizing) {
        reversalsCount += 1;
      }
      continue;
    }

    if (cType === CONTRIBUTION_TYPES.VALID_REPORT) {
      if (!isReversed) {
        reporterPoints += pts;
        validReportsCount += 1;
      }
    } else if (cType === CONTRIBUTION_TYPES.RESOLUTION_BONUS) {
      if (!isReversed) {
        reporterPoints += pts;
        resolvedReportsCount += 1;
      }
    } else if (cType === CONTRIBUTION_TYPES.VALID_COMMENT || cType === 'reply') {
      if (!isReversed) {
        helperPoints += pts;
        validCommentsCount += 1;
      }
    } else if (cType === CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS || cType === 'reply_helpful' || cType === 'helpful') {
      if (!isReversed) {
        helperPoints += pts;
        helpfulCommentsReceived += 1;
      }
    } else if (cType === CONTRIBUTION_TYPES.VERIFIED_PROGRESS_UPDATE) {
      if (!isReversed) {
        helperPoints += pts;
        verifiedProgressCount += 1;
      }
    } else if (cType === CONTRIBUTION_TYPES.VALID_CONFIRMATION || cType === 'verified') {
      if (!isReversed) {
        verifierPoints += pts;
        validConfirmationsCount += 1;
      }
    }
  }

  // Clamp displayed totals at 0 floor while preserving exact audit ledger
  totalPoints = Math.max(0, totalPoints);
  weeklyPoints = Math.max(0, weeklyPoints);
  monthlyPoints = Math.max(0, monthlyPoints);

  let invalidReportsCount = 0;
  let confirmedReportsCount = validReportsCount;
  for (const info of userInfos) {
    if (info.authorKey !== userKey) continue;
    const status = info.lifecycleStatus || (info.verified ? LIFECYCLE_STATUS.CONFIRMED : LIFECYCLE_STATUS.OPEN);
    if (status === LIFECYCLE_STATUS.INVALID) {
      invalidReportsCount += 1;
    }
  }

  const trust = computeTrustReputation({
    confirmedReportsCount,
    resolvedReportsCount,
    validConfirmationsCount,
    helpfulCommentsReceived,
    verifiedProgressCount,
    invalidReportsCount,
    reversalsCount,
  });

  const level = getLevelForPoints(totalPoints);
  const metrics = {
    userKey,
    totalPoints,
    weeklyPoints,
    monthlyPoints,
    levelId: level.id,
    levelName: level.name,
    nextLevelName: level.nextName || '',
    pointsToNextLevel: level.pointsToNext,
    levelProgressPct: level.progressPct,
    trustScore: trust.score,
    trustTier: trust.tier,
    validReportsCount,
    confirmedReportsCount,
    invalidReportsCount,
    resolvedReportsCount,
    validCommentsCount,
    helpfulCommentsReceived,
    validConfirmationsCount,
    verifiedProgressCount,
    reversalsCount,
    categoryScores: {
      overall: totalPoints,
      reporter: Math.max(0, reporterPoints),
      helper: Math.max(0, helperPoints),
      verifier: Math.max(0, verifierPoints),
    },
  };

  metrics.unlockedAchievements = evaluateAchievements(metrics);
  return metrics;
}

/**
 * H3: Checks whether a pair of users (actorKey -> targetKey) has exceeded
 * reciprocal reward caps within the configured anti-collusion window.
 * Handles both peer-triggered author rewards (actorKey -> userKey) AND
 * confirmer rewards (userKey -> counterpartyKey, where actorKey == userKey).
 * Deduplicates confirmation pair events on the same reportId so a single
 * confirmation event counts once per direction.
 */
function isReciprocalFarming(
  actorKey,
  targetKey,
  recentLedgerEntries = [],
  nowMs = Date.now(),
  { excludeReportId = '' } = {}
) {
  if (!actorKey || !targetKey || actorKey === targetKey) return true;
  const cutoff = nowMs - THRESHOLDS.RECIPROCAL_WINDOW_MS;
  const aToBActions = new Set();
  const bToAActions = new Set();

  for (let i = 0; i < recentLedgerEntries.length; i++) {
    const tx = recentLedgerEntries[i];
    if (!tx) continue;
    const ts = getTxTimestampMs(tx);
    if (ts < cutoff) continue;
    if ((Number(tx.points) || 0) <= 0) continue;

    const cType = tx.contributionType || tx.type || '';
    const repId = tx.reportId || tx.infoId || '';
    if (excludeReportId && repId && repId === excludeReportId) continue;

    let fromUser = '';
    let toUser = '';
    let actionKey = '';

    if (cType === CONTRIBUTION_TYPES.VALID_CONFIRMATION) {
      // Confirmer (userKey) confirmed report author's (counterpartyKey) report
      fromUser = tx.userKey || tx.actorKey || '';
      toUser = tx.counterpartyKey || '';
      actionKey = repId ? `confirm:${repId}` : `tx:${tx.txId || tx.id || i}`;
    } else if (tx.actorKey && tx.userKey && tx.actorKey !== tx.userKey) {
      // Peer (actorKey) triggered a reward for author (userKey)
      fromUser = tx.actorKey;
      toUser = tx.userKey;
      actionKey = cType === CONTRIBUTION_TYPES.VALID_REPORT && repId
        ? `confirm:${repId}`
        : `tx:${tx.txId || tx.id || i}`;
    } else {
      continue;
    }

    if (fromUser === actorKey && toUser === targetKey) {
      aToBActions.add(actionKey);
    } else if (fromUser === targetKey && toUser === actorKey) {
      bToAActions.add(actionKey);
    }
  }

  const aToB = aToBActions.size;
  const bToA = bToAActions.size;
  return aToB >= THRESHOLDS.MAX_RECIPROCAL_PAIR_AWARDS_PER_DAY
    || (aToB >= 2 && bToA >= 2);
}

/**
 * Simulates multiple user behavior archetypes to confirm the reward table
 * rewards genuine community value over spam/like farming.
 */
function simulateCommunityBalance() {
  const now = Date.now();
  const ledger = [];
  const infos = [];

  // Archetype 1: Genuine Reporter + Problem Solver (3 confirmed reports, 2 resolved, 2 confirmations)
  for (let i = 1; i <= 3; i++) {
    ledger.push(buildLedgerTx({
      txId: `sim_r_${i}`,
      userKey: 'genuine_reporter',
      actorKey: `peer_${i}`,
      reportId: `rep_${i}`,
      contributionType: CONTRIBUTION_TYPES.VALID_REPORT,
      points: REWARD_POINTS.VALID_REPORT,
      nowMs: now - i * 3600_000,
    }));
  }
  for (let i = 1; i <= 2; i++) {
    ledger.push(buildLedgerTx({
      txId: `sim_res_${i}`,
      userKey: 'genuine_reporter',
      actorKey: `peer_${i}`,
      reportId: `rep_${i}`,
      contributionType: CONTRIBUTION_TYPES.RESOLUTION_BONUS,
      points: REWARD_POINTS.RESOLUTION_BONUS,
      nowMs: now - i * 1800_000,
    }));
    ledger.push(buildLedgerTx({
      txId: `sim_conf_${i}`,
      userKey: 'genuine_reporter',
      actorKey: 'genuine_reporter',
      reportId: `other_${i}`,
      contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
      points: REWARD_POINTS.VALID_CONFIRMATION,
      nowMs: now - i * 1200_000,
    }));
  }

  // Archetype 2: Helpful Neighbor (6 informative comments, 4 marked helpful, 1 verified progress update)
  for (let i = 1; i <= 6; i++) {
    ledger.push(buildLedgerTx({
      txId: `sim_hc_${i}`,
      userKey: 'helpful_neighbor',
      actorKey: 'helpful_neighbor',
      reportId: `rep_${i}`,
      replyId: `reply_${i}`,
      contributionType: CONTRIBUTION_TYPES.VALID_COMMENT,
      points: REWARD_POINTS.VALID_COMMENT,
      nowMs: now - i * 3600_000,
    }));
  }
  for (let i = 1; i <= 4; i++) {
    ledger.push(buildLedgerTx({
      txId: `sim_hb_${i}`,
      userKey: 'helpful_neighbor',
      actorKey: `peer_${i}`,
      reportId: `rep_${i}`,
      replyId: `reply_${i}`,
      contributionType: CONTRIBUTION_TYPES.HELPFUL_COMMENT_BONUS,
      points: REWARD_POINTS.HELPFUL_COMMENT_BONUS,
      nowMs: now - i * 2400_000,
    }));
  }
  ledger.push(buildLedgerTx({
    txId: 'sim_hp_1',
    userKey: 'helpful_neighbor',
    actorKey: 'peer_1',
    reportId: 'rep_1',
    replyId: 'reply_prog_1',
    contributionType: CONTRIBUTION_TYPES.VERIFIED_PROGRESS_UPDATE,
    points: REWARD_POINTS.VERIFIED_PROGRESS_UPDATE,
    nowMs: now - 1000_000,
  }));

  // Archetype 3: Like Farmer / Spam Poster (posts 10 unconfirmed spam reports & gets 50 ordinary likes -> 0 pts!)
  // Plus 1 invalid report flagged by peers -> trust drops
  infos.push({ authorKey: 'spam_farmer', lifecycleStatus: LIFECYCLE_STATUS.INVALID });

  // Archetype 4: Community Verifier (8 valid confirmations)
  for (let i = 1; i <= 8; i++) {
    ledger.push(buildLedgerTx({
      txId: `sim_v_${i}`,
      userKey: 'community_verifier',
      actorKey: 'community_verifier',
      reportId: `rep_v_${i}`,
      contributionType: CONTRIBUTION_TYPES.VALID_CONFIRMATION,
      points: REWARD_POINTS.VALID_CONFIRMATION,
      nowMs: now - i * 3600_000,
    }));
  }

  return {
    genuineReporter: computeUserMetrics('genuine_reporter', ledger, infos, now),
    helpfulNeighbor: computeUserMetrics('helpful_neighbor', ledger, infos, now),
    communityVerifier: computeUserMetrics('community_verifier', ledger, infos, now),
    spamFarmer: computeUserMetrics('spam_farmer', ledger, infos, now),
  };
}

module.exports = {
  toUserKey,
  normalizeText,
  isSpamText,
  validateReportQuality,
  validateCommentQuality,
  buildLedgerTx,
  getLevelForPoints,
  getTrustTier,
  computeTrustReputation,
  evaluateAchievements,
  computeUserMetrics,
  isReciprocalFarming,
  simulateCommunityBalance,
  ACHIEVEMENTS,
};
