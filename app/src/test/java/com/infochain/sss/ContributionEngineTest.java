package com.infochain.sss;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.infochain.sss.data.engine.ContributionEngine;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.LedgerTransaction;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.model.UserStatsDoc;
import com.infochain.sss.util.Constants;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ContributionEngineTest {

    @Test
    public void getScoreForPeriodAndCategory_filtersPeriodsCategoriesAndReversals() {
        long now = System.currentTimeMillis();
        Map<String, LedgerTransaction> ledger = new HashMap<>();

        LedgerTransaction r1 = new LedgerTransaction();
        r1.id = "tx_report_valid_i1";
        r1.userKey = "u_alice";
        r1.contributionType = "valid_report";
        r1.points = Constants.POINTS_VALID_REPORT; // +10
        r1.createdAt = now - 2L * 86_400_000L;
        ledger.put(r1.id, r1);

        LedgerTransaction c1 = new LedgerTransaction();
        c1.id = "tx_comment_i2_r1";
        c1.userKey = "u_alice";
        c1.contributionType = "valid_comment";
        c1.points = Constants.POINTS_VALID_COMMENT; // +3
        c1.createdAt = now - 10L * 86_400_000L;
        ledger.put(c1.id, c1);

        LedgerTransaction h1 = new LedgerTransaction();
        h1.id = "tx_comment_helpful_i2_r1";
        h1.userKey = "u_alice";
        h1.contributionType = "helpful_comment_bonus";
        h1.points = Constants.POINTS_HELPFUL_COMMENT_BONUS; // +5
        h1.createdAt = now - 10L * 86_400_000L;
        ledger.put(h1.id, h1);

        LedgerTransaction v1 = new LedgerTransaction();
        v1.id = "tx_confirm_i3_u_alice";
        v1.userKey = "u_alice";
        v1.contributionType = "valid_confirmation";
        v1.points = Constants.POINTS_VALID_CONFIRMATION; // +3
        v1.createdAt = now - 40L * 86_400_000L;
        ledger.put(v1.id, v1);

        // Weekly: only r1 (+10)
        assertEquals(10, ContributionEngine.getScoreForPeriod(ledger, "u_alice", "weekly"));
        // Monthly: r1 + c1 + h1 (+18)
        assertEquals(18, ContributionEngine.getScoreForPeriod(ledger, "u_alice", "monthly"));
        // All-Time: r1 + c1 + h1 + v1 (+21)
        assertEquals(21, ContributionEngine.getScoreForPeriod(ledger, "u_alice", "all"));

        // Category filters
        assertEquals(10, ContributionEngine.getScoreForPeriodAndCategory(ledger, "u_alice", "all", Constants.RANK_REPORTERS));
        assertEquals(8, ContributionEngine.getScoreForPeriodAndCategory(ledger, "u_alice", "all", Constants.RANK_HELPERS));
        assertEquals(3, ContributionEngine.getScoreForPeriodAndCategory(ledger, "u_alice", "all", Constants.RANK_VERIFIERS));

        // Add reversal (-5) for helpful bonus
        LedgerTransaction rev = new LedgerTransaction();
        rev.id = "tx_rev_helpful_unmarked_i2_r1";
        rev.userKey = "u_alice";
        rev.contributionType = "reversal";
        rev.reversalRef = h1.id;
        rev.points = -5;
        rev.createdAt = now - 1_000L;
        ledger.put(rev.id, rev);

        assertEquals(16, ContributionEngine.getScoreForPeriod(ledger, "u_alice", "all"));
        assertEquals(3, ContributionEngine.getScoreForPeriodAndCategory(ledger, "u_alice", "all", Constants.RANK_HELPERS));
    }

    @Test
    public void getTitleInfo_tracksAllSixCommunityLevels() {
        ContributionEngine.TitleInfo l1 = ContributionEngine.getTitleInfo(0);
        assertEquals("New Neighbor", l1.current.title);
        assertNotNull(l1.next);
        assertEquals("Active Neighbor", l1.next.title);
        assertEquals(50, l1.pointsToNext);

        ContributionEngine.TitleInfo l2 = ContributionEngine.getTitleInfo(50);
        assertEquals("Active Neighbor", l2.current.title);
        assertEquals("Helpful Neighbor", l2.next.title);

        ContributionEngine.TitleInfo l3 = ContributionEngine.getTitleInfo(150);
        assertEquals("Helpful Neighbor", l3.current.title);
        assertEquals("Trusted Contributor", l3.next.title);

        ContributionEngine.TitleInfo l4 = ContributionEngine.getTitleInfo(350);
        assertEquals("Trusted Contributor", l4.current.title);
        assertEquals("Community Champion", l4.next.title);

        ContributionEngine.TitleInfo l5 = ContributionEngine.getTitleInfo(700);
        assertEquals("Community Champion", l5.current.title);
        assertEquals("Community Hero", l5.next.title);

        ContributionEngine.TitleInfo l6 = ContributionEngine.getTitleInfo(1500);
        assertEquals("Community Hero", l6.current.title);
        assertNull(l6.next);
        assertEquals(100, l6.progressPct);
        assertEquals(0, l6.pointsToNext);
    }

    @Test
    public void trustReputation_isSeparateFromPointsAndDropsOnInvalidReports() {
        int goodTrust = ContributionEngine.computeTrustScore(3, 2, 4, 2, 1, 0, 0);
        assertTrue(goodTrust >= 85);
        assertEquals("High-Trust Pillar", ContributionEngine.getTrustTier(goodTrust));

        int badTrust = ContributionEngine.computeTrustScore(0, 0, 0, 0, 0, 2, 1);
        assertEquals(0, badTrust);
        assertEquals("Needs Review", ContributionEngine.getTrustTier(badTrust));
    }

    @Test
    public void getLeaderboardAndUserStats_prefersServerStatsAndRespectsServerAchievements() {
        long now = System.currentTimeMillis();
        UserProfile u1 = new UserProfile();
        u1.userKey = "u_alice";
        u1.name = "Alice";
        UserProfile u2 = new UserProfile();
        u2.userKey = "u_bob";
        u2.name = "Bob";

        Map<String, UserProfile> users = new HashMap<>();
        users.put(u1.userKey, u1);
        users.put(u2.userKey, u2);

        Map<String, LedgerTransaction> ledger = new HashMap<>();
        LedgerTransaction txAlice = new LedgerTransaction();
        txAlice.id = "tx_report_valid_i1";
        txAlice.userKey = "u_alice";
        txAlice.userName = "Alice";
        txAlice.contributionType = "valid_report";
        txAlice.points = 10;
        txAlice.createdAt = now;
        ledger.put(txAlice.id, txAlice);

        LedgerTransaction txBob = new LedgerTransaction();
        txBob.id = "tx_confirm_i1_u_bob";
        txBob.userKey = "u_bob";
        txBob.userName = "Bob";
        txBob.contributionType = "valid_confirmation";
        txBob.points = 3;
        txBob.createdAt = now;
        ledger.put(txBob.id, txBob);

        Map<String, UserStatsDoc> serverStats = new HashMap<>();
        UserStatsDoc aliceStats = new UserStatsDoc();
        aliceStats.userKey = "u_alice";
        aliceStats.totalPoints = 20;
        aliceStats.weeklyPoints = 20;
        aliceStats.monthlyPoints = 20;
        aliceStats.trustScore = 61;
        aliceStats.trustTier = "Reliable Neighbor";
        aliceStats.validReportsCount = 1;
        aliceStats.confirmedReportsCount = 1;
        aliceStats.resolvedReportsCount = 1;
        serverStats.put("u_alice", aliceStats);

        Map<String, Map<String, Object>> unlocked = new HashMap<>();
        Map<String, Object> aliceAch = new HashMap<>();
        aliceAch.put("first_reporter", Collections.singletonMap("unlockedAt", now));
        unlocked.put("u_alice", aliceAch);

        List<ContributionEngine.LeaderboardRow> overall = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "all", Constants.RANK_OVERALL);
        assertEquals(2, overall.size());
        assertEquals("u_alice", overall.get(0).userKey);
        assertEquals(20, overall.get(0).score);
        assertEquals(61, overall.get(0).trustScore);

        List<ContributionEngine.LeaderboardRow> verifiers = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "all", Constants.RANK_VERIFIERS);
        assertEquals("u_bob", verifiers.get(0).userKey);
        assertEquals(3, verifiers.get(0).score);

        ContributionEngine.UserStats stats = ContributionEngine.getUserStats(
                "u_alice", Collections.emptyList(), ledger, users, u1, unlocked, serverStats);
        assertEquals(20, stats.totalScore);
        assertEquals(61, stats.trustScore);
        assertEquals("Reliable Neighbor", stats.trustTier);
        assertEquals(7, stats.achievements.size());
        assertTrue(stats.achievements.get(0).unlocked); // first_reporter unlocked by server
        assertFalse(stats.achievements.get(1).unlocked); // helpful_neighbor not unlocked
    }

    @Test
    public void getLeaderboardAndUserStats_serverStatsAreAuthoritativeAcrossPeriodsAndReversals() {
        long now = System.currentTimeMillis();
        UserProfile u1 = new UserProfile();
        u1.userKey = "u_alice";
        u1.name = "Alice";
        Map<String, UserProfile> users = Collections.singletonMap(u1.userKey, u1);

        // Local ledger still has +15 (simulating pre-reversal or stale local cache)
        Map<String, LedgerTransaction> ledger = new HashMap<>();
        LedgerTransaction tx1 = new LedgerTransaction();
        tx1.id = "tx_report_valid_i1";
        tx1.userKey = "u_alice";
        tx1.contributionType = "valid_report";
        tx1.points = 10;
        tx1.createdAt = now;
        ledger.put(tx1.id, tx1);

        LedgerTransaction tx2 = new LedgerTransaction();
        tx2.id = "tx_comment_helpful_i2_r1_c1";
        tx2.userKey = "u_alice";
        tx2.contributionType = "helpful_comment_bonus";
        tx2.points = 5;
        tx2.createdAt = now;
        ledger.put(tx2.id, tx2);

        // Authoritative server stats reflect reversal (total=5, weekly=5, monthly=5)
        UserStatsDoc serverDoc = new UserStatsDoc();
        serverDoc.userKey = "u_alice";
        serverDoc.totalPoints = 5;
        serverDoc.weeklyPoints = 5;
        serverDoc.monthlyPoints = 5;
        serverDoc.trustScore = 40;
        serverDoc.trustTier = "Building Trust";
        serverDoc.categoryScores.put(Constants.RANK_OVERALL, 5);
        serverDoc.categoryScores.put(Constants.RANK_REPORTERS, 0);
        serverDoc.categoryScores.put(Constants.RANK_HELPERS, 5);
        Map<String, UserStatsDoc> serverStats = Collections.singletonMap("u_alice", serverDoc);

        ContributionEngine.UserStats dash = ContributionEngine.getUserStats(
                "u_alice", Collections.emptyList(), ledger, users, u1, Collections.emptyMap(), serverStats);
        List<ContributionEngine.LeaderboardRow> lbWeekly = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "weekly", Constants.RANK_OVERALL);
        List<ContributionEngine.LeaderboardRow> lbMonthly = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "monthly", Constants.RANK_OVERALL);
        List<ContributionEngine.LeaderboardRow> lbAll = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "all", Constants.RANK_OVERALL);
        List<ContributionEngine.LeaderboardRow> lbReporters = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "all", Constants.RANK_REPORTERS);

        // M6: Dashboard and Leaderboard MUST match 1:1 and never let Math.max mask reversals
        assertEquals(5, dash.totalScore);
        assertEquals(5, dash.weeklyScore);
        assertEquals(5, dash.monthlyScore);
        assertEquals(5, lbWeekly.get(0).score);
        assertEquals(5, lbMonthly.get(0).score);
        assertEquals(5, lbAll.get(0).score);
        assertEquals(5, lbAll.get(0).allTimeScore);
        assertEquals(0, lbReporters.get(0).score);
    }

    @Test
    public void getUserStats_helpfulUnmarkReversalPreservesTrustScoreWhileAbuseReversalPenalizes() {
        long now = System.currentTimeMillis();
        UserProfile u1 = new UserProfile();
        u1.userKey = "u_bob";
        u1.name = "Bob";
        Map<String, UserProfile> users = Collections.singletonMap(u1.userKey, u1);

        Map<String, LedgerTransaction> ledger = new HashMap<>();
        LedgerTransaction helpful = new LedgerTransaction();
        helpful.id = "tx_comment_helpful_i1_r1_c1";
        helpful.userKey = "u_bob";
        helpful.contributionType = "helpful_comment_bonus";
        helpful.points = 5;
        helpful.createdAt = now - 5_000L;
        ledger.put(helpful.id, helpful);

        LedgerTransaction unmark = new LedgerTransaction();
        unmark.id = "tx_rev_helpful_unmarked_i1_r1_c1";
        unmark.userKey = "u_bob";
        unmark.contributionType = "reversal";
        unmark.validationSource = "helpful_unmark_reversal";
        unmark.reversalRef = helpful.id;
        unmark.points = -5;
        unmark.createdAt = now - 2_000L;
        ledger.put(unmark.id, unmark);

        // H2: Benign helpful_unmark_reversal reverses points (0) without penalizing trustScore (50)
        ContributionEngine.UserStats afterUnmark = ContributionEngine.getUserStats(
                "u_bob", Collections.emptyList(), ledger, users, u1, Collections.emptyMap(), null);
        assertEquals(0, afterUnmark.totalScore);
        assertEquals(0, afterUnmark.reversalsCount);
        assertEquals(50, afterUnmark.trustScore);

        // Abuse reversal (delete_farming_reversal) still increments reversalsCount and penalizes trustScore (-10)
        LedgerTransaction abuse = new LedgerTransaction();
        abuse.id = "tx_rev_comment_del_i1_r2";
        abuse.userKey = "u_bob";
        abuse.contributionType = "reversal";
        abuse.validationSource = "delete_farming_reversal";
        abuse.reversalRef = "tx_comment_i1_u_bob";
        abuse.points = -3;
        abuse.createdAt = now - 1_000L;
        ledger.put(abuse.id, abuse);

        ContributionEngine.UserStats afterAbuse = ContributionEngine.getUserStats(
                "u_bob", Collections.emptyList(), ledger, users, u1, Collections.emptyMap(), null);
        assertEquals(1, afterAbuse.reversalsCount);
        assertEquals(40, afterAbuse.trustScore);
    }

    @Test
    public void m6_staleServerRollingStats_rollOverWeeklyScoreWhilePreservingAuthoritativeTotal() {
        long now = System.currentTimeMillis();
        long tenDaysAgo = now - 10L * 86_400_000L;
        long threeDaysAgo = now - 3L * 86_400_000L;

        UserProfile u1 = new UserProfile();
        u1.userKey = "u_roll";
        u1.name = "Rollover User";
        Map<String, UserProfile> users = Collections.singletonMap(u1.userKey, u1);

        // Only transaction is 10 days old (expired from 7d weekly, still inside 30d monthly)
        LedgerTransaction oldTx = new LedgerTransaction();
        oldTx.id = "tx_report_valid_old";
        oldTx.userKey = "u_roll";
        oldTx.contributionType = "valid_report";
        oldTx.points = 10;
        oldTx.createdAt = tenDaysAgo;
        Map<String, LedgerTransaction> ledger = Collections.singletonMap(oldTx.id, oldTx);

        // Stale server doc from 3 days ago still claims weeklyPoints = 10
        UserStatsDoc staleDoc = new UserStatsDoc();
        staleDoc.userKey = "u_roll";
        staleDoc.totalPoints = 10;
        staleDoc.weeklyPoints = 10;
        staleDoc.monthlyPoints = 10;
        staleDoc.updatedAtMs = threeDaysAgo;
        Map<String, UserStatsDoc> serverStats = Collections.singletonMap("u_roll", staleDoc);

        ContributionEngine.UserStats dash = ContributionEngine.getUserStats(
                "u_roll", Collections.emptyList(), ledger, users, u1, Collections.emptyMap(), serverStats);
        List<ContributionEngine.LeaderboardRow> lbWeekly = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "weekly", Constants.RANK_OVERALL);
        List<ContributionEngine.LeaderboardRow> lbMonthly = ContributionEngine.getLeaderboard(
                users, u1, ledger, Collections.emptyList(), serverStats, "monthly", Constants.RANK_OVERALL);

        // Both Dashboard and Leaderboard roll over weekly -> 0 while keeping monthly -> 10 & total -> 10
        assertEquals(0, dash.weeklyScore);
        assertEquals(0, lbWeekly.get(0).score);
        assertEquals(10, dash.monthlyScore);
        assertEquals(10, lbMonthly.get(0).score);
        assertEquals(10, dash.totalScore);
    }
}
