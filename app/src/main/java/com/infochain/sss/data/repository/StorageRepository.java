package com.infochain.sss.data.repository;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;
import com.google.firebase.storage.UploadTask;
import com.infochain.sss.BuildConfig;
import com.infochain.sss.InfoChainApp;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class StorageRepository {

    private static final String TAG = "StorageRepository";
    public static final long MAX_AVATAR_BYTES = 2L * 1024L * 1024L;
    public static final long MAX_PHOTO_BYTES = 8L * 1024L * 1024L;
    public static final long MAX_AUDIO_BYTES = 5L * 1024L * 1024L;
    public static final long MAX_VIDEO_BYTES = 15L * 1024L * 1024L;
    public static final long MAX_MEDIA_BYTES = MAX_VIDEO_BYTES;

    private static final String CANONICAL_STORAGE_PREFIX = "https://firebasestorage.googleapis.com/";
    private static final String CLOUDINARY_HOST_PREFIX = "https://res.cloudinary.com/";
    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int READ_TIMEOUT_MS = 60_000;

    private final ExecutorService uploadExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicReference<AtomicBoolean> activeCancelFlag = new AtomicReference<>();
    private final AtomicReference<HttpURLConnection> activeConnection = new AtomicReference<>();

    public interface UploadCallback {
        default void onProgress(int percent) {}
        void onSuccess(String downloadUrl);
        void onError(String message);
    }

    /**
     * Uses Cloudinary unsigned uploads for production builds when configured (free Spark tier friendly),
     * while keeping local Firebase Storage Emulator active for `-PuseFirebaseEmulator=true` test/demo builds.
     */
    public static boolean shouldUseCloudinary() {
        return !BuildConfig.USE_FIREBASE_EMULATOR
                && BuildConfig.CLOUDINARY_CLOUD_NAME != null
                && !BuildConfig.CLOUDINARY_CLOUD_NAME.trim().isEmpty()
                && BuildConfig.CLOUDINARY_UPLOAD_PRESET != null
                && !BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim().isEmpty();
    }

    public static String cloudinaryResourceType(String kind) {
        return "photo".equals(kind) ? "image" : "video";
    }

    public static String buildCloudinaryMediaPublicId(String uid, String infoId, String kind, long timestampMs) {
        return "infochain/updates/" + uid + "/" + infoId + "/" + kind + "_" + timestampMs;
    }

    public static String buildCloudinaryAvatarPublicId(String uid, long timestampMs) {
        return "infochain/avatars/" + uid + "/profile_" + timestampMs;
    }

    public void cancelActiveUpload() {
        AtomicBoolean flag = activeCancelFlag.getAndSet(null);
        if (flag != null) {
            flag.set(true);
        }
        HttpURLConnection conn = activeConnection.getAndSet(null);
        if (conn != null) {
            try {
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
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

        long nowMs = System.currentTimeMillis();
        String safeMime = mimeType != null ? mimeType : "application/octet-stream";

        if (shouldUseCloudinary()) {
            String resourceType = cloudinaryResourceType(kind);
            String publicId = buildCloudinaryMediaPublicId(uid, safeInfoId, kind, nowMs);
            String fileName = kind + "_" + nowMs + "." + ext;
            uploadFileToCloudinary(resourceType, publicId, fileName, safeMime, file, callback);
            return null;
        }

        // Matches storage.rules: (photo|video|audio)_[0-9]+.(ext)
        String path = "updates/" + uid + "/" + safeInfoId + "/" + kind + "_" + nowMs + "." + ext;
        StorageReference ref = FirebaseStorage.getInstance().getReference(path);
        StorageMetadata metadata = new StorageMetadata.Builder()
                .setContentType(safeMime)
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

        if (shouldUseCloudinary()) {
            long nowMs = System.currentTimeMillis();
            String publicId = buildCloudinaryAvatarPublicId(uid, nowMs);
            String fileName = "profile_" + nowMs + ".jpg";
            uploadBytesToCloudinary("image", publicId, fileName, "image/jpeg", jpegBytes, callback);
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

    private void uploadFileToCloudinary(
            String resourceType,
            String publicId,
            String fileName,
            String mimeType,
            File file,
            UploadCallback callback
    ) {
        uploadStreamToCloudinary(
                resourceType,
                publicId,
                fileName,
                mimeType,
                file.length(),
                () -> new BufferedInputStream(new FileInputStream(file)),
                callback
        );
    }

    private void uploadBytesToCloudinary(
            String resourceType,
            String publicId,
            String fileName,
            String mimeType,
            byte[] bytes,
            UploadCallback callback
    ) {
        uploadStreamToCloudinary(
                resourceType,
                publicId,
                fileName,
                mimeType,
                bytes.length,
                () -> new ByteArrayInputStream(bytes),
                callback
        );
    }

    private interface StreamSupplier {
        InputStream open() throws IOException;
    }

    private void uploadStreamToCloudinary(
            String resourceType,
            String publicId,
            String fileName,
            String mimeType,
            long payloadLength,
            StreamSupplier streamSupplier,
            UploadCallback callback
    ) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        activeCancelFlag.set(cancelled);

        uploadExecutor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME.trim();
                String uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET.trim();
                String endpoint = "https://api.cloudinary.com/v1_1/" + cloudName + "/" + resourceType + "/upload";
                String boundary = "----InfoChainBoundary" + System.currentTimeMillis();
                String crlf = "\r\n";

                StringBuilder preamble = new StringBuilder();
                preamble.append("--").append(boundary).append(crlf)
                        .append("Content-Disposition: form-data; name=\"upload_preset\"").append(crlf).append(crlf)
                        .append(uploadPreset).append(crlf);
                preamble.append("--").append(boundary).append(crlf)
                        .append("Content-Disposition: form-data; name=\"public_id\"").append(crlf).append(crlf)
                        .append(publicId).append(crlf);
                preamble.append("--").append(boundary).append(crlf)
                        .append("Content-Disposition: form-data; name=\"file\"; filename=\"").append(fileName).append("\"").append(crlf)
                        .append("Content-Type: ").append(mimeType).append(crlf).append(crlf);

                byte[] preambleBytes = preamble.toString().getBytes(StandardCharsets.UTF_8);
                byte[] epilogueBytes = (crlf + "--" + boundary + "--" + crlf).getBytes(StandardCharsets.UTF_8);
                long totalLength = preambleBytes.length + payloadLength + epilogueBytes.length;

                conn = (HttpURLConnection) new URL(endpoint).openConnection();
                activeConnection.set(conn);
                conn.setDoOutput(true);
                conn.setUseCaches(false);
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                conn.setFixedLengthStreamingMode(totalLength);

                try (OutputStream out = conn.getOutputStream();
                     InputStream in = streamSupplier.open()) {
                    out.write(preambleBytes);

                    byte[] buffer = new byte[16 * 1024];
                    long uploaded = 0;
                    int lastPct = -1;
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (cancelled.get()) {
                            return;
                        }
                        out.write(buffer, 0, read);
                        uploaded += read;
                        if (payloadLength > 0) {
                            int pct = (int) Math.min(99, (99L * uploaded) / payloadLength);
                            if (pct != lastPct) {
                                lastPct = pct;
                                int reportPct = pct;
                                mainHandler.post(() -> {
                                    if (!cancelled.get()) {
                                        callback.onProgress(reportPct);
                                    }
                                });
                            }
                        }
                    }

                    out.write(epilogueBytes);
                    out.flush();
                }

                if (cancelled.get()) {
                    return;
                }

                int statusCode = conn.getResponseCode();
                InputStream respStream = (statusCode >= 200 && statusCode < 300)
                        ? conn.getInputStream()
                        : conn.getErrorStream();
                String responseBody = readStream(respStream);

                if (statusCode >= 200 && statusCode < 300) {
                    JSONObject json = new JSONObject(responseBody);
                    String secureUrl = json.optString("secure_url", "").trim();
                    if (secureUrl.isEmpty()) {
                        throw new IOException("Upload succeeded but server returned no URL.");
                    }
                    mainHandler.post(() -> {
                        if (!cancelled.get()) {
                            callback.onProgress(100);
                            callback.onSuccess(secureUrl);
                        }
                    });
                } else {
                    String errMsg = parseCloudinaryError(responseBody, statusCode);
                    Log.e(TAG, "Cloudinary upload failed (" + statusCode + "): " + errMsg);
                    mainHandler.post(() -> {
                        if (!cancelled.get()) {
                            callback.onError(errMsg);
                        }
                    });
                }
            } catch (Exception e) {
                if (cancelled.get()) {
                    return;
                }
                Log.e(TAG, "Cloudinary upload error", e);
                String msg = e.getMessage() != null && !e.getMessage().trim().isEmpty()
                        ? e.getMessage()
                        : "Media upload failed. Check your internet connection.";
                mainHandler.post(() -> {
                    if (!cancelled.get()) {
                        callback.onError(msg);
                    }
                });
            } finally {
                activeConnection.compareAndSet(conn, null);
                activeCancelFlag.compareAndSet(cancelled, null);
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
    }

    private static String readStream(InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static String parseCloudinaryError(String body, int statusCode) {
        if (body != null && !body.trim().isEmpty()) {
            try {
                JSONObject json = new JSONObject(body);
                JSONObject err = json.optJSONObject("error");
                if (err != null) {
                    String msg = err.optString("message", "").trim();
                    if (!msg.isEmpty()) return msg;
                }
            } catch (Exception ignored) {
            }
        }
        return "Upload failed (HTTP " + statusCode + ").";
    }

    public void deleteByUrl(String url) {
        if (!InfoChainApp.isFirebaseReady() || url == null) return;
        String resolved = resolveDisplayUrl(url);
        if (resolved.startsWith(CLOUDINARY_HOST_PREFIX)) {
            // Unsigned Cloudinary client uploads cannot be deleted client-side without an API secret.
            return;
        }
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
