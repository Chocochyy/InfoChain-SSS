package com.infochain.sss.ui.main;

import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.chip.Chip;
import com.infochain.sss.R;
import com.infochain.sss.data.engine.ContributionEngine;
import com.infochain.sss.data.model.LedgerTransaction;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;
import com.infochain.sss.util.UiUtils;

import java.util.List;

public class RankingFragment extends Fragment implements AppStore.StateListener {

    private final AppStore store = AppStore.getInstance();
    private String period = "weekly";
    private String category = Constants.RANK_OVERALL;
    private boolean showDashboard = false;

    private ImageView ivHeroAvatar, ivP1Avatar, ivP2Avatar, ivP3Avatar;
    private TextView tvHeroInitial, tvHeroName, tvHeroBadgePill, tvHeroRank, tvHeroScore, tvHeroWeekly, tvNextLabel, tvLeftLabel;
    private ProgressBar pbHero, pbDashTitle;
    private TextView btnTabLeaderboard, btnTabDashboard;
    private Chip chipWeekly, chipMonthly, chipAllTime;
    private Chip chipCatOverall, chipCatReporters, chipCatHelpers, chipCatVerifiers;
    private LinearLayout layoutLeaderboard, layoutDashboard, listStandings, chartContainer, listHistory, listAchievements;
    private LinearLayout cardPodium1, cardPodium2, cardPodium3;
    private TextView tvP1Initial, tvP1Name, tvP1Badge, tvP1Pts;
    private TextView tvP2Initial, tvP2Name, tvP2Badge, tvP2Pts;
    private TextView tvP3Initial, tvP3Name, tvP3Badge, tvP3Pts;
    private TextView tvStandingsTitle, tvAchHeader, tvHistoryEmpty;
    private TextView tvStatTotalScore, tvStatRankSub, tvStatTitle, tvStatTitleSub, tvStatWeekMonth, tvStatTotalContrib, tvStatContribSub, tvStatHelpful, tvStatHelpfulSub, tvStatVerified, tvStatVerifiedSub;
    private TextView tvDashCurrTitlePill, tvDashProgRatio, tvDashProgHint;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_ranking, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        ivHeroAvatar = v.findViewById(R.id.ivRankHeroAvatar);
        tvHeroInitial = v.findViewById(R.id.tvRankHeroInitial);
        tvHeroName = v.findViewById(R.id.tvRankHeroName);
        tvHeroBadgePill = v.findViewById(R.id.tvRankHeroBadgePill);
        tvHeroRank = v.findViewById(R.id.tvRankHeroRank);
        tvHeroScore = v.findViewById(R.id.tvRankHeroScore);
        tvHeroWeekly = v.findViewById(R.id.tvRankHeroWeekly);
        tvNextLabel = v.findViewById(R.id.tvRankNextLabel);
        tvLeftLabel = v.findViewById(R.id.tvRankLeftLabel);
        pbHero = v.findViewById(R.id.pbRankHero);

        btnTabLeaderboard = v.findViewById(R.id.btnTabLeaderboard);
        btnTabDashboard = v.findViewById(R.id.btnTabDashboard);
        layoutLeaderboard = v.findViewById(R.id.layoutLeaderboard);
        layoutDashboard = v.findViewById(R.id.layoutDashboard);
        listStandings = v.findViewById(R.id.listStandingsContainer);
        chartContainer = v.findViewById(R.id.chartContainer);
        listHistory = v.findViewById(R.id.listHistoryContainer);
        tvHistoryEmpty = v.findViewById(R.id.tvHistoryEmpty);
        listAchievements = v.findViewById(R.id.listAchievementsContainer);

        chipWeekly = v.findViewById(R.id.chipWeekly);
        chipMonthly = v.findViewById(R.id.chipMonthly);
        chipAllTime = v.findViewById(R.id.chipAllTime);

        chipCatOverall = v.findViewById(R.id.chipCatOverall);
        chipCatReporters = v.findViewById(R.id.chipCatReporters);
        chipCatHelpers = v.findViewById(R.id.chipCatHelpers);
        chipCatVerifiers = v.findViewById(R.id.chipCatVerifiers);

