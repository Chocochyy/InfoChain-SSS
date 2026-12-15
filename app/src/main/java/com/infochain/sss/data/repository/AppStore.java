package com.infochain.sss.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.infochain.sss.InfoChainApp;
import com.infochain.sss.data.engine.ContributionEngine;
import com.infochain.sss.data.model.AchievementConfig;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.LedgerTransaction;
import com.infochain.sss.data.model.ReplyItem;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.model.UserStatsDoc;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONArray;

public class AppStore {

    public interface StateListener {
        void onStateChanged();
    }

    public interface AchievementUnlockListener {
        void onAchievementUnlocked(AchievementConfig achievement);
    }

    public interface ActionResult {
        void onResult(boolean ok, String message);
    }

    public enum ConnStatus {
        CONNECTING,
        LIVE,
        PERMISSION_DENIED,
        UNAUTHENTICATED,
        OFFLINE_NETWORK,
        SYNC_ERROR
    }

    private static final AppStore INSTANCE = new AppStore();
    private static final String PREFS_NAME = "infochain_prefs";

    private final AuthRepository authRepo = new AuthRepository();
    private final FirestoreRepository firestoreRepo = new FirestoreRepository();
    private final StorageRepository storageRepo = new StorageRepository();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final List<StateListener> listeners = new CopyOnWriteArrayList<>();
    private final List<AchievementUnlockListener> achievementListeners = new CopyOnWriteArrayList<>();

    private Context appContext;
    private SharedPreferences prefs;
    private boolean initialized = false;
    private boolean listenersStarted = false;

    private final List<InfoItem> infos = new CopyOnWriteArrayList<>();
    private final Map<String, UserProfile> publicUsers = new HashMap<>();
    private final Map<String, UserStatsDoc> serverStatsMap = new HashMap<>();
    private final Map<String, LedgerTransaction> ledgerMap = new HashMap<>();
    private final Map<String, Map<String, Object>> unlockedAchievements = new HashMap<>();
    private final Set<String> seenUnlockedAchievements = new HashSet<>();
    private boolean achievementsSeeded = false;
    private final Map<String, List<ReplyItem>> repliesByInfoId = new ConcurrentHashMap<>();
    private final Map<String, ListenerRegistration> replyRegs = new ConcurrentHashMap<>();
    private final Map<String, Long> lastReplyAtByUser = new HashMap<>();
    private final Set<String> inFlightOps = Collections.synchronizedSet(new HashSet<>());

    private UserProfile currentProfile = new UserProfile();
    private boolean connError = false;
    private ConnStatus connStatus = ConnStatus.CONNECTING;
    private String connErrorMessage = null;
    private boolean loading = true;
    private int pendingRankingTab = -1;

    private ListenerRegistration infosReg;
    private ListenerRegistration usersReg;
    private ListenerRegistration userStatsReg;
    private ListenerRegistration ledgerReg;
    private ListenerRegistration achReg;

    private AppStore() {}

    public static AppStore getInstance() {
        return INSTANCE;
    }

    public void init(Context context) {
        if (initialized) return;
        initialized = true;
        appContext = context.getApplicationContext();
        prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadLocalProfile();
        infos.clear();
        reconcileLedger();

        FirebaseUser fbUser = authRepo.getCurrentUser();
        if (fbUser != null && authRepo.isEmailVerifiedOrOAuth(fbUser)) {
            applyFirebaseUser(fbUser);
        } else {
            loading = false;
        }
    }

    public AuthRepository getAuthRepo() { return authRepo; }
    public FirestoreRepository getFirestoreRepo() { return firestoreRepo; }
    public StorageRepository getStorageRepo() { return storageRepo; }

