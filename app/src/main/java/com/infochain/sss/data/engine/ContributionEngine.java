package com.infochain.sss.data.engine;

import com.infochain.sss.data.model.AchievementConfig;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.LedgerTransaction;
import com.infochain.sss.data.model.ReplyItem;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.model.UserStatsDoc;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ContributionEngine {
    // M6: Rolling 7-day / 30-day snapshots older than 24h roll over from live ledger while
    // keeping server totalPoints authoritative so reversals are never masked.
    public static final long SERVER_ROLLING_STALE_MS = 24L * 60L * 60L * 1000L;

    private ContributionEngine() {}

    public static class TitleInfo {
        public final Constants.ReputationLevel current;
        public final Constants.ReputationLevel next;
        public final int progressPct;
        public final int pointsToNext;

        public TitleInfo(Constants.ReputationLevel current, Constants.ReputationLevel next, int progressPct, int pointsToNext) {
            this.current = current;
            this.next = next;
            this.progressPct = progressPct;
            this.pointsToNext = pointsToNext;
        }
    }

    public static class LeaderboardRow {
        public String userKey;
        public String name;
        public String avatarUrl;
        public int score;
        public int allTimeScore;
        public int trustScore = 50;
        public String trustTier = "Building Trust";
        public int rank;
        public TitleInfo titleInfo;
    }

    public static class DayPoint {
        public final String label;
        public final int pts;

        public DayPoint(String label, int pts) {
            this.label = label;
            this.pts = pts;
        }
    }

    public static class AchievementProgress {
        public final AchievementConfig config;
        public final int current;
        public final int pct;
        public final String reqText;
        public final boolean unlocked;

        public AchievementProgress(AchievementConfig config, int current, int pct, String reqText, boolean unlocked) {
            this.config = config;
            this.current = current;
            this.pct = pct;
            this.reqText = reqText;
            this.unlocked = unlocked;
        }
    }

    public static class UserStats {
        public int totalScore;
        public int weeklyScore;
        public int monthlyScore;
        public int trustScore = 50;
        public String trustTier = "Building Trust";
        public int totalPosts;
        public int validReportsCount;
        public int confirmedReportsCount;
        public int invalidReportsCount;
        public int resolvedReportsCount;
        public int validReplies;
        public int totalContributions;
        public int likesReceived;
        public int helpfulContributions;
        public int verifiedContributions;
        public int verifiedProgressCount;
        public int reversalsCount;
        public int activeDays;
        public int globalRank;
        public int totalUsers;
        public TitleInfo titleInfo;
        public List<DayPoint> history = new ArrayList<>();
        public List<AchievementProgress> achievements = new ArrayList<>();
    }

    public static TitleInfo getTitleInfo(int score) {
        int s = Math.max(0, score);
        List<Constants.ReputationLevel> levels = Constants.REPUTATION_LEVELS;
        int idx = 0;
        for (int i = 0; i < levels.size(); i++) {
            if (s >= levels.get(i).min && s <= levels.get(i).max) {
                idx = i;
                break;
            }
        }
        Constants.ReputationLevel current = levels.get(idx);
        Constants.ReputationLevel next = idx < levels.size() - 1 ? levels.get(idx + 1) : null;
        if (next == null) {
            return new TitleInfo(current, null, 100, 0);
        }
        int span = Math.max(1, next.min - current.min);
        int gained = s - current.min;
        int pct = Math.max(0, Math.min(100, Math.round((gained * 100f) / span)));
        return new TitleInfo(current, next, pct, Math.max(0, next.min - s));
    }

    public static String getTrustTier(int score) {
        int s = Math.max(0, Math.min(100, score));
        if (s >= 90) return "High-Trust Pillar";
        if (s >= 75) return "Trusted Member";
        if (s >= 60) return "Reliable Neighbor";
        if (s >= 35) return "Building Trust";
        return "Needs Review";
    }

    public static int computeTrustScore(
            int confirmedReports,
            int resolvedReports,
            int validConfirmations,
            int helpfulComments,
            int verifiedProgress,
            int invalidReports,
            int reversals) {
        int raw = 50
                + confirmedReports * 6
                + resolvedReports * 5
                + validConfirmations * 3
                + helpfulComments * 3
                + verifiedProgress * 4
                - invalidReports * 20
                - reversals * 10;
        return Math.max(0, Math.min(100, raw));
    }

    /**
     * Trusted ledger pass-through: clients no longer synthesize fake reward transactions.
     * Preserves all authoritative server ledger transactions (including historical legacy records
     * and negative reversal entries).
     */
    public static Map<String, LedgerTransaction> reconcileLedger(
            List<InfoItem> infos,
            Map<String, LedgerTransaction> existingLedger) {
        Map<String, LedgerTransaction> next = new HashMap<>();
        if (existingLedger != null) {
            next.putAll(existingLedger);
        }
        return next;
    }

    public static int getScoreForPeriodAndCategory(
            Map<String, LedgerTransaction> ledger,
            String userKey,
            String period,
            String category) {
        if (ledger == null || userKey == null) return 0;
        long now = System.currentTimeMillis();
        long cutoff = 0L;
        if ("weekly".equals(period)) cutoff = now - 7L * 86400000L;
        else if ("monthly".equals(period)) cutoff = now - 30L * 86400000L;

        int total = 0;
        for (LedgerTransaction tx : ledger.values()) {
            if (tx == null || !userKey.equals(tx.userKey)) continue;
            if (cutoff > 0 && tx.createdAt < cutoff) continue;
            if (!matchesRankingCategory(tx, category)) continue;
            total += tx.points;
        }
        return Math.max(0, total);
    }

    public static int getScoreForPeriod(Map<String, LedgerTransaction> ledger, String userKey, String period) {
        return getScoreForPeriodAndCategory(ledger, userKey, period, Constants.RANK_OVERALL);
    }

    private static boolean matchesRankingCategory(LedgerTransaction tx, String category) {
        if (category == null || Constants.RANK_OVERALL.equals(category)) return true;
        String t = tx.getEffectiveType();
        if (Constants.RANK_REPORTERS.equals(category)) {
            return "valid_report".equals(t) || "resolution_bonus".equals(t)
                    || ("reversal".equals(t) && tx.reversalRef != null
                    && (tx.reversalRef.startsWith("tx_report_") || tx.reversalRef.startsWith("tx_resolve_")));
        }
        if (Constants.RANK_HELPERS.equals(category)) {
            return "valid_comment".equals(t) || "reply".equals(t)
                    || "helpful_comment_bonus".equals(t) || "reply_helpful".equals(t) || "helpful".equals(t)
                    || "verified_progress_update".equals(t)
                    || ("reversal".equals(t) && tx.reversalRef != null
                    && (tx.reversalRef.startsWith("tx_comment") || tx.reversalRef.startsWith("tx_progress")));
        }
        if (Constants.RANK_VERIFIERS.equals(category)) {
            return "valid_confirmation".equals(t) || "verified".equals(t);
        }
        return true;
    }

    public static List<LeaderboardRow> getLeaderboard(
            Map<String, UserProfile> publicUsers,
            UserProfile currentProfile,
            Map<String, LedgerTransaction> ledger,
            List<InfoItem> infos,
            String period) {
        return getLeaderboard(publicUsers, currentProfile, ledger, infos, null, period, Constants.RANK_OVERALL);
    }

    /**
     * M6: Single shared score resolver used by BOTH Dashboard (getUserStats) and Leaderboard
     * (getLeaderboard) so weekly/monthly/all-time scores always match 1:1, reversals are never
     * masked by Math.max, and stale (>24h) rolling weekly/monthly snapshots roll over cleanly.
     */
    public static int resolveEffectivePeriodScore(
            UserStatsDoc serverDoc,
            Map<String, LedgerTransaction> ledger,
            String userKey,
            String period,
            String category,
            long nowMs) {
        int computedPeriod = getScoreForPeriodAndCategory(ledger, userKey, period, category);
        if (serverDoc == null) {
            return computedPeriod;
        }
        int authTotal = Math.max(0, serverDoc.totalPoints);
        boolean isRolling = "weekly".equals(period) || "monthly".equals(period);
        boolean isStale = isRolling && serverDoc.updatedAtMs > 0
                && (nowMs - serverDoc.updatedAtMs) > SERVER_ROLLING_STALE_MS;

        if (Constants.RANK_OVERALL.equals(category)) {
            if ("weekly".equals(period)) {
                return isStale ? Math.min(authTotal, computedPeriod) : Math.max(0, serverDoc.weeklyPoints);
            }
            if ("monthly".equals(period)) {
                return isStale ? Math.min(authTotal, computedPeriod) : Math.max(0, serverDoc.monthlyPoints);
            }
            return authTotal;
        }
        if ("all".equals(period)
                && serverDoc.categoryScores != null
                && serverDoc.categoryScores.containsKey(category)
                && serverDoc.categoryScores.get(category) != null) {
            return Math.max(0, serverDoc.categoryScores.get(category));
        }
        return computedPeriod;
    }

    public static List<LeaderboardRow> getLeaderboard(
            Map<String, UserProfile> publicUsers,
            UserProfile currentProfile,
            Map<String, LedgerTransaction> ledger,
            List<InfoItem> infos,
            Map<String, UserStatsDoc> serverStatsMap,
            String period,
            String category) {
        Map<String, LeaderboardRow> known = new HashMap<>();

        if (publicUsers != null) {
            for (UserProfile u : publicUsers.values()) {
                addKnown(known, u.userKey, u.name, u.avatarUrl);
            }
        }
        if (currentProfile != null && currentProfile.userKey != null) {
            addKnown(known, currentProfile.userKey, currentProfile.name, currentProfile.avatarUrl);
        }
        if (ledger != null) {
            for (LedgerTransaction tx : ledger.values()) {
                if (tx != null) addKnown(known, tx.userKey, tx.userName, null);
            }
        }
        if (infos != null) {
            for (InfoItem item : infos) {
                if (item != null) {
                    addKnown(known, item.authorKey, item.author, null);
                    if (item.replies != null) {
                        for (ReplyItem r : item.replies.values()) {
                            if (r != null) addKnown(known, r.authorKey, r.author, null);
                        }
                    }
                }
            }
        }

        long nowMs = System.currentTimeMillis();
        List<LeaderboardRow> rows = new ArrayList<>();
        for (LeaderboardRow row : known.values()) {
            UserStatsDoc serverDoc = serverStatsMap != null ? serverStatsMap.get(row.userKey) : null;
            row.score = resolveEffectivePeriodScore(serverDoc, ledger, row.userKey, period, category, nowMs);
            row.allTimeScore = resolveEffectivePeriodScore(serverDoc, ledger, row.userKey, "all", Constants.RANK_OVERALL, nowMs);
            row.trustScore = serverDoc != null ? serverDoc.trustScore : 50;
            row.trustTier = serverDoc != null && serverDoc.trustTier != null
                    ? serverDoc.trustTier
                    : getTrustTier(row.trustScore);
            row.titleInfo = getTitleInfo(row.allTimeScore);
            rows.add(row);
        }

        Collections.sort(rows, new Comparator<LeaderboardRow>() {
            @Override
            public int compare(LeaderboardRow a, LeaderboardRow b) {
                if (b.score != a.score) return Integer.compare(b.score, a.score);
                if (b.trustScore != a.trustScore) return Integer.compare(b.trustScore, a.trustScore);
                if (b.allTimeScore != a.allTimeScore) return Integer.compare(b.allTimeScore, a.allTimeScore);
                String na = a.name != null ? a.name : "";
                String nb = b.name != null ? b.name : "";
                return na.compareToIgnoreCase(nb);
            }
        });

        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).rank = i + 1;
        }
        return rows;
    }

    private static void addKnown(Map<String, LeaderboardRow> known, String key, String name, String avatarUrl) {
        if (key == null || key.isEmpty() || "guest".equals(key)) return;
        LeaderboardRow row = known.get(key);
        if (row == null) {
            row = new LeaderboardRow();
            row.userKey = key;
            row.name = (name != null && !name.trim().isEmpty()) ? name.trim() : "Community Member";
            row.avatarUrl = avatarUrl;
            known.put(key, row);
        } else {
            if (name != null && !name.trim().isEmpty() && "Community Member".equals(row.name)) {
                row.name = name.trim();
            }
            if (avatarUrl != null && !avatarUrl.isEmpty()) {
                row.avatarUrl = avatarUrl;
            }
        }
    }

    public static UserStats getUserStats(
            String userKey,
            List<InfoItem> infos,
            Map<String, LedgerTransaction> ledger,
            Map<String, UserProfile> publicUsers,
            UserProfile currentProfile,
            Map<String, Map<String, Object>> unlockedAchievements) {
        return getUserStats(userKey, infos, ledger, publicUsers, currentProfile, unlockedAchievements, null);
    }

    public static UserStats getUserStats(
            String userKey,
            List<InfoItem> infos,
            Map<String, LedgerTransaction> ledger,
            Map<String, UserProfile> publicUsers,
            UserProfile currentProfile,
            Map<String, Map<String, Object>> unlockedAchievements,
            Map<String, UserStatsDoc> serverStatsMap) {

        UserStats stats = new UserStats();
        List<LedgerTransaction> txs = new ArrayList<>();
        Set<String> reversedIds = new HashSet<>();

        if (ledger != null && userKey != null) {
            for (LedgerTransaction tx : ledger.values()) {
                if (tx != null && userKey.equals(tx.userKey) && tx.reversalRef != null && !tx.reversalRef.isEmpty()) {
                    reversedIds.add(tx.reversalRef);
                }
            }
            for (LedgerTransaction tx : ledger.values()) {
                if (tx != null && userKey.equals(tx.userKey)) {
                    txs.add(tx);
                    stats.totalScore += tx.points;
                    String t = tx.getEffectiveType();
                    boolean isRev = tx.id != null && reversedIds.contains(tx.id);

                    if (tx.isReversal()) {
                        if (!"helpful_unmark_reversal".equals(tx.validationSource)) {
                            stats.reversalsCount++;
                        }
                    } else if (!isRev) {
                        if ("valid_report".equals(t)) stats.validReportsCount++;
                        else if ("resolution_bonus".equals(t)) stats.resolvedReportsCount++;
                        else if ("valid_comment".equals(t) || "reply".equals(t)) stats.validReplies++;
                        else if ("helpful_comment_bonus".equals(t) || "reply_helpful".equals(t) || "helpful".equals(t)) {
                            stats.helpfulContributions++;
                        } else if ("valid_confirmation".equals(t) || "verified".equals(t)) {
                            stats.verifiedContributions++;
                        } else if ("verified_progress_update".equals(t)) {
                            stats.verifiedProgressCount++;
                        } else if ("like".equals(t)) {
                            stats.likesReceived++;
                        }
                    }
                }
            }
        }

        stats.totalScore = Math.max(0, stats.totalScore);
        stats.weeklyScore = getScoreForPeriod(ledger, userKey, "weekly");
        stats.monthlyScore = getScoreForPeriod(ledger, userKey, "monthly");

        Set<String> activeDayKeys = new HashSet<>();
        if (infos != null && userKey != null) {
            for (InfoItem i : infos) {
                if (i == null) continue;
                if (userKey.equals(i.authorKey)) {
                    stats.totalPosts++;
                    if (Constants.STATUS_INVALID.equals(i.lifecycleStatus)) {
                        stats.invalidReportsCount++;
                    }
                    if (i.created > 0) activeDayKeys.add(DateTimeUtils.dayKey(i.created));
                }
                if (i.confirmedBy != null && i.confirmedBy.containsKey(userKey)) {
                    Long ts = i.confirmedBy.get(userKey);
                    if (ts != null && ts > 0) activeDayKeys.add(DateTimeUtils.dayKey(ts));
                }
            }
        }
        for (LedgerTransaction t : txs) {
            if (t.createdAt > 0) activeDayKeys.add(DateTimeUtils.dayKey(t.createdAt));
        }

        stats.confirmedReportsCount = stats.validReportsCount;
        stats.activeDays = activeDayKeys.size();

        // Merge authoritative server userStats/{userKey} if present (with M6 staleness rollover)
        long nowMs = System.currentTimeMillis();
        UserStatsDoc serverDoc = serverStatsMap != null && userKey != null ? serverStatsMap.get(userKey) : null;
        if (serverDoc != null) {
            stats.totalScore = resolveEffectivePeriodScore(serverDoc, ledger, userKey, "all", Constants.RANK_OVERALL, nowMs);
            stats.weeklyScore = resolveEffectivePeriodScore(serverDoc, ledger, userKey, "weekly", Constants.RANK_OVERALL, nowMs);
            stats.monthlyScore = resolveEffectivePeriodScore(serverDoc, ledger, userKey, "monthly", Constants.RANK_OVERALL, nowMs);
            stats.trustScore = serverDoc.trustScore;
            stats.trustTier = serverDoc.trustTier != null ? serverDoc.trustTier : getTrustTier(serverDoc.trustScore);
            stats.validReportsCount = serverDoc.validReportsCount;
            stats.confirmedReportsCount = serverDoc.confirmedReportsCount;
            stats.invalidReportsCount = serverDoc.invalidReportsCount;
            stats.resolvedReportsCount = serverDoc.resolvedReportsCount;
            stats.validReplies = Math.max(0, serverDoc.validCommentsCount);
            stats.helpfulContributions = serverDoc.helpfulCommentsReceived;
            stats.verifiedContributions = serverDoc.validConfirmationsCount;
            stats.verifiedProgressCount = serverDoc.verifiedProgressCount;
            stats.reversalsCount = serverDoc.reversalsCount;
        } else {
            stats.trustScore = computeTrustScore(
                    stats.confirmedReportsCount,
                    stats.resolvedReportsCount,
                    stats.verifiedContributions,
                    stats.helpfulContributions,
                    stats.verifiedProgressCount,
                    stats.invalidReportsCount,
                    stats.reversalsCount
            );
            stats.trustTier = getTrustTier(stats.trustScore);
        }

        stats.totalContributions = stats.confirmedReportsCount
                + stats.validReplies
                + stats.verifiedContributions
                + stats.verifiedProgressCount;

        List<LeaderboardRow> allLb = getLeaderboard(
                publicUsers, currentProfile, ledger, infos, serverStatsMap, "all", Constants.RANK_OVERALL);
        stats.totalUsers = allLb.size();
        stats.globalRank = allLb.size() + 1;
        for (LeaderboardRow row : allLb) {
            if (row.userKey.equals(userKey)) {
                stats.globalRank = row.rank;
                break;
            }
        }
        stats.titleInfo = getTitleInfo(stats.totalScore);

        // 7-day history
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        long todayStart = today.getTimeInMillis();
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEE", Locale.getDefault());

        for (int d = 6; d >= 0; d--) {
            long start = todayStart - d * 86400000L;
            long end = start + 86400000L;
            String label = d == 0 ? "Today" : dayFmt.format(new Date(start));
            int pts = 0;
            for (LedgerTransaction t : txs) {
                if (t.createdAt >= start && t.createdAt < end) pts += t.points;
            }
            stats.history.add(new DayPoint(label, Math.max(0, pts)));
        }

        // Server-evaluated achievements display
        Map<String, Object> userUnlocked = unlockedAchievements != null && userKey != null
                ? unlockedAchievements.get(userKey)
                : null;
        for (AchievementConfig cfg : Constants.getAchievementsConfig()) {
            int metric = metricForAchievement(cfg.id, stats);
            int cur = Math.min(metric, cfg.target);
            int pct = Math.min(100, Math.round((cur * 100f) / Math.max(1, cfg.target)));
            boolean unlocked = (userUnlocked != null && userUnlocked.containsKey(cfg.id));
            String req = cur + " / " + cfg.target + " " + cfg.unit;
            stats.achievements.add(new AchievementProgress(cfg, cur, pct, req, unlocked));
        }

        return stats;
    }

    public static int metricForAchievement(String id, UserStats stats) {
        switch (id) {
            case "first_reporter":
                return stats.confirmedReportsCount;
            case "helpful_neighbor":
                return stats.helpfulContributions;
            case "community_verifier":
                return stats.verifiedContributions;
            case "problem_solver":
                return stats.resolvedReportsCount + stats.verifiedProgressCount;
            case "active_contributor":
                return stats.totalContributions;
            case "trusted_reporter":
                return (stats.trustScore >= 75 && stats.invalidReportsCount == 0) ? stats.confirmedReportsCount : 0;
            case "community_hero":
                return stats.trustScore >= 75 ? stats.totalScore : 0;
            default:
                return 0;
        }
    }
}
