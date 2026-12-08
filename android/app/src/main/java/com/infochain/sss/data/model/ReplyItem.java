package com.infochain.sss.data.model;

import com.google.firebase.Timestamp;

import java.util.HashMap;
import java.util.Map;

public class ReplyItem {
    public String id;
    public String infoId;
    public String text;
    public String author;
    public String authorKey;
    public String authorUid;
    public long created;
    public long updatedAt;
    public boolean isValid = true;
    public boolean isProgressUpdate = false;
    public boolean commentValid = true;
    public boolean commentRewarded = false;
    public String validationNote;
    public Map<String, Long> likes = new HashMap<>();
    public Map<String, Long> helpfulBy = new HashMap<>();
    public boolean helpfulAwarded = false;

    public ReplyItem() {}

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        if (infoId != null) map.put("infoId", infoId);
        map.put("text", text);
        map.put("author", author);
        map.put("authorKey", authorKey);
        if (authorUid != null) map.put("authorUid", authorUid);
        map.put("created", created);
        if (updatedAt > 0) map.put("updatedAt", updatedAt);
        map.put("isValid", isValid);
        map.put("isProgressUpdate", isProgressUpdate);
        map.put("likes", likes != null ? likes : new HashMap<String, Long>());
        map.put("helpfulBy", helpfulBy != null ? helpfulBy : new HashMap<String, Long>());
        map.put("helpfulAwarded", helpfulAwarded);
        return map;
    }

    @SuppressWarnings("unchecked")
    public static ReplyItem fromMap(String idKey, Map<String, Object> map) {
        ReplyItem r = new ReplyItem();
        if (map == null) return r;
        r.id = str(map.get("id"), idKey);
        r.infoId = str(map.get("infoId"), null);
        r.text = str(map.get("text"), "");
        r.author = str(map.get("author"), "Community Member");
        r.authorKey = str(map.get("authorKey"), null);
        r.authorUid = str(map.get("authorUid"), null);
        r.created = toLong(map.get("created"), System.currentTimeMillis());
        r.updatedAt = toLong(map.get("updatedAt"), 0L);
        Object validObj = map.get("isValid");
        r.isValid = !(validObj instanceof Boolean) || (Boolean) validObj;
        Object progObj = map.get("isProgressUpdate");
        r.isProgressUpdate = (progObj instanceof Boolean) && (Boolean) progObj;
        Object cValidObj = map.get("commentValid");
        r.commentValid = !(cValidObj instanceof Boolean) || (Boolean) cValidObj;
        Object cRewObj = map.get("commentRewarded");
        r.commentRewarded = (cRewObj instanceof Boolean) && (Boolean) cRewObj;
        r.validationNote = str(map.get("validationNote"), null);
        Object haObj = map.get("helpfulAwarded");
        r.helpfulAwarded = (haObj instanceof Boolean) && (Boolean) haObj;
        r.likes = toLongMap(map.get("likes"));
        r.helpfulBy = toLongMap(map.get("helpfulBy"));
        return r;
    }

    private static String str(Object o, String fallback) {
        return o != null ? String.valueOf(o) : fallback;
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
