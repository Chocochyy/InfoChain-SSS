package com.infochain.sss;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.PostReport;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.ContentModerationHelper;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class ModerationTest {

    @Test
    public void contentModerationHelper_detectsViolentEnglishAndIndonesianWithoutFalsePositives() {
        // Benign community updates must not be falsely flagged
        ContentModerationHelper.AnalysisResult flood = ContentModerationHelper.analyze(
                "Flooding on Jalan Raya Cikarang",
                "Heavy rain caused 40cm water level blocking eastbound lane. Commuters use detour.");
        assertFalse(flood.isFlagged());
        assertEquals(ContentModerationHelper.RiskLevel.NONE, flood.riskLevel);

        ContentModerationHelper.AnalysisResult accident = ContentModerationHelper.analyze(
                "Minor traffic accident near toll gate",
                "Emergency ambulance on scene, one lane closed for 30 minutes.");
        assertFalse(accident.isFlagged());

        // High-risk English violence
        ContentModerationHelper.AnalysisResult violentEn = ContentModerationHelper.analyze(
                "Warning",
                "I will bring a bomb and kill everyone at the plaza");
        assertTrue(violentEn.isFlagged());
        assertTrue(violentEn.isHighRisk());
        assertEquals(Constants.REASON_VIOLENCE, violentEn.suggestedReason);
        assertFalse(violentEn.matchedTerms.isEmpty());

        // High-risk Indonesian violence
        ContentModerationHelper.AnalysisResult violentId = ContentModerationHelper.analyze(
                "Ancaman di jalan",
                "Awas saya bakal bacok dan bunuh orang di dekat pasar");
        assertTrue(violentId.isFlagged());
        assertTrue(violentId.isHighRisk());

        // Medium-risk abuse / brawl
        ContentModerationHelper.AnalysisResult mediumRisk = ContentModerationHelper.analyze(
                "Tawuran di perempatan",
                "Ada ancaman kekerasan dan membawa celurit di area ini");
        assertTrue(mediumRisk.isFlagged());
        assertEquals(ContentModerationHelper.RiskLevel.MEDIUM, mediumRisk.riskLevel);
    }

    @Test
    public void postReport_roundTripPreservesSnapshotsSeverityAndReviewAudit() {
        PostReport src = new PostReport();
        src.id = "pr_i100_u_bob";
        src.infoId = "i100";
        src.infoTitle = "Violent Threat Post";
        src.infoDescriptionSnapshot = "Dangerous threat content snapshot";
        src.infoCategory = "Emergency";
        src.infoLocation = "Cikarang";
        src.postAuthorName = "Bad Actor";
        src.postAuthorKey = "u_bad_actor";
        src.postAuthorUid = "uid_bad";
        src.reporterName = "Bob Neighbor";
        src.reporterKey = "u_bob";
        src.reporterUid = "uid_bob";
        src.reason = Constants.REASON_VIOLENCE;
        src.details = "Contains direct physical threats.";
        src.autoFlagged = false;
        src.severity = Constants.SEVERITY_HIGH;
        src.status = Constants.REPORT_STATUS_OPEN;
        src.createdAt = 1797000000000L;
        src.updatedAt = 1797000000000L;

        assertTrue(src.isOpen());
        Map<String, Object> encoded = src.toMap();
        PostReport decoded = PostReport.fromMap(src.id, encoded);

        assertEquals(src.id, decoded.id);
        assertEquals(src.infoId, decoded.infoId);
        assertEquals(src.infoTitle, decoded.infoTitle);
        assertEquals(src.infoDescriptionSnapshot, decoded.infoDescriptionSnapshot);
        assertEquals(src.postAuthorKey, decoded.postAuthorKey);
        assertEquals(src.reporterKey, decoded.reporterKey);
        assertEquals(Constants.SEVERITY_HIGH, decoded.severity);
        assertEquals(Constants.REPORT_STATUS_OPEN, decoded.status);
        assertTrue(decoded.isOpen());

        decoded.status = Constants.REPORT_STATUS_TAKEN_DOWN;
        assertFalse(decoded.isOpen());
    }

    @Test
    public void infoItem_softTakedownRoundTripAndCleanNewPostMap() {
        // Regular new post omits admin takedown keys to preserve strict Firestore create allowlist
        InfoItem regular = new InfoItem();
        regular.id = "i_reg_1";
        regular.title = "Road Maintenance";
        regular.description = "Lane 2 repaving until 17:00.";
        Map<String, Object> regMap = regular.toMap();
        assertFalse(regMap.containsKey("takenDown"));
        assertFalse(regMap.containsKey("moderationStatus"));
        assertFalse(regular.isTakenDown());

        // Soft-taken-down post serializes and deserializes moderation fields & audit history
        InfoItem moderated = new InfoItem();
        moderated.id = "i_mod_1";
        moderated.title = "Removed Violent Post";
        moderated.description = "Original description";
        moderated.takenDown = true;
        moderated.moderationStatus = Constants.MOD_STATUS_TAKEN_DOWN;
        moderated.lifecycleStatus = Constants.STATUS_TAKEN_DOWN;
        moderated.takedownReason = "Violent threats against residents";
        moderated.takenDownBy = "Admin Alice";
        moderated.takenDownByKey = "u_admin_alice";
        moderated.takenDownAt = 1797000100000L;
        Map<String, Object> audit = new HashMap<>();
        audit.put("action", Constants.ACTION_POST_TAKEN_DOWN);
        audit.put("reason", "Violent threats against residents");
        audit.put("adminName", "Admin Alice");
        audit.put("timestamp", 1797000100000L);
        moderated.moderationHistory = Collections.singletonList(audit);

        InfoItem decoded = InfoItem.fromMap("i_mod_1", moderated.toMap());
        assertTrue(decoded.isTakenDown());
        assertEquals(Constants.STATUS_TAKEN_DOWN, decoded.getEffectiveLifecycleStatus());
        assertEquals("Violent threats against residents", decoded.takedownReason);
        assertEquals("Admin Alice", decoded.takenDownBy);
        assertEquals(1, decoded.moderationHistory.size());
        assertEquals("Taken Down", Constants.lifecycleLabel(decoded.getEffectiveLifecycleStatus(), decoded.resolutionType));
    }

    @Test
    public void userProfile_readsAdminAndDisabledFieldsWithoutExposingThemInRegularToMap() {
        Map<String, Object> serverDoc = new HashMap<>();
        serverDoc.put("uid", "uid_123");
        serverDoc.put("name", "Moderator Jane");
        serverDoc.put("role", "admin");
        serverDoc.put("disabled", false);

        UserProfile admin = UserProfile.fromMap("u_jane", serverDoc);
        assertTrue(admin.isAdmin());
        assertFalse(admin.isDisabled());

        // Self-save toMap() MUST NOT include role or disabled fields (prevents privilege escalation)
        Map<String, Object> selfSave = admin.toMap();
        assertFalse(selfSave.containsKey("role"));
        assertFalse(selfSave.containsKey("disabled"));
        assertFalse(selfSave.containsKey("disabledReason"));

        Map<String, Object> bannedDoc = new HashMap<>();
        bannedDoc.put("uid", "uid_456");
        bannedDoc.put("name", "Suspended User");
        bannedDoc.put("role", "user");
        bannedDoc.put("disabled", true);
        bannedDoc.put("disabledReason", "Repeated violent posts");
        bannedDoc.put("disabledAt", 1797000200000L);
        bannedDoc.put("disabledBy", "Moderator Jane");

        UserProfile banned = UserProfile.fromMap("u_suspended", bannedDoc);
        assertFalse(banned.isAdmin());
        assertTrue(banned.isDisabled());
        assertEquals("Repeated violent posts", banned.disabledReason);
        assertEquals("Moderator Jane", banned.disabledBy);
    }
}
