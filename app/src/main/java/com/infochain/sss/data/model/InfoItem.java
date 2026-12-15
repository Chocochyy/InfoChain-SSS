package com.infochain.sss.data.model;

import com.google.firebase.Timestamp;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class InfoItem {
    public String id;
    public String title;
    public String category;
    public String icon;
    public String location;
    public String start;
    public String end;
    public String audience;
    public String description;
    public String source;
    public String author;
    public String authorKey;
    public String authorUid;
    public String authorEmail;
    public String status = "Active";
    public String lifecycleStatus = Constants.STATUS_OPEN;
    public String resolutionType = Constants.RESOLUTION_NONE;
    public String validationStatus;
    public boolean urgent;
    public boolean verified;
    public String verifiedBy;
    public long verifiedAt;
    public Map<String, Long> likes = new HashMap<>();
    public Map<String, Long> helpfulBy = new HashMap<>();
    public Map<String, Long> confirmedBy = new HashMap<>();
    public Map<String, Long> resolutionConfirmedBy = new HashMap<>();
    public Map<String, Long> invalidFlags = new HashMap<>();
    public List<Map<String, Object>> statusHistory = new ArrayList<>();
    public boolean helpfulAwarded;
    public Map<String, ReplyItem> replies = new HashMap<>();
    public int replyCount = 0;
    public long created;
    public long updatedAt;
    public String mediaUrl;
    public String audioUrl;
    public String videoUrl;

    // Soft-takedown & moderation audit fields (admin-controlled)
    public boolean takenDown = false;
    public String moderationStatus = Constants.MOD_STATUS_ACTIVE;
    public String takedownReason;
    public String takenDownBy;
    public String takenDownByKey;
    public long takenDownAt;
    public List<Map<String, Object>> moderationHistory = new ArrayList<>();

    public InfoItem() {}

    public boolean isTakenDown() {
        return takenDown
                || Constants.MOD_STATUS_TAKEN_DOWN.equals(moderationStatus)
                || Constants.STATUS_TAKEN_DOWN.equals(lifecycleStatus);
    }

    public String getEffectiveLifecycleStatus() {
        if (isTakenDown()) return Constants.STATUS_TAKEN_DOWN;
        if (Constants.STATUS_INVALID.equals(lifecycleStatus)) return Constants.STATUS_INVALID;
        if (Constants.STATUS_RESOLVED.equals(lifecycleStatus)) return Constants.STATUS_RESOLVED;
        if (Constants.STATUS_IN_PROGRESS.equals(lifecycleStatus)) return Constants.STATUS_IN_PROGRESS;
        if (DateTimeUtils.isInfoExpired(this)) return Constants.STATUS_EXPIRED;
        if (Constants.STATUS_CONFIRMED.equals(lifecycleStatus) || verified || getConfirmCount() > 0) {
            return Constants.STATUS_CONFIRMED;
        }
        return Constants.STATUS_OPEN;
    }

    public int getConfirmCount() {
        return confirmedBy != null ? confirmedBy.size() : 0;
    }

    public int getResolutionConfirmCount() {
        return resolutionConfirmedBy != null ? resolutionConfirmedBy.size() : 0;
    }

    public int getInvalidFlagCount() {
        return invalidFlags != null ? invalidFlags.size() : 0;
    }

    public int getDisplayReplyCount() {
        int legacyCount = replies != null ? replies.size() : 0;
        return Math.max(replyCount, legacyCount);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put("title", title);
        map.put("category", category);
        map.put("icon", icon);
        map.put("location", location);
        map.put("start", start);
        map.put("end", end);
        map.put("audience", audience);
        map.put("description", description);
        map.put("source", source);
        map.put("author", author);
        map.put("authorKey", authorKey);
        map.put("authorUid", authorUid);
        map.put("status", status != null ? status : "Active");
        map.put("lifecycleStatus", lifecycleStatus != null ? lifecycleStatus : Constants.STATUS_OPEN);
        map.put("resolutionType", resolutionType != null ? resolutionType : Constants.RESOLUTION_NONE);
        map.put("urgent", urgent);
        map.put("verified", verified);
        if (verifiedBy != null) map.put("verifiedBy", verifiedBy);
        if (verifiedAt > 0) map.put("verifiedAt", verifiedAt);
        map.put("likes", likes != null ? likes : new HashMap<String, Long>());
        map.put("helpfulBy", helpfulBy != null ? helpfulBy : new HashMap<String, Long>());
        map.put("confirmedBy", confirmedBy != null ? confirmedBy : new HashMap<String, Long>());
        map.put("resolutionConfirmedBy", resolutionConfirmedBy != null ? resolutionConfirmedBy : new HashMap<String, Long>());
        map.put("invalidFlags", invalidFlags != null ? invalidFlags : new HashMap<String, Long>());
        map.put("statusHistory", statusHistory != null ? statusHistory : new ArrayList<>());
        map.put("helpfulAwarded", helpfulAwarded);
        map.put("replies", new HashMap<String, Object>());
        map.put("replyCount", replyCount);
        map.put("created", created);
        map.put("mediaUrl", mediaUrl);
        map.put("audioUrl", audioUrl);
        map.put("videoUrl", videoUrl);
        if (takenDown || Constants.MOD_STATUS_TAKEN_DOWN.equals(moderationStatus)) {
            map.put("takenDown", takenDown);
            map.put("moderationStatus", moderationStatus != null ? moderationStatus : Constants.MOD_STATUS_TAKEN_DOWN);
            if (takedownReason != null) map.put("takedownReason", takedownReason);
            if (takenDownBy != null) map.put("takenDownBy", takenDownBy);
            if (takenDownByKey != null) map.put("takenDownByKey", takenDownByKey);
            if (takenDownAt > 0) map.put("takenDownAt", takenDownAt);
        }
        if (moderationHistory != null && !moderationHistory.isEmpty()) {
            map.put("moderationHistory", moderationHistory);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    public static InfoItem fromMap(String docId, Map<String, Object> map) {
        InfoItem i = new InfoItem();
        if (map == null) return i;
        i.id = str(map.get("id"), docId);
        i.title = str(map.get("title"), "");
        i.category = str(map.get("category"), "Road Closure");
        i.icon = str(map.get("icon"), Constants.iconForCategory(i.category));
        i.location = str(map.get("location"), "");
        i.start = str(map.get("start"), "");
        i.end = str(map.get("end"), "");
        i.audience = str(map.get("audience"), "");
        i.description = str(map.get("description"), "");
        i.source = str(map.get("source"), "Community report");
        i.author = str(map.get("author"), "Community");
        i.authorKey = str(map.get("authorKey"), null);
        i.authorUid = str(map.get("authorUid"), null);
        i.authorEmail = str(map.get("authorEmail"), null);
        i.status = str(map.get("status"), "Active");
        i.urgent = toBool(map.get("urgent"));
        i.verified = toBool(map.get("verified"));
        i.verifiedBy = str(map.get("verifiedBy"), null);
        i.verifiedAt = toLong(map.get("verifiedAt"), 0L);
        i.lifecycleStatus = str(map.get("lifecycleStatus"), i.verified ? Constants.STATUS_CONFIRMED : Constants.STATUS_OPEN);
        i.resolutionType = str(map.get("resolutionType"), Constants.RESOLUTION_NONE);
        i.validationStatus = str(map.get("validationStatus"), null);
        i.helpfulAwarded = toBool(map.get("helpfulAwarded"));
        i.created = toLong(map.get("created"), System.currentTimeMillis());
        i.updatedAt = toLong(map.get("updatedAt"), 0L);
        i.mediaUrl = str(map.get("mediaUrl"), null);
        i.audioUrl = str(map.get("audioUrl"), null);
        i.videoUrl = str(map.get("videoUrl"), null);
        i.replyCount = (int) toLong(map.get("replyCount"), 0L);

        i.takenDown = toBool(map.get("takenDown"));
        i.moderationStatus = str(map.get("moderationStatus"),
                i.takenDown ? Constants.MOD_STATUS_TAKEN_DOWN : Constants.MOD_STATUS_ACTIVE);
        if (Constants.MOD_STATUS_TAKEN_DOWN.equals(i.moderationStatus)) {
            i.takenDown = true;
        }
        i.takedownReason = str(map.get("takedownReason"), null);
        i.takenDownBy = str(map.get("takenDownBy"), null);
        i.takenDownByKey = str(map.get("takenDownByKey"), null);
        i.takenDownAt = toLong(map.get("takenDownAt"), 0L);

        Object rawModHist = map.get("moderationHistory");
        if (rawModHist instanceof List) {
            List<Map<String, Object>> mHist = new ArrayList<>();
            for (Object entry : (List<?>) rawModHist) {
                if (entry instanceof Map) {
                    mHist.add((Map<String, Object>) entry);
                }
            }
            i.moderationHistory = mHist;
        }

        i.likes = toLongMap(map.get("likes"));
        i.helpfulBy = toLongMap(map.get("helpfulBy"));
        i.confirmedBy = toLongMap(map.get("confirmedBy"));
        i.resolutionConfirmedBy = toLongMap(map.get("resolutionConfirmedBy"));
        i.invalidFlags = toLongMap(map.get("invalidFlags"));

        Object rawHist = map.get("statusHistory");
        if (rawHist instanceof List) {
            List<Map<String, Object>> hist = new ArrayList<>();
            for (Object entry : (List<?>) rawHist) {
                if (entry instanceof Map) {
                    hist.add((Map<String, Object>) entry);
                }
            }
            i.statusHistory = hist;
        }

        // Keep legacy embedded replies read-only for backward compatibility during migration
        Map<String, ReplyItem> repOut = new HashMap<>();
        Object rawReps = map.get("replies");
        if (rawReps instanceof Map) {
            Map<?, ?> rawMap = (Map<?, ?>) rawReps;
            for (Map.Entry<?, ?> e : rawMap.entrySet()) {
                if (e.getKey() != null && e.getValue() instanceof Map) {
                    String k = String.valueOf(e.getKey());
                    ReplyItem r = ReplyItem.fromMap(k, (Map<String, Object>) e.getValue());
                    r.infoId = i.id;
                    repOut.put(k, r);
                }
            }
        }
        i.replies = repOut;
        return i;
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

    private static Map<String, Long> toLongMap(Object o) {
        Map<String, Long> out = new HashMap<>();
        if (o instanceof Map) {
            Map<?, ?> raw = (Map<?, ?>) o;
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                if (e.getKey() != null) {
                    Object v = e.getValue();
                    if (v instanceof Boolean) {
                        if ((Boolean) v) out.put(String.valueOf(e.getKey()), 1L);
                    } else {
                        out.put(String.valueOf(e.getKey()), toLong(v, 1L));
                    }
                }
            }
        }
        return out;
    }
}
