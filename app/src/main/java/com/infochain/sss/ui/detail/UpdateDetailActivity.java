package com.infochain.sss.ui.detail;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.ReplyItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.StorageRepository;
import com.infochain.sss.ui.auth.AccountDisabledActivity;
import com.infochain.sss.ui.common.PostReportDialogHelper;
import com.infochain.sss.ui.post.AddUpdateActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class UpdateDetailActivity extends AppCompatActivity implements AppStore.StateListener {

    public static final String EXTRA_INFO_ID = "extra_info_id";
    public static final String EXTRA_FOCUS_REPLY = "extra_focus_reply";

    private final AppStore store = AppStore.getInstance();
    private String infoId;

    private View viewUrgentStripe;
    private TextView tvCatIcon, tvTitle, tvSub, tvDesc, tvRepliesHeader, btnEdit, btnDelete;
    private TextView tvUrgentBadge, tvVerifiedBadge, tvLiveBadge, tvAuthorBadge;
    private TextView tvAudience, tvLocation, tvSchedule, tvSource;
    private TextView btnUpvote, btnHelpful, btnVerify, btnConfirmResolved, btnFlagInvalid, btnReportPost, btnAuthorStatus;
    private ImageView ivPhoto;
    private VideoView vvVideo;
    private LinearLayout layoutAudioPlayer, listReplies, layoutRelatedCard, listRelatedContainer;
    private LinearLayout layoutStatusHistory, listStatusHistory, layoutTakedownBanner, layoutRepliesCard;
    private TextView tvTakedownBannerReason;
    private MaterialButton btnPlayAudio;
    private TextInputEditText etReply;
    private CheckBox cbProgressUpdate;

    private MediaPlayer audioPlayer;
    private boolean audioPlaying = false;
    private boolean audioPreparing = false;
    private String loadedVideoUrl = null;
    private int savedVideoPosition = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_update_detail);

        infoId = getIntent().getStringExtra(EXTRA_INFO_ID);
        boolean focusReply = getIntent().getBooleanExtra(EXTRA_FOCUS_REPLY, false);

        viewUrgentStripe = findViewById(R.id.viewDetailUrgentStripe);
        tvCatIcon = findViewById(R.id.tvDetailCatIcon);
        tvTitle = findViewById(R.id.tvDetailTitle);
        tvSub = findViewById(R.id.tvDetailSub);
        tvUrgentBadge = findViewById(R.id.tvDetailUrgentBadge);
        tvVerifiedBadge = findViewById(R.id.tvDetailVerifiedBadge);
        tvLiveBadge = findViewById(R.id.tvDetailLiveBadge);
        tvAuthorBadge = findViewById(R.id.tvDetailAuthorBadge);
        tvDesc = findViewById(R.id.tvDetailDesc);
        tvAudience = findViewById(R.id.tvDetailAudience);
        tvLocation = findViewById(R.id.tvDetailLocation);
        tvSchedule = findViewById(R.id.tvDetailSchedule);
        tvSource = findViewById(R.id.tvDetailSource);
        tvRepliesHeader = findViewById(R.id.tvRepliesHeader);
        btnEdit = findViewById(R.id.btnDetailEdit);
        btnDelete = findViewById(R.id.btnDetailDelete);
        ivPhoto = findViewById(R.id.ivDetailPhoto);
        vvVideo = findViewById(R.id.vvDetailVideo);
        layoutAudioPlayer = findViewById(R.id.layoutAudioPlayer);
        btnPlayAudio = findViewById(R.id.btnPlayAudio);
        btnUpvote = findViewById(R.id.btnDetailUpvote);
        btnHelpful = findViewById(R.id.btnDetailHelpful);
        btnVerify = findViewById(R.id.btnDetailVerify);
        btnConfirmResolved = findViewById(R.id.btnDetailConfirmResolved);
        btnFlagInvalid = findViewById(R.id.btnDetailFlagInvalid);
        btnReportPost = findViewById(R.id.btnDetailReportPost);
        btnAuthorStatus = findViewById(R.id.btnDetailAuthorStatus);
        layoutTakedownBanner = findViewById(R.id.layoutTakedownBanner);
        tvTakedownBannerReason = findViewById(R.id.tvTakedownBannerReason);
        layoutRepliesCard = findViewById(R.id.layoutRepliesCard);
        layoutStatusHistory = findViewById(R.id.layoutStatusHistory);
        listStatusHistory = findViewById(R.id.listStatusHistory);
        listReplies = findViewById(R.id.listRepliesContainer);
        layoutRelatedCard = findViewById(R.id.layoutRelatedCard);
        listRelatedContainer = findViewById(R.id.listRelatedContainer);
        etReply = findViewById(R.id.etReplyInput);
        cbProgressUpdate = findViewById(R.id.cbProgressUpdate);

        findViewById(R.id.btnDetailBack).setOnClickListener(v -> finish());
        btnUpvote.setOnClickListener(v -> store.toggleLikeInfo(infoId, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));
        btnHelpful.setOnClickListener(v -> store.markHelpfulInfo(infoId, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));
        btnVerify.setOnClickListener(v -> store.confirmReport(infoId, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));
        btnConfirmResolved.setOnClickListener(v -> store.confirmResolution(infoId, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));
        btnFlagInvalid.setOnClickListener(v -> store.toggleInvalidFlag(infoId, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));
        btnReportPost.setOnClickListener(v -> {
            InfoItem current = store.findInfoById(infoId);
            if (current != null) {
                PostReportDialogHelper.showReportDialog(this, current);
            }
        });
        btnAuthorStatus.setOnClickListener(v -> showAuthorStatusPicker());

        btnEdit.setOnClickListener(v -> {
            Intent editIntent = new Intent(this, AddUpdateActivity.class);
            editIntent.putExtra(AddUpdateActivity.EXTRA_EDIT_INFO_ID, infoId);
            startActivity(editIntent);
        });
        btnDelete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Delete update?")
                .setMessage("This will permanently remove this update and its media attachments.")
                .setPositiveButton("Delete", (d, w) -> store.deleteInfo(infoId, (ok, msg) -> {
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    if (ok) finish();
                }))
                .setNegativeButton("Cancel", null)
                .show());

        findViewById(R.id.btnPostReply).setOnClickListener(v -> {
            String txt = etReply.getText() != null ? etReply.getText().toString() : "";
            boolean isProg = cbProgressUpdate != null && cbProgressUpdate.isChecked();
            store.submitReply(infoId, txt, isProg, (ok, msg) -> {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                if (ok) {
                    etReply.setText("");
                    if (cbProgressUpdate != null) cbProgressUpdate.setChecked(false);
                }
            });
        });

        bind();
        if (focusReply) {
            etReply.requestFocus();
        }
    }

    private void showAuthorStatusPicker() {
        String[] labels = {"Mark In Progress", "Mark Resolved (awaiting peer confirmation)"};
        String[] values = {Constants.STATUS_IN_PROGRESS, Constants.STATUS_RESOLVED};
        new AlertDialog.Builder(this)
                .setTitle("Update Report Status")
                .setItems(labels, (d, which) -> store.updateReportLifecycleStatus(
                        infoId, values[which], (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        store.addListener(this);
        store.subscribeRepliesForInfo(infoId);
        bind();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (vvVideo != null && loadedVideoUrl != null && savedVideoPosition > 0) {
            vvVideo.seekTo(savedVideoPosition);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (vvVideo != null && vvVideo.isPlaying()) {
            savedVideoPosition = vvVideo.getCurrentPosition();
            vvVideo.pause();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        store.removeListener(this);
        store.unsubscribeRepliesForInfo(infoId);
        stopAudio();
        if (vvVideo != null && vvVideo.isPlaying()) {
            savedVideoPosition = vvVideo.getCurrentPosition();
            vvVideo.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopAudio();
        if (vvVideo != null) {
            vvVideo.stopPlayback();
        }
    }

    @Override
    public void onStateChanged() {
        bind();
    }

    private void bind() {
        if (store.isCurrentUserDisabled()) {
            Intent intent = new Intent(this, AccountDisabledActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        InfoItem item = store.findInfoById(infoId);
        if (item == null) {
            finish();
            return;
        }

        String meKey = store.getCurrentUserKey();
        boolean isMine = store.isOwnContribution(item.authorUid, item.authorKey, item.author);
        boolean isAdmin = store.isCurrentUserAdmin();
        boolean isTakenDown = item.isTakenDown();
        if (isTakenDown && !isMine && !isAdmin) {
            Toast.makeText(this, "This post has been removed by an administrator.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        boolean isLive = !isTakenDown && DateTimeUtils.isInfoActive(item);
        boolean isUpcoming = !isTakenDown && !isLive && DateTimeUtils.isInfoUpcoming(item);
        String lifecycle = item.getEffectiveLifecycleStatus();
        String lifecycleText = Constants.lifecycleLabel(lifecycle, item.resolutionType);

        viewUrgentStripe.setVisibility((item.urgent || isTakenDown) ? View.VISIBLE : View.GONE);
        tvCatIcon.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, (item.urgent || isTakenDown) ? R.color.coral_bg : R.color.pale)));
        tvCatIcon.setText(isTakenDown ? "\uD83D\uDEAB" : (item.icon != null && !item.icon.isEmpty() ? item.icon : "\uD83D\uDCCC"));
        tvTitle.setText(isTakenDown && !isAdmin ? "Post Removed by Moderator" : item.title);
        tvSub.setText(item.category + " \u00B7 " + DateTimeUtils.formatRelativeOrDateTime(item.created));

        if (isTakenDown) {
            layoutTakedownBanner.setVisibility(View.VISIBLE);
            String reason = (item.takedownReason != null && !item.takedownReason.trim().isEmpty())
                    ? item.takedownReason.trim()
                    : "Violated community safety guidelines.";
            String byInfo = (item.takenDownBy != null && !item.takenDownBy.isEmpty())
                    ? " (by " + item.takenDownBy + (item.takenDownAt > 0 ? " · " + DateTimeUtils.formatRelativeOrDateTime(item.takenDownAt) : "") + ")"
                    : "";
            tvTakedownBannerReason.setText("Reason: " + reason + byInfo);
            tvDesc.setText(isAdmin
                    ? "[Admin Audit View] " + item.description
                    : "This post content has been hidden from the community because it violated InfoChain safety guidelines.");
        } else {
            layoutTakedownBanner.setVisibility(View.GONE);
            tvDesc.setText(item.description);
        }

        tvUrgentBadge.setVisibility((!isTakenDown && item.urgent) ? View.VISIBLE : View.GONE);
        if (isTakenDown) {
            tvVerifiedBadge.setText("\uD83D\uDEAB Taken Down");
            tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_urgent);
            tvVerifiedBadge.setTextColor(ContextCompat.getColor(this, R.color.coral_text));
        } else if (Constants.STATUS_INVALID.equals(lifecycle)) {
            tvVerifiedBadge.setText("\u26A0 Invalid Report");
            tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_urgent);
            tvVerifiedBadge.setTextColor(ContextCompat.getColor(this, R.color.coral_text));
        } else if (Constants.STATUS_RESOLVED.equals(lifecycle)) {
            tvVerifiedBadge.setText("\u2713 " + lifecycleText);
            tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_verified);
            tvVerifiedBadge.setTextColor(ContextCompat.getColor(this, R.color.green));
        } else if (Constants.STATUS_IN_PROGRESS.equals(lifecycle)) {
            tvVerifiedBadge.setText("\uD83D\uDEE0 In Progress");
            tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_upcoming);
            tvVerifiedBadge.setTextColor(ContextCompat.getColor(this, R.color.amber));
        } else if (Constants.STATUS_CONFIRMED.equals(lifecycle) || item.verified) {
            int cCount = item.getConfirmCount();
            tvVerifiedBadge.setText(cCount > 0 ? "\u2713 Confirmed (" + cCount + ")" : "\u2713 Confirmed");
            tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_verified);
            tvVerifiedBadge.setTextColor(ContextCompat.getColor(this, R.color.green));
        } else {
            tvVerifiedBadge.setText("Open \u00B7 Awaiting Confirmation");
            tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_neutral);
            tvVerifiedBadge.setTextColor(ContextCompat.getColor(this, R.color.ink_body));
        }

        if (isLive) {
            tvLiveBadge.setText("\u25CF Active now");
            tvLiveBadge.setBackgroundResource(R.drawable.bg_badge_live);
            tvLiveBadge.setTextColor(ContextCompat.getColor(this, R.color.blue_2));
        } else if (isUpcoming) {
            tvLiveBadge.setText("Upcoming");
            tvLiveBadge.setBackgroundResource(R.drawable.bg_badge_upcoming);
            tvLiveBadge.setTextColor(ContextCompat.getColor(this, R.color.amber));
        } else {
            tvLiveBadge.setText("Expired");
            tvLiveBadge.setBackgroundResource(R.drawable.bg_badge_neutral);
            tvLiveBadge.setTextColor(ContextCompat.getColor(this, R.color.muted));
        }

        tvAuthorBadge.setText("\uD83D\uDC64 " + (item.author != null && !item.author.isEmpty() ? item.author : "Community"));

        tvAudience.setText(item.audience != null && !item.audience.isEmpty() ? item.audience : "Everyone nearby");
        tvLocation.setText(item.location != null && !item.location.isEmpty() ? item.location : "Unspecified");
        tvSchedule.setText(DateTimeUtils.formatDisplayDateTime(item.start) + " \u2013 " + DateTimeUtils.formatDisplayDateTime(item.end));
        tvSource.setText(item.source != null && !item.source.isEmpty() ? item.source : "Community report");

        btnEdit.setVisibility((isMine && !isTakenDown) ? View.VISIBLE : View.GONE);
        btnDelete.setVisibility((isMine && !isTakenDown) ? View.VISIBLE : View.GONE);

        // Photo with graceful placeholder/error fallback (hidden when taken down for non-admins)
        boolean showMedia = !isTakenDown || isAdmin;
        if (showMedia && item.mediaUrl != null && !item.mediaUrl.isEmpty()) {
            ivPhoto.setVisibility(View.VISIBLE);
            Glide.with(this)
                    .load(StorageRepository.resolveDisplayUrl(item.mediaUrl))
                    .placeholder(R.drawable.bg_sss_box)
                    .error(R.drawable.bg_error_box)
                    .centerCrop()
                    .into(ivPhoto);
        } else {
            ivPhoto.setVisibility(View.GONE);
        }

        // Video player with stable lifecycle guard (prevents reload during scroll/state sync)
        if (showMedia && item.videoUrl != null && !item.videoUrl.isEmpty()) {
            vvVideo.setVisibility(View.VISIBLE);
            String playableVideoUrl = StorageRepository.resolveDisplayUrl(item.videoUrl);
            if (!playableVideoUrl.equals(loadedVideoUrl)) {
                loadedVideoUrl = playableVideoUrl;
                savedVideoPosition = 1;
                MediaController mc = new MediaController(this);
                mc.setAnchorView(vvVideo);
                vvVideo.setMediaController(mc);
                vvVideo.setOnPreparedListener(mp -> {
                    mp.setLooping(false);
                    vvVideo.seekTo(Math.max(1, savedVideoPosition));
                });
                vvVideo.setOnClickListener(v -> {
                    if (vvVideo.isPlaying()) {
                        savedVideoPosition = vvVideo.getCurrentPosition();
                        vvVideo.pause();
                    } else {
                        vvVideo.start();
                    }
                });
                vvVideo.setOnErrorListener((mp, what, extra) -> {
                    Toast.makeText(this, "Video could not be played. Check network or file format.", Toast.LENGTH_SHORT).show();
                    return true;
                });
                vvVideo.setVideoURI(Uri.parse(playableVideoUrl));
            }
        } else {
            loadedVideoUrl = null;
            vvVideo.setVisibility(View.GONE);
        }

        if (showMedia && item.audioUrl != null && !item.audioUrl.isEmpty()) {
            layoutAudioPlayer.setVisibility(View.VISIBLE);
            String playableAudioUrl = StorageRepository.resolveDisplayUrl(item.audioUrl);
            btnPlayAudio.setOnClickListener(v -> toggleAudio(playableAudioUrl));
        } else {
            layoutAudioPlayer.setVisibility(View.GONE);
        }

        int likes = item.likes != null ? item.likes.size() : 0;
        boolean iLiked = item.likes != null && item.likes.containsKey(meKey);
        int helpful = item.helpfulBy != null ? item.helpfulBy.size() : 0;
        boolean iHelpful = item.helpfulBy != null && item.helpfulBy.containsKey(meKey);
        boolean iConfirmed = item.confirmedBy != null && item.confirmedBy.containsKey(meKey);
        boolean iConfirmedRes = item.resolutionConfirmedBy != null && item.resolutionConfirmedBy.containsKey(meKey);
        boolean iFlaggedInvalid = item.invalidFlags != null && item.invalidFlags.containsKey(meKey);

        btnUpvote.setText("\u25B2 Upvote (" + likes + ")");
        btnUpvote.setBackgroundResource(iLiked ? R.drawable.bg_engage_active : R.drawable.bg_engage_default);
        btnUpvote.setTextColor(ContextCompat.getColor(this, iLiked ? R.color.blue_2 : R.color.ink_body));
        btnUpvote.setAlpha(isMine ? 0.55f : 1f);

        btnHelpful.setText("\uD83E\uDD1D Helpful (" + helpful + ")");
        btnHelpful.setBackgroundResource(iHelpful ? R.drawable.bg_engage_helpful : R.drawable.bg_engage_default);
        btnHelpful.setTextColor(ContextCompat.getColor(this, iHelpful ? R.color.green : R.color.ink_body));
        btnHelpful.setAlpha(isMine ? 0.55f : 1f);

        btnUpvote.setVisibility(isTakenDown ? View.GONE : View.VISIBLE);
        btnHelpful.setVisibility(isTakenDown ? View.GONE : View.VISIBLE);

        btnVerify.setVisibility(!isTakenDown && !isMine && !iConfirmed && !Constants.STATUS_INVALID.equals(lifecycle) ? View.VISIBLE : View.GONE);
        btnVerify.setText("\u2713 Confirm (+" + Constants.POINTS_VALID_CONFIRMATION + " pts)");

        boolean canConfirmResolution = !isTakenDown && !isMine && !iConfirmedRes
                && !Constants.STATUS_INVALID.equals(lifecycle)
                && !Constants.RESOLUTION_COMMUNITY.equals(item.resolutionType)
                && !Constants.RESOLUTION_OFFICIAL.equals(item.resolutionType);
        btnConfirmResolved.setVisibility(canConfirmResolution ? View.VISIBLE : View.GONE);

        btnFlagInvalid.setVisibility(!isTakenDown && !isMine ? View.VISIBLE : View.GONE);
        btnFlagInvalid.setText(iFlaggedInvalid ? "\u26A0 Flagged (" + item.getInvalidFlagCount() + ")" : "\u26A0 Flag Invalid");

        boolean canReport = !isTakenDown && !isMine;
        boolean alreadyReported = canReport && store.hasCurrentUserReportedInfo(item.id);
        btnReportPost.setVisibility(canReport ? View.VISIBLE : View.GONE);
        btnReportPost.setText(alreadyReported ? "\uD83D\uDEA9 Reported" : "\uD83D\uDEA9 Report Post");
        btnReportPost.setAlpha(alreadyReported ? 0.6f : 1f);

        btnAuthorStatus.setVisibility(!isTakenDown && isMine && !Constants.STATUS_INVALID.equals(lifecycle) ? View.VISIBLE : View.GONE);
        if (layoutRepliesCard != null) {
            layoutRepliesCard.setVisibility(isTakenDown && !isAdmin ? View.GONE : View.VISIBLE);
        }

        bindStatusHistory(item);
        bindReplies(item, meKey);
        bindRelatedContributions(item);
    }

    private void bindStatusHistory(InfoItem item) {
        listStatusHistory.removeAllViews();
        if (item.statusHistory == null || item.statusHistory.isEmpty()) {
            layoutStatusHistory.setVisibility(View.GONE);
            return;
        }
        layoutStatusHistory.setVisibility(View.VISIBLE);
        float density = getResources().getDisplayMetrics().density;
        for (Map<String, Object> entry : item.statusHistory) {
            if (entry == null) continue;
            String st = entry.get("status") != null ? String.valueOf(entry.get("status")) : "OPEN";
            String note = entry.get("note") != null ? String.valueOf(entry.get("note")) : "";
            TextView tv = new TextView(this);
            tv.setText("\u2022 " + st + (note.isEmpty() ? "" : " \u2014 " + note));
            tv.setTextColor(ContextCompat.getColor(this, R.color.ink_secondary));
            tv.setTextSize(12f);
            tv.setPadding(0, (int) (2 * density), 0, (int) (2 * density));
            listStatusHistory.addView(tv);
        }
    }

    private void bindReplies(InfoItem item, String meKey) {
        List<ReplyItem> replies = store.getRepliesForInfo(infoId);
        tvRepliesHeader.setText("COMMUNITY REPLIES (" + replies.size() + ")");
        listReplies.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);

        if (replies.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No replies yet. Share helpful context to earn +" + Constants.POINTS_VALID_COMMENT + " pts (+5 when marked helpful).");
            empty.setTextColor(ContextCompat.getColor(this, R.color.muted));
            empty.setTextSize(13f);
            listReplies.addView(empty);
            return;
        }

        for (ReplyItem r : replies) {
            View rv = inflater.inflate(R.layout.item_reply, listReplies, false);
            boolean rMine = store.isOwnContribution(r.authorUid, r.authorKey, r.author);
            String rName = r.author != null && !r.author.isEmpty() ? r.author : "Community Member";

            TextView tvInit = rv.findViewById(R.id.tvReplyInitial);
            TextView tvAuthor = rv.findViewById(R.id.tvReplyAuthor);
            TextView tvYou = rv.findViewById(R.id.tvReplyYou);
            TextView tvProg = rv.findViewById(R.id.tvReplyProgressBadge);
            TextView tvTime = rv.findViewById(R.id.tvReplyTime);
            TextView tvBody = rv.findViewById(R.id.tvReplyBody);
            TextView bLike = rv.findViewById(R.id.btnReplyLike);
            TextView bHelp = rv.findViewById(R.id.btnReplyHelpful);
            TextView bEdit = rv.findViewById(R.id.btnReplyEdit);
            TextView bDel = rv.findViewById(R.id.btnReplyDelete);

            tvInit.setText(rName.substring(0, 1).toUpperCase(java.util.Locale.getDefault()));
            tvAuthor.setText(rName);
            tvYou.setVisibility(rMine ? View.VISIBLE : View.GONE);
            tvProg.setVisibility(r.isProgressUpdate ? View.VISIBLE : View.GONE);
            String editedTag = r.updatedAt > r.created ? " (edited)" : "";
            tvTime.setText(DateTimeUtils.formatRelativeOrDateTime(r.created) + editedTag);
            tvBody.setText(r.text);

            int rLikes = r.likes != null ? r.likes.size() : 0;
            boolean rLiked = r.likes != null && r.likes.containsKey(meKey);
            int rHelpful = r.helpfulBy != null ? r.helpfulBy.size() : 0;
            boolean rIHelpful = r.helpfulBy != null && r.helpfulBy.containsKey(meKey);

            bLike.setText("\u25B2 " + rLikes);
            bLike.setBackgroundResource(rLiked ? R.drawable.bg_engage_active : R.drawable.bg_engage_default);
            bLike.setTextColor(ContextCompat.getColor(this, rLiked ? R.color.blue_2 : R.color.ink_body));
            bLike.setAlpha(rMine ? 0.55f : 1f);
            bLike.setOnClickListener(v -> store.toggleLikeReply(infoId, r.id, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));

            bHelp.setText("\uD83E\uDD1D Helpful (" + rHelpful + ")");
            bHelp.setBackgroundResource(rIHelpful ? R.drawable.bg_engage_helpful : R.drawable.bg_engage_default);
            bHelp.setTextColor(ContextCompat.getColor(this, rIHelpful ? R.color.green : R.color.ink_body));
            bHelp.setAlpha(rMine ? 0.55f : 1f);
            bHelp.setOnClickListener(v -> store.markHelpfulReply(infoId, r.id, (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()));

            boolean canManage = rMine && store.isSubcollectionReply(infoId, r.id);
            bEdit.setVisibility(canManage ? View.VISIBLE : View.GONE);
            bDel.setVisibility(canManage ? View.VISIBLE : View.GONE);

            bEdit.setOnClickListener(v -> showEditReplyDialog(r));
            bDel.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Delete reply?")
                    .setMessage("Remove your reply from this report?")
                    .setPositiveButton("Delete", (d, w) -> store.deleteReply(infoId, r.id, (ok, msg) ->
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()))
                    .setNegativeButton("Cancel", null)
                    .show());

            listReplies.addView(rv);
        }
    }

    private void showEditReplyDialog(ReplyItem reply) {
        EditText input = new EditText(this);
        input.setText(reply.text);
        input.setSelection(reply.text != null ? reply.text.length() : 0);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle("Edit reply")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> store.editReply(
                        infoId, reply.id, input.getText().toString(),
                        (ok, msg) -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void bindRelatedContributions(InfoItem current) {
        List<InfoItem> related = new ArrayList<>();
        for (InfoItem candidate : store.getPublicInfos()) {
            if (candidate == null || candidate.id == null || candidate.id.equals(current.id)) continue;
            related.add(candidate);
        }
        Collections.sort(related, (a, b) -> {
            int sa = (current.category != null && current.category.equals(a.category)) ? 1 : 0;
            int sb = (current.category != null && current.category.equals(b.category)) ? 1 : 0;
            if (sb != sa) return Integer.compare(sb, sa);
            return Long.compare(b.created, a.created);
        });

        listRelatedContainer.removeAllViews();
        if (related.isEmpty()) {
            layoutRelatedCard.setVisibility(View.GONE);
            return;
        }
        layoutRelatedCard.setVisibility(View.VISIBLE);
        int limit = Math.min(3, related.size());
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < limit; i++) {
            InfoItem rel = related.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_sss_box);
            int p = (int) (10 * density);
            row.setPadding(p, p, p, p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i < limit - 1) lp.bottomMargin = (int) (8 * density);
            row.setLayoutParams(lp);

            TextView ico = new TextView(this);
            ico.setText(rel.icon != null ? rel.icon : "\uD83D\uDCCC");
            ico.setTextSize(18f);
            ico.setGravity(Gravity.CENTER);
            int sz = (int) (36 * density);
            ico.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            ico.setBackgroundResource(R.drawable.bg_icon_soft);

            LinearLayout txtCol = new LinearLayout(this);
            txtCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.leftMargin = (int) (10 * density);
            txtCol.setLayoutParams(tlp);

            TextView tTitle = new TextView(this);
            tTitle.setText(rel.title);
            tTitle.setTextColor(ContextCompat.getColor(this, R.color.ink));
            tTitle.setTypeface(null, android.graphics.Typeface.BOLD);
            tTitle.setTextSize(13.5f);
            tTitle.setMaxLines(1);

            TextView tSub = new TextView(this);
            tSub.setText(rel.location + " \u00B7 " + rel.category);
            tSub.setTextColor(ContextCompat.getColor(this, R.color.muted));
            tSub.setTextSize(11.5f);
            tSub.setMaxLines(1);

            txtCol.addView(tTitle);
            txtCol.addView(tSub);

            ImageView chev = new ImageView(this);
            chev.setImageResource(R.drawable.ic_chevron_right);
            chev.setLayoutParams(new LinearLayout.LayoutParams((int) (20 * density), (int) (20 * density)));

            row.addView(ico);
            row.addView(txtCol);
            row.addView(chev);
            row.setOnClickListener(v -> {
                Intent next = new Intent(this, UpdateDetailActivity.class);
                next.putExtra(EXTRA_INFO_ID, rel.id);
                startActivity(next);
            });
            listRelatedContainer.addView(row);
        }
    }

    private void toggleAudio(String url) {
        if (audioPlaying) {
            stopAudio();
            return;
        }
        if (audioPreparing) return;
        try {
            audioPreparing = true;
            audioPlayer = new MediaPlayer();
            audioPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            audioPlayer.setDataSource(url);
            audioPlayer.setOnPreparedListener(mp -> {
                audioPreparing = false;
                audioPlaying = true;
                btnPlayAudio.setText("Stop audio");
                btnPlayAudio.setIconResource(R.drawable.ic_stop);
                mp.start();
            });
            audioPlayer.setOnCompletionListener(mp -> stopAudio());
            audioPlayer.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "Could not play attached audio.", Toast.LENGTH_SHORT).show();
                stopAudio();
                return true;
            });
            audioPlayer.prepareAsync();
            btnPlayAudio.setText("Loading audio...");
        } catch (Exception e) {
            Toast.makeText(this, "Could not play audio.", Toast.LENGTH_SHORT).show();
            stopAudio();
        }
    }

    private void stopAudio() {
        audioPreparing = false;
        audioPlaying = false;
        if (audioPlayer != null) {
            try { audioPlayer.stop(); } catch (Exception ignored) {}
            try { audioPlayer.release(); } catch (Exception ignored) {}
            audioPlayer = null;
        }
        if (btnPlayAudio != null) {
            btnPlayAudio.setText("Play attached audio");
            btnPlayAudio.setIconResource(R.drawable.ic_play);
        }
    }
}
