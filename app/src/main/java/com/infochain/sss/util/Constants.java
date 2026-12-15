package com.infochain.sss.util;

import com.infochain.sss.data.model.AchievementConfig;
import com.infochain.sss.data.model.InfoItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Constants {
    private Constants() {}

    // Central Community Contribution Points Table (matches functions/src/config/rewards.js)
    public static final int POINTS_VALID_REPORT = 10;
    public static final int POINTS_VALID_COMMENT = 3;
    public static final int POINTS_HELPFUL_COMMENT_BONUS = 5;
    public static final int POINTS_VALID_CONFIRMATION = 3;
    public static final int POINTS_VERIFIED_PROGRESS_UPDATE = 5;
    public static final int POINTS_RESOLUTION_BONUS = 10;
    public static final int POINTS_ORDINARY_POST_LIKE = 0;
    public static final int POINTS_ORDINARY_COMMENT_LIKE = 0;

    // Report Lifecycle Statuses
    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_CONFIRMED = "CONFIRMED";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_RESOLVED = "RESOLVED";
    public static final String STATUS_INVALID = "INVALID";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final String STATUS_TAKEN_DOWN = "TAKEN_DOWN";

    // User Roles
    public static final String ROLE_USER = "user";
    public static final String ROLE_ADMIN = "admin";

    // Post Moderation Statuses
    public static final String MOD_STATUS_ACTIVE = "ACTIVE";
    public static final String MOD_STATUS_TAKEN_DOWN = "TAKEN_DOWN";

    // Issue / Abuse Report Statuses
    public static final String REPORT_STATUS_OPEN = "OPEN";
    public static final String REPORT_STATUS_UNDER_REVIEW = "UNDER_REVIEW";
    public static final String REPORT_STATUS_TAKEN_DOWN = "TAKEN_DOWN";
    public static final String REPORT_STATUS_DISMISSED = "DISMISSED";

    // Issue / Abuse Report Severity
    public static final String SEVERITY_HIGH = "HIGH";
    public static final String SEVERITY_MEDIUM = "MEDIUM";
    public static final String SEVERITY_LOW = "LOW";

    // Admin Moderation Action Codes
    public static final String ACTION_NONE = "NONE";
    public static final String ACTION_POST_TAKEN_DOWN = "POST_TAKEN_DOWN";
    public static final String ACTION_POST_RESTORED = "POST_RESTORED";
    public static final String ACTION_POST_DELETED = "POST_DELETED";
    public static final String ACTION_ACCOUNT_DISABLED = "ACCOUNT_DISABLED";
    public static final String ACTION_ACCOUNT_REACTIVATED = "ACCOUNT_REACTIVATED";
    public static final String ACTION_TAKEDOWN_AND_DISABLE = "TAKEDOWN_AND_DISABLE";
    public static final String ACTION_DISMISSED = "DISMISSED";

    // Standardized Post Report Reasons
    public static final String REASON_VIOLENCE = "Violence or Physical Threats";
    public static final String REASON_HARASSMENT = "Harassment or Hate Speech";
    public static final String REASON_GRAPHIC = "Graphic or Disturbing Content";
    public static final String REASON_MISINFO = "Dangerous Misinformation / Hoax";
    public static final String REASON_SPAM = "Spam or Scam";
    public static final String REASON_OTHER = "Other Policy Violation";

    public static final String[] POST_REPORT_REASONS = {
            REASON_VIOLENCE,
            REASON_HARASSMENT,
            REASON_GRAPHIC,
            REASON_MISINFO,
            REASON_SPAM,
            REASON_OTHER
    };

    public static String severityForReason(String reason) {
        if (REASON_VIOLENCE.equals(reason) || REASON_GRAPHIC.equals(reason)) {
            return SEVERITY_HIGH;
        }
        if (REASON_HARASSMENT.equals(reason) || REASON_MISINFO.equals(reason)) {
            return SEVERITY_MEDIUM;
        }
        return SEVERITY_LOW;
    }

    public static String reportStatusLabel(String status) {
        if (REPORT_STATUS_UNDER_REVIEW.equals(status)) return "Under Review";
        if (REPORT_STATUS_TAKEN_DOWN.equals(status)) return "Actioned";
        if (REPORT_STATUS_DISMISSED.equals(status)) return "Dismissed";
        return "Open";
    }

    // Resolution Verification Types
    public static final String RESOLUTION_NONE = "NONE";
    public static final String RESOLUTION_COMMUNITY = "COMMUNITY_CONFIRMED";
    public static final String RESOLUTION_OFFICIAL = "OFFICIAL_VERIFIED";

    // Ranking Categories
    public static final String RANK_OVERALL = "overall";
    public static final String RANK_REPORTERS = "reporter";
    public static final String RANK_HELPERS = "helper";
    public static final String RANK_VERIFIERS = "verifier";

    public static final String[] CATEGORIES = {
            "All",
            "Road Closure",
            "Flood & Weather",
            "Accident",
            "Road Maintenance",
            "Public Event",
            "Emergency"
    };

    public static final String[] POST_CATEGORIES = {
            "Road Closure",
            "Flood & Weather",
            "Accident",
            "Road Maintenance",
            "Public Event",
            "Emergency"
    };

    public static final String[] SOURCES = {
            "Community report",
            "Official public notice",
            "Organizer announcement",
            "Public works notice",
            "Weather authority"
    };

    public static final String[] TIME_PREFERENCES = {
            "Any time",
            "Morning (06:00-12:00)",
            "Afternoon (12:00-18:00)",
            "Evening (18:00-00:00)"
    };

    public static final Map<String, String> CAT_ICONS;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("All", "\uD83C\uDF10");
        m.put("Road Closure", "\uD83D\uDEA7");
        m.put("Flood & Weather", "\uD83C\uDF27\uFE0F");
        m.put("Accident", "\uD83D\uDE91");
        m.put("Road Maintenance", "\uD83D\uDEE0\uFE0F");
        m.put("Public Event", "\uD83C\uDFAA");
        m.put("Emergency", "\uD83C\uDD98");
        CAT_ICONS = Collections.unmodifiableMap(m);
    }

    public static class ReputationLevel {
        public final int min;
        public final int max;
        public final String title;
        public final String badge;
        public final String colorHex;
        public final String bgHex;

        public ReputationLevel(int min, int max, String title, String badge, String colorHex, String bgHex) {
            this.min = min;
            this.max = max;
            this.title = title;
            this.badge = badge;
            this.colorHex = colorHex;
            this.bgHex = bgHex;
        }
    }

    // 6 Community Levels (matches functions/src/config/rewards.js)
    public static final List<ReputationLevel> REPUTATION_LEVELS = Arrays.asList(
            new ReputationLevel(0, 49, "New Neighbor", "\uD83C\uDF31", "#475569", "#F1F5F9"),
            new ReputationLevel(50, 149, "Active Neighbor", "\u2728", "#1D4ED8", "#DBEAFE"),
            new ReputationLevel(150, 349, "Helpful Neighbor", "\uD83E\uDD1D", "#0369A1", "#E0F2FE"),
            new ReputationLevel(350, 699, "Trusted Contributor", "\uD83D\uDEE1\uFE0F", "#1E3A8A", "#E0E7FF"),
            new ReputationLevel(700, 1199, "Community Champion", "\uD83C\uDFC6", "#0F766E", "#CCFBF1"),
            new ReputationLevel(1200, Integer.MAX_VALUE, "Community Hero", "\uD83D\uDC51", "#B45309", "#FEF3C7")
    );

    // 7 Server-Evaluated Achievements (matches functions/src/config/rewards.js)
    public static List<AchievementConfig> getAchievementsConfig() {
        List<AchievementConfig> list = new ArrayList<>();
        list.add(new AchievementConfig(
                "first_reporter", "\uD83D\uDCE2", "First Reporter",
                "Submit your first validated and community-confirmed local report.",
                "Your first local report was confirmed by neighbors!", 0, 1, "confirmed report"));
        list.add(new AchievementConfig(
                "helpful_neighbor", "\uD83E\uDD1D", "Helpful Neighbor",
                "Receive 3 or more qualified helpful comment bonuses from peers.",
                "Neighbors rely on your helpful guidance!", 0, 3, "helpful bonuses"));
        list.add(new AchievementConfig(
                "community_verifier", "\u2705", "Community Verifier",
                "Submit 5 or more valid confirmations on local reports.",
                "Your on-the-ground confirmations keep reports trustworthy!", 0, 5, "confirmations"));
        list.add(new AchievementConfig(
                "problem_solver", "\uD83E\uDDE9", "Problem Solver",
                "Contribute to 2+ resolved reports or verified progress updates.",
                "You help bring community issues all the way to resolution!", 0, 2, "resolutions/updates"));
        list.add(new AchievementConfig(
                "active_contributor", "\uD83D\uDD25", "Active Contributor",
                "Reach 10+ validated community contributions across reports, replies, and checks.",
                "Your steady contributions strengthen local awareness!", 0, 10, "valid contributions"));
        list.add(new AchievementConfig(
                "trusted_reporter", "\uD83D\uDEE1\uFE0F", "Trusted Reporter",
                "Earn 3+ confirmed reports with high Trust Reputation (75+) and zero invalid reports.",
                "Recognized as a highly reliable neighborhood reporter!", 0, 3, "confirmed reports"));
        list.add(new AchievementConfig(
                "community_hero", "\uD83D\uDC51", "Community Hero",
                "Reach Community Hero level (1,200+ pts) with Trusted Member reputation (75+).",
                "You are a pillar of the InfoChain community!", 0, 1200, "points"));
        return list;
    }

    public static String iconForCategory(String category) {
        String icon = CAT_ICONS.get(category);
        return icon != null ? icon : "\uD83D\uDCCC";
    }

    public static String lifecycleLabel(String status, String resolutionType) {
        if (STATUS_TAKEN_DOWN.equals(status)) return "Taken Down";
        if (STATUS_INVALID.equals(status)) return "Invalid";
        if (STATUS_RESOLVED.equals(status)) {
            if (RESOLUTION_OFFICIAL.equals(resolutionType)) return "Officially Resolved";
            if (RESOLUTION_COMMUNITY.equals(resolutionType)) return "Resolved (Confirmed)";
            return "Resolved";
        }
        if (STATUS_IN_PROGRESS.equals(status)) return "In Progress";
        if (STATUS_CONFIRMED.equals(status)) return "Confirmed";
        if (STATUS_EXPIRED.equals(status)) return "Expired";
        return "Open";
    }

    public static String userKeyFor(String name, String email) {
        if (email != null && !email.trim().isEmpty()) {
            return "u_" + email.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_");
        }
        if (name != null && !name.trim().isEmpty()) {
            return "n_" + name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "_");
        }
        return "guest";
    }

    public static List<InfoItem> createSeedInfos() {
        return new ArrayList<>();
    }
}
