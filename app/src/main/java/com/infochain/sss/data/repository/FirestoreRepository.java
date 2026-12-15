package com.infochain.sss.data.repository;

import android.util.Log;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.SetOptions;
import com.infochain.sss.InfoChainApp;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.LedgerTransaction;
import com.infochain.sss.data.model.PostReport;
import com.infochain.sss.data.model.ReplyItem;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.model.UserStatsDoc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class FirestoreRepository {

    private static final String TAG = "FirestoreRepository";

    public interface DataListener<T> {
        void onData(T data);
        void onError(Exception e);
    }

    public interface CompletionCallback {
        void onComplete(boolean success, String error);
    }

    private FirebaseFirestore db() {
        if (!InfoChainApp.isFirebaseReady()) return null;
        return FirebaseFirestore.getInstance();
    }

    public ListenerRegistration subscribeToInfos(DataListener<List<InfoItem>> listener) {
        FirebaseFirestore db = db();
        if (db == null) return null;
        return db.collection("infos")
                .orderBy("created", Query.Direction.DESCENDING)
                .addSnapshotListener((snap, err) -> {
                    if (err != null) {
                        Log.e(TAG, "subscribeToInfos error", err);
                        listener.onError(err);
                        return;
                    }
                    List<InfoItem> items = new ArrayList<>();
                    if (snap != null) {
                        for (DocumentSnapshot d : snap.getDocuments()) {
                            items.add(InfoItem.fromMap(d.getId(), d.getData()));
                        }
                    }
                    listener.onData(items);
                });
    }

    public void saveInfo(InfoItem item, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || item == null || item.id == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        Map<String, Object> data = item.toMap();
        data.put("serverCreatedAt", FieldValue.serverTimestamp());
        data.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("infos").document(item.id)
                .set(data)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "saveInfo failed for " + item.id, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    public void updateInfoFields(String infoId, Map<String, Object> fields, InfoItem fallbackFullItem, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || infoId == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        Map<String, Object> updateData = new HashMap<>(fields);
        updateData.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("infos").document(infoId)
                .update(updateData)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "updateInfoFields failed for " + infoId, e);
                    if (fallbackFullItem != null && e.getMessage() != null && e.getMessage().contains("NOT_FOUND")) {
                        saveInfo(fallbackFullItem, cb);
                    } else if (cb != null) {
                        cb.onComplete(false, e.getMessage());
                    }
                });
    }

    public void deleteInfo(String infoId, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || infoId == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        db.collection("infos").document(infoId)
                .delete()
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "deleteInfo failed for " + infoId, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    // =========================================================================
    // Secure Replies Subcollection: infos/{infoId}/replies/{replyId}
    // =========================================================================

    public ListenerRegistration subscribeToReplies(String infoId, DataListener<List<ReplyItem>> listener) {
        FirebaseFirestore db = db();
        if (db == null || infoId == null || infoId.isEmpty()) return null;
        return db.collection("infos").document(infoId)
                .collection("replies")
                .orderBy("created", Query.Direction.ASCENDING)
                .addSnapshotListener((snap, err) -> {
                    if (err != null) {
                        Log.e(TAG, "subscribeToReplies error for " + infoId, err);
                        listener.onError(err);
                        return;
                    }
                    List<ReplyItem> list = new ArrayList<>();
                    if (snap != null) {
                        for (DocumentSnapshot d : snap.getDocuments()) {
                            ReplyItem r = ReplyItem.fromMap(d.getId(), d.getData());
                            if (r.infoId == null || r.infoId.isEmpty()) r.infoId = infoId;
                            list.add(r);
                        }
                    }
                    listener.onData(list);
                });
    }

    public void createReply(String infoId, ReplyItem reply, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || infoId == null || reply == null || reply.id == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        reply.infoId = infoId;
        Map<String, Object> data = reply.toMap();
        data.put("serverCreatedAt", FieldValue.serverTimestamp());
        data.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("infos").document(infoId)
                .collection("replies").document(reply.id)
                .set(data)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "createReply failed for " + infoId + "/" + reply.id, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    public void updateReplyFields(String infoId, String replyId, Map<String, Object> fields, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || infoId == null || replyId == null || fields == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        Map<String, Object> updateData = new HashMap<>(fields);
        updateData.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("infos").document(infoId)
                .collection("replies").document(replyId)
                .update(updateData)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "updateReplyFields failed for " + infoId + "/" + replyId, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    public void deleteReply(String infoId, String replyId, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || infoId == null || replyId == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        db.collection("infos").document(infoId)
                .collection("replies").document(replyId)
                .delete()
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "deleteReply failed for " + infoId + "/" + replyId, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    // =========================================================================
    // Public Users & Server-Owned Stats / Ledger / Achievements (Read-Only)
    // =========================================================================

    public ListenerRegistration subscribeToPublicUsers(DataListener<Map<String, UserProfile>> listener) {
        FirebaseFirestore db = db();
        if (db == null) return null;
        return db.collection("users").addSnapshotListener((snap, err) -> {
            if (err != null) {
                Log.e(TAG, "subscribeToPublicUsers error", err);
                listener.onError(err);
                return;
            }
            Map<String, UserProfile> map = new HashMap<>();
            if (snap != null) {
                for (DocumentSnapshot d : snap.getDocuments()) {
                    map.put(d.getId(), UserProfile.fromMap(d.getId(), d.getData()));
                }
            }
            listener.onData(map);
        });
    }

    public void savePublicUser(UserProfile user) {
        savePublicUser(user, null);
    }

    public void savePublicUser(UserProfile user, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || user == null || user.userKey == null || user.uid == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable or user not signed in");
            return;
        }
        Map<String, Object> data = user.toMap();
        // M5: Ensure any legacy `email` field on an existing profile doc is scrubbed on merge
        data.put("email", FieldValue.delete());
        data.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("users").document(user.userKey)
                .set(data, SetOptions.merge())
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "savePublicUser failed for " + user.userKey, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    public ListenerRegistration subscribeToUserStats(DataListener<Map<String, UserStatsDoc>> listener) {
        FirebaseFirestore db = db();
        if (db == null) return null;
        return db.collection("userStats").addSnapshotListener((snap, err) -> {
            if (err != null) {
                Log.e(TAG, "subscribeToUserStats error", err);
                listener.onError(err);
                return;
            }
            Map<String, UserStatsDoc> map = new HashMap<>();
            if (snap != null) {
                for (DocumentSnapshot d : snap.getDocuments()) {
                    map.put(d.getId(), UserStatsDoc.fromMap(d.getId(), d.getData()));
                }
            }
            listener.onData(map);
        });
    }

    public ListenerRegistration subscribeToLedger(DataListener<Map<String, LedgerTransaction>> listener) {
        FirebaseFirestore db = db();
        if (db == null) return null;
        return db.collection("ledger").addSnapshotListener((snap, err) -> {
            if (err != null) {
                Log.e(TAG, "subscribeToLedger error", err);
                listener.onError(err);
                return;
            }
            Map<String, LedgerTransaction> map = new HashMap<>();
            if (snap != null) {
                for (DocumentSnapshot d : snap.getDocuments()) {
                    map.put(d.getId(), LedgerTransaction.fromMap(d.getId(), d.getData()));
                }
            }
            listener.onData(map);
        });
    }

    public ListenerRegistration subscribeToAchievements(DataListener<Map<String, Map<String, Object>>> listener) {
        FirebaseFirestore db = db();
        if (db == null) return null;
        return db.collection("achievements").addSnapshotListener((snap, err) -> {
            if (err != null) {
                Log.e(TAG, "subscribeToAchievements error", err);
                listener.onError(err);
                return;
            }
            Map<String, Map<String, Object>> map = new HashMap<>();
            if (snap != null) {
                for (DocumentSnapshot d : snap.getDocuments()) {
                    Map<String, Object> data = d.getData();
                    if (data != null) map.put(d.getId(), data);
                }
            }
            listener.onData(map);
        });
    }

    public static Object deleteFieldSentinel() {
        return FieldValue.delete();
    }

    // =========================================================================
    // Moderation: Post Reports (`postReports/{reportId}`) & User Disable Status
    // =========================================================================

    public ListenerRegistration subscribeToPostReports(DataListener<List<PostReport>> listener) {
        FirebaseFirestore db = db();
        if (db == null) return null;
        return db.collection("postReports")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snap, err) -> {
                    if (err != null) {
                        Log.w(TAG, "subscribeToPostReports error: " + err.getMessage());
                        listener.onError(err);
                        return;
                    }
                    List<PostReport> list = new ArrayList<>();
                    if (snap != null) {
                        for (DocumentSnapshot d : snap.getDocuments()) {
                            list.add(PostReport.fromMap(d.getId(), d.getData()));
                        }
                    }
                    listener.onData(list);
                });
    }

    public void createPostReport(PostReport report, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || report == null || report.id == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        Map<String, Object> data = report.toMap();
        data.put("serverCreatedAt", FieldValue.serverTimestamp());
        data.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("postReports").document(report.id)
                .set(data)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "createPostReport failed for " + report.id, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    public void updatePostReport(String reportId, Map<String, Object> fields, CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || reportId == null || fields == null) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        Map<String, Object> updateData = new HashMap<>(fields);
        updateData.put("serverUpdatedAt", FieldValue.serverTimestamp());
        db.collection("postReports").document(reportId)
                .update(updateData)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "updatePostReport failed for " + reportId, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }

    public void adminSetUserDisabled(
            String userKey,
            boolean disabled,
            String reason,
            String adminName,
            String adminKey,
            CompletionCallback cb) {
        FirebaseFirestore db = db();
        if (db == null || userKey == null || userKey.isEmpty()) {
            if (cb != null) cb.onComplete(false, "Firebase unavailable");
            return;
        }
        Map<String, Object> updateData = new HashMap<>();
        updateData.put("disabled", disabled);
        updateData.put("disabledReason", disabled ? (reason != null ? reason.trim() : "") : null);
        updateData.put("disabledAt", disabled ? System.currentTimeMillis() : 0L);
        updateData.put("disabledBy", disabled ? (adminName != null ? adminName : "Admin") : null);
        updateData.put("disabledByKey", disabled ? adminKey : null);
        updateData.put("updatedAt", System.currentTimeMillis());
        updateData.put("serverUpdatedAt", FieldValue.serverTimestamp());

        db.collection("users").document(userKey)
                .update(updateData)
                .addOnSuccessListener(v -> { if (cb != null) cb.onComplete(true, null); })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "adminSetUserDisabled failed for " + userKey, e);
                    if (cb != null) cb.onComplete(false, e.getMessage());
                });
    }
}
