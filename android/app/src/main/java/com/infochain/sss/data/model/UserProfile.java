package com.infochain.sss.data.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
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

    public UserProfile() {}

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
        return u;
    }
}
