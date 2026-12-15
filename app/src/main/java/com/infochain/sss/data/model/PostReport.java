package com.infochain.sss.data.model;

import com.google.firebase.Timestamp;
import com.infochain.sss.util.Constants;

import java.util.HashMap;
import java.util.Map;

/**
 * Represents a user-submitted or auto-flagged safety/violence report against a community post.
 * Stored in Firestore under `postReports/{reportId}` so moderators retain full snapshots even
 * if the target post is soft-taken-down or permanently deleted.
 */
public class PostReport {
    public String id;
    public String infoId;
    public String infoTitle;
    public String infoDescriptionSnapshot;
    public String infoCategory;
    public String infoLocation;

    public String postAuthorName;
    public String postAuthorKey;
    public String postAuthorUid;

    public String reporterName;
    public String reporterKey;
    public String reporterUid;

    public String reason = Constants.REASON_VIOLENCE;
    public String details = "";
    public boolean autoFlagged = false;
    public String severity = Constants.SEVERITY_HIGH;
    public String status = Constants.REPORT_STATUS_OPEN;

    public long createdAt;
    public long updatedAt;

    public String reviewedBy;
    public String reviewedByKey;
    public long reviewedAt;
    public String resolutionNote;
    public String actionTaken = Constants.ACTION_NONE;

    public PostReport() {}

    public boolean isOpen() {
        return Constants.REPORT_STATUS_OPEN.equals(status)
                || Constants.REPORT_STATUS_UNDER_REVIEW.equals(status);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put("infoId", infoId);
        map.put("infoTitle", infoTitle != null ? infoTitle : "");
        map.put("infoDescriptionSnapshot", infoDescriptionSnapshot != null ? infoDescriptionSnapshot : "");
        map.put("infoCategory", infoCategory != null ? infoCategory : "");
        map.put("infoLocation", infoLocation != null ? infoLocation : "");

        map.put("postAuthorName", postAuthorName != null ? postAuthorName : "");
        map.put("postAuthorKey", postAuthorKey != null ? postAuthorKey : "");
        map.put("postAuthorUid", postAuthorUid != null ? postAuthorUid : "");

        map.put("reporterName", reporterName != null ? reporterName : "");
        map.put("reporterKey", reporterKey != null ? reporterKey : "");
        map.put("reporterUid", reporterUid != null ? reporterUid : "");

        map.put("reason", reason != null ? reason : Constants.REASON_VIOLENCE);
        map.put("details", details != null ? details : "");
        map.put("autoFlagged", autoFlagged);
        map.put("severity", severity != null ? severity : Constants.severityForReason(reason));
        map.put("status", status != null ? status : Constants.REPORT_STATUS_OPEN);

        long now = System.currentTimeMillis();
        map.put("createdAt", createdAt > 0 ? createdAt : now);
        map.put("updatedAt", updatedAt > 0 ? updatedAt : now);

        if (reviewedBy != null) map.put("reviewedBy", reviewedBy);
        if (reviewedByKey != null) map.put("reviewedByKey", reviewedByKey);
        if (reviewedAt > 0) map.put("reviewedAt", reviewedAt);
        if (resolutionNote != null) map.put("resolutionNote", resolutionNote);
        map.put("actionTaken", actionTaken != null ? actionTaken : Constants.ACTION_NONE);
        return map;
    }

    public static PostReport fromMap(String docId, Map<String, Object> map) {
        PostReport r = new PostReport();
        if (map == null) {
            r.id = docId;
            return r;
        }
        r.id = str(map.get("id"), docId);
        r.infoId = str(map.get("infoId"), "");
        r.infoTitle = str(map.get("infoTitle"), "");
        r.infoDescriptionSnapshot = str(map.get("infoDescriptionSnapshot"), "");
        r.infoCategory = str(map.get("infoCategory"), "");
        r.infoLocation = str(map.get("infoLocation"), "");

        r.postAuthorName = str(map.get("postAuthorName"), "Community Member");
        r.postAuthorKey = str(map.get("postAuthorKey"), "");
        r.postAuthorUid = str(map.get("postAuthorUid"), "");

        r.reporterName = str(map.get("reporterName"), "Community Member");
        r.reporterKey = str(map.get("reporterKey"), "");
        r.reporterUid = str(map.get("reporterUid"), "");

        r.reason = str(map.get("reason"), Constants.REASON_VIOLENCE);
        r.details = str(map.get("details"), "");
        r.autoFlagged = toBool(map.get("autoFlagged"));
        r.severity = str(map.get("severity"), Constants.severityForReason(r.reason));
        r.status = str(map.get("status"), Constants.REPORT_STATUS_OPEN);

        r.createdAt = toLong(map.get("createdAt"), 0L);
        r.updatedAt = toLong(map.get("updatedAt"), r.createdAt);

        r.reviewedBy = str(map.get("reviewedBy"), null);
        r.reviewedByKey = str(map.get("reviewedByKey"), null);
        r.reviewedAt = toLong(map.get("reviewedAt"), 0L);
        r.resolutionNote = str(map.get("resolutionNote"), null);
        r.actionTaken = str(map.get("actionTaken"), Constants.ACTION_NONE);
        return r;
    }

    private static String str(Object o, String fallback) {
        return o != null ? String.valueOf(o) : fallback;
    }

    private static boolean toBool(Object o) {
        return (o instanceof Boolean) && (Boolean) o;
    }

    private static long toLong(Object o, long fallback) {
        if (o instanceof Number) return ((Number) o).longValue();
        if (o instanceof Timestamp) return ((Timestamp) o).toDate().getTime();
        try {
            return o != null ? Long.parseLong(String.valueOf(o)) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }
}