        cardPodium1 = v.findViewById(R.id.cardPodium1);
        cardPodium2 = v.findViewById(R.id.cardPodium2);
        cardPodium3 = v.findViewById(R.id.cardPodium3);

        ivP1Avatar = v.findViewById(R.id.ivP1Avatar);
        tvP1Initial = v.findViewById(R.id.tvP1Initial);
        tvP1Name = v.findViewById(R.id.tvPodium1Name);
        tvP1Badge = v.findViewById(R.id.tvPodium1Badge);
        tvP1Pts = v.findViewById(R.id.tvPodium1Pts);

        ivP2Avatar = v.findViewById(R.id.ivP2Avatar);
        tvP2Initial = v.findViewById(R.id.tvP2Initial);
        tvP2Name = v.findViewById(R.id.tvPodium2Name);
        tvP2Badge = v.findViewById(R.id.tvPodium2Badge);
        tvP2Pts = v.findViewById(R.id.tvPodium2Pts);

        ivP3Avatar = v.findViewById(R.id.ivP3Avatar);
        tvP3Initial = v.findViewById(R.id.tvP3Initial);
        tvP3Name = v.findViewById(R.id.tvPodium3Name);
        tvP3Badge = v.findViewById(R.id.tvPodium3Badge);
        tvP3Pts = v.findViewById(R.id.tvPodium3Pts);

        tvStandingsTitle = v.findViewById(R.id.tvStandingsTitle);
        tvAchHeader = v.findViewById(R.id.tvAchHeader);

        tvStatTotalScore = v.findViewById(R.id.tvStatTotalScore);
        tvStatRankSub = v.findViewById(R.id.tvStatRankSub);
        tvStatTitle = v.findViewById(R.id.tvStatTitle);
        tvStatTitleSub = v.findViewById(R.id.tvStatTitleSub);
        tvStatWeekMonth = v.findViewById(R.id.tvStatWeekMonth);
        tvStatTotalContrib = v.findViewById(R.id.tvStatTotalContrib);
        tvStatContribSub = v.findViewById(R.id.tvStatContribSub);
        tvStatHelpful = v.findViewById(R.id.tvStatHelpful);
        tvStatHelpfulSub = v.findViewById(R.id.tvStatHelpfulSub);
        tvStatVerified = v.findViewById(R.id.tvStatVerified);
        tvStatVerifiedSub = v.findViewById(R.id.tvStatVerifiedSub);

        tvDashCurrTitlePill = v.findViewById(R.id.tvDashCurrTitlePill);
        tvDashProgRatio = v.findViewById(R.id.tvDashProgRatio);
        pbDashTitle = v.findViewById(R.id.pbDashTitle);
        tvDashProgHint = v.findViewById(R.id.tvDashProgHint);

        btnTabLeaderboard.setOnClickListener(b -> { showDashboard = false; updateTabs(); });
        btnTabDashboard.setOnClickListener(b -> { showDashboard = true; updateTabs(); });

        chipWeekly.setOnClickListener(c -> { period = "weekly"; refresh(); });
        chipMonthly.setOnClickListener(c -> { period = "monthly"; refresh(); });
        chipAllTime.setOnClickListener(c -> { period = "all"; refresh(); });

        chipCatOverall.setOnClickListener(c -> { category = Constants.RANK_OVERALL; refresh(); });
        chipCatReporters.setOnClickListener(c -> { category = Constants.RANK_REPORTERS; refresh(); });
        chipCatHelpers.setOnClickListener(c -> { category = Constants.RANK_HELPERS; refresh(); });
        chipCatVerifiers.setOnClickListener(c -> { category = Constants.RANK_VERIFIERS; refresh(); });

        if (store.consumePendingRankingTab() == 1) {
            showDashboard = true;
        }