    public void addListener(StateListener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(StateListener l) {
        listeners.remove(l);
    }

    public void addAchievementListener(AchievementUnlockListener l) {
        if (l != null && !achievementListeners.contains(l)) achievementListeners.add(l);
    }

    public void removeAchievementListener(AchievementUnlockListener l) {
        achievementListeners.remove(l);
    }

    private void notifyChanged() {
        mainHandler.post(() -> {
            for (StateListener l : listeners) {
                l.onStateChanged();
            }
        });
    }

    private void notifyAchievementUnlocked(AchievementConfig cfg) {
        mainHandler.post(() -> {
            for (AchievementUnlockListener l : achievementListeners) {
                l.onAchievementUnlocked(cfg);
            }
        });
    }

    public boolean isLoggedIn() {
        return authRepo.getCurrentUser() != null;
    }

    public boolean isVerifiedSession() {
        return authRepo.isEmailVerifiedOrOAuth(authRepo.getCurrentUser());
    }

    public void applyFirebaseUser(FirebaseUser user) {
        if (user == null || !authRepo.isEmailVerifiedOrOAuth(user)) return;
        String email = user.getEmail() != null ? user.getEmail().trim() : "";
        String name = user.getDisplayName();
        if (name == null || name.trim().isEmpty()) {
            name = email.contains("@") ? email.substring(0, email.indexOf('@')) : "Community Member";
        }
        boolean switchedUser = currentProfile.uid != null && !currentProfile.uid.equals(user.getUid());
        if (switchedUser) {
            stopCloudSync();
            currentProfile = new UserProfile();
            infos.clear();
            publicUsers.clear();
            serverStatsMap.clear();
            ledgerMap.clear();
            unlockedAchievements.clear();
            seenUnlockedAchievements.clear();
            achievementsSeeded = false;
            repliesByInfoId.clear();
            lastReplyAtByUser.clear();
            inFlightOps.clear();
        }
        currentProfile.uid = user.getUid();
        currentProfile.email = email;
        currentProfile.name = name.trim();
        currentProfile.userKey = Constants.userKeyFor(currentProfile.name, email);
        if (currentProfile.avatarUrl == null && user.getPhotoUrl() != null) {
            currentProfile.avatarUrl = user.getPhotoUrl().toString();
        }
        if (prefs != null) {
            prefs.edit().putBoolean("is_logged_in", true).apply();
        }
        saveLocalProfile();
        syncCurrentUserToCloud();
        startCloudSync();
        notifyChanged();
    }

    public void signOut(Context context) {
        stopCloudSync();
        authRepo.signOut(context);
        currentProfile = new UserProfile();
        infos.clear();
        publicUsers.clear();
        serverStatsMap.clear();
        ledgerMap.clear();
        unlockedAchievements.clear();
        seenUnlockedAchievements.clear();
        achievementsSeeded = false;
        repliesByInfoId.clear();
        lastReplyAtByUser.clear();
        inFlightOps.clear();
        connError = false;
        connStatus = ConnStatus.UNAUTHENTICATED;
        connErrorMessage = null;
        loading = false;
        if (prefs != null) {
            prefs.edit().clear().apply();
        }
        notifyChanged();
    }

    public void stopCloudSync() {
        if (infosReg != null) { infosReg.remove(); infosReg = null; }
        if (usersReg != null) { usersReg.remove(); usersReg = null; }
        if (userStatsReg != null) { userStatsReg.remove(); userStatsReg = null; }
        if (ledgerReg != null) { ledgerReg.remove(); ledgerReg = null; }
        if (achReg != null) { achReg.remove(); achReg = null; }
        for (ListenerRegistration reg : replyRegs.values()) {
            if (reg != null) reg.remove();
        }
        replyRegs.clear();
        listenersStarted = false;
    }

    public void startCloudSync() {
        if (listenersStarted || !InfoChainApp.isFirebaseReady()) {
            loading = false;
            notifyChanged();
            return;
        }
        listenersStarted = true;
        connStatus = ConnStatus.CONNECTING;
        connErrorMessage = null;

        infosReg = firestoreRepo.subscribeToInfos(new FirestoreRepository.DataListener<List<InfoItem>>() {
            @Override
            public void onData(List<InfoItem> data) {
                loading = false;
                connError = false;
                connStatus = ConnStatus.LIVE;
                connErrorMessage = null;
                infos.clear();
                if (data != null) {
                    infos.addAll(data);
                }
                reconcileLedger();
                notifyChanged();
            }

            @Override
            public void onError(Exception e) {
                loading = false;
                connError = true;
                if (!isNetworkAvailable()) {
                    connStatus = ConnStatus.OFFLINE_NETWORK;
                    connErrorMessage = "Network offline. Changes will resume once connected.";
                } else if (e instanceof FirebaseFirestoreException) {
                    FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
                    if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        connStatus = ConnStatus.PERMISSION_DENIED;
                        connErrorMessage = "Access denied by Firestore rules. Verify your email or sign in again.";
                    } else if (code == FirebaseFirestoreException.Code.UNAUTHENTICATED) {
                        connStatus = ConnStatus.UNAUTHENTICATED;
                        connErrorMessage = "Session expired. Please sign in again.";
                    } else if (code == FirebaseFirestoreException.Code.UNAVAILABLE
                            || code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) {
                        connStatus = ConnStatus.OFFLINE_NETWORK;
                        connErrorMessage = "Network offline. Changes will resume once connected.";
                    } else {
                        connStatus = ConnStatus.SYNC_ERROR;
                        connErrorMessage = e.getMessage();
                    }
                } else {
                    connStatus = ConnStatus.SYNC_ERROR;
                    connErrorMessage = e != null ? e.getMessage() : "Sync error";
                }
                notifyChanged();
            }
        });

        usersReg = firestoreRepo.subscribeToPublicUsers(new FirestoreRepository.DataListener<Map<String, UserProfile>>() {
            @Override
            public void onData(Map<String, UserProfile> data) {
                publicUsers.clear();
                publicUsers.putAll(data);
                String myKey = getCurrentUserKey();
                UserProfile cloudMe = data.get(myKey);
                if (cloudMe != null && isLoggedIn()) {
                    if (cloudMe.name != null && !cloudMe.name.isEmpty()) currentProfile.name = cloudMe.name;
                    if (cloudMe.avatarUrl != null) currentProfile.avatarUrl = cloudMe.avatarUrl;
                    if (cloudMe.location != null && !cloudMe.location.isEmpty()) currentProfile.location = cloudMe.location;
                    if (cloudMe.timePreference != null && !cloudMe.timePreference.isEmpty()) currentProfile.timePreference = cloudMe.timePreference;
                    if (cloudMe.categories != null && !cloudMe.categories.isEmpty()) {
                        currentProfile.categories = new ArrayList<>(cloudMe.categories);
                    }
                    saveLocalProfile();
                }
                notifyChanged();
            }

            @Override
            public void onError(Exception e) {}
        });

        userStatsReg = firestoreRepo.subscribeToUserStats(new FirestoreRepository.DataListener<Map<String, UserStatsDoc>>() {
            @Override
            public void onData(Map<String, UserStatsDoc> data) {
                serverStatsMap.clear();
                if (data != null) serverStatsMap.putAll(data);
                notifyChanged();
            }

            @Override
            public void onError(Exception e) {}
        });

        ledgerReg = firestoreRepo.subscribeToLedger(new FirestoreRepository.DataListener<Map<String, LedgerTransaction>>() {
            @Override
            public void onData(Map<String, LedgerTransaction> data) {
                ledgerMap.clear();
                ledgerMap.putAll(data);
                reconcileLedger();
                notifyChanged();
            }

            @Override
            public void onError(Exception e) {}
        });

        achReg = firestoreRepo.subscribeToAchievements(new FirestoreRepository.DataListener<Map<String, Map<String, Object>>>() {
            @Override
            public void onData(Map<String, Map<String, Object>> data) {
                unlockedAchievements.clear();
                unlockedAchievements.putAll(data);
                String meKey = getCurrentUserKey();
                Map<String, Object> myAch = meKey != null ? data.get(meKey) : null;
                if (!achievementsSeeded) {
                    achievementsSeeded = true;
                    if (myAch != null) {
                        seenUnlockedAchievements.addAll(myAch.keySet());
                    }
                } else if (myAch != null) {
                    for (AchievementConfig cfg : Constants.getAchievementsConfig()) {
                        if (myAch.containsKey(cfg.id) && seenUnlockedAchievements.add(cfg.id)) {
                            notifyAchievementUnlocked(cfg);
                        }
                    }
                }
                notifyChanged();
            }

            @Override
            public void onError(Exception e) {}
        });
    }

