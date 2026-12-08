package com.infochain.sss.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * M4: Pure, unit-testable pre-upload report field validation, video MIME validation,
 * and abandoned draft upload cleanup logic shared with AddUpdateActivity.
 */
public final class ReportFormValidator {

    public static final int MIN_TITLE_LEN = 3;
    public static final int MAX_TITLE_LEN = 120;
    public static final int MIN_LOCATION_LEN = 2;
    public static final int MAX_LOCATION_LEN = 140;
    public static final int MIN_DESC_LEN = 5;
    public static final int MAX_DESC_LEN = 1000;
    public static final int MIN_AUDIENCE_LEN = 1;
    public static final int MAX_AUDIENCE_LEN = 140;

    // Aligned 1:1 with storage.rules validVideoUpload()
    private static final Set<String> ALLOWED_VIDEO_MIMES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "video/mp4", "video/quicktime", "video/webm", "video/3gpp"
            ))
    );

    public enum Field {
        NONE, TITLE, LOCATION, DESCRIPTION, AUDIENCE, SCHEDULE, VIDEO_MIME
    }

    public static final class ValidationResult {
        public final boolean valid;
        public final Field field;
        public final String message;

        private ValidationResult(boolean valid, Field field, String message) {
            this.valid = valid;
            this.field = field;
            this.message = message;
        }

        public static ValidationResult ok() {
            return new ValidationResult(true, Field.NONE, "");
        }

        public static ValidationResult fail(Field field, String message) {
            return new ValidationResult(false, field, message);
        }
    }

    public interface UrlDeleter {
        void delete(String url);
    }

    private ReportFormValidator() {}

    public static String normalizeBaseMime(String rawMime) {
        if (rawMime == null) return "";
        int semi = rawMime.indexOf(';');
        String base = semi >= 0 ? rawMime.substring(0, semi) : rawMime;
        return base.trim().toLowerCase(Locale.US);
    }

    public static boolean isAllowedVideoMime(String rawMime) {
        String base = normalizeBaseMime(rawMime);
        return !base.isEmpty() && ALLOWED_VIDEO_MIMES.contains(base);
    }

    public static ValidationResult validateReportForm(
            String title,
            String location,
            String desc,
            String audience,
            long startMs,
            long endMs,
            boolean hasVideo,
            String videoMimeType) {
        String t = title != null ? title.trim() : "";
        String l = location != null ? location.trim() : "";
        String d = desc != null ? desc.trim() : "";
        String a = audience != null ? audience.trim() : "";

        if (t.length() < MIN_TITLE_LEN || t.length() > MAX_TITLE_LEN) {
            return ValidationResult.fail(Field.TITLE, "Title must be between 3 and 120 characters.");
        }
        if (l.length() < MIN_LOCATION_LEN || l.length() > MAX_LOCATION_LEN) {
            return ValidationResult.fail(Field.LOCATION, "Location must be between 2 and 140 characters.");
        }
        if (d.length() < MIN_DESC_LEN || d.length() > MAX_DESC_LEN) {
            return ValidationResult.fail(Field.DESCRIPTION, "Description must be between 5 and 1000 characters.");
        }
        if (a.length() < MIN_AUDIENCE_LEN || a.length() > MAX_AUDIENCE_LEN) {
            return ValidationResult.fail(Field.AUDIENCE, "Audience must be between 1 and 140 characters.");
        }
        if (hasVideo && videoMimeType != null && !isAllowedVideoMime(videoMimeType)) {
            return ValidationResult.fail(Field.VIDEO_MIME, "Unsupported video format. Please pick an MP4, MOV, WebM, or 3GP video.");
        }
        if (endMs <= startMs) {
            return ValidationResult.fail(Field.SCHEDULE, "Expiry time must be after the start time.");
        }
        return ValidationResult.ok();
    }

    /**
     * Deletes every newly uploaded draft Storage URL when the report was NOT saved,
     * and clears the tracking list so duplicate deletes cannot happen.
     */
    public static int cleanupAbandonedDraftUploads(
            boolean savedSuccessfully,
            List<String> uploadedDraftUrls,
            UrlDeleter deleter) {
        if (savedSuccessfully || uploadedDraftUrls == null || uploadedDraftUrls.isEmpty()) {
            return 0;
        }
        List<String> toDelete = new ArrayList<>(uploadedDraftUrls);
        uploadedDraftUrls.clear();
        int deleted = 0;
        for (String url : toDelete) {
            if (url != null && !url.isEmpty() && deleter != null) {
                deleter.delete(url);
                deleted++;
            }
        }
        return deleted;
    }
}
