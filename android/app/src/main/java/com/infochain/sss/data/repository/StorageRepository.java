package com.infochain.sss.data.repository;

import android.net.Uri;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;
import com.google.firebase.storage.UploadTask;
import com.infochain.sss.BuildConfig;
import com.infochain.sss.InfoChainApp;

import java.io.File;

public class StorageRepository {

    private static final String TAG = "StorageRepository";
    public static final long MAX_AVATAR_BYTES = 2L * 1024L * 1024L;
    public static final long MAX_PHOTO_BYTES = 8L * 1024L * 1024L;
    public static final long MAX_AUDIO_BYTES = 5L * 1024L * 1024L;
    public static final long MAX_VIDEO_BYTES = 15L * 1024L * 1024L;
    public static final long MAX_MEDIA_BYTES = MAX_VIDEO_BYTES;

    private static final String CANONICAL_STORAGE_PREFIX = "https://firebasestorage.googleapis.com/";

    public interface UploadCallback {
        default void onProgress(int percent) {}
        void onSuccess(String downloadUrl);
        void onError(String message);
    }

    /**
     * In DEBUG + Firebase Emulator builds ONLY, rewrites local emulator download URLs
     * (`http://127.0.0.1:<port>/v0/b/...`) to canonical `https://firebasestorage.googleapis.com/v0/b/...`
     * so Firestore Security Rules remain 100% production-strict without localhost exceptions.
     * In production/default builds, returns the URL untouched.
     */
    public static String normalizeUrlForFirestore(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return rawUrl;
        if (BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR) {
            String emuPrefix = "http://" + BuildConfig.FIREBASE_EMULATOR_HOST + ":" + BuildConfig.FIREBASE_STORAGE_PORT + "/";
            if (rawUrl.startsWith(emuPrefix)) {
                return CANONICAL_STORAGE_PREFIX + rawUrl.substring(emuPrefix.length());
            }
        }
        return rawUrl;
    }

    /**
     * In DEBUG + Firebase Emulator builds ONLY, resolves canonical `https://firebasestorage.googleapis.com/v0/b/demo-infochain-sss...`
     * URLs back to the local Storage Emulator host for Glide, MediaPlayer, and VideoView.
     * In production/default builds, returns the URL untouched.
     */
    public static String resolveDisplayUrl(String storedUrl) {
        if (storedUrl == null || storedUrl.isEmpty()) return storedUrl;
        if (BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR) {
            String demoCanonicalPrefix = CANONICAL_STORAGE_PREFIX + "v0/b/demo-infochain-sss";
            if (storedUrl.startsWith(demoCanonicalPrefix)) {
                String emuPrefix = "http://" + BuildConfig.FIREBASE_EMULATOR_HOST + ":" + BuildConfig.FIREBASE_STORAGE_PORT + "/";
                return emuPrefix + storedUrl.substring(CANONICAL_STORAGE_PREFIX.length());
            }
        }
        return storedUrl;
    }

    public UploadTask uploadUpdateMedia(String infoId, String kind, File file, String mimeType, UploadCallback callback) {
        if (file == null || !file.exists()) {
            callback.onSuccess(null);
            return null;
        }
        if (!InfoChainApp.isFirebaseReady()) {
            callback.onError("Firebase Storage unavailable.");
            return null;
        }
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            callback.onError("Sign in required to upload media.");
            return null;
        }
        long maxBytes = "photo".equals(kind) ? MAX_PHOTO_BYTES
                : ("audio".equals(kind) ? MAX_AUDIO_BYTES : MAX_VIDEO_BYTES);
        if (file.length() <= 0) {
            callback.onError("Selected media file is empty.");
            return null;
        }
        if (file.length() > maxBytes) {
            long mb = maxBytes / (1024L * 1024L);
            callback.onError("File exceeds the " + mb + " MB upload limit.");
            return null;
        }