    public void subscribeToInfoReplies(String infoId) {
        if (infoId == null || infoId.isEmpty() || !InfoChainApp.isFirebaseReady()) return;
        if (replyRegs.containsKey(infoId)) return;
        ListenerRegistration reg = firestoreRepo.subscribeToReplies(infoId, new FirestoreRepository.DataListener<List<ReplyItem>>() {
            @Override
            public void onData(List<ReplyItem> data) {
                repliesByInfoId.put(infoId, data != null ? new ArrayList<>(data) : new ArrayList<>());
                notifyChanged();
            }

            @Override
            public void onError(Exception e) {}
        });
        if (reg != null) {
            replyRegs.put(infoId, reg);
        }
    }

    public void unsubscribeFromInfoReplies(String infoId) {
        if (infoId == null) return;
        ListenerRegistration reg = replyRegs.remove(infoId);
        if (reg != null) reg.remove();
    }

    public void subscribeRepliesForInfo(String infoId) {
        subscribeToInfoReplies(infoId);
    }

    public void unsubscribeRepliesForInfo(String infoId) {
        unsubscribeFromInfoReplies(infoId);
    }

    public boolean isSubcollectionReply(String infoId, String replyId) {
        if (infoId == null || replyId == null) return false;
        List<ReplyItem> sub = repliesByInfoId.get(infoId);
        if (sub == null) return false;
        for (ReplyItem r : sub) {
            if (r != null && replyId.equals(r.id)) return true;
        }
        return false;
    }

    /**
     * Returns replies for an update by combining authoritative subcollection replies
     * (`infos/{infoId}/replies`) with any read-only legacy embedded replies by ID.
     */
    public List<ReplyItem> getRepliesForInfo(String infoId) {
        Map<String, ReplyItem> merged = new LinkedHashMap<>();
        InfoItem item = findInfoById(infoId);
        if (item != null && item.replies != null) {
            for (ReplyItem r : item.replies.values()) {
                if (r != null && r.id != null) merged.put(r.id, r);
            }
        }
        List<ReplyItem> sub = repliesByInfoId.get(infoId);
        if (sub != null) {
            for (ReplyItem r : sub) {
                if (r != null && r.id != null) merged.put(r.id, r);
            }
        }
        List<ReplyItem> sorted = new ArrayList<>(merged.values());
        Collections.sort(sorted, Comparator.comparingLong(r -> r.created));
        return sorted;
    }

    private ReplyItem findReply(String infoId, String replyId) {
        if (infoId == null || replyId == null) return null;
        List<ReplyItem> sub = repliesByInfoId.get(infoId);
        if (sub != null) {
            for (ReplyItem r : sub) {
                if (r != null && replyId.equals(r.id)) return r;
            }
        }
        InfoItem item = findInfoById(infoId);
        if (item != null && item.replies != null) {
            return item.replies.get(replyId);
        }
        return null;
    }

    private void reconcileLedger() {
        Map<String, LedgerTransaction> rec = ContributionEngine.reconcileLedger(infos, ledgerMap);
        ledgerMap.clear();
        ledgerMap.putAll(rec);
    }

    public List<InfoItem> getInfos() {
        return new ArrayList<>(infos);
    }

    public InfoItem findInfoById(String id) {
        if (id == null) return null;
        for (InfoItem item : infos) {
            if (id.equals(item.id)) return item;
        }
        return null;
    }

    public UserProfile getCurrentProfile() {
        return currentProfile;
    }

    public String getCurrentUserKey() {
        if (currentProfile.userKey == null || currentProfile.userKey.isEmpty()) {
            currentProfile.userKey = Constants.userKeyFor(currentProfile.name, currentProfile.email);
        }
        return currentProfile.userKey;
    }

