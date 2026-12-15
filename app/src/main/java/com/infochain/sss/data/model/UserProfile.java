package com.infochain.sss.data.model;

import com.google.firebase.Timestamp;
import com.infochain.sss.util.Constants;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class UserProfile {
    public String userKey;
    public String uid;
    public String name = "Guest User";
    public String email = "";
    public String location = "Cikarang";
    public String timePreference = "Any time";
    public List<String> categories = new ArrayList<>(
            Arrays.asList("Road Closure", "Flood & Weather", "Accident"));
    public String avatarUrl;
    public long joinedAt;
    public long updatedAt;

    // Server/admin-managed access & moderation fields (never written by regular user toMap())
    public String role = Constants.ROLE_USER;
    public boolean disabled = false;
    public String disabledReason;
    public long disabledAt;
    public String disabledBy;

    public UserProfile() {}

    public boolean isAdmin() {
        return role != null && Constants.ROLE_ADMIN.equalsIgnoreCase(role.trim());
    }

    public boolean isDisabled() {
        return disabled;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("userKey", userKey);
        map.put("uid", uid);
        map.put("name", name);
        map.put("avatarUrl", avatarUrl);
        map.put("location", location);
        map.put("categories", categories != null ? categories : new ArrayList<String>());
        map.put("timePreference", timePreference);
        map.put("joinedAt", joinedAt > 0 ? joinedAt : System.currentTimeMillis());
        map.put("updatedAt", System.currentTimeMillis());
        return map;
    }

    @SuppressWarnings("unchecked")
    public static UserProfile fromMap(String docId, Map<String, Object> map) {
        UserProfile u = new UserProfile();
        u.userKey = docId;
        if (map == null) return u;
        if (map.get("uid") != null) u.uid = String.valueOf(map.get("uid"));
        if (map.get("name") != null) u.name = String.valueOf(map.get("name"));
        if (map.get("email") != null) u.email = String.valueOf(map.get("email"));
        if (map.get("avatarUrl") != null) u.avatarUrl = String.valueOf(map.get("avatarUrl"));
        if (map.get("location") != null) u.location = String.valueOf(map.get("location"));
        if (map.get("timePreference") != null) u.timePreference = String.valueOf(map.get("timePreference"));
        if (map.get("categories") instanceof List) {
            List<?> raw = (List<?>) map.get("categories");
            List<String> cats = new ArrayList<>();
            for (Object item : raw) {
                if (item != null) cats.add(String.valueOf(item));
            }
            u.categories = cats;
        }
        if (map.get("joinedAt") instanceof Number) u.joinedAt = ((Number) map.get("joinedAt")).longValue();
        if (map.get("updatedAt") instanceof Number) u.updatedAt = ((Number) map.get("updatedAt")).longValue();
        if (map.get("role") != null) {
            u.role = String.valueOf(map.get("role")).trim().toLowerCase(Locale.ROOT);
        }
        if (map.get("disabled") instanceof Boolean) {
            u.disabled = (Boolean) map.get("disabled");
        }
        if (map.get("disabledReason") != null) {
            u.disabledReason = String.valueOf(map.get("disabledReason"));
        }
        Object dAt = map.get("disabledAt");
        if (dAt instanceof Number) {
            u.disabledAt = ((Number) dAt).longValue();
        } else if (dAt instanceof Timestamp) {
            u.disabledAt = ((Timestamp) dAt).toDate().getTime();
        }
        if (map.get("disabledBy") != null) {
            u.disabledBy = String.valueOf(map.get("disabledBy"));
        }
        return u;
    }
}
