package com.infochain.sss.data.model;

import com.google.firebase.Timestamp;

import java.util.HashMap;
import java.util.Map;

public class LedgerTransaction {
    public String id;
    public String userId;
    public String userKey;
    public String userName;
    public String type; // valid_report | valid_comment | helpful_comment_bonus | valid_confirmation | verified_progress_update | resolution_bonus | reversal | legacy types
    public String contributionType;
    public int points;
    public String targetType;
    public String targetId;
    public String reportId;
    public String replyId;
    public String achievementId;
    public String actorKey;
    public String actorUid;
    public String reason;
    public String validationSource;
    public String reversalRef;
    public boolean legacy;
    public long createdAt;

    public LedgerTransaction() {}

    public String getEffectiveType() {
        if (contributionType != null && !contributionType.isEmpty()) return contributionType;
        return type != null ? type : "contribution";
    }

    public String getEffectiveReportId() {
        if (reportId != null && !reportId.isEmpty()) return reportId;
        return targetId;
    }

    public boolean isReversal() {
        return points < 0 || "reversal".equals(getEffectiveType());
    }

    public String getDisplayLabel() {
        if (reason != null && !reason.trim().isEmpty()) {
            return reason.trim();
        }
        String t = getEffectiveType();
        switch (t) {
            case "valid_report":
                return "Validated & confirmed local report";
            case "valid_comment":
            case "reply":
                return "Informative community comment";
            case "helpful_comment_bonus":
            case "reply_helpful":
            case "helpful":
                return "Helpful contribution bonus";
            case "valid_confirmation":
            case "verified":
                return "Valid report confirmation";
            case "verified_progress_update":
                return "Verified progress update";
            case "resolution_bonus":
                return "Confirmed report resolution bonus";
            case "reversal":
                return "Reward reversal";
            case "like":
                return "Legacy upvote reward";
            case "achievement":
                return "Legacy achievement bonus";
            default:
                return "Community contribution";
        }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put("userKey", userKey);
        map.put("userName", userName);
        map.put("type", getEffectiveType());
        map.put("contributionType", getEffectiveType());
        map.put("points", points);
        map.put("targetType", targetType);
        map.put("targetId", getEffectiveReportId());
        map.put("reportId", getEffectiveReportId());
        if (replyId != null) map.put("replyId", replyId);
        if (achievementId != null) map.put("achievementId", achievementId);
        map.put("actorKey", actorKey);
        if (actorUid != null) map.put("actorUid", actorUid);
        if (reason != null) map.put("reason", reason);
        if (validationSource != null) map.put("validationSource", validationSource);
        if (reversalRef != null) map.put("reversalRef", reversalRef);
        map.put("legacy", legacy);
        map.put("createdAt", createdAt);
        return map;
    }

    public static LedgerTransaction fromMap(String docId, Map<String, Object> map) {
        LedgerTransaction tx = new LedgerTransaction();
        tx.id = docId;
        if (map == null) return tx;
        if (map.get("id") != null) tx.id = String.valueOf(map.get("id"));
        if (map.get("userId") != null) tx.userId = String.valueOf(map.get("userId"));
        if (map.get("userKey") != null) tx.userKey = String.valueOf(map.get("userKey"));
        if (map.get("userName") != null) tx.userName = String.valueOf(map.get("userName"));
        if (map.get("type") != null) tx.type = String.valueOf(map.get("type"));
        if (map.get("contributionType") != null) tx.contributionType = String.valueOf(map.get("contributionType"));
        if (map.get("points") instanceof Number) tx.points = ((Number) map.get("points")).intValue();
        if (map.get("targetType") != null) tx.targetType = String.valueOf(map.get("targetType"));
        if (map.get("targetId") != null) tx.targetId = String.valueOf(map.get("targetId"));
        if (map.get("reportId") != null) tx.reportId = String.valueOf(map.get("reportId"));
        if (map.get("replyId") != null) tx.replyId = String.valueOf(map.get("replyId"));
        if (map.get("achievementId") != null) tx.achievementId = String.valueOf(map.get("achievementId"));
        if (map.get("actorKey") != null) tx.actorKey = String.valueOf(map.get("actorKey"));
        if (map.get("actorUid") != null) tx.actorUid = String.valueOf(map.get("actorUid"));
        if (map.get("reason") != null) tx.reason = String.valueOf(map.get("reason"));
        if (map.get("validationSource") != null) tx.validationSource = String.valueOf(map.get("validationSource"));
        if (map.get("reversalRef") != null) tx.reversalRef = String.valueOf(map.get("reversalRef"));
        if (map.get("legacy") instanceof Boolean) tx.legacy = (Boolean) map.get("legacy");

        Object createdObj = map.get("createdAt");
        if (createdObj == null) createdObj = map.get("timestamp");
        if (createdObj instanceof Number) tx.createdAt = ((Number) createdObj).longValue();
        else if (createdObj instanceof Timestamp) tx.createdAt = ((Timestamp) createdObj).toDate().getTime();
        return tx;
    }
}