    private boolean isNetworkAvailable() {
        if (appContext == null) return true;
        try {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network active = cm.getActiveNetwork();
            if (active == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            return caps != null && (
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                            || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            );
        } catch (Exception ignored) {
            return true;
        }
    }

    public boolean isConnError() { return connError; }
    public ConnStatus getConnStatus() { return connStatus; }
    public String getConnErrorMessage() { return connErrorMessage; }
    public boolean isLoading() { return loading; }

    /**
     * L1: Prefers immutable Firebase Auth UID matching when available, falling back to
     * authorKey and legacy authorName for pre-UID historical records.
     */
    public boolean isOwnContribution(String authorUid, String authorKey, String authorName) {
        if (authorUid != null && !authorUid.isEmpty()
                && currentProfile.uid != null && !currentProfile.uid.isEmpty()) {
            return authorUid.equals(currentProfile.uid);
        }
        return isOwnContribution(authorKey, authorName);
    }

    public boolean isOwnContribution(String authorKey, String authorName) {
        String meKey = getCurrentUserKey();
        if (authorKey != null && !authorKey.isEmpty()) return authorKey.equals(meKey);
        return authorName != null && currentProfile.name != null && authorName.equals(currentProfile.name);
    }

    public boolean matchesProfile(InfoItem item) {
        if (item == null) return false;
        String loc = currentProfile.location != null ? currentProfile.location.trim().toLowerCase(Locale.ROOT) : "";
        String itemLoc = item.location != null ? item.location.toLowerCase(Locale.ROOT) : "";
        boolean locOk = loc.isEmpty() || itemLoc.contains(loc) || loc.contains(itemLoc);
        boolean catOk = currentProfile.categories == null || currentProfile.categories.isEmpty()
                || currentProfile.categories.contains(item.category);
        return locOk && catOk;
    }

    public int getUnreadUpdatesCount() {
        int count = 0;
        for (InfoItem i : infos) {
            if (matchesProfile(i) && DateTimeUtils.isInfoActive(i)) count++;
        }
        return count;
    }

    public ContributionEngine.UserStats getCurrentUserStats() {
        return ContributionEngine.getUserStats(
                getCurrentUserKey(), infos, ledgerMap, publicUsers, currentProfile, unlockedAchievements, serverStatsMap);
    }

    public List<ContributionEngine.LeaderboardRow> getLeaderboard(String period) {
        return getLeaderboard(period, Constants.RANK_OVERALL);
    }

    public List<ContributionEngine.LeaderboardRow> getLeaderboard(String period, String category) {
        return ContributionEngine.getLeaderboard(
                publicUsers, currentProfile, ledgerMap, infos, serverStatsMap, period, category);
    }

    public List<LedgerTransaction> getRecentUserTransactions(int limit) {
        String meKey = getCurrentUserKey();
        List<LedgerTransaction> list = new ArrayList<>();
        if (meKey == null || meKey.isEmpty()) return list;
        for (LedgerTransaction tx : ledgerMap.values()) {
            if (tx != null && meKey.equals(tx.userKey)) {
                list.add(tx);
            }
        }
        Collections.sort(list, (a, b) -> Long.compare(b.createdAt, a.createdAt));
        if (limit > 0 && list.size() > limit) {
            return new ArrayList<>(list.subList(0, limit));
        }
        return list;
    }

    public List<String> getDistinctLocations() {
        Set<String> seenLower = new HashSet<>();
        List<String> out = new ArrayList<>();
        if (currentProfile.location != null && !currentProfile.location.trim().isEmpty()) {
            String loc = currentProfile.location.trim();
            seenLower.add(loc.toLowerCase(Locale.ROOT));
            out.add(loc);
        }
        for (InfoItem item : infos) {
            if (item == null || item.location == null) continue;
            String raw = item.location.trim();
            if (raw.isEmpty()) continue;
            String normalized = raw;
            int commaIdx = raw.lastIndexOf(',');
            if (commaIdx > 0 && commaIdx < raw.length() - 1) {
                String tail = raw.substring(commaIdx + 1).trim();
                if (!tail.isEmpty() && tail.length() >= 3) {
                    normalized = tail;
                }
            }
            String low = normalized.toLowerCase(Locale.ROOT);
            if (!seenLower.contains(low)) {
                seenLower.add(low);
                out.add(normalized);
            }
            if (out.size() >= 8) break;
        }
        return out;
    }

    public List<String> getRecentSearches() {
        List<String> list = new ArrayList<>();
        if (prefs == null) return list;
        String raw = prefs.getString("recent_searches", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String val = arr.optString(i, "").trim();
                if (!val.isEmpty()) list.add(val);
            }
        } catch (Exception ignored) {}
        return list;
    }

    public void addRecentSearch(String query) {
        if (prefs == null || query == null) return;
        String clean = query.trim();
        if (clean.length() < 2) return;
        List<String> current = getRecentSearches();
        List<String> next = new ArrayList<>();
        next.add(clean);
        for (String s : current) {
            if (!s.equalsIgnoreCase(clean)) {
                next.add(s);
            }
            if (next.size() >= 6) break;
        }
        JSONArray arr = new JSONArray(next);
        prefs.edit().putString("recent_searches", arr.toString()).apply();
    }

    public void clearRecentSearches() {
        if (prefs == null) return;
        prefs.edit().remove("recent_searches").apply();
    }

    public void setPendingRankingTab(int tabIndex) {
        this.pendingRankingTab = tabIndex;
    }

    public int consumePendingRankingTab() {
        int val = pendingRankingTab;
        pendingRankingTab = -1;
        return val;
    }

    public void saveProfilePreferences(String name, String location, String timePref, List<String> cats) {
        saveProfilePreferences(name, location, timePref, cats, null);
    }

    public void saveProfilePreferences(String name, String location, String timePref, List<String> cats, ActionResult cb) {
        currentProfile.name = name.trim();
        currentProfile.location = location.trim();
        currentProfile.timePreference = timePref;
        currentProfile.categories = new ArrayList<>(cats);
        currentProfile.userKey = Constants.userKeyFor(currentProfile.name, currentProfile.email);
        saveLocalProfile();
        authRepo.updateDisplayName(currentProfile.name);
        publicUsers.put(currentProfile.userKey, currentProfile);
        notifyChanged();
        firestoreRepo.savePublicUser(currentProfile, (ok, err) -> {
            if (cb != null) {
                cb.onResult(ok, ok ? "Preferences saved." : "Could not sync profile: " + (err != null ? err : "check connection"));
            }
        });
    }

    public void updateAvatarUrl(String url) {
        updateAvatarUrl(url, null);
    }

    public void updateAvatarUrl(String url, ActionResult cb) {
        String previousUrl = currentProfile.avatarUrl;
        currentProfile.avatarUrl = url;
        saveLocalProfile();
        publicUsers.put(currentProfile.userKey, currentProfile);
        notifyChanged();
        firestoreRepo.savePublicUser(currentProfile, (ok, err) -> {
            if (ok && previousUrl != null && url != null && !sameStorageObjectPath(previousUrl, url)) {
                storageRepo.deleteByUrl(previousUrl);
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Profile picture updated." : "Uploaded avatar, but profile sync failed: " + (err != null ? err : "check connection"));
            }
        });
    }

    private static boolean sameStorageObjectPath(String urlA, String urlB) {
        String baseA = stripQuery(urlA);
        String baseB = stripQuery(urlB);
        return baseA != null && baseA.equals(baseB);
    }

    private static String stripQuery(String url) {
        if (url == null) return null;
        int q = url.indexOf('?');
        return q >= 0 ? url.substring(0, q) : url;
    }

    private void syncCurrentUserToCloud() {
        currentProfile.userKey = Constants.userKeyFor(currentProfile.name, currentProfile.email);
        publicUsers.put(currentProfile.userKey, currentProfile);
        firestoreRepo.savePublicUser(currentProfile);
    }

