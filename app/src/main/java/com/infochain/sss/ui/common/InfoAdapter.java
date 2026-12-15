package com.infochain.sss.ui.common;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.StorageRepository;
import com.infochain.sss.ui.detail.UpdateDetailActivity;
import com.infochain.sss.ui.post.AddUpdateActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;

import java.util.ArrayList;
import java.util.List;

public class InfoAdapter extends RecyclerView.Adapter<InfoAdapter.VH> {

    private final List<InfoItem> items = new ArrayList<>();
    private final AppStore store = AppStore.getInstance();

    public void submitList(List<InfoItem> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_info_card, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        InfoItem item = items.get(position);
        Context ctx = h.itemView.getContext();
        String meKey = store.getCurrentUserKey();
        boolean isMine = store.isOwnContribution(item.authorUid, item.authorKey, item.author);
        boolean isTakenDown = item.isTakenDown();
        boolean isLive = !isTakenDown && DateTimeUtils.isInfoActive(item);
        boolean isUpcoming = !isTakenDown && !isLive && DateTimeUtils.isInfoUpcoming(item);

        h.viewUrgentStripe.setVisibility((item.urgent || isTakenDown) ? View.VISIBLE : View.GONE);
        h.cardRoot.setStrokeColor(ContextCompat.getColor(ctx, (item.urgent || isTakenDown) ? R.color.coral_border : R.color.line));
        h.tvCatIcon.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(ctx, (item.urgent || isTakenDown) ? R.color.coral_bg : R.color.pale)));

        h.tvCatIcon.setText(isTakenDown ? "\uD83D\uDEAB" : (item.icon != null && !item.icon.isEmpty() ? item.icon : "\uD83D\uDCCC"));
        h.tvTitle.setText(isTakenDown ? "Post Removed by Moderator" : item.title);
        String loc = item.location != null && !item.location.isEmpty() ? item.location : "Area unspecified";
        String cat = item.category != null && !item.category.isEmpty() ? item.category : "Update";
        h.tvMeta.setText("\uD83D\uDCCD " + loc + " \u00B7 " + cat + " \u00B7 " + DateTimeUtils.formatRelativeOrDateTime(item.created));
        if (isTakenDown) {
            String reason = (item.takedownReason != null && !item.takedownReason.trim().isEmpty())
                    ? item.takedownReason.trim()
                    : "Violated community safety guidelines.";
            h.tvDesc.setText("This post was taken down by an administrator. Reason: " + reason);
        } else {
            h.tvDesc.setText(item.description);
        }

        h.tvUrgentBadge.setVisibility((!isTakenDown && item.urgent) ? View.VISIBLE : View.GONE);

        String lifecycle = item.getEffectiveLifecycleStatus();
        String statusLabel = Constants.lifecycleLabel(lifecycle, item.resolutionType);
        int confirmCount = item.getConfirmCount();
        if (isTakenDown) {
            h.tvVerifiedBadge.setText("\uD83D\uDEAB Taken Down");
            h.tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_urgent);
            h.tvVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.coral_text));
        } else if (Constants.STATUS_INVALID.equals(lifecycle)) {
            h.tvVerifiedBadge.setText("\u26A0 Invalid Report");
            h.tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_urgent);
            h.tvVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.coral_text));
        } else if (Constants.STATUS_RESOLVED.equals(lifecycle)) {
            h.tvVerifiedBadge.setText("\u2713 " + statusLabel);
            h.tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_verified);
            h.tvVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.green));
        } else if (Constants.STATUS_IN_PROGRESS.equals(lifecycle)) {
            h.tvVerifiedBadge.setText("\uD83D\uDEE0 In Progress");
            h.tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_upcoming);
            h.tvVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.amber));
        } else if (Constants.STATUS_CONFIRMED.equals(lifecycle) || item.verified) {
            h.tvVerifiedBadge.setText(confirmCount > 0 ? "\u2713 Confirmed (" + confirmCount + ")" : "\u2713 Confirmed");
            h.tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_verified);
            h.tvVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.green));
        } else {
            h.tvVerifiedBadge.setText("Open Report");
            h.tvVerifiedBadge.setBackgroundResource(R.drawable.bg_badge_neutral);
            h.tvVerifiedBadge.setTextColor(ContextCompat.getColor(ctx, R.color.ink_body));
        }

        if (isLive) {
            h.tvLiveBadge.setText("\u25CF Active now");
            h.tvLiveBadge.setBackgroundResource(R.drawable.bg_badge_live);
            h.tvLiveBadge.setTextColor(ContextCompat.getColor(ctx, R.color.blue_2));
        } else if (isUpcoming) {
            h.tvLiveBadge.setText("Upcoming");
            h.tvLiveBadge.setBackgroundResource(R.drawable.bg_badge_upcoming);
            h.tvLiveBadge.setTextColor(ContextCompat.getColor(ctx, R.color.amber));
        } else {
            h.tvLiveBadge.setText("Expired");
            h.tvLiveBadge.setBackgroundResource(R.drawable.bg_badge_neutral);
            h.tvLiveBadge.setTextColor(ContextCompat.getColor(ctx, R.color.muted));
        }

        String authorName = item.author != null && !item.author.isEmpty() ? item.author : "Community";
        h.tvAuthorBadge.setText("\uD83D\uDC64 " + authorName);

        if (!isTakenDown && item.mediaUrl != null && !item.mediaUrl.isEmpty()) {
            h.ivMedia.setVisibility(View.VISIBLE);
            Glide.with(ctx)
                    .load(StorageRepository.resolveDisplayUrl(item.mediaUrl))
                    .placeholder(R.drawable.bg_sss_box)
                    .error(R.drawable.bg_sss_box)
                    .centerCrop()
                    .into(h.ivMedia);
        } else {
            h.ivMedia.setVisibility(View.GONE);
        }

        boolean hasVideo = !isTakenDown && item.videoUrl != null && !item.videoUrl.isEmpty();
        boolean hasAudio = !isTakenDown && item.audioUrl != null && !item.audioUrl.isEmpty();
        h.tvVideoTag.setVisibility(hasVideo ? View.VISIBLE : View.GONE);
        h.tvAudioTag.setVisibility(hasAudio ? View.VISIBLE : View.GONE);
        h.layoutMediaTags.setVisibility((hasVideo || hasAudio) ? View.VISIBLE : View.GONE);

        h.tvSssWho.setText(item.audience != null && !item.audience.isEmpty() ? item.audience : "Everyone nearby");
        h.tvSssWhen.setText(DateTimeUtils.formatDisplayDateTime(item.start) + " \u2013 " + DateTimeUtils.formatTimeOnly(item.end));

        int likes = item.likes != null ? item.likes.size() : 0;
        boolean iLiked = item.likes != null && item.likes.containsKey(meKey);
        int helpful = item.helpfulBy != null ? item.helpfulBy.size() : 0;
        boolean iHelpful = item.helpfulBy != null && item.helpfulBy.containsKey(meKey);
        int replies = item.getDisplayReplyCount();
        boolean iConfirmed = item.confirmedBy != null && item.confirmedBy.containsKey(meKey);

        h.btnUpvote.setText(likes > 0 ? "\u25B2 " + likes : "\u25B2 Upvote");
        h.btnUpvote.setBackgroundResource(iLiked ? R.drawable.bg_engage_active : R.drawable.bg_engage_default);
        h.btnUpvote.setTextColor(ContextCompat.getColor(ctx, iLiked ? R.color.blue_2 : R.color.ink_body));
        h.btnUpvote.setAlpha(isMine ? 0.55f : 1f);

        h.btnReply.setText(replies > 0
                ? "\uD83D\uDCAC " + replies + (replies == 1 ? " Reply" : " Replies")
                : "\uD83D\uDCAC Reply");

        h.btnHelpful.setText(helpful > 0 ? "\uD83E\uDD1D Helpful (" + helpful + ")" : "\uD83E\uDD1D Helpful");
        h.btnHelpful.setBackgroundResource(iHelpful ? R.drawable.bg_engage_helpful : R.drawable.bg_engage_default);
        h.btnHelpful.setTextColor(ContextCompat.getColor(ctx, iHelpful ? R.color.green : R.color.ink_body));
        h.btnHelpful.setAlpha(isMine ? 0.55f : 1f);

        boolean canConfirm = !isTakenDown && !isMine && !iConfirmed && !Constants.STATUS_INVALID.equals(lifecycle);
        h.btnVerify.setVisibility(canConfirm ? View.VISIBLE : View.GONE);
        h.btnVerify.setText("\u2713 Confirm (+3)");

        boolean canReport = !isTakenDown && !isMine;
        boolean alreadyReported = canReport && store.hasCurrentUserReportedInfo(item.id);
        h.btnReportPost.setVisibility(canReport ? View.VISIBLE : View.GONE);
        h.btnReportPost.setText(alreadyReported ? "\uD83D\uDEA9 Reported" : "\uD83D\uDEA9 Report");
        h.btnReportPost.setAlpha(alreadyReported ? 0.6f : 1f);
        h.btnReportPost.setOnClickListener(v -> PostReportDialogHelper.showReportDialog(ctx, item));

        h.btnUpvote.setVisibility(isTakenDown ? View.GONE : View.VISIBLE);
        h.btnReply.setVisibility(isTakenDown ? View.GONE : View.VISIBLE);
        h.btnHelpful.setVisibility(isTakenDown ? View.GONE : View.VISIBLE);

        String srcText = item.source != null && !item.source.isEmpty() ? item.source : "Community report";
        h.tvSourceAuthor.setText(isTakenDown ? "Moderated · Hidden from feed" : "Source: " + srcText);
        h.btnEdit.setVisibility((isMine && !isTakenDown) ? View.VISIBLE : View.GONE);
        h.btnDelete.setVisibility((isMine && !isTakenDown) ? View.VISIBLE : View.GONE);

        h.btnEdit.setOnClickListener(v -> {
            Intent editIntent = new Intent(ctx, AddUpdateActivity.class);
            editIntent.putExtra(AddUpdateActivity.EXTRA_EDIT_INFO_ID, item.id);
            ctx.startActivity(editIntent);
        });

        h.btnUpvote.setOnClickListener(v -> store.toggleLikeInfo(item.id, (ok, msg) -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()));
        h.btnHelpful.setOnClickListener(v -> store.markHelpfulInfo(item.id, (ok, msg) -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()));
        h.btnVerify.setOnClickListener(v -> store.verifyInfo(item.id, (ok, msg) -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()));
        h.btnReply.setOnClickListener(v -> openDetail(ctx, item.id, true));
        h.btnDetails.setOnClickListener(v -> openDetail(ctx, item.id, false));
        h.itemView.setOnClickListener(v -> openDetail(ctx, item.id, false));

        h.btnDelete.setOnClickListener(v -> new AlertDialog.Builder(ctx)
                .setTitle("Delete update?")
                .setMessage("This will permanently remove this update and its media attachments.")
                .setPositiveButton("Delete", (d, w) -> store.deleteInfo(item.id, (ok, msg) -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()))
                .setNegativeButton("Cancel", null)
                .show());
    }

    private void openDetail(Context ctx, String infoId, boolean focusReply) {
        Intent intent = new Intent(ctx, UpdateDetailActivity.class);
        intent.putExtra(UpdateDetailActivity.EXTRA_INFO_ID, infoId);
        intent.putExtra(UpdateDetailActivity.EXTRA_FOCUS_REPLY, focusReply);
        ctx.startActivity(intent);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        MaterialCardView cardRoot;
        View viewUrgentStripe;
        TextView tvCatIcon, tvTitle, tvMeta, tvUrgentBadge, tvVerifiedBadge, tvLiveBadge, tvAuthorBadge;
        TextView tvDesc, tvVideoTag, tvAudioTag, tvSssWho, tvSssWhen;
        LinearLayout layoutMediaTags;
        TextView btnUpvote, btnReply, btnHelpful, btnVerify, btnReportPost, tvSourceAuthor, btnEdit, btnDelete, btnDetails;
        ImageView ivMedia;

        VH(@NonNull View v) {
            super(v);
            cardRoot = v.findViewById(R.id.cardRoot);
            viewUrgentStripe = v.findViewById(R.id.viewUrgentStripe);
            tvCatIcon = v.findViewById(R.id.tvCatIcon);
            tvTitle = v.findViewById(R.id.tvTitle);
            tvMeta = v.findViewById(R.id.tvMeta);
            tvUrgentBadge = v.findViewById(R.id.tvUrgentBadge);
            tvVerifiedBadge = v.findViewById(R.id.tvVerifiedBadge);
            tvLiveBadge = v.findViewById(R.id.tvLiveBadge);
            tvAuthorBadge = v.findViewById(R.id.tvAuthorBadge);
            tvDesc = v.findViewById(R.id.tvDesc);
            ivMedia = v.findViewById(R.id.ivMedia);
            layoutMediaTags = v.findViewById(R.id.layoutMediaTags);
            tvVideoTag = v.findViewById(R.id.tvVideoTag);
            tvAudioTag = v.findViewById(R.id.tvAudioTag);
            tvSssWho = v.findViewById(R.id.tvSssWho);
            tvSssWhen = v.findViewById(R.id.tvSssWhen);
            btnUpvote = v.findViewById(R.id.btnUpvote);
            btnReply = v.findViewById(R.id.btnReply);
            btnHelpful = v.findViewById(R.id.btnHelpful);
            btnVerify = v.findViewById(R.id.btnVerify);
            btnReportPost = v.findViewById(R.id.btnReportPost);
            tvSourceAuthor = v.findViewById(R.id.tvSourceAuthor);
            btnEdit = v.findViewById(R.id.btnEdit);
            btnDelete = v.findViewById(R.id.btnDelete);
            btnDetails = v.findViewById(R.id.btnDetails);
        }
    }
}
