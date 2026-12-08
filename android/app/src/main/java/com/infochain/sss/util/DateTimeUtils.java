package com.infochain.sss.util;

import com.infochain.sss.data.model.InfoItem;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class DateTimeUtils {
    private DateTimeUtils() {}

    public static String todayAt(int hour) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hour)));
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
        return fmt.format(cal.getTime());
    }

    public static String formatIsoFromCalendar(Calendar cal) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
        return fmt.format(cal.getTime());
    }

    public static long parseIsoMillis(String iso) {
        if (iso == null || iso.trim().isEmpty()) return 0L;
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm"
        };
        for (String p : patterns) {
            try {
                SimpleDateFormat fmt = new SimpleDateFormat(p, Locale.US);
                Date d = fmt.parse(iso.trim());
                if (d != null) return d.getTime();
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    public static String formatDisplayDateTime(String iso) {
        long ms = parseIsoMillis(iso);
        if (ms <= 0L) return "Not set";
        return formatDisplayDateTime(ms);
    }

    public static String formatDisplayDateTime(long millis) {
        if (millis <= 0L) return "Not set";
        SimpleDateFormat fmt = new SimpleDateFormat("MMM d, HH:mm", Locale.getDefault());
        return fmt.format(new Date(millis));
    }

    public static String formatTimeOnly(String iso) {
        long ms = parseIsoMillis(iso);
        if (ms <= 0L) return "Not set";
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        return fmt.format(new Date(ms));
    }

    public static boolean isInfoActive(InfoItem item) {
        if (item == null) return false;
        long start = parseIsoMillis(item.start);
        long end = parseIsoMillis(item.end);
        if (start <= 0L || end <= 0L) return false;
        long now = System.currentTimeMillis();
        return start <= now && end >= now;
    }

    public static boolean isInfoUpcoming(InfoItem item) {
        if (item == null) return false;
        long start = parseIsoMillis(item.start);
        if (start <= 0L) return false;
        return start > System.currentTimeMillis();
    }

    public static boolean isInfoExpired(InfoItem item) {
        if (item == null) return false;
        long end = parseIsoMillis(item.end);
        if (end <= 0L) return false;
        return end < System.currentTimeMillis();
    }

    public static String formatRelativeOrDateTime(long millis) {
        if (millis <= 0L) return "Recently";
        long diff = System.currentTimeMillis() - millis;
        if (diff >= 0 && diff < 60_000L) return "Just now";
        if (diff >= 0 && diff < 3_600_000L) return (diff / 60_000L) + "m ago";
        if (diff >= 0 && diff < 86_400_000L) return (diff / 3_600_000L) + "h ago";
        return formatDisplayDateTime(millis);
    }

    public static String dayKey(long millis) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        return fmt.format(new Date(millis));
    }

    public static String formatDuration(long totalSeconds) {
        long s = Math.max(0, totalSeconds);
        long mins = s / 60;
        long secs = s % 60;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }
}