    public void addInfo(InfoItem item, ActionResult cb) {
        item.author = currentProfile.name;
        item.authorKey = getCurrentUserKey();
        item.authorUid = currentProfile.uid;
        item.created = System.currentTimeMillis();
        item.lifecycleStatus = Constants.STATUS_OPEN;
        item.resolutionType = Constants.RESOLUTION_NONE;
        item.verified = false;
        item.replyCount = 0;
        infos.add(0, item);
        syncCurrentUserToCloud();
        notifyChanged();

        firestoreRepo.saveInfo(item, (ok, err) -> {
            if (ok) {
                if (findInfoById(item.id) == null) {
                    infos.add(0, item);
                }
                notifyChanged();
            } else {
                infos.remove(item);
                notifyChanged();
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Update posted successfully." : "Could not sync to Firestore: " + (err != null ? err : "check connection"));
            }
        });
    }

    public void editInfo(InfoItem updated, ActionResult cb) {
        if (updated == null || updated.id == null) return;
        InfoItem existing = findInfoById(updated.id);
        if (existing == null || !isOwnContribution(existing.authorUid, existing.authorKey, existing.author)) {
            if (cb != null) cb.onResult(false, "You can only edit your own updates.");
            return;
        }
        final String prevTitle = existing.title;
        final String prevCategory = existing.category;
        final String prevIcon = existing.icon;
        final String prevLocation = existing.location;
        final String prevStart = existing.start;
        final String prevEnd = existing.end;
        final String prevAudience = existing.audience;
        final String prevDesc = existing.description;
        final String prevSource = existing.source;
        final boolean prevUrgent = existing.urgent;
        final String prevMediaUrl = existing.mediaUrl;
        final String prevAudioUrl = existing.audioUrl;
        final String prevVideoUrl = existing.videoUrl;

        existing.title = updated.title;
        existing.category = updated.category;
        existing.icon = updated.icon;
        existing.location = updated.location;
        existing.start = updated.start;
        existing.end = updated.end;
        existing.audience = updated.audience;
        existing.description = updated.description;
        existing.source = updated.source;
        existing.urgent = updated.urgent;
        existing.mediaUrl = updated.mediaUrl;
        existing.audioUrl = updated.audioUrl;
        existing.videoUrl = updated.videoUrl;
        existing.updatedAt = System.currentTimeMillis();

        Map<String, Object> patch = new HashMap<>();
        patch.put("title", existing.title);
        patch.put("category", existing.category);
        patch.put("icon", existing.icon);
        patch.put("location", existing.location);
        patch.put("start", existing.start);
        patch.put("end", existing.end);
        patch.put("audience", existing.audience);
        patch.put("description", existing.description);
        patch.put("source", existing.source);
        patch.put("urgent", existing.urgent);
        patch.put("mediaUrl", existing.mediaUrl);
        patch.put("audioUrl", existing.audioUrl);
        patch.put("videoUrl", existing.videoUrl);
        patch.put("updatedAt", existing.updatedAt);

        notifyChanged();
        firestoreRepo.updateInfoFields(existing.id, patch, existing, (ok, err) -> {
            if (ok) {
                if (prevMediaUrl != null && !prevMediaUrl.equals(existing.mediaUrl)) storageRepo.deleteByUrl(prevMediaUrl);
                if (prevAudioUrl != null && !prevAudioUrl.equals(existing.audioUrl)) storageRepo.deleteByUrl(prevAudioUrl);
                if (prevVideoUrl != null && !prevVideoUrl.equals(existing.videoUrl)) storageRepo.deleteByUrl(prevVideoUrl);
            } else {
                existing.title = prevTitle;
                existing.category = prevCategory;
                existing.icon = prevIcon;
                existing.location = prevLocation;
                existing.start = prevStart;
                existing.end = prevEnd;
                existing.audience = prevAudience;
                existing.description = prevDesc;
                existing.source = prevSource;
                existing.urgent = prevUrgent;
                existing.mediaUrl = prevMediaUrl;
                existing.audioUrl = prevAudioUrl;
                existing.videoUrl = prevVideoUrl;
                notifyChanged();
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Update saved." : "Cloud update failed: " + (err != null ? err : "check connection"));
            }
        });
    }

    public void deleteInfo(String infoId, ActionResult cb) {
        InfoItem target = findInfoById(infoId);
        if (target == null) return;
        if (!isOwnContribution(target.authorUid, target.authorKey, target.author)) {
            if (cb != null) cb.onResult(false, "You can only delete your own updates.");
            return;
        }
        int idx = infos.indexOf(target);
        infos.remove(target);
        repliesByInfoId.remove(infoId);
        notifyChanged();

        firestoreRepo.deleteInfo(infoId, (ok, err) -> {
            if (ok) {
                if (target.mediaUrl != null) storageRepo.deleteByUrl(target.mediaUrl);
                if (target.audioUrl != null) storageRepo.deleteByUrl(target.audioUrl);
                if (target.videoUrl != null) storageRepo.deleteByUrl(target.videoUrl);
            } else {
                int restoreIdx = Math.max(0, Math.min(idx, infos.size()));
                infos.add(restoreIdx, target);
                notifyChanged();
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Update deleted." : "Could not delete from Firestore: " + (err != null ? err : "check connection"));
            }
        });
    }

