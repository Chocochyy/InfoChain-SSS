package com.infochain.sss.data.model;

import com.google.firebase.Timestamp;
import com.infochain.sss.util.DateTimeUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * Mirrors server-computed `userStats/{userKey}` documents written exclusively by Cloud Functions.
 */
public class UserStatsDoc {
    public String userKey;
    public int totalPoints;
    public int weeklyPoints;
    public int monthlyPoints;
    public long updatedAtMs;
    public String levelId;
    public String levelName;
    public int trustScore = 50;
    public String trustTier = "Building Trust";
    public int validReportsCount;
    public int confirmedReportsCount;
    public int invalidReportsCount;
    public int resolvedReportsCount;
    public int validCommentsCount;
    public int helpfulCommentsReceived;
    public int validConfirmationsCount;
    public int verifiedProgressCount;
    public int reversalsCount;
    public Map<String, Integer> categoryScores = new HashMap<>();

    public UserStatsDoc() {}

    @SuppressWarnings("unchecked")
    public static UserStatsDoc fromMap(String docId, Map<String, Object> map) {
        UserStatsDoc s = new UserStatsDoc();
        s.userKey = docId;
        if (map == null) return s;
        s.totalPoints = toInt(map.get("totalPoints"), 0);
        s.weeklyPoints = toInt(map.get("weeklyPoints"), 0);
        s.monthlyPoints = toInt(map.get("monthlyPoints"), 0);
        if (map.get("levelId") != null) s.levelId = String.valueOf(map.get("levelId"));
        if (map.get("levelName") != null) s.levelName = String.valueOf(map.get("levelName"));
        s.trustScore = toInt(map.get("trustScore"), 50);
        if (map.get("trustTier") != null) s.trustTier = String.valueOf(map.get("trustTier"));
        s.validReportsCount = toInt(map.get("validReportsCount"), 0);
        s.confirmedReportsCount = toInt(map.get("confirmedReportsCount"), 0);
        s.invalidReportsCount = toInt(map.get("invalidReportsCount"), 0);
        s.resolvedReportsCount = toInt(map.get("resolvedReportsCount"), 0);
        s.validCommentsCount = toInt(map.get("validCommentsCount"), 0);
        s.helpfulCommentsReceived = toInt(map.get("helpfulCommentsReceived"), 0);
        s.validConfirmationsCount = toInt(map.get("validConfirmationsCount"), 0);
        s.verifiedProgressCount = toInt(map.get("verifiedProgressCount"), 0);
        s.reversalsCount = toInt(map.get("reversalsCount"), 0);
        Object rawUpdated = map.get("serverUpdatedAt");
        if (rawUpdated instanceof Timestamp) {
            s.updatedAtMs = ((Timestamp) rawUpdated).toDate().getTime();
        } else if (map.get("updatedAt") instanceof Number) {
            s.updatedAtMs = ((Number) map.get("updatedAt")).longValue();
        } else if (map.get("updatedAt") instanceof String) {
            s.updatedAtMs = DateTimeUtils.parseIsoMillis((String) map.get("updatedAt"));
        }

        Object rawCats = map.get("categoryScores");
        if (rawCats instanceof Map) {
            Map<?, ?> cm = (Map<?, ?>) rawCats;
            for (Map.Entry<?, ?> e : cm.entrySet()) {
                if (e.getKey() != null) {
                    s.categoryScores.put(String.valueOf(e.getKey()), toInt(e.getValue(), 0));
                }
            }
        }
        return s;
    }

    private static int toInt(Object o, int fallback) {
        if (o instanceof Number) return ((Number) o).intValue();
        try {
            return o != null ? Integer.parseInt(String.valueOf(o)) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }
}
