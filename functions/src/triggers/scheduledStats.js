'use strict';

const { onSchedule } = require('firebase-functions/v2/scheduler');
const logger = require('firebase-functions/logger');
const { getFirestore } = require('firebase-admin/firestore');
const { recomputeUserStatsAndAchievements } = require('../engine/userStatsSync');

const ROLLING_REFRESH_STALE_MS = 6 * 60 * 60 * 1000; // Refresh rolling stats older than 6 hours

/**
 * M6: Recomputes weeklyPoints and monthlyPoints for users with active rolling scores
 * whose userStats/{userKey} document has not been updated recently, preventing stale
 * weekly/monthly scores when a user goes inactive across a 7-day or 30-day boundary.
 */
async function refreshStaleRollingUserStats(db, nowMs = Date.now(), { staleThresholdMs = ROLLING_REFRESH_STALE_MS } = {}) {
  const snap = await db.collection('userStats')
    .where('monthlyPoints', '>', 0)
    .get();

  let scanned = 0;
  let refreshed = 0;
  for (const doc of snap.docs) {
    scanned += 1;
    const data = doc.data() || {};
    const updatedMs = typeof data.updatedAt === 'number'
      ? data.updatedAt
      : (Date.parse(data.updatedAt || '') || 0);
    if (updatedMs === 0 || (nowMs - updatedMs) >= staleThresholdMs) {
      await recomputeUserStatsAndAchievements(db, doc.id, nowMs);
      refreshed += 1;
    }
  }
  return { scanned, refreshed };
}

/**
 * Scheduled Cloud Function (Cloud Scheduler / Gen2) running daily to roll over
 * expired 7-day and 30-day points in server-owned `userStats/{userKey}`.
 */
const refreshRollingUserStats = onSchedule('every 24 hours', async () => {
  const db = getFirestore();
  const result = await refreshStaleRollingUserStats(db, Date.now());
  logger.info('refreshRollingUserStats completed', result);
});

module.exports = {
  ROLLING_REFRESH_STALE_MS,
  refreshStaleRollingUserStats,
  refreshRollingUserStats,
};
