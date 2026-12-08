package com.infochain.sss;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.ReplyItem;
import com.infochain.sss.data.repository.AuthRepository;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;
import com.infochain.sss.util.ReportFormValidator;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ModelAndUtilTest {

    @Test
    public void infoItem_roundTripPreservesMediaUrlsAndLifecycleFields() {
        InfoItem src = new InfoItem();
        src.id = "i_media_1";
        src.title = "Water Pipe Maintenance";
        src.category = "Road Maintenance";
        src.location = "Cikarang";
        src.start = "2026-12-08T08:00";
        src.end = "2026-12-08T14:00";
        src.audience = "Residents";
        src.description = "Lane 1 restricted during maintenance.";
        src.source = "Public works notice";
        src.author = "Alice QA";
        src.authorKey = "u_alice_qa_example_com";
        src.authorUid = "uid_alice_qa";
        src.created = 1796668000000L;
        src.mediaUrl = "http://127.0.0.1:9199/v0/b/demo-infochain-sss.appspot.com/o/photo.jpg";
        src.audioUrl = "http://127.0.0.1:9199/v0/b/demo-infochain-sss.appspot.com/o/audio.m4a";
        src.videoUrl = "http://127.0.0.1:9199/v0/b/demo-infochain-sss.appspot.com/o/video.mp4";
        src.urgent = true;
        src.lifecycleStatus = Constants.STATUS_CONFIRMED;
        src.resolutionType = Constants.RESOLUTION_NONE;
        src.confirmedBy.put("u_bob_qa_example_com", 1796668200000L);
        src.replyCount = 2;

        Map<String, Object> map = src.toMap();
        InfoItem decoded = InfoItem.fromMap("i_media_1", map);

        assertEquals(src.id, decoded.id);
        assertEquals(src.title, decoded.title);
        assertEquals(src.mediaUrl, decoded.mediaUrl);
        assertEquals(src.audioUrl, decoded.audioUrl);
        assertEquals(src.videoUrl, decoded.videoUrl);
        assertTrue(decoded.urgent);
        assertEquals(Constants.STATUS_CONFIRMED, decoded.lifecycleStatus);
        assertEquals(1, decoded.getConfirmCount());
        assertEquals(2, decoded.getDisplayReplyCount());
        // New toMap() keeps embedded replies map empty (replies live in subcollection)
        assertTrue(decoded.replies.isEmpty());
    }

    @Test
    public void replyItem_roundTripPreservesSubcollectionFields() {
        ReplyItem r = new ReplyItem();
        r.id = "r_sub_1";
        r.infoId = "i_media_1";
        r.text = "Road crew finished clearing the east lane.";
        r.author = "Bob Peer";
        r.authorKey = "u_bob_qa_example_com";
        r.authorUid = "uid_bob_qa";
        r.created = 1796668100000L;
        r.updatedAt = 1796668200000L;
        r.isProgressUpdate = true;
        r.helpfulBy.put("u_alice_qa_example_com", 1796668300000L);

        ReplyItem decoded = ReplyItem.fromMap("r_sub_1", r.toMap());
        assertEquals("r_sub_1", decoded.id);
        assertEquals("i_media_1", decoded.infoId);
        assertEquals("Road crew finished clearing the east lane.", decoded.text);
        assertTrue(decoded.isProgressUpdate);
        assertEquals(1, decoded.helpfulBy.size());
        assertEquals(1796668200000L, decoded.updatedAt);
    }

    @Test
    public void constantsUserKeyAndAuthEmailValidation() {
        assertEquals("u_alice_qa_example_com", Constants.userKeyFor("Alice", "  Alice.QA@Example.com "));
        assertEquals("alice.qa@example.com", AuthRepository.normalizeEmail(" Alice.QA@Example.COM "));

        assertTrue(AuthRepository.isValidEmailSyntax("resident@gmail.com"));
        assertTrue(AuthRepository.isValidEmailSyntax("user@outlook.com"));
        assertTrue(AuthRepository.isValidEmailSyntax("admin@custom-neighborhood.org"));
        assertFalse(AuthRepository.isValidEmailSyntax("not-an-email"));
        assertFalse(AuthRepository.isValidEmailSyntax("bad..dots@gmail.com"));
        assertFalse(AuthRepository.isValidEmailSyntax("user@localhost"));

        assertTrue(AuthRepository.isDisposableEmail("user@mailinator.com"));
        assertTrue(AuthRepository.isDisposableEmail("test@sub.yopmail.com"));
        assertTrue(AuthRepository.isDisposableEmail("bot@10minutemail.com"));
        assertTrue(AuthRepository.isDisposableEmail("throw@guerrillamail.com"));
        assertTrue(AuthRepository.isDisposableEmail("temp@inboxkitten.com"));
        assertFalse(AuthRepository.isDisposableEmail("alice@gmail.com"));
    }

    @Test
    public void dateTimeUtils_activeAndUpcomingWindows() {
        long now = System.currentTimeMillis();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);

        InfoItem active = new InfoItem();
        active.start = fmt.format(new Date(now - 3_600_000L));
        active.end = fmt.format(new Date(now + 3_600_000L));
        assertTrue(DateTimeUtils.isInfoActive(active));
        assertFalse(DateTimeUtils.isInfoUpcoming(active));

        InfoItem upcoming = new InfoItem();
        upcoming.start = fmt.format(new Date(now + 7_200_000L));
        upcoming.end = fmt.format(new Date(now + 10_800_000L));
        assertFalse(DateTimeUtils.isInfoActive(upcoming));
        assertTrue(DateTimeUtils.isInfoUpcoming(upcoming));

        InfoItem expired = new InfoItem();
        expired.start = fmt.format(new Date(now - 10_800_000L));
        expired.end = fmt.format(new Date(now - 3_600_000L));
        assertFalse(DateTimeUtils.isInfoActive(expired));
        assertFalse(DateTimeUtils.isInfoUpcoming(expired));
    }

    @Test
    public void m4_reportFormValidator_validatesLengthsVideoMimeAndAbandonedDraftCleanup() {
        long start = 1_700_000_000_000L;
        long end = start + 3_600_000L;

        // Valid form passes
        ReportFormValidator.ValidationResult ok = ReportFormValidator.validateReportForm(
                "Flooding on Main Road", "Cikarang North", "Water 40cm high blocking lane.", "Commuters",
                start, end, true, "video/mp4");
        assertTrue(ok.valid);

        // Title too short (<3) and too long (>120) rejected
        assertFalse(ReportFormValidator.validateReportForm(
                "Hi", "Cikarang", "Valid description text", "Residents", start, end, false, null).valid);
        StringBuilder longTitle = new StringBuilder();
        for (int i = 0; i < 121; i++) longTitle.append('a');
        assertFalse(ReportFormValidator.validateReportForm(
                longTitle.toString(), "Cikarang", "Valid description text", "Residents", start, end, false, null).valid);

        // Location too short (<2), description too short (<5), empty audience, inverted schedule rejected
        assertFalse(ReportFormValidator.validateReportForm(
                "Valid Title", "A", "Valid description text", "Residents", start, end, false, null).valid);
        assertFalse(ReportFormValidator.validateReportForm(
                "Valid Title", "Cikarang", "Hey", "Residents", start, end, false, null).valid);
        assertFalse(ReportFormValidator.validateReportForm(
                "Valid Title", "Cikarang", "Valid description text", "", start, end, false, null).valid);
        assertFalse(ReportFormValidator.validateReportForm(
                "Valid Title", "Cikarang", "Valid description text", "Residents", end, start, false, null).valid);

        // Video MIME allowlist vs rejection
        assertTrue(ReportFormValidator.isAllowedVideoMime("video/mp4"));
        assertTrue(ReportFormValidator.isAllowedVideoMime("video/quicktime"));
        assertTrue(ReportFormValidator.isAllowedVideoMime("video/webm;codecs=vp9"));
        assertTrue(ReportFormValidator.isAllowedVideoMime("video/3gpp"));
        assertFalse(ReportFormValidator.isAllowedVideoMime("video/x-msvideo"));
        assertFalse(ReportFormValidator.isAllowedVideoMime("video/x-matroska"));
        assertFalse(ReportFormValidator.isAllowedVideoMime("text/html"));
        ReportFormValidator.ValidationResult badVid = ReportFormValidator.validateReportForm(
                "Valid Title", "Cikarang", "Valid description text", "Residents", start, end, true, "video/x-msvideo");
        assertFalse(badVid.valid);
        assertEquals(ReportFormValidator.Field.VIDEO_MIME, badVid.field);

        // Abandoned draft cleanup deletes uploaded URLs when unsaved, and skips when saved
        List<String> savedDrafts = new ArrayList<>(Arrays.asList("https://storage/photo_1.jpg"));
        List<String> deletedWhenSaved = new ArrayList<>();
        assertEquals(0, ReportFormValidator.cleanupAbandonedDraftUploads(true, savedDrafts, deletedWhenSaved::add));
        assertTrue(deletedWhenSaved.isEmpty());

        List<String> abandonedDrafts = new ArrayList<>(Arrays.asList(
                "https://storage/photo_1.jpg", "https://storage/video_2.mp4"));
        List<String> deletedWhenAbandoned = new ArrayList<>();
        assertEquals(2, ReportFormValidator.cleanupAbandonedDraftUploads(false, abandonedDrafts, deletedWhenAbandoned::add));
        assertEquals(2, deletedWhenAbandoned.size());
        assertTrue(abandonedDrafts.isEmpty());
    }

    @Test
    public void m2_authRepository_surfacesAndConsumesVerificationEmailFailureOnce() {
        AuthRepository repo = new AuthRepository();
        assertEquals(null, repo.consumeLastVerificationEmailError());

        repo.recordVerificationEmailError("Too many attempts. Please wait a moment and try again.");
        String first = repo.consumeLastVerificationEmailError();
        assertTrue(first != null && first.contains("could not send the verification email")
                && first.contains("Too many attempts"));
        // Consumed once so subsequent opens do not show stale error
        assertEquals(null, repo.consumeLastVerificationEmailError());
    }
}