        String uid = currentUser.getUid();
        String safeInfoId = (infoId != null && !infoId.trim().isEmpty()) ? infoId.trim() : ("i" + System.currentTimeMillis());
        String ext;
        if ("photo".equals(kind)) {
            if ("image/png".equalsIgnoreCase(mimeType)) ext = "png";
            else if ("image/webp".equalsIgnoreCase(mimeType)) ext = "webp";
            else ext = "jpg";
        } else if ("audio".equals(kind)) {
            ext = "m4a";
        } else {
            if ("video/quicktime".equalsIgnoreCase(mimeType)) ext = "mov";
            else if ("video/webm".equalsIgnoreCase(mimeType)) ext = "webm";
            else ext = "mp4";
        }
        // Matches storage.rules: (photo|video|audio)_[0-9]+.(ext)
        String path = "updates/" + uid + "/" + safeInfoId + "/" + kind + "_" + System.currentTimeMillis() + "." + ext;
        StorageReference ref = FirebaseStorage.getInstance().getReference(path);
        StorageMetadata metadata = new StorageMetadata.Builder()
                .setContentType(mimeType != null ? mimeType : "application/octet-stream")
                .setCustomMetadata("ownerUid", uid)
                .setCustomMetadata("infoId", safeInfoId)
                .build();

        UploadTask uploadTask = ref.putFile(Uri.fromFile(file), metadata);
        uploadTask.addOnProgressListener(snapshot -> {
            long total = snapshot.getTotalByteCount();
            if (total > 0) {
                int pct = (int) Math.min(100, (100L * snapshot.getBytesTransferred()) / total);
                callback.onProgress(pct);
            }
        });
        uploadTask.continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null ? task.getException() : new Exception("Upload failed");
                    }
                    return ref.getDownloadUrl();
                })
                .addOnSuccessListener(uri -> callback.onSuccess(normalizeUrlForFirestore(uri.toString())))
                .addOnFailureListener(e -> {
                    Log.e(TAG, "uploadUpdateMedia failed (" + kind + ")", e);
                    callback.onError(e.getMessage() != null ? e.getMessage() : "Media upload failed");
                });
        return uploadTask;
    }

    public UploadTask uploadAvatarBytes(String uid, byte[] jpegBytes, UploadCallback callback) {
        if (jpegBytes == null || jpegBytes.length == 0) {
            callback.onError("Empty image");
            return null;
        }
        if (jpegBytes.length > MAX_AVATAR_BYTES) {
            callback.onError("Avatar image exceeds the 2 MB limit.");
            return null;
        }
        if (!InfoChainApp.isFirebaseReady() || uid == null || uid.isEmpty()) {
            callback.onError("Firebase Storage unavailable");
            return null;
        }
        String path = "avatars/" + uid + "/profile.jpg";
        StorageReference ref = FirebaseStorage.getInstance().getReference(path);
        StorageMetadata metadata = new StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCustomMetadata("ownerUid", uid)
                .build();

        UploadTask uploadTask = ref.putBytes(jpegBytes, metadata);
        uploadTask.addOnProgressListener(snapshot -> {
            long total = snapshot.getTotalByteCount();
            if (total > 0) {
                int pct = (int) Math.min(100, (100L * snapshot.getBytesTransferred()) / total);
                callback.onProgress(pct);
            }
        });
        uploadTask.continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null ? task.getException() : new Exception("Avatar upload failed");
                    }
                    return ref.getDownloadUrl();
                })
                .addOnSuccessListener(uri -> callback.onSuccess(normalizeUrlForFirestore(uri.toString())))
                .addOnFailureListener(e -> {
                    Log.e(TAG, "uploadAvatarBytes failed", e);
                    callback.onError(e.getMessage() != null ? e.getMessage() : "Avatar upload failed");
                });
        return uploadTask;
    }

    public void deleteByUrl(String url) {
        if (!InfoChainApp.isFirebaseReady() || url == null) return;
        String resolved = resolveDisplayUrl(url);
        boolean allowEmulatorHttp = BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR && resolved.startsWith("http://");
        if (!resolved.startsWith("https://") && !allowEmulatorHttp) return;
        try {
            StorageReference ref;
            if (allowEmulatorHttp && resolved.contains("/o/")) {
                String afterO = resolved.substring(resolved.indexOf("/o/") + 3);
                int q = afterO.indexOf('?');
                String encodedPath = q >= 0 ? afterO.substring(0, q) : afterO;
                ref = FirebaseStorage.getInstance().getReference(Uri.decode(encodedPath));
            } else {
                ref = FirebaseStorage.getInstance().getReferenceFromUrl(resolved);
            }
            ref.delete()
                    .addOnFailureListener(e -> Log.w(TAG, "Could not delete remote media: " + e.getMessage()));
        } catch (Exception e) {
            Log.w(TAG, "Invalid storage URL for deletion: " + e.getMessage());
        }
    }
}