    public void toggleLikeInfo(String infoId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            if (cb != null) cb.onResult(false, "You cannot upvote your own contribution.");
            return;
        }
        String opKey = "like_info:" + item.id;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing previous upvote, please wait.");
            return;
        }
        if (item.likes == null) item.likes = new HashMap<>();
        final boolean wasLiked = item.likes.containsKey(meKey);
        final Long prevLikeTs = item.likes.get(meKey);
        final AtomicBoolean completed = new AtomicBoolean(false);

        Map<String, Object> patch = new HashMap<>();
        if (wasLiked) {
            item.likes.remove(meKey);
            patch.put("likes." + meKey, FirestoreRepository.deleteFieldSentinel());
        } else {
            long ts = System.currentTimeMillis();
            item.likes.put(meKey, ts);
            patch.put("likes." + meKey, ts);
        }
        notifyChanged();

        firestoreRepo.updateInfoFields(item.id, patch, null, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    if (wasLiked && prevLikeTs != null) item.likes.put(meKey, prevLikeTs);
                    else item.likes.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok
                            ? (wasLiked ? "Upvote removed." : "Upvoted!")
                            : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    /**
     * M7: Toggles report-level `helpfulBy.<meKey>` as an explicit non-scoring community
     * appreciation signal (+0 pts). Point rewards are granted only for peer confirmations (+3/+10),
     * valid comments (+3), helpful/progress replies (+5), and verified resolutions (+10).
     */
    public void markHelpfulInfo(String infoId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            if (cb != null) cb.onResult(false, "You cannot mark your own contribution as helpful.");
            return;
        }
        String opKey = "helpful_info:" + item.id;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing previous action, please wait.");
            return;
        }
        if (item.helpfulBy == null) item.helpfulBy = new HashMap<>();

        final boolean wasHelpful = item.helpfulBy.containsKey(meKey);
        final Long prevHelpfulTs = item.helpfulBy.get(meKey);
        final AtomicBoolean completed = new AtomicBoolean(false);

        Map<String, Object> patch = new HashMap<>();
        if (wasHelpful) {
            item.helpfulBy.remove(meKey);
            patch.put("helpfulBy." + meKey, FirestoreRepository.deleteFieldSentinel());
        } else {
            long ts = System.currentTimeMillis();
            item.helpfulBy.put(meKey, ts);
            patch.put("helpfulBy." + meKey, ts);
        }
        notifyChanged();

        firestoreRepo.updateInfoFields(item.id, patch, null, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    if (wasHelpful && prevHelpfulTs != null) item.helpfulBy.put(meKey, prevHelpfulTs);
                    else item.helpfulBy.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok
                            ? (wasHelpful ? "Helpful mark removed." : "Marked helpful! (Appreciation signal, +0 pts)")
                            : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    /**
     * Submits a peer confirmation (`confirmedBy.<meKey>`) on another user's report.
     * Trusted Cloud Function `onInfoUpdated` transitions OPEN -> CONFIRMED, sets `verified=true`,
     * and issues +3 verifier points and +10 valid report points idempotently.
     */
    public void verifyInfo(String infoId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            if (cb != null) cb.onResult(false, "Self-verification is not allowed.");
            return;
        }
        if (item.confirmedBy == null) item.confirmedBy = new HashMap<>();
        if (item.confirmedBy.containsKey(meKey)) {
            if (cb != null) cb.onResult(false, "You have already confirmed this report.");
            return;
        }
        String opKey = "verify_info:" + item.id;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing confirmation, please wait.");
            return;
        }

        final AtomicBoolean completed = new AtomicBoolean(false);
        long ts = System.currentTimeMillis();
        item.confirmedBy.put(meKey, ts);

        Map<String, Object> patch = new HashMap<>();
        patch.put("confirmedBy." + meKey, ts);
        notifyChanged();

        firestoreRepo.updateInfoFields(item.id, patch, null, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    item.confirmedBy.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok
                            ? "Report confirmed! Server will award +" + Constants.POINTS_VALID_CONFIRMATION + " pts."
                            : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    public void confirmReport(String infoId, ActionResult cb) {
        verifyInfo(infoId, cb);
    }

    public void confirmResolution(String infoId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            if (cb != null) cb.onResult(false, "Authors cannot self-confirm resolution.");
            return;
        }
        if (item.resolutionConfirmedBy == null) item.resolutionConfirmedBy = new HashMap<>();
        if (item.resolutionConfirmedBy.containsKey(meKey)) {
            if (cb != null) cb.onResult(false, "You already confirmed resolution.");
            return;
        }
        String opKey = "confirm_res:" + item.id;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing resolution confirmation, please wait.");
            return;
        }
        final AtomicBoolean completed = new AtomicBoolean(false);
        long ts = System.currentTimeMillis();
        item.resolutionConfirmedBy.put(meKey, ts);
        Map<String, Object> patch = new HashMap<>();
        patch.put("resolutionConfirmedBy." + meKey, ts);
        notifyChanged();

        firestoreRepo.updateInfoFields(item.id, patch, null, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    item.resolutionConfirmedBy.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok ? "Resolution confirmed!" : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    public void toggleInvalidFlag(String infoId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            if (cb != null) cb.onResult(false, "You cannot flag your own report.");
            return;
        }
        String opKey = "flag_invalid:" + item.id;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing flag, please wait.");
            return;
        }
        if (item.invalidFlags == null) item.invalidFlags = new HashMap<>();
        final boolean wasFlagged = item.invalidFlags.containsKey(meKey);
        final Long prevTs = item.invalidFlags.get(meKey);
        final AtomicBoolean completed = new AtomicBoolean(false);

        Map<String, Object> patch = new HashMap<>();
        if (wasFlagged) {
            item.invalidFlags.remove(meKey);
            patch.put("invalidFlags." + meKey, FirestoreRepository.deleteFieldSentinel());
        } else {
            long ts = System.currentTimeMillis();
            item.invalidFlags.put(meKey, ts);
            patch.put("invalidFlags." + meKey, ts);
        }
        notifyChanged();

        firestoreRepo.updateInfoFields(item.id, patch, null, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    if (wasFlagged && prevTs != null) item.invalidFlags.put(meKey, prevTs);
                    else item.invalidFlags.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok
                            ? (wasFlagged ? "Invalid flag removed." : "Report flagged as invalid.")
                            : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    public void updateReportLifecycleStatus(String infoId, String nextStatus, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        if (!isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            if (cb != null) cb.onResult(false, "Only the reporter can update report status.");
            return;
        }
        final String prevStatus = item.lifecycleStatus;
        item.lifecycleStatus = nextStatus;
        item.updatedAt = System.currentTimeMillis();
        Map<String, Object> patch = new HashMap<>();
        patch.put("lifecycleStatus", nextStatus);
        patch.put("updatedAt", item.updatedAt);
        notifyChanged();

        firestoreRepo.updateInfoFields(item.id, patch, null, (ok, err) -> {
            if (!ok) {
                item.lifecycleStatus = prevStatus;
                notifyChanged();
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Report status updated." : "Status update failed: " + (err != null ? err : "check permissions"));
            }
        });
    }

    /**
     * Creates a reply document in the secure subcollection `infos/{infoId}/replies/{replyId}`.
     * Trusted Cloud Function `onReplyWritten` syncs `replyCount`, validates quality,
     * and awards +3 valid comment points & achievements server-side.
     */
    public void submitReply(String infoId, String rawText, ActionResult cb) {
        submitReply(infoId, rawText, false, cb);
    }

    public void submitReply(String infoId, String rawText, boolean isProgressUpdate, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        if (item == null) return;
        String clean = rawText != null ? rawText.trim().replaceAll("\\s+", " ") : "";

        if (clean.length() < 10) {
            if (cb != null) cb.onResult(false, "Reply must be at least 10 characters to be valid.");
            return;
        }
        int validWords = 0;
        for (String w : clean.split(" ")) {
            if (w.length() >= 2) validWords++;
        }
        if (validWords < 2) {
            if (cb != null) cb.onResult(false, "Please write a meaningful reply with at least 2 words.");
            return;
        }
        if (clean.matches(".*(.)\\1{5,}.*")) {
            if (cb != null) cb.onResult(false, "Repeated character spam is not allowed.");
            return;
        }

        String meKey = getCurrentUserKey();
        long now = System.currentTimeMillis();
        final Long prevLastTs = lastReplyAtByUser.get(meKey);
        if (prevLastTs != null && now - prevLastTs < 15000L) {
            long waitSec = (long) Math.ceil((15000L - (now - prevLastTs)) / 1000.0);
            if (cb != null) cb.onResult(false, "Please wait " + waitSec + "s before posting another reply.");
            return;
        }

        for (ReplyItem existing : getRepliesForInfo(infoId)) {
            if (existing != null && meKey.equals(existing.authorKey)
                    && existing.text != null && existing.text.trim().equalsIgnoreCase(clean)) {
                if (cb != null) cb.onResult(false, "Duplicate reply detected on this update.");
                return;
            }
        }

        String opKey = "reply:" + item.id;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Posting previous reply, please wait.");
            return;
        }

        final AtomicBoolean completed = new AtomicBoolean(false);
        lastReplyAtByUser.put(meKey, now);
        final String replyId = "r" + now;
        final ReplyItem rep = new ReplyItem();
        rep.id = replyId;
        rep.infoId = item.id;
        rep.text = clean;
        rep.author = currentProfile.name;
        rep.authorKey = meKey;
        rep.authorUid = currentProfile.uid;
        rep.created = now;
        rep.isValid = true;
        rep.isProgressUpdate = isProgressUpdate;
        rep.helpfulAwarded = false;

        List<ReplyItem> currentList = new ArrayList<>(repliesByInfoId.getOrDefault(item.id, Collections.emptyList()));
        currentList.add(rep);
        repliesByInfoId.put(item.id, currentList);
        final int prevCount = item.replyCount;
        item.replyCount = Math.max(item.replyCount + 1, currentList.size());
        final boolean ownPost = isOwnContribution(item.authorUid, item.authorKey, item.author);
        notifyChanged();

        firestoreRepo.createReply(item.id, rep, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    List<ReplyItem> list = new ArrayList<>(repliesByInfoId.getOrDefault(item.id, Collections.emptyList()));
                    list.removeIf(r -> r != null && replyId.equals(r.id));
                    repliesByInfoId.put(item.id, list);
                    item.replyCount = prevCount;
                    if (prevLastTs != null) lastReplyAtByUser.put(meKey, prevLastTs);
                    else lastReplyAtByUser.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    if (!ok) {
                        cb.onResult(false, "Reply failed to sync: " + (err != null ? err : "check connection"));
                    } else if (ownPost) {
                        cb.onResult(true, "Reply posted.");
                    } else {
                        cb.onResult(true, "Reply posted! Valid replies earn +" + Constants.POINTS_VALID_COMMENT + " pts server-side.");
                    }
                }
            }
        });
    }

    public void toggleLikeReply(String infoId, String replyId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        ReplyItem rep = findReply(infoId, replyId);
        if (item == null || rep == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(rep.authorUid, rep.authorKey, rep.author)) {
            if (cb != null) cb.onResult(false, "You cannot upvote your own reply.");
            return;
        }
        if (!isSubcollectionReply(infoId, replyId)) {
            if (cb != null) cb.onResult(false, "Legacy embedded replies are read-only until migrated.");
            return;
        }
        String opKey = "like_reply:" + item.id + ":" + replyId;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing previous upvote, please wait.");
            return;
        }
        if (rep.likes == null) rep.likes = new HashMap<>();
        final boolean wasLiked = rep.likes.containsKey(meKey);
        final Long prevLikeTs = rep.likes.get(meKey);
        final AtomicBoolean completed = new AtomicBoolean(false);

        Map<String, Object> patch = new HashMap<>();
        if (wasLiked) {
            rep.likes.remove(meKey);
            patch.put("likes." + meKey, FirestoreRepository.deleteFieldSentinel());
        } else {
            long ts = System.currentTimeMillis();
            rep.likes.put(meKey, ts);
            patch.put("likes." + meKey, ts);
        }
        notifyChanged();

        firestoreRepo.updateReplyFields(item.id, replyId, patch, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    if (wasLiked && prevLikeTs != null) rep.likes.put(meKey, prevLikeTs);
                    else rep.likes.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok
                            ? (wasLiked ? "Upvote removed." : "Reply upvoted!")
                            : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    public void markHelpfulReply(String infoId, String replyId, ActionResult cb) {
        InfoItem item = findInfoById(infoId);
        ReplyItem rep = findReply(infoId, replyId);
        if (item == null || rep == null) return;
        String meKey = getCurrentUserKey();
        if (isOwnContribution(rep.authorUid, rep.authorKey, rep.author)) {
            if (cb != null) cb.onResult(false, "You cannot mark your own reply as helpful.");
            return;
        }
        if (!isSubcollectionReply(infoId, replyId)) {
            if (cb != null) cb.onResult(false, "Legacy embedded replies are read-only until migrated.");
            return;
        }
        String opKey = "helpful_reply:" + item.id + ":" + replyId;
        if (!inFlightOps.add(opKey)) {
            if (cb != null) cb.onResult(false, "Syncing previous action, please wait.");
            return;
        }
        if (rep.helpfulBy == null) rep.helpfulBy = new HashMap<>();

        final boolean wasHelpful = rep.helpfulBy.containsKey(meKey);
        final Long prevHelpfulTs = rep.helpfulBy.get(meKey);
        final AtomicBoolean completed = new AtomicBoolean(false);

        Map<String, Object> patch = new HashMap<>();
        if (wasHelpful) {
            rep.helpfulBy.remove(meKey);
            patch.put("helpfulBy." + meKey, FirestoreRepository.deleteFieldSentinel());
        } else {
            long ts = System.currentTimeMillis();
            rep.helpfulBy.put(meKey, ts);
            patch.put("helpfulBy." + meKey, ts);
        }
        notifyChanged();

        firestoreRepo.updateReplyFields(item.id, replyId, patch, (ok, err) -> {
            if (completed.compareAndSet(false, true)) {
                inFlightOps.remove(opKey);
                if (!ok) {
                    if (wasHelpful && prevHelpfulTs != null) rep.helpfulBy.put(meKey, prevHelpfulTs);
                    else rep.helpfulBy.remove(meKey);
                    notifyChanged();
                }
                if (cb != null) {
                    cb.onResult(ok, ok
                            ? (wasHelpful ? "Helpful mark removed." : "Marked helpful! +" + Constants.POINTS_HELPFUL_COMMENT_BONUS + " pts evaluated server-side.")
                            : "Firestore sync failed: " + (err != null ? err : "check permissions"));
                }
            }
        });
    }

    public void editReply(String infoId, String replyId, String rawText, ActionResult cb) {
        ReplyItem rep = findReply(infoId, replyId);
        if (rep == null || !isOwnContribution(rep.authorUid, rep.authorKey, rep.author)) {
            if (cb != null) cb.onResult(false, "You can only edit your own replies.");
            return;
        }
        if (!isSubcollectionReply(infoId, replyId)) {
            if (cb != null) cb.onResult(false, "Legacy embedded replies cannot be edited until migrated.");
            return;
        }
        String clean = rawText != null ? rawText.trim().replaceAll("\\s+", " ") : "";
        if (clean.length() < 1 || clean.length() > 500) {
            if (cb != null) cb.onResult(false, "Reply must be between 1 and 500 characters.");
            return;
        }
        final String prevText = rep.text;
        final long prevUpdated = rep.updatedAt;
        long now = System.currentTimeMillis();
        rep.text = clean;
        rep.updatedAt = now;
        Map<String, Object> patch = new HashMap<>();
        patch.put("text", clean);
        patch.put("updatedAt", now);
        notifyChanged();

        firestoreRepo.updateReplyFields(infoId, replyId, patch, (ok, err) -> {
            if (!ok) {
                rep.text = prevText;
                rep.updatedAt = prevUpdated;
                notifyChanged();
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Reply updated." : "Could not update reply: " + (err != null ? err : "check permissions"));
            }
        });
    }

    public void deleteReply(String infoId, String replyId, ActionResult cb) {
        ReplyItem rep = findReply(infoId, replyId);
        if (rep == null || !isOwnContribution(rep.authorUid, rep.authorKey, rep.author)) {
            if (cb != null) cb.onResult(false, "You can only delete your own replies.");
            return;
        }
        if (!isSubcollectionReply(infoId, replyId)) {
            if (cb != null) cb.onResult(false, "Legacy embedded replies cannot be deleted until migrated.");
            return;
        }
        List<ReplyItem> prevList = new ArrayList<>(repliesByInfoId.getOrDefault(infoId, Collections.emptyList()));
        List<ReplyItem> nextList = new ArrayList<>(prevList);
        nextList.removeIf(r -> r != null && replyId.equals(r.id));
        repliesByInfoId.put(infoId, nextList);
        notifyChanged();

        firestoreRepo.deleteReply(infoId, replyId, (ok, err) -> {
            if (!ok) {
                repliesByInfoId.put(infoId, prevList);
                notifyChanged();
            }
            if (cb != null) {
                cb.onResult(ok, ok ? "Reply deleted." : "Could not delete reply: " + (err != null ? err : "check permissions"));
            }
        });
    }

    private void loadLocalProfile() {
        if (prefs == null) return;
        currentProfile.name = prefs.getString("profile_name", "Guest User");
        currentProfile.email = prefs.getString("profile_email", "");
        currentProfile.uid = prefs.getString("profile_uid", null);
        currentProfile.location = prefs.getString("profile_location", "Cikarang");
        currentProfile.timePreference = prefs.getString("profile_time", "Any time");
        currentProfile.avatarUrl = prefs.getString("profile_avatar", null);
        Set<String> cats = prefs.getStringSet("profile_cats", null);
        if (cats != null) {
            currentProfile.categories = new ArrayList<>(cats);
        } else {
            currentProfile.categories = new ArrayList<>(Arrays.asList("Road Closure", "Flood & Weather", "Accident"));
        }
        currentProfile.userKey = Constants.userKeyFor(currentProfile.name, currentProfile.email);
    }

    private void saveLocalProfile() {
        if (prefs == null) return;
        prefs.edit()
                .putString("profile_name", currentProfile.name)
                .putString("profile_email", currentProfile.email)
                .putString("profile_uid", currentProfile.uid)
                .putString("profile_location", currentProfile.location)
                .putString("profile_time", currentProfile.timePreference)
                .putString("profile_avatar", currentProfile.avatarUrl)
                .putStringSet("profile_cats", new HashSet<>(currentProfile.categories != null ? currentProfile.categories : Collections.emptyList()))
                .apply();
    }
}
