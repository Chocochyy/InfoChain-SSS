package com.infochain.sss;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.util.Log;
import android.view.Surface;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;
import com.google.firebase.storage.UploadTask;
import com.infochain.sss.data.engine.ContributionEngine;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.ReplyItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.AuthRepository;
import com.infochain.sss.data.repository.StorageRepository;
import com.infochain.sss.ui.detail.UpdateDetailActivity;
import com.infochain.sss.ui.main.MainActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;

import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Full Final-Completion E2E Instrumentation Suite against isolated demo-infochain-sss
 * Firebase Emulators (Auth + Firestore + Storage + Cloud Functions).
 * Skips cleanly on default production-safe builds (USE_FIREBASE_EMULATOR == false).
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class EmulatorEndToEndInstrumentedTest {

    private static final String TAG = "EmulatorE2E";
    private Context context;
    private AppStore store;
    private FirebaseFirestore db;

    @Before
    public void setUp() {
        assumeTrue("Requires -PuseFirebaseEmulator=true debug build", BuildConfig.USE_FIREBASE_EMULATOR);
        context = ApplicationProvider.getApplicationContext();
        store = AppStore.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    private void signInAs(String email, String password, String expectedInfoId) throws Exception {
        store.signOut(context);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> err = new AtomicReference<>();
        store.getAuthRepo().loginWithEmail(email, password, new AuthRepository.AuthCallback() {
            @Override public void onSuccess(FirebaseUser user) {
                store.applyFirebaseUser(user);
                latch.countDown();
            }
            @Override public void onError(String message) {
                err.set(message);
                latch.countDown();
            }
        });
        assertTrue("Auth login timed out for " + email, latch.await(15, TimeUnit.SECONDS));
        assertNull("Auth login failed for " + email + ": " + err.get(), err.get());

        long deadline = System.currentTimeMillis() + 12_000L;
        while (System.currentTimeMillis() < deadline) {
            boolean synced = store.getConnStatus() == AppStore.ConnStatus.LIVE
                    && (expectedInfoId == null || store.findInfoById(expectedInfoId) != null);
            if (synced) break;
            Thread.sleep(250);
        }
        assertEquals("Expected LIVE connection status, got " + store.getConnStatus() + " (" + store.getConnErrorMessage() + ")",
                AppStore.ConnStatus.LIVE, store.getConnStatus());
        if (expectedInfoId != null) {
            assertNotNull("Expected report " + expectedInfoId + " to be synced", store.findInfoById(expectedInfoId));
        }
    }

    private boolean waitUntil(long timeoutMs, CheckCondition cond) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cond.check()) return true;
            Thread.sleep(300);
        }
        return false;
    }

    private interface CheckCondition {
        boolean check() throws Exception;
    }

    private void saveUiScreenshot(String fileName) {
        try {
            Bitmap shot = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            if (shot != null) {
                File dir = context.getExternalFilesDir(null);
                if (dir != null) {
                    File out = new File(dir, fileName);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        shot.compress(Bitmap.CompressFormat.PNG, 95, fos);
                    }
                    Log.i(TAG, "SCREENSHOT_SAVED path=" + out.getAbsolutePath());
                }
                shot.recycle();
            }
        } catch (Exception e) {
            Log.w(TAG, "Screenshot failed for " + fileName + ": " + e.getMessage());
        }
    }

    private File createValidImageFile(String name, Bitmap.CompressFormat format, int color) throws Exception {
        Bitmap bmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(color);
        File out = new File(context.getCacheDir(), name);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(format, format == Bitmap.CompressFormat.PNG ? 100 : 85, fos);
        }
        bmp.recycle();
        return out;
    }

    private File createPlayableM4aFile(String name) throws Exception {
        File out = new File(context.getCacheDir(), name);
        if (out.exists()) out.delete();

        int sampleRate = 44100;
        MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1);
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 64000);
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        codec.start();

        MediaMuxer muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int trackIdx = -1;
        boolean muxerStarted = false;
        int totalSamples = sampleRate;
        int samplesWritten = 0;
        boolean inputDone = false;
        boolean outputDone = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        while (!outputDone) {
            if (!inputDone) {
                int inIdx = codec.dequeueInputBuffer(10_000);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                    inBuf.clear();
                    if (samplesWritten >= totalSamples) {
                        codec.queueInputBuffer(inIdx, 0, 0, (samplesWritten * 1_000_000L) / sampleRate,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        int frameSamples = Math.min(1024, totalSamples - samplesWritten);
                        for (int i = 0; i < frameSamples; i++) {
                            short sample = (short) (Math.sin(2.0 * Math.PI * 440.0 * (samplesWritten + i) / sampleRate) * 8000);
                            inBuf.put((byte) (sample & 0xFF));
                            inBuf.put((byte) ((sample >> 8) & 0xFF));
                        }
                        long ptsUs = (samplesWritten * 1_000_000L) / sampleRate;
                        samplesWritten += frameSamples;
                        codec.queueInputBuffer(inIdx, 0, frameSamples * 2, ptsUs, 0);
                    }
                }
            }
            int outIdx = codec.dequeueOutputBuffer(info, 10_000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                trackIdx = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                muxerStarted = true;
            } else if (outIdx >= 0) {
                ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && muxerStarted) {
                    outBuf.position(info.offset);
                    outBuf.limit(info.offset + info.size);
                    muxer.writeSampleData(trackIdx, outBuf, info);
                }
                codec.releaseOutputBuffer(outIdx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
            }
        }
        codec.stop();
        codec.release();
        if (muxerStarted) muxer.stop();
        muxer.release();
        assertTrue("Playable M4A file must exist", out.exists() && out.length() > 500);
        return out;
    }

    private File createPlayableMp4File(String name) throws Exception {
        File out = new File(context.getCacheDir(), name);
        if (out.exists()) out.delete();

        int width = 320, height = 240, fps = 15, frameCount = 15;
        MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 300_000);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface surface = codec.createInputSurface();
        codec.start();

        MediaMuxer muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int[] trackIdxRef = {-1};
        boolean[] startedRef = {false};
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        for (int f = 0; f < frameCount; f++) {
            Canvas c = surface.lockCanvas(null);
            c.drawColor(f % 2 == 0 ? Color.rgb(11, 23, 48) : Color.rgb(37, 99, 235));
            surface.unlockCanvasAndPost(c);
            drainVideoEncoder(codec, muxer, info, trackIdxRef, startedRef);
        }
        codec.signalEndOfInputStream();

        boolean outputDone = false;
        int tryAgainCount = 0;
        while (!outputDone) {
            int outIdx = codec.dequeueOutputBuffer(info, 50_000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!startedRef[0]) {
                    trackIdxRef[0] = muxer.addTrack(codec.getOutputFormat());
                    muxer.start();
                    startedRef[0] = true;
                }
            } else if (outIdx >= 0) {
                tryAgainCount = 0;
                ByteBuffer buf = codec.getOutputBuffer(outIdx);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && startedRef[0]) {
                    buf.position(info.offset);
                    buf.limit(info.offset + info.size);
                    muxer.writeSampleData(trackIdxRef[0], buf, info);
                }
                codec.releaseOutputBuffer(outIdx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
            } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (++tryAgainCount > 25) break;
            }
        }
        codec.stop();
        codec.release();
        surface.release();
        if (startedRef[0]) muxer.stop();
        muxer.release();
        assertTrue("Playable MP4 file must exist", out.exists() && out.length() > 500);
        return out;
    }

    private void drainVideoEncoder(MediaCodec codec, MediaMuxer muxer, MediaCodec.BufferInfo info,
                                   int[] trackIdxRef, boolean[] startedRef) {
        while (true) {
            int outIdx = codec.dequeueOutputBuffer(info, 2_000);
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break;
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!startedRef[0]) {
                    trackIdxRef[0] = muxer.addTrack(codec.getOutputFormat());
                    muxer.start();
                    startedRef[0] = true;
                }
            } else if (outIdx >= 0) {
                ByteBuffer buf = codec.getOutputBuffer(outIdx);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0 && startedRef[0]) {
                    buf.position(info.offset);
                    buf.limit(info.offset + info.size);
                    muxer.writeSampleData(trackIdxRef[0], buf, info);
                }
                codec.releaseOutputBuffer(outIdx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }
    }

    private int httpGetStatusAndType(String urlStr, AtomicReference<String> contentTypeOut) throws Exception {
        String resolved = StorageRepository.resolveDisplayUrl(urlStr);
        HttpURLConnection conn = (HttpURLConnection) new URL(resolved).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(10_000);
        int code = conn.getResponseCode();
        if (contentTypeOut != null) contentTypeOut.set(conn.getContentType());
        conn.disconnect();
        return code;
    }

    @Test
    public void test01_serverRewardsLifecycleAndSecureRepliesSubcollection() throws Exception {
        signInAs("alice.qa@example.com", "TestPass123!", "i_bob_urgent_active");
        String postId = "i_bob_urgent_active";
        String meKey = store.getCurrentUserKey();

        // Verify client cannot forge ledger or achievements directly from Android SDK
        boolean forgedLedgerBlocked = false;
        try {
            Map<String, Object> fakeTx = new HashMap<>();
            fakeTx.put("userKey", meKey);
            fakeTx.put("points", 999);
            Tasks.await(db.collection("ledger").document("tx_forged_android").set(fakeTx), 10, TimeUnit.SECONDS);
        } catch (Exception e) {
            forgedLedgerBlocked = true;
        }
        assertTrue("Direct client write to ledger MUST be denied", forgedLedgerBlocked);

        boolean forgedAchBlocked = false;
        try {
            Tasks.await(db.collection("achievements").document(meKey)
                    .set(Collections.singletonMap("community_hero", Collections.singletonMap("unlockedAt", 1L))),
                    10, TimeUnit.SECONDS);
        } catch (Exception e) {
            forgedAchBlocked = true;
        }
        assertTrue("Direct client write to achievements MUST be denied", forgedAchBlocked);

        // Open Bob's report in UpdateDetailActivity -> verify non-owner controls
        Intent detailIntent = new Intent(context, UpdateDetailActivity.class);
        detailIntent.putExtra(UpdateDetailActivity.EXTRA_INFO_ID, postId);
        detailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try (ActivityScenario<UpdateDetailActivity> scenario = ActivityScenario.launch(detailIntent)) {
            Thread.sleep(600);
            scenario.onActivity(act -> {
                TextView title = act.findViewById(R.id.tvDetailTitle);
                assertEquals("Road closure on Merdeka Street", title.getText().toString());
                assertEquals(View.GONE, act.findViewById(R.id.btnDetailEdit).getVisibility());
                assertEquals(View.GONE, act.findViewById(R.id.btnDetailDelete).getVisibility());
                assertEquals(View.VISIBLE, act.findViewById(R.id.btnDetailVerify).getVisibility());
                assertEquals(View.VISIBLE, act.findViewById(R.id.btnDetailConfirmResolved).getVisibility());
            });
            saveUiScreenshot("10_detail_lifecycle.png");
        }

        // Cross-user edit rejected
        CountDownLatch crossEdit = new CountDownLatch(1);
        AtomicBoolean crossEditOk = new AtomicBoolean(true);
        store.editInfo(store.findInfoById(postId), (ok, msg) -> { crossEditOk.set(ok); crossEdit.countDown(); });
        assertTrue(crossEdit.await(5, TimeUnit.SECONDS));
        assertFalse("Cross-user edit must fail", crossEditOk.get());

        // Peer Like & Unlike (ordinary likes earn +0 pts)
        CountDownLatch likeLatch = new CountDownLatch(1);
        AtomicBoolean likeOk = new AtomicBoolean(false);
        store.toggleLikeInfo(postId, (ok, msg) -> { likeOk.set(ok); likeLatch.countDown(); });
        assertTrue(likeLatch.await(10, TimeUnit.SECONDS));
        assertTrue(likeOk.get());
        DocumentSnapshot afterLike = Tasks.await(db.collection("infos").document(postId).get(), 10, TimeUnit.SECONDS);
        assertTrue(((Map<?, ?>) afterLike.get("likes")).containsKey(meKey));

        CountDownLatch unlikeLatch = new CountDownLatch(1);
        store.toggleLikeInfo(postId, (ok, msg) -> unlikeLatch.countDown());
        assertTrue(unlikeLatch.await(10, TimeUnit.SECONDS));

        // Peer Confirm Report -> Cloud Function awards Alice +3, Bob +10, transitions OPEN -> CONFIRMED
        CountDownLatch confLatch = new CountDownLatch(1);
        AtomicBoolean confOk = new AtomicBoolean(false);
        store.confirmReport(postId, (ok, msg) -> { confOk.set(ok); confLatch.countDown(); });
        assertTrue(confLatch.await(10, TimeUnit.SECONDS));
        assertTrue("Confirm report must succeed", confOk.get());

        boolean confirmedByServer = waitUntil(12_000L, () -> {
            DocumentSnapshot infoSnap = Tasks.await(db.collection("infos").document(postId).get(), 5, TimeUnit.SECONDS);
            DocumentSnapshot aliceTx = Tasks.await(db.collection("ledger").document("tx_confirm_" + postId + "_" + meKey).get(), 5, TimeUnit.SECONDS);
            DocumentSnapshot bobTx = Tasks.await(db.collection("ledger").document("tx_report_valid_" + postId).get(), 5, TimeUnit.SECONDS);
            return Constants.STATUS_CONFIRMED.equals(infoSnap.getString("lifecycleStatus"))
                    && aliceTx.exists() && Long.valueOf(3L).equals(aliceTx.getLong("points"))
                    && bobTx.exists() && Long.valueOf(10L).equals(bobTx.getLong("points"));
        });
        assertTrue("Cloud Function must transition OPEN->CONFIRMED and award +3/+10", confirmedByServer);

        // Duplicate confirm rejected
        CountDownLatch dupConf = new CountDownLatch(1);
        AtomicBoolean dupConfOk = new AtomicBoolean(true);
        store.confirmReport(postId, (ok, msg) -> { dupConfOk.set(ok); dupConf.countDown(); });
        assertTrue(dupConf.await(5, TimeUnit.SECONDS));
        assertFalse("Duplicate confirmation must be rejected", dupConfOk.get());

        // Subscribe to subcollection replies & submit Alice's reply -> Cloud Function awards +3 & syncs replyCount
        store.subscribeRepliesForInfo(postId);
        assertTrue("Seeded subcollection reply r_cara_sub_1 must sync",
                waitUntil(8_000L, () -> store.isSubcollectionReply(postId, "r_cara_sub_1")));

        CountDownLatch repLatch = new CountDownLatch(1);
        AtomicBoolean repOk = new AtomicBoolean(false);
        store.submitReply(postId, "Confirmed north junction detour is clear for drivers.", false, (ok, msg) -> {
            repOk.set(ok);
            repLatch.countDown();
        });
        assertTrue(repLatch.await(10, TimeUnit.SECONDS));
        assertTrue("Submit subcollection reply must succeed", repOk.get());

        ReplyItem aliceReply = null;
        for (ReplyItem r : store.getRepliesForInfo(postId)) {
            if (meKey.equals(r.authorKey)) aliceReply = r;
        }
        assertNotNull("Alice reply must exist in subcollection", aliceReply);
        final String aliceReplyId = aliceReply.id;

        boolean replyRewarded = waitUntil(12_000L, () -> {
            DocumentSnapshot tx = Tasks.await(db.collection("ledger").document("tx_comment_" + postId + "_" + meKey).get(), 5, TimeUnit.SECONDS);
            return tx.exists() && Long.valueOf(3L).equals(tx.getLong("points"));
        });
        assertTrue("Cloud Function must award +3 for valid comment", replyRewarded);

        // Author edit own reply in subcollection
        CountDownLatch editRepLatch = new CountDownLatch(1);
        AtomicBoolean editRepOk = new AtomicBoolean(false);
        store.editReply(postId, aliceReplyId, "Updated: north junction detour is clear and dry.", (ok, msg) -> {
            editRepOk.set(ok);
            editRepLatch.countDown();
        });
        assertTrue(editRepLatch.await(10, TimeUnit.SECONDS));
        assertTrue("Edit own reply must succeed", editRepOk.get());
        DocumentSnapshot editedRepSnap = Tasks.await(
                db.collection("infos").document(postId).collection("replies").document(aliceReplyId).get(), 10, TimeUnit.SECONDS);
        assertEquals("Updated: north junction detour is clear and dry.", editedRepSnap.getString("text"));

        // S6 & T6f security check from device: Alice CANNOT overwrite Cara's subcollection reply
        boolean crossReplyOverwriteBlocked = false;
        try {
            Tasks.await(db.collection("infos").document(postId).collection("replies").document("r_cara_sub_1")
                    .update("text", "Hijacked by Alice"), 10, TimeUnit.SECONDS);
        } catch (Exception e) {
            crossReplyOverwriteBlocked = true;
        }
        assertTrue("Cross-user reply overwrite MUST be denied", crossReplyOverwriteBlocked);

        // Peer helpful on Cara's reply -> Cloud Function +5 -> unmark -> Cloud Function -5 reversal!
        CountDownLatch rHelp = new CountDownLatch(1);
        AtomicBoolean rHelpOk = new AtomicBoolean(false);
        store.markHelpfulReply(postId, "r_cara_sub_1", (ok, msg) -> { rHelpOk.set(ok); rHelp.countDown(); });
        assertTrue(rHelp.await(10, TimeUnit.SECONDS));
        assertTrue("Mark reply helpful must succeed", rHelpOk.get());

        assertTrue("Cloud Function must award +5 helpful bonus", waitUntil(12_000L, () -> {
            DocumentSnapshot tx = Tasks.await(db.collection("ledger").document("tx_comment_helpful_" + postId + "_r_cara_sub_1_c1").get(), 5, TimeUnit.SECONDS);
            return tx.exists() && Long.valueOf(5L).equals(tx.getLong("points"));
        }));

        CountDownLatch rUnhelp = new CountDownLatch(1);
        store.markHelpfulReply(postId, "r_cara_sub_1", (ok, msg) -> rUnhelp.countDown());
        assertTrue(rUnhelp.await(10, TimeUnit.SECONDS));

        assertTrue("Cloud Function must issue -5 reversal tx on unmark", waitUntil(12_000L, () -> {
            DocumentSnapshot rev = Tasks.await(db.collection("ledger").document("tx_rev_helpful_unmarked_" + postId + "_r_cara_sub_1_c1").get(), 5, TimeUnit.SECONDS);
            return rev.exists() && Long.valueOf(-5L).equals(rev.getLong("points"));
        }));

        // Peer Confirm Resolution -> Cloud Function transitions to RESOLVED (COMMUNITY_CONFIRMED) & awards Bob +10!
        CountDownLatch resLatch = new CountDownLatch(1);
        AtomicBoolean resOk = new AtomicBoolean(false);
        store.confirmResolution(postId, (ok, msg) -> { resOk.set(ok); resLatch.countDown(); });
        assertTrue(resLatch.await(10, TimeUnit.SECONDS));
        assertTrue("Confirm resolution must succeed", resOk.get());

        assertTrue("Cloud Function must set RESOLVED + COMMUNITY_CONFIRMED + +10 bonus", waitUntil(12_000L, () -> {
            DocumentSnapshot infoSnap = Tasks.await(db.collection("infos").document(postId).get(), 5, TimeUnit.SECONDS);
            DocumentSnapshot resTx = Tasks.await(db.collection("ledger").document("tx_resolve_" + postId).get(), 5, TimeUnit.SECONDS);
            return Constants.STATUS_RESOLVED.equals(infoSnap.getString("lifecycleStatus"))
                    && Constants.RESOLUTION_COMMUNITY.equals(infoSnap.getString("resolutionType"))
                    && resTx.exists() && Long.valueOf(10L).equals(resTx.getLong("points"));
        }));

        store.unsubscribeRepliesForInfo(postId);
        Log.i(TAG, "test01 PASSED: Server rewards, lifecycle transitions, reversals, and secure reply subcollection verified!");
    }

    @Test
    public void test02_crossAccountMediaPhotoPngJpegVideoAudioUploadAndPlayback() throws Exception {
        // User A (Alice) uploads JPEG photo, PNG photo, playable M4A audio, and playable MP4 video
        signInAs("alice.qa@example.com", "TestPass123!", "i_bob_urgent_active");
        StorageRepository storage = store.getStorageRepo();
        String infoId = "i_xacct_media_" + System.currentTimeMillis();

        File jpegFile = createValidImageFile("xacct_photo.jpg", Bitmap.CompressFormat.JPEG, Color.rgb(37, 99, 235));
        File pngFile = createValidImageFile("xacct_photo.png", Bitmap.CompressFormat.PNG, Color.rgb(11, 23, 48));
        File audioFile = createPlayableM4aFile("xacct_audio.m4a");
        File videoFile = createPlayableMp4File("xacct_video.mp4");

        // Cancellation test
        UploadTask cancelTask = storage.uploadUpdateMedia(infoId + "_cancel", "photo", jpegFile, "image/jpeg",
                new StorageRepository.UploadCallback() {
                    @Override public void onSuccess(String url) {}
                    @Override public void onError(String m) {}
                });
        assertNotNull(cancelTask);
        cancelTask.cancel();

        // PNG upload verification
        CountDownLatch pngLatch = new CountDownLatch(1);
        AtomicReference<String> pngUrl = new AtomicReference<>();
        storage.uploadUpdateMedia(infoId + "_png", "photo", pngFile, "image/png", new StorageRepository.UploadCallback() {
            @Override public void onSuccess(String url) { pngUrl.set(url); pngLatch.countDown(); }
            @Override public void onError(String m) { pngLatch.countDown(); }
        });
        assertTrue(pngLatch.await(20, TimeUnit.SECONDS));
        assertNotNull("PNG upload must succeed", pngUrl.get());
        AtomicReference<String> pngCt = new AtomicReference<>();
        assertEquals(200, httpGetStatusAndType(pngUrl.get(), pngCt));
        assertTrue("Expected image/png, got " + pngCt.get(), pngCt.get() != null && pngCt.get().contains("image/png"));

        // JPEG, Audio, Video uploads for report
        CountDownLatch photoLatch = new CountDownLatch(1);
        AtomicReference<String> photoUrl = new AtomicReference<>();
        storage.uploadUpdateMedia(infoId, "photo", jpegFile, "image/jpeg", new StorageRepository.UploadCallback() {
            @Override public void onSuccess(String url) { photoUrl.set(url); photoLatch.countDown(); }
            @Override public void onError(String m) { photoLatch.countDown(); }
        });
        assertTrue(photoLatch.await(20, TimeUnit.SECONDS));
        assertNotNull(photoUrl.get());

        CountDownLatch audioLatch = new CountDownLatch(1);
        AtomicReference<String> audioUrl = new AtomicReference<>();
        storage.uploadUpdateMedia(infoId, "audio", audioFile, "audio/mp4", new StorageRepository.UploadCallback() {
            @Override public void onSuccess(String url) { audioUrl.set(url); audioLatch.countDown(); }
            @Override public void onError(String m) { audioLatch.countDown(); }
        });
        assertTrue(audioLatch.await(20, TimeUnit.SECONDS));
        assertNotNull(audioUrl.get());

        CountDownLatch videoLatch = new CountDownLatch(1);
        AtomicReference<String> videoUrl = new AtomicReference<>();
        storage.uploadUpdateMedia(infoId, "video", videoFile, "video/mp4", new StorageRepository.UploadCallback() {
            @Override public void onSuccess(String url) { videoUrl.set(url); videoLatch.countDown(); }
            @Override public void onError(String m) { videoLatch.countDown(); }
        });
        assertTrue(videoLatch.await(20, TimeUnit.SECONDS));
        assertNotNull(videoUrl.get());

        String aliceUid = store.getCurrentProfile().uid;

        // Save report as User A (Alice)
        InfoItem item = new InfoItem();
        item.id = infoId;
        item.title = "Cross-Account Media Verification Report";
        item.category = "Flood & Weather";
        item.icon = "\uD83C\uDF27\uFE0F";
        item.location = "Cikarang Central";
        item.start = DateTimeUtils.todayAt(0);
        item.end = DateTimeUtils.todayAt(23);
        item.audience = "All local neighbors";
        item.description = "User A uploaded JPEG photo, M4A audio, and MP4 video for User B playback test.";
        item.source = "Community report";
        item.urgent = true;
        item.mediaUrl = photoUrl.get();
        item.audioUrl = audioUrl.get();
        item.videoUrl = videoUrl.get();

        CountDownLatch saveLatch = new CountDownLatch(1);
        AtomicBoolean saveOk = new AtomicBoolean(false);
        store.addInfo(item, (ok, msg) -> { saveOk.set(ok); saveLatch.countDown(); });
        assertTrue(saveLatch.await(15, TimeUnit.SECONDS));
        assertTrue("Alice save report must succeed", saveOk.get());

        // =========================================================================
        // MANDATORY CROSS-ACCOUNT REGRESSION: Log out User A -> Log in User B (Bob)
        // =========================================================================
        signInAs("bob.qa@example.com", "TestPass123!", infoId);

        // User B verifies HTTP 200 on all 3 User A media URLs
        assertEquals(200, httpGetStatusAndType(photoUrl.get(), null));
        assertEquals(200, httpGetStatusAndType(videoUrl.get(), null));
        assertEquals(200, httpGetStatusAndType(audioUrl.get(), null));

        // User B opens User A's report in UpdateDetailActivity & plays audio + views photo/video
        Intent detailIntent = new Intent(context, UpdateDetailActivity.class);
        detailIntent.putExtra(UpdateDetailActivity.EXTRA_INFO_ID, infoId);
        detailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try (ActivityScenario<UpdateDetailActivity> scenario = ActivityScenario.launch(detailIntent)) {
            AtomicBoolean playStarted = new AtomicBoolean(false);
            AtomicBoolean videoPrepared = new AtomicBoolean(false);
            scenario.onActivity(act -> {
                assertEquals(View.GONE, act.findViewById(R.id.btnDetailEdit).getVisibility());
                assertEquals(View.GONE, act.findViewById(R.id.btnDetailDelete).getVisibility());
                assertEquals(View.VISIBLE, act.findViewById(R.id.ivDetailPhoto).getVisibility());
                VideoView vv = act.findViewById(R.id.vvDetailVideo);
                assertEquals(View.VISIBLE, vv.getVisibility());
                vv.setOnPreparedListener(mp -> {
                    videoPrepared.set(mp.getVideoWidth() > 0 && mp.getVideoHeight() > 0);
                    vv.start();
                });
                assertEquals(View.VISIBLE, act.findViewById(R.id.layoutAudioPlayer).getVisibility());
                MaterialButton btnPlay = act.findViewById(R.id.btnPlayAudio);
                btnPlay.performClick();
            });
            boolean started = waitUntil(8_000L, () -> {
                scenario.onActivity(act -> {
                    MaterialButton btnPlay = act.findViewById(R.id.btnPlayAudio);
                    if ("Stop audio".equals(btnPlay.getText().toString())) playStarted.set(true);
                    VideoView vv = act.findViewById(R.id.vvDetailVideo);
                    if (vv.getDuration() > 0) videoPrepared.set(true);
                });
                return playStarted.get() && videoPrepared.get();
            });
            assertTrue("User B MUST be able to play User A's attached audio", playStarted.get());
            assertTrue("User B MUST be able to prepare & play User A's attached video", videoPrepared.get());
            assertTrue("Both audio and video playback must succeed", started);
            Thread.sleep(500);
            saveUiScreenshot("11_cross_account_media.png");
            scenario.onActivity(act -> {
                MaterialButton btnPlay = act.findViewById(R.id.btnPlayAudio);
                if ("Stop audio".equals(btnPlay.getText().toString())) btnPlay.performClick();
            });
        }

        // User B CANNOT delete User A's Storage file!
        boolean bobDeleteStorageBlocked = false;
        try {
            String afterO = photoUrl.get().substring(photoUrl.get().indexOf("/o/") + 3);
            int q = afterO.indexOf('?');
            String encodedPath = q >= 0 ? afterO.substring(0, q) : afterO;
            StorageReference ref = FirebaseStorage.getInstance().getReference(android.net.Uri.decode(encodedPath));
            Tasks.await(ref.delete(), 10, TimeUnit.SECONDS);
        } catch (Exception e) {
            bobDeleteStorageBlocked = true;
        }
        assertTrue("User B MUST NOT be allowed to delete User A's Storage media", bobDeleteStorageBlocked);

        // Re-open report as User B (simulating restart/reopen) -> photo still HTTP 200
        assertEquals(200, httpGetStatusAndType(photoUrl.get(), null));

        // Sign back in as User A (Alice) to edit & clean up
        signInAs("alice.qa@example.com", "TestPass123!", infoId);
        CountDownLatch delLatch = new CountDownLatch(1);
        AtomicBoolean delOk = new AtomicBoolean(false);
        store.deleteInfo(infoId, (ok, msg) -> { delOk.set(ok); delLatch.countDown(); });
        assertTrue(delLatch.await(10, TimeUnit.SECONDS));
        assertTrue("Alice delete own media report must succeed", delOk.get());
        storage.deleteByUrl(pngUrl.get());

        Thread.sleep(1000);
        int statusAfterDelete = httpGetStatusAndType(photoUrl.get(), null);
        assertTrue("Deleted media must return 403/404, got " + statusAfterDelete,
                statusAfterDelete == 403 || statusAfterDelete == 404);
        Log.i(TAG, "test02 PASSED: Full Cross-Account Photo (JPEG+PNG), Video (MP4), Audio (M4A) verified!");
    }

    @Test
    public void test03_registrationMatrixDisposableAndUnverifiedGating() throws Exception {
        store.signOut(context);
        AuthRepository authRepo = store.getAuthRepo();

        // 1. Disposable email blocked by Android AuthRepository
        CountDownLatch dispLatch = new CountDownLatch(1);
        AtomicReference<String> dispErr = new AtomicReference<>();
        authRepo.registerWithEmail("Bot User", "bot@mailinator.com", "StrongPass123!", new AuthRepository.AuthCallback() {
            @Override public void onSuccess(FirebaseUser user) { dispLatch.countDown(); }
            @Override public void onError(String message) { dispErr.set(message); dispLatch.countDown(); }
        });
        assertTrue(dispLatch.await(10, TimeUnit.SECONDS));
        assertNotNull("Disposable email must be rejected", dispErr.get());

        // 2. Direct FirebaseAuth SDK call bypassing Android UI check MUST STILL be blocked by Cloud Function beforeUserCreated!
        boolean serverBlockedDisposable = false;
        try {
            Tasks.await(FirebaseAuth.getInstance().createUserWithEmailAndPassword("bypass.bot@10minutemail.com", "StrongPass123!"),
                    10, TimeUnit.SECONDS);
        } catch (Exception e) {
            serverBlockedDisposable = true;
        }
        assertTrue("Server Auth Blocking Function must reject disposable email even if client bypassed", serverBlockedDisposable);

        // 3. Invalid email syntax blocked
        CountDownLatch badLatch = new CountDownLatch(1);
        AtomicReference<String> badErr = new AtomicReference<>();
        authRepo.registerWithEmail("Bad Syntax", "bad..dots@gmail.com", "StrongPass123!", new AuthRepository.AuthCallback() {
            @Override public void onSuccess(FirebaseUser user) { badLatch.countDown(); }
            @Override public void onError(String message) { badErr.set(message); badLatch.countDown(); }
        });
        assertTrue(badLatch.await(5, TimeUnit.SECONDS));
        assertNotNull("Invalid email syntax must be rejected", badErr.get());

        // 4. Valid real-domain email registers cleanly -> unverified session blocked from Firestore!
        String newEmail = "resident." + System.currentTimeMillis() + "@gmail.com";
        CountDownLatch regLatch = new CountDownLatch(1);
        AtomicReference<FirebaseUser> regUser = new AtomicReference<>();
        AtomicReference<String> regErr = new AtomicReference<>();
        authRepo.registerWithEmail("New Neighbor", newEmail, "StrongPass123!", new AuthRepository.AuthCallback() {
            @Override public void onSuccess(FirebaseUser user) { regUser.set(user); regLatch.countDown(); }
            @Override public void onError(String message) { regErr.set(message); regLatch.countDown(); }
        });
        assertTrue(regLatch.await(15, TimeUnit.SECONDS));
        assertNull("Valid registration should succeed: " + regErr.get(), regErr.get());
        assertNotNull(regUser.get());
        assertFalse("Newly registered email must be unverified initially", authRepo.isEmailVerifiedOrOAuth(regUser.get()));

        // Verify Firestore Rules reject unverified user read!
        boolean unverifiedBlockedByRules = false;
        try {
            Tasks.await(db.collection("infos").document("i_bob_urgent_active").get(), 10, TimeUnit.SECONDS);
        } catch (Exception e) {
            unverifiedBlockedByRules = true;
        }
        assertTrue("Unverified email user MUST be blocked by Firestore Security Rules", unverifiedBlockedByRules);

        // 5. Duplicate registration rejected cleanly
        CountDownLatch dupLatch = new CountDownLatch(1);
        AtomicReference<String> dupErr = new AtomicReference<>();
        authRepo.registerWithEmail("Dup User", newEmail, "StrongPass123!", new AuthRepository.AuthCallback() {
            @Override public void onSuccess(FirebaseUser user) { dupLatch.countDown(); }
            @Override public void onError(String message) { dupErr.set(message); dupLatch.countDown(); }
        });
        assertTrue(dupLatch.await(10, TimeUnit.SECONDS));
        assertNotNull("Duplicate registration must fail", dupErr.get());

        // 6. Password reset succeeds
        CountDownLatch resetLatch = new CountDownLatch(1);
        AtomicReference<String> resetErr = new AtomicReference<>();
        authRepo.sendPasswordReset(newEmail, new AuthRepository.AuthCallback() {
            @Override public void onSuccess(FirebaseUser user) { resetLatch.countDown(); }
            @Override public void onError(String message) { resetErr.set(message); resetLatch.countDown(); }
        });
        assertTrue(resetLatch.await(10, TimeUnit.SECONDS));
        assertNull("Password reset must succeed: " + resetErr.get(), resetErr.get());

        store.signOut(context);
        Log.i(TAG, "test03 PASSED: Full Registration Matrix, server disposable block, and unverified Firestore gating verified!");
    }

    @Test
    public void test04_profileAvatarRankingCategoriesDashboardAndLogout() throws Exception {
        signInAs("alice.qa@example.com", "TestPass123!", "i_bob_urgent_active");
        String uid = store.getCurrentProfile().uid;
        String userKey = store.getCurrentUserKey();

        // Update profile info & verify persisted
        CountDownLatch profLatch = new CountDownLatch(1);
        AtomicBoolean profOk = new AtomicBoolean(false);
        store.saveProfilePreferences("Alice QA Verified", "Cikarang Selatan", "Morning (06:00-12:00)",
                Arrays.asList("Road Closure", "Flood & Weather"), (ok, msg) -> {
                    profOk.set(ok);
                    profLatch.countDown();
                });
        assertTrue(profLatch.await(10, TimeUnit.SECONDS));
        assertTrue(profOk.get());

        DocumentSnapshot userDoc = Tasks.await(db.collection("users").document(userKey).get(), 10, TimeUnit.SECONDS);
        assertEquals("Alice QA Verified", userDoc.getString("name"));

        // Upload avatar twice -> no self-deletion bug
        for (int attempt = 1; attempt <= 2; attempt++) {
            Bitmap bmp = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(attempt == 1 ? Color.rgb(11, 23, 48) : Color.rgb(37, 99, 235));
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos);
            bmp.recycle();

            CountDownLatch avUp = new CountDownLatch(1);
            AtomicReference<String> avUrl = new AtomicReference<>();
            store.getStorageRepo().uploadAvatarBytes(uid, baos.toByteArray(), new StorageRepository.UploadCallback() {
                @Override public void onSuccess(String url) { avUrl.set(url); avUp.countDown(); }
                @Override public void onError(String message) { avUp.countDown(); }
            });
            assertTrue(avUp.await(15, TimeUnit.SECONDS));
            assertNotNull(avUrl.get());

            CountDownLatch avSave = new CountDownLatch(1);
            store.updateAvatarUrl(avUrl.get(), (ok, msg) -> avSave.countDown());
            assertTrue(avSave.await(10, TimeUnit.SECONDS));
            Thread.sleep(500);
            assertEquals(200, httpGetStatusAndType(avUrl.get(), null));
        }

        // Verify Ranking categories & Trust Reputation from server ledger/userStats
        List<ContributionEngine.LeaderboardRow> overall = store.getLeaderboard("all", Constants.RANK_OVERALL);
        List<ContributionEngine.LeaderboardRow> reporters = store.getLeaderboard("all", Constants.RANK_REPORTERS);
        List<ContributionEngine.LeaderboardRow> verifiers = store.getLeaderboard("all", Constants.RANK_VERIFIERS);
        assertTrue(overall.size() >= 3);
        assertTrue(reporters.size() >= 3);
        assertTrue(verifiers.size() >= 3);

        ContributionEngine.UserStats aliceStats = store.getCurrentUserStats();
        assertTrue("Alice should have earned points from test01 confirmation (+3) + reply (+3)", aliceStats.totalScore >= 6);
        assertTrue("Alice trust score should be > 50", aliceStats.trustScore > 50);

        // Launch MainActivity and capture Ranking + Dashboard screenshots with live status pill
        Intent mainIntent = new Intent(context, MainActivity.class);
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(mainIntent)) {
            Thread.sleep(800);
            scenario.onActivity(act -> {
                TextView pill = act.findViewById(R.id.tvLivePill);
                assertEquals("Live", pill.getText().toString());
                act.navigateToTab(2); // Ranking Leaderboard
            });
            Thread.sleep(700);
            saveUiScreenshot("12_ranking_categories.png");

            scenario.onActivity(MainActivity::navigateToRankingDashboard);
            Thread.sleep(700);
            saveUiScreenshot("13_dashboard_trust.png");
        }

        // Verify logout clears state & stops listeners
        store.signOut(context);
        assertFalse(store.isLoggedIn());
        assertNull(FirebaseAuth.getInstance().getCurrentUser());
        assertTrue(store.getInfos().isEmpty());
        Log.i(TAG, "test04 PASSED: Profile, Avatar, Ranking Categories, Trust Reputation Dashboard & Logout verified!");
    }
}