        updateTabs();
        refresh();
    }

    public void selectDashboardTab() {
        showDashboard = true;
        if (isAdded() && btnTabDashboard != null) {
            updateTabs();
        }
    }

    private void updateTabs() {
        layoutLeaderboard.setVisibility(showDashboard ? View.GONE : View.VISIBLE);
        layoutDashboard.setVisibility(showDashboard ? View.VISIBLE : View.GONE);
        int blue = ContextCompat.getColor(requireContext(), R.color.blue);
        int body = ContextCompat.getColor(requireContext(), R.color.ink_body);

        if (!showDashboard) {
            btnTabLeaderboard.setBackgroundResource(R.drawable.bg_sub_tab_active);
            btnTabLeaderboard.setTextColor(blue);
            btnTabDashboard.setBackground(null);
            btnTabDashboard.setTextColor(body);
        } else {
            btnTabLeaderboard.setBackground(null);
            btnTabLeaderboard.setTextColor(body);
            btnTabDashboard.setBackgroundResource(R.drawable.bg_sub_tab_active);
            btnTabDashboard.setTextColor(blue);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        store.addListener(this);
        if (store.consumePendingRankingTab() == 1) {
            showDashboard = true;
            updateTabs();
        }
        refresh();
    }

    @Override
    public void onStop() {
        super.onStop();
        store.removeListener(this);
    }

    @Override
    public void onStateChanged() {
        if (isAdded()) refresh();
    }

    private void refresh() {
        UiUtils.styleFilterChip(chipWeekly, requireContext(), "weekly".equals(period));
        UiUtils.styleFilterChip(chipMonthly, requireContext(), "monthly".equals(period));
        UiUtils.styleFilterChip(chipAllTime, requireContext(), "all".equals(period));

        UiUtils.styleFilterChip(chipCatOverall, requireContext(), Constants.RANK_OVERALL.equals(category));
        UiUtils.styleFilterChip(chipCatReporters, requireContext(), Constants.RANK_REPORTERS.equals(category));
        UiUtils.styleFilterChip(chipCatHelpers, requireContext(), Constants.RANK_HELPERS.equals(category));
        UiUtils.styleFilterChip(chipCatVerifiers, requireContext(), Constants.RANK_VERIFIERS.equals(category));

        UserProfile me = store.getCurrentProfile();
        ContributionEngine.UserStats stats = store.getCurrentUserStats();
        ContributionEngine.TitleInfo ti = stats.titleInfo;

        UiUtils.bindAvatar(requireContext(), me.name, me.avatarUrl, ivHeroAvatar, tvHeroInitial);
        tvHeroName.setText(me.name != null && !me.name.isEmpty() ? me.name : "Guest User");
        tvHeroBadgePill.setText(ti.current.badge + " " + ti.current.title);
        UiUtils.applyPillColors(tvHeroBadgePill, ti.current.bgHex, ti.current.colorHex);
        tvHeroRank.setText("Rank #" + stats.globalRank + " \u00B7 Trust " + stats.trustScore);
        tvHeroScore.setText(stats.totalScore + " pts");
        tvHeroWeekly.setText(stats.weeklyScore + " wk \u00B7 " + stats.monthlyScore + " mo");
        pbHero.setProgress(ti.progressPct);
        tvNextLabel.setText(ti.next != null
                ? "Next: " + ti.next.badge + " " + ti.next.title
                : "\uD83D\uDC51 Maximum Level");
        tvLeftLabel.setText(ti.next != null
                ? ti.pointsToNext + " pts left (" + ti.progressPct + "%)"
                : "100%");

        // Leaderboard with period + category
        List<ContributionEngine.LeaderboardRow> lb = store.getLeaderboard(period, category);
        String pLabel = "weekly".equals(period) ? "WEEKLY" : ("monthly".equals(period) ? "MONTHLY" : "ALL-TIME");
        String cLabel = Constants.RANK_REPORTERS.equals(category) ? "TOP REPORTERS"
                : (Constants.RANK_HELPERS.equals(category) ? "TOP HELPERS"
                : (Constants.RANK_VERIFIERS.equals(category) ? "TOP VERIFIERS" : "OVERALL"));
        tvStandingsTitle.setText(pLabel + " \u00B7 " + cLabel + " (" + lb.size() + (lb.size() == 1 ? " MEMBER)" : " MEMBERS)"));

        String meKey = store.getCurrentUserKey();
        bindPodium(lb.size() > 0 ? lb.get(0) : null, 1, meKey, cardPodium1, ivP1Avatar, tvP1Initial, tvP1Name, tvP1Badge, tvP1Pts);
        bindPodium(lb.size() > 1 ? lb.get(1) : null, 2, meKey, cardPodium2, ivP2Avatar, tvP2Initial, tvP2Name, tvP2Badge, tvP2Pts);
        bindPodium(lb.size() > 2 ? lb.get(2) : null, 3, meKey, cardPodium3, ivP3Avatar, tvP3Initial, tvP3Name, tvP3Badge, tvP3Pts);

        listStandings.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        if (lb.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("No contributors recorded yet. Confirm a report or post a helpful reply to get started!");
            empty.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));
            empty.setTextSize(13f);
            listStandings.addView(empty);
        } else {
            for (ContributionEngine.LeaderboardRow row : lb) {
                View rowView = inflater.inflate(R.layout.item_leaderboard_row, listStandings, false);
                boolean isMe = row.userKey.equals(meKey);
                rowView.setBackgroundResource(isMe ? R.drawable.bg_lb_row_me : R.drawable.bg_lb_row);

                TextView tvPos = rowView.findViewById(R.id.tvLbPos);
                ImageView ivAv = rowView.findViewById(R.id.ivLbAvatar);
                TextView tvInit = rowView.findViewById(R.id.tvLbInitial);
                TextView tvName = rowView.findViewById(R.id.tvLbName);
                TextView tvYou = rowView.findViewById(R.id.tvLbYou);
                TextView tvBadge = rowView.findViewById(R.id.tvLbBadge);
                TextView tvScore = rowView.findViewById(R.id.tvLbScore);

                tvPos.setText("#" + row.rank);
                tvPos.setTextColor(ContextCompat.getColor(requireContext(), isMe ? R.color.blue_2 : R.color.muted));
                UiUtils.bindAvatar(requireContext(), row.name, row.avatarUrl, ivAv, tvInit);
                tvName.setText(row.name);
                tvYou.setVisibility(isMe ? View.VISIBLE : View.GONE);
                tvBadge.setText(row.titleInfo.current.badge + " " + row.titleInfo.current.title + " \u00B7 Trust " + row.trustScore);
                UiUtils.applyPillColors(tvBadge, row.titleInfo.current.bgHex, row.titleInfo.current.colorHex);
                tvScore.setText(String.valueOf(row.score));
                listStandings.addView(rowView);
            }
        }

        // Dashboard stats cards (with separate Trust Reputation)
        tvStatTotalScore.setText(stats.totalScore + " pts");
        tvStatRankSub.setText("Rank #" + stats.globalRank + " of " + Math.max(1, stats.totalUsers));
        tvStatTitle.setText(stats.trustScore + " / 100");
        tvStatTitleSub.setText(stats.trustTier);
        tvStatWeekMonth.setText(stats.weeklyScore + " / " + stats.monthlyScore);
        tvStatTotalContrib.setText(String.valueOf(stats.validReportsCount + stats.resolvedReportsCount));
        tvStatContribSub.setText(stats.validReportsCount + " valid reports \u00B7 " + stats.resolvedReportsCount + " resolved");
        tvStatHelpful.setText(String.valueOf(stats.helpfulContributions));
        tvStatHelpfulSub.setText(stats.validReplies + " comments \u00B7 " + stats.verifiedProgressCount + " progress");
        tvStatVerified.setText(String.valueOf(stats.verifiedContributions));
        tvStatVerifiedSub.setText("Valid confirmations (+" + (stats.verifiedContributions * Constants.POINTS_VALID_CONFIRMATION) + " pts)");

        // Level progression
        tvDashCurrTitlePill.setText(ti.current.badge + " " + ti.current.title);
        UiUtils.applyPillColors(tvDashCurrTitlePill, ti.current.bgHex, ti.current.colorHex);
        tvDashProgRatio.setText(ti.next != null
                ? stats.totalScore + " / " + ti.next.min + " pts (" + ti.progressPct + "%)"
                : stats.totalScore + " pts \u00B7 Max Tier");
        pbDashTitle.setProgress(ti.progressPct);
        tvDashProgHint.setText(ti.next != null
                ? "Earn " + ti.pointsToNext + " more points to unlock " + ti.next.badge + " " + ti.next.title + "."
                : "You have reached the highest InfoChain level: Community Hero.");

        // 7-day bar chart
        chartContainer.removeAllViews();
        int maxPts = 10;
        for (ContributionEngine.DayPoint dp : stats.history) {
            if (dp.pts > maxPts) maxPts = dp.pts;
        }
        float density = getResources().getDisplayMetrics().density;
        for (ContributionEngine.DayPoint dp : stats.history) {
            LinearLayout col = new LinearLayout(requireContext());
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);

            TextView val = new TextView(requireContext());
            val.setText(dp.pts > 0 ? "+" + dp.pts : "0");
            val.setTextSize(10.5f);
            val.setTypeface(null, android.graphics.Typeface.BOLD);
            val.setTextColor(ContextCompat.getColor(requireContext(), dp.pts > 0 ? R.color.blue_2 : R.color.muted_2));

            FrameLayout track = new FrameLayout(requireContext());
            LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams((int) (24 * density), 0, 1f);
            trackLp.topMargin = (int) (4 * density);
            trackLp.bottomMargin = (int) (4 * density);
            track.setLayoutParams(trackLp);
            track.setBackgroundResource(R.drawable.bg_chart_track);

            View bar = new View(requireContext());
            int maxTrackPx = (int) (82 * density);
            int barHeightPx = dp.pts > 0
                    ? Math.max((int) (12 * density), Math.round((dp.pts * maxTrackPx) / (float) maxPts))
                    : (int) (6 * density);
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeightPx);
            bp.gravity = Gravity.BOTTOM;
            bar.setLayoutParams(bp);
            bar.setBackgroundResource(dp.pts > 0 ? R.drawable.bg_chart_bar : R.drawable.bg_chart_bar_zero);
            track.addView(bar);

            TextView lbl = new TextView(requireContext());
            lbl.setText(dp.label);
            lbl.setTextSize(10.5f);
            lbl.setTypeface(null, android.graphics.Typeface.BOLD);
            lbl.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));

            col.addView(val);
            col.addView(track);
            col.addView(lbl);
            chartContainer.addView(col);
        }

        // Auditable Reward History (including reversals)
        listHistory.removeAllViews();
        List<LedgerTransaction> recentTxs = store.getRecentUserTransactions(10);
        tvHistoryEmpty.setVisibility(recentTxs.isEmpty() ? View.VISIBLE : View.GONE);
        for (LedgerTransaction tx : recentTxs) {
            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, (int) (8 * density), 0, (int) (8 * density));

            TextView tvTitle = new TextView(requireContext());
            tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            String legacyTag = tx.legacy ? " (legacy)" : "";
            tvTitle.setText(tx.getDisplayLabel() + legacyTag + "\n" + DateTimeUtils.formatRelativeOrDateTime(tx.createdAt));
            tvTitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.ink_secondary));
            tvTitle.setTextSize(12.5f);

            TextView tvPts = new TextView(requireContext());
            boolean isRev = tx.isReversal();
            tvPts.setText((tx.points >= 0 ? "+" : "") + tx.points + " pts");
            tvPts.setTextColor(ContextCompat.getColor(requireContext(), isRev ? R.color.coral_text : R.color.blue_2));
            tvPts.setTypeface(null, android.graphics.Typeface.BOLD);
            tvPts.setTextSize(12.5f);
            tvPts.setBackgroundResource(isRev ? R.drawable.bg_badge_urgent : R.drawable.bg_badge_live);
            tvPts.setPadding((int) (10 * density), (int) (4 * density), (int) (10 * density), (int) (4 * density));

            row.addView(tvTitle);
            row.addView(tvPts);
            listHistory.addView(row);
        }

        // Server-Evaluated Achievements
        int unlockedCount = 0;
        for (ContributionEngine.AchievementProgress ap : stats.achievements) {
            if (ap.unlocked) unlockedCount++;
        }
        tvAchHeader.setText("ACHIEVEMENT BADGES (" + unlockedCount + "/" + stats.achievements.size() + " UNLOCKED)");

        listAchievements.removeAllViews();
        for (ContributionEngine.AchievementProgress ap : stats.achievements) {
            View card = inflater.inflate(R.layout.item_achievement_card, listAchievements, false);
            card.setBackgroundResource(ap.unlocked ? R.drawable.bg_ach_unlocked : R.drawable.bg_ach_locked);

            TextView icon = card.findViewById(R.id.tvAchCardIcon);
            TextView title = card.findViewById(R.id.tvAchCardTitle);
            TextView desc = card.findViewById(R.id.tvAchCardDesc);
            TextView state = card.findViewById(R.id.tvAchCardState);
            ProgressBar pb = card.findViewById(R.id.pbAchCard);
            TextView req = card.findViewById(R.id.tvAchCardReq);

            icon.setText(ap.config.icon);
            title.setText(ap.config.name);
            desc.setText(ap.config.desc);
            state.setText(ap.unlocked ? "\u2713 Unlocked" : ap.pct + "%");
            state.setBackgroundResource(ap.unlocked ? R.drawable.bg_badge_verified : R.drawable.bg_badge_neutral);
            state.setTextColor(ContextCompat.getColor(requireContext(), ap.unlocked ? R.color.green : R.color.ink_body));
            pb.setProgress(ap.pct);
            req.setText(ap.reqText + " \u00B7 Server-verified badge");

            card.setOnClickListener(v -> Toast.makeText(requireContext(),
                    ap.config.icon + " " + ap.config.name + ": " + (ap.unlocked ? "Unlocked!" : ap.reqText),
                    Toast.LENGTH_SHORT).show());
            listAchievements.addView(card);
        }
    }

    private void bindPodium(
            ContributionEngine.LeaderboardRow row,
            int rankSlot,
            String meKey,
            LinearLayout card,
            ImageView ivAv,
            TextView tvInit,
            TextView tvName,
            TextView tvBadge,
            TextView tvPts) {
        if (row == null) {
            card.setBackgroundResource(R.drawable.bg_podium_empty);
            ivAv.setVisibility(View.GONE);
            tvInit.setVisibility(View.VISIBLE);
            tvInit.setText("?");
            tvName.setText("Open spot");
            tvName.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted));
            tvBadge.setVisibility(View.INVISIBLE);
            tvPts.setText("0 pts");
            tvPts.setTextColor(ContextCompat.getColor(requireContext(), R.color.muted_2));
            return;
        }
        int bgRes = rankSlot == 1 ? R.drawable.bg_podium_gold : (rankSlot == 2 ? R.drawable.bg_podium_silver : R.drawable.bg_podium_bronze);
        card.setBackgroundResource(bgRes);
        UiUtils.bindAvatar(requireContext(), row.name, row.avatarUrl, ivAv, tvInit);
        boolean isMe = row.userKey.equals(meKey);
        tvName.setText(row.name + (isMe ? " (You)" : ""));
        tvName.setTextColor(ContextCompat.getColor(requireContext(), R.color.ink));
        tvBadge.setVisibility(View.VISIBLE);
        tvBadge.setText(row.titleInfo.current.badge + " " + row.titleInfo.current.title);
        UiUtils.applyPillColors(tvBadge, row.titleInfo.current.bgHex, row.titleInfo.current.colorHex);
        tvPts.setText(row.score + " pts");
        tvPts.setTextColor(ContextCompat.getColor(requireContext(), R.color.blue_2));
    }
}
