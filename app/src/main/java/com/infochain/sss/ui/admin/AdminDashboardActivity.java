package com.infochain.sss.ui.admin;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.PostReport;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.ui.detail.UpdateDetailActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.ContentModerationHelper;
import com.infochain.sss.util.DateTimeUtils;
import com.infochain.sss.util.UiUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin Moderation Dashboard for managing user-submitted issue/violence reports,
 * auto-flagged violent posts, soft-takedown/restore/permanent delete actions,
 * and disabling/reactivating offending user accounts.
 */
public class AdminDashboardActivity extends AppCompatActivity implements AppStore.StateListener {

    private static final int TAB_REPORTS = 0;
    private static final int TAB_POSTS = 1;
    private static final int TAB_USERS = 2;

    private final AppStore store = AppStore.getInstance();

    private int activeTab = TAB_REPORTS;
    private String reportFilter = "OPEN";
    private String postFilter = "FLAGGED";
    private String userFilter = "ALL";
    private String searchQuery = "";

    private TextView tvOpenBadge, tvKpiOpen, tvKpiFlagged, tvKpiTakenDown, tvKpiDisabled;
    private TextView tabReports, tabPosts, tabUsers;
    private TextView tvListMeta, tvEmptyTitle, tvEmptyMsg;
    private EditText etSearch;
    private ImageView btnClearSearch;
    private ChipGroup chipGroupFilter;
    private RecyclerView rvList;
    private LinearLayout layoutEmpty;

    private final ReportAdapter reportAdapter = new ReportAdapter();
    private final PostAdapter postAdapter = new PostAdapter();
    private final UserAdapter userAdapter = new UserAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!store.isLoggedIn() || !store.isCurrentUserAdmin()) {
            Toast.makeText(this, "Administrator access required.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setContentView(R.layout.activity_admin_dashboard);

        tvOpenBadge = findViewById(R.id.tvAdminOpenBadge);
        tvKpiOpen = findViewById(R.id.tvKpiOpenReports);
        tvKpiFlagged = findViewById(R.id.tvKpiFlaggedPosts);
        tvKpiTakenDown = findViewById(R.id.tvKpiTakenDown);
        tvKpiDisabled = findViewById(R.id.tvKpiDisabledUsers);
        tabReports = findViewById(R.id.tabAdminReports);
        tabPosts = findViewById(R.id.tabAdminPosts);
        tabUsers = findViewById(R.id.tabAdminUsers);
        tvListMeta = findViewById(R.id.tvAdminListMeta);
        tvEmptyTitle = findViewById(R.id.tvAdminEmptyTitle);
        tvEmptyMsg = findViewById(R.id.tvAdminEmptyMsg);
        etSearch = findViewById(R.id.etAdminSearch);
        btnClearSearch = findViewById(R.id.btnAdminClearSearch);
        chipGroupFilter = findViewById(R.id.chipGroupAdminFilter);
        rvList = findViewById(R.id.rvAdminList);
        layoutEmpty = findViewById(R.id.layoutAdminEmpty);

        rvList.setLayoutManager(new LinearLayoutManager(this));
        rvList.setAdapter(reportAdapter);

        findViewById(R.id.btnAdminBack).setOnClickListener(v -> finish());
        tabReports.setOnClickListener(v -> switchTab(TAB_REPORTS));
        tabPosts.setOnClickListener(v -> switchTab(TAB_POSTS));
        tabUsers.setOnClickListener(v -> switchTab(TAB_USERS));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                refresh();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));

        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        store.addListener(this);
        refresh();
    }

    @Override
    protected void onStop() {
        super.onStop();
        store.removeListener(this);
    }

    @Override
    public void onStateChanged() {
        if (!store.isCurrentUserAdmin()) {
            finish();
            return;
        }
        refresh();
    }

    private void switchTab(int tab) {
        activeTab = tab;
        if (tab == TAB_REPORTS) {
            etSearch.setHint("Search reports, reasons, authors...");
            rvList.setAdapter(reportAdapter);
        } else if (tab == TAB_POSTS) {
            etSearch.setHint("Search posts by title, content, author...");
            rvList.setAdapter(postAdapter);
        } else {
            etSearch.setHint("Search users by name, area, key...");
            rvList.setAdapter(userAdapter);
        }
        refresh();
    }

    private void updateTabStyles() {
        int blue = ContextCompat.getColor(this, R.color.blue);
        int body = ContextCompat.getColor(this, R.color.ink_body);
        styleTab(tabReports, activeTab == TAB_REPORTS, blue, body);
        styleTab(tabPosts, activeTab == TAB_POSTS, blue, body);
        styleTab(tabUsers, activeTab == TAB_USERS, blue, body);

        int openCount = store.getOpenPostReportsCount();
        tabReports.setText(openCount > 0 ? "Reports (" + openCount + ")" : "Reports");
        tabPosts.setText("Posts (" + store.getInfos().size() + ")");
        tabUsers.setText("Users (" + store.getAllUsers().size() + ")");
    }

    private void styleTab(TextView tv, boolean active, int blue, int body) {
        if (active) {
            tv.setBackgroundResource(R.drawable.bg_sub_tab_active);
            tv.setTextColor(blue);
        } else {
            tv.setBackground(null);
            tv.setTextColor(body);
        }
    }

    private void buildFilterChips() {
        chipGroupFilter.removeAllViews();
        if (activeTab == TAB_REPORTS) {
            String[][] opts = {
                    {"OPEN", "Open Queue"},
                    {"ACTIONED", "Actioned"},
                    {"DISMISSED", "Dismissed"},
                    {"ALL", "All Reports"}
            };
            for (String[] opt : opts) {
                addFilterChip(opt[1], opt[0].equals(reportFilter), () -> {
                    reportFilter = opt[0];
                    refresh();
                });
            }
        } else if (activeTab == TAB_POSTS) {
            String[][] opts = {
                    {"FLAGGED", "Violent / Flagged"},
                    {"ALL", "All Posts"},
                    {"ACTIVE", "Active"},
                    {"TAKEN_DOWN", "Taken Down"}
            };
            for (String[] opt : opts) {
                addFilterChip(opt[1], opt[0].equals(postFilter), () -> {
                    postFilter = opt[0];
                    refresh();
                });
            }
        } else {
            String[][] opts = {
                    {"ALL", "All Users"},
                    {"ACTIVE", "Active"},
                    {"DISABLED", "Disabled"},
                    {"ADMIN", "Admins"}
            };
            for (String[] opt : opts) {
                addFilterChip(opt[1], opt[0].equals(userFilter), () -> {
                    userFilter = opt[0];
                    refresh();
                });
            }
        }
    }

    private void addFilterChip(String label, boolean selected, Runnable onClick) {
        Chip chip = new Chip(this);
        chip.setText(label);
        UiUtils.styleFilterChip(chip, this, selected);
        chip.setOnClickListener(v -> onClick.run());
        chipGroupFilter.addView(chip);
    }

    private void refresh() {
        int openReports = store.getOpenPostReportsCount();
        int flaggedPosts = store.getFlaggedOrViolentInfosCount();
        int takenDown = store.getTakenDownInfosCount();
        int disabledUsers = store.getDisabledUsersCount();

        tvKpiOpen.setText(String.valueOf(openReports));
        tvKpiFlagged.setText(String.valueOf(flaggedPosts));
        tvKpiTakenDown.setText(String.valueOf(takenDown));
        tvKpiDisabled.setText(String.valueOf(disabledUsers));
        tvOpenBadge.setText(openReports + " Open");
        tvOpenBadge.setBackgroundResource(openReports > 0 ? R.drawable.bg_badge_urgent : R.drawable.bg_badge_verified);
        tvOpenBadge.setTextColor(ContextCompat.getColor(this, openReports > 0 ? R.color.coral_text : R.color.green));

        updateTabStyles();
        buildFilterChips();

        String q = searchQuery.toLowerCase(Locale.ROOT);
        if (activeTab == TAB_REPORTS) {
            List<PostReport> filtered = new ArrayList<>();
            for (PostReport r : store.getPostReports()) {
                if (r == null) continue;
                if ("OPEN".equals(reportFilter) && !r.isOpen()) continue;
                if ("ACTIONED".equals(reportFilter) && !Constants.REPORT_STATUS_TAKEN_DOWN.equals(r.status)) continue;
                if ("DISMISSED".equals(reportFilter) && !Constants.REPORT_STATUS_DISMISSED.equals(r.status)) continue;
                if (!q.isEmpty()) {
                    String hay = (safe(r.reason) + " " + safe(r.details) + " " + safe(r.infoTitle) + " "
                            + safe(r.infoDescriptionSnapshot) + " " + safe(r.postAuthorName) + " " + safe(r.reporterName))
                            .toLowerCase(Locale.ROOT);
                    if (!hay.contains(q)) continue;
                }
                filtered.add(r);
            }
            reportAdapter.submit(filtered);
            tvListMeta.setText(filtered.size() + (filtered.size() == 1 ? " report" : " reports"));
            showEmpty(filtered.isEmpty(),
                    "No reports in this queue",
                    "User-submitted post reports and auto-flagged violent posts appear here.");
        } else if (activeTab == TAB_POSTS) {
            List<InfoItem> filtered = new ArrayList<>();
            for (InfoItem item : store.getInfos()) {
                if (item == null) continue;
                boolean isFlagged = store.hasOpenReportsForInfo(item.id)
                        || !store.getReportsForInfo(item.id).isEmpty()
                        || ContentModerationHelper.analyze(item.title, item.description).isFlagged();
                if ("FLAGGED".equals(postFilter) && !isFlagged && !item.isTakenDown()) continue;
                if ("ACTIVE".equals(postFilter) && item.isTakenDown()) continue;
                if ("TAKEN_DOWN".equals(postFilter) && !item.isTakenDown()) continue;
                if (!q.isEmpty()) {
                    String hay = (safe(item.title) + " " + safe(item.description) + " "
                            + safe(item.author) + " " + safe(item.location) + " " + safe(item.category))
                            .toLowerCase(Locale.ROOT);
                    if (!hay.contains(q)) continue;
                }
                filtered.add(item);
            }
            postAdapter.submit(filtered);
            tvListMeta.setText(filtered.size() + (filtered.size() == 1 ? " post" : " posts"));
            showEmpty(filtered.isEmpty(),
                    "No matching posts",
                    "Try switching to All Posts or clearing the search filter.");
        } else {
            List<UserProfile> filtered = new ArrayList<>();
            for (UserProfile u : store.getAllUsers()) {
                if (u == null) continue;
                if ("ACTIVE".equals(userFilter) && u.isDisabled()) continue;
                if ("DISABLED".equals(userFilter) && !u.isDisabled()) continue;
                if ("ADMIN".equals(userFilter) && !u.isAdmin()) continue;
                if (!q.isEmpty()) {
                    String hay = (safe(u.name) + " " + safe(u.location) + " " + safe(u.userKey) + " " + safe(u.role))
                            .toLowerCase(Locale.ROOT);
                    if (!hay.contains(q)) continue;
                }
                filtered.add(u);
            }
            userAdapter.submit(filtered);
            tvListMeta.setText(filtered.size() + (filtered.size() == 1 ? " user" : " users"));
            showEmpty(filtered.isEmpty(),
                    "No matching accounts",
                    "Community user profiles synced in Firestore appear here.");
        }
    }

    private void showEmpty(boolean empty, String title, String msg) {
        layoutEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        rvList.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            tvEmptyTitle.setText(title);
            tvEmptyMsg.setText(msg);
        }
    }

    // =========================================================================
    // Moderation Action Dialogs
    // =========================================================================

    private interface ReasonCallback {
        void onSubmit(String reason);
    }

    private void showReasonInputDialog(
            String title,
            String message,
            String defaultText,
            String hint,
            String positiveLabel,
            ReasonCallback cb) {
        EditText input = new EditText(this);
        input.setHint(hint);
        if (defaultText != null) {
            input.setText(defaultText);
            input.setSelection(defaultText.length());
        }
        input.setMinLines(2);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(300)});

        FrameLayout wrapper = new FrameLayout(this);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setView(wrapper)
                .setPositiveButton(positiveLabel, (d, w) -> {
                    String txt = input.getText() != null ? input.getText().toString().trim() : "";
                    cb.onSubmit(txt);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptTakedownPost(String infoId, String defaultReason, String reportId) {
        showReasonInputDialog(
                "\uD83D\uDEAB Takedown Post (Soft Hide)",
                "This post will be immediately hidden from all public feeds and replaced with a moderation notice for its author. An audit log entry will be recorded.",
                defaultReason,
                "Moderation reason...",
                "Takedown Post",
                reason -> store.adminTakedownPost(infoId, reason, reportId, (ok, msg) ->
                        Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show())
        );
    }

    private void promptRestorePost(String infoId) {
        showReasonInputDialog(
                "Restore Post",
                "Make this post visible in community feeds again?",
                "Cleared after admin review",
                "Optional audit note...",
                "Restore",
                note -> store.adminRestorePost(infoId, note, (ok, msg) ->
                        Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show())
        );
    }

    private void promptPermanentDeletePost(String infoId, String title, String reportId) {
        new AlertDialog.Builder(this)
                .setTitle("Permanently delete post?")
                .setMessage("This will permanently erase \"" + safe(title) + "\" and its media attachments from Firestore/Storage. Report snapshots will remain in the audit log.")
                .setPositiveButton("Delete Permanently", (d, w) ->
                        store.adminDeletePostPermanently(infoId, "Permanently deleted by admin.", reportId, (ok, msg) ->
                                Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptToggleDisableUser(String userKey, String userName, boolean currentlyDisabled, String defaultReason, String reportId) {
        if (currentlyDisabled) {
            new AlertDialog.Builder(this)
                    .setTitle("Reactivate account?")
                    .setMessage("Restore full posting and browsing access for " + safe(userName) + "?")
                    .setPositiveButton("Reactivate", (d, w) ->
                            store.adminSetUserDisabled(userKey, false, null, null, (ok, msg) ->
                                    Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show()))
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            showReasonInputDialog(
                    "\uD83D\uDEAB Disable User Account",
                    "Suspend " + safe(userName) + "? They will be locked out immediately and shown the moderation reason below.",
                    defaultReason != null && !defaultReason.isEmpty()
                            ? defaultReason
                            : "Violated InfoChain safety guidelines (violent or abusive content).",
                    "Suspension reason...",
                    "Disable Account",
                    reason -> store.adminSetUserDisabled(userKey, true, reason, reportId, (ok, msg) ->
                            Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show())
            );
        }
    }

    private void promptTakedownAndDisable(PostReport report) {
        String defaultReason = "Violated community safety policy (" + safe(report.reason) + ").";
        showReasonInputDialog(
                "\uD83D\uDEAB Takedown Post & Disable Account",
                "This will soft-takedown \"" + safe(report.infoTitle) + "\" AND immediately disable " + safe(report.postAuthorName) + "'s account.",
                defaultReason,
                "Moderation reason...",
                "Takedown + Disable",
                reason -> store.adminTakedownAndDisableAuthor(report.infoId, reason, report.id, (ok, msg) ->
                        Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show())
        );
    }

    private void promptDismissReport(PostReport report) {
        showReasonInputDialog(
                "Dismiss Report",
                "Mark this report as dismissed without taking down the post?",
                "No policy violation found upon review.",
                "Optional review note...",
                "Dismiss Report",
                note -> store.adminUpdateReportStatus(
                        report.id,
                        Constants.REPORT_STATUS_DISMISSED,
                        Constants.ACTION_DISMISSED,
                        note,
                        (ok, msg) -> Toast.makeText(this, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show())
        );
    }

    private void inspectReportPost(PostReport report) {
        InfoItem existing = store.findInfoById(report.infoId);
        if (existing != null) {
            Intent intent = new Intent(this, UpdateDetailActivity.class);
            intent.putExtra(UpdateDetailActivity.EXTRA_INFO_ID, existing.id);
            startActivity(intent);
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Archived Post Snapshot")
                    .setMessage("Post ID: " + safe(report.infoId)
                            + "\nStatus: Permanently Deleted"
                            + "\nAuthor: " + safe(report.postAuthorName)
                            + "\nCategory: " + safe(report.infoCategory)
                            + "\nLocation: " + safe(report.infoLocation)
                            + "\n\nTitle:\n" + safe(report.infoTitle)
                            + "\n\nDescription Snapshot:\n" + safe(report.infoDescriptionSnapshot))
                    .setPositiveButton("Close", null)
                    .show();
        }
    }

    private void showPostAuditLog(InfoItem item) {
        StringBuilder sb = new StringBuilder();
        if (item.moderationHistory == null || item.moderationHistory.isEmpty()) {
            sb.append("No moderation audit entries recorded yet.");
        } else {
            for (Map<String, Object> entry : item.moderationHistory) {
                if (entry == null) continue;
                String action = entry.get("action") != null ? String.valueOf(entry.get("action")) : "ACTION";
                String admin = entry.get("adminName") != null ? String.valueOf(entry.get("adminName")) : "Admin";
                String reason = entry.get("reason") != null ? String.valueOf(entry.get("reason")) : "";
                long ts = entry.get("timestamp") instanceof Number ? ((Number) entry.get("timestamp")).longValue() : 0L;
                sb.append("\u2022 ").append(action)
                        .append(" by ").append(admin);
                if (ts > 0) sb.append(" (").append(DateTimeUtils.formatRelativeOrDateTime(ts)).append(")");
                if (!reason.isEmpty()) sb.append("\n   Reason: ").append(reason);
                sb.append("\n\n");
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Moderation Audit Log")
                .setMessage(sb.toString().trim())
                .setPositiveButton("Close", null)
                .show();
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    // =========================================================================
    // Adapter 1: Issue & Abuse Reports Queue
    // =========================================================================

    private class ReportAdapter extends RecyclerView.Adapter<ReportAdapter.VH> {
        private final List<PostReport> data = new ArrayList<>();

        void submit(List<PostReport> list) {
            data.clear();
            if (list != null) data.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_admin_report, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            PostReport r = data.get(position);
            InfoItem livePost = store.findInfoById(r.infoId);
            UserProfile authorProfile = store.findUserByKey(r.postAuthorKey);
            boolean authorDisabled = authorProfile != null && authorProfile.isDisabled();
            boolean postTakenDown = livePost != null && livePost.isTakenDown();
            boolean postDeleted = livePost == null;

            h.card.setStrokeColor(ContextCompat.getColor(AdminDashboardActivity.this,
                    r.isOpen() && Constants.SEVERITY_HIGH.equals(r.severity) ? R.color.coral_border : R.color.line));

            if (Constants.SEVERITY_HIGH.equals(r.severity)) {
                h.tvSeverity.setText("HIGH RISK");
                h.tvSeverity.setBackgroundResource(R.drawable.bg_badge_urgent);
                h.tvSeverity.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.coral_text));
            } else if (Constants.SEVERITY_MEDIUM.equals(r.severity)) {
                h.tvSeverity.setText("MEDIUM");
                h.tvSeverity.setBackgroundResource(R.drawable.bg_badge_upcoming);
                h.tvSeverity.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.amber));
            } else {
                h.tvSeverity.setText("LOW");
                h.tvSeverity.setBackgroundResource(R.drawable.bg_badge_neutral);
                h.tvSeverity.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.ink_body));
            }

            h.tvAutoPill.setVisibility(r.autoFlagged ? View.VISIBLE : View.GONE);
            h.tvStatus.setText(Constants.reportStatusLabel(r.status));
            if (Constants.REPORT_STATUS_TAKEN_DOWN.equals(r.status)) {
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_verified);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.green));
            } else if (Constants.REPORT_STATUS_DISMISSED.equals(r.status)) {
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_neutral);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.muted));
            } else {
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_urgent);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.coral_text));
            }

            h.tvReason.setText("\uD83D\uDEA9 " + safe(r.reason));
            h.tvMeta.setText("Reported by " + safe(r.reporterName) + " \u00B7 " + DateTimeUtils.formatRelativeOrDateTime(r.createdAt));

            if (r.details != null && !r.details.trim().isEmpty()) {
                h.tvDetails.setVisibility(View.VISIBLE);
                h.tvDetails.setText("\u201C" + r.details.trim() + "\u201D");
            } else {
                h.tvDetails.setVisibility(View.GONE);
            }

            String postStateSuffix = postDeleted ? " [Deleted]" : (postTakenDown ? " [Taken Down]" : "");
            h.tvPostTitle.setText(safe(r.infoTitle) + postStateSuffix);
            String authorSuffix = authorDisabled ? " (Account Disabled)" : "";
            h.tvPostAuthor.setText("Author: " + safe(r.postAuthorName) + authorSuffix
                    + (r.infoLocation != null && !r.infoLocation.isEmpty() ? " \u00B7 " + r.infoLocation : ""));
            h.tvPostDesc.setText(safe(r.infoDescriptionSnapshot));

            if (r.reviewedBy != null && !r.reviewedBy.isEmpty()) {
                h.tvResolution.setVisibility(View.VISIBLE);
                String note = (r.resolutionNote != null && !r.resolutionNote.isEmpty()) ? " \u2014 " + r.resolutionNote : "";
                h.tvResolution.setText("Reviewed by " + r.reviewedBy + " (" + safe(r.actionTaken) + ")" + note);
            } else {
                h.tvResolution.setVisibility(View.GONE);
            }

            h.btnInspect.setOnClickListener(v -> inspectReportPost(r));

            h.btnTakedown.setVisibility(!postDeleted && !postTakenDown ? View.VISIBLE : View.GONE);
            h.btnTakedown.setOnClickListener(v ->
                    promptTakedownPost(r.infoId, "Taken down due to report: " + safe(r.reason), r.id));

            boolean canDisableAuthor = r.postAuthorKey != null && !r.postAuthorKey.isEmpty()
                    && !r.postAuthorKey.equals(store.getCurrentUserKey())
                    && (authorProfile == null || !authorProfile.isAdmin());

            h.btnTakedownDisable.setVisibility(!postDeleted && !postTakenDown && canDisableAuthor && !authorDisabled
                    ? View.VISIBLE : View.GONE);
            h.btnTakedownDisable.setOnClickListener(v -> promptTakedownAndDisable(r));

            h.btnDisableAuthor.setVisibility(canDisableAuthor ? View.VISIBLE : View.GONE);
            h.btnDisableAuthor.setText(authorDisabled ? "Reactivate Author" : "Disable Account");
            h.btnDisableAuthor.setOnClickListener(v ->
                    promptToggleDisableUser(r.postAuthorKey, r.postAuthorName, authorDisabled,
                            "Account suspended due to report: " + safe(r.reason), r.id));

            h.btnDeletePost.setVisibility(!postDeleted ? View.VISIBLE : View.GONE);
            h.btnDeletePost.setOnClickListener(v -> promptPermanentDeletePost(r.infoId, r.infoTitle, r.id));

            h.btnDismiss.setVisibility(r.isOpen() ? View.VISIBLE : View.GONE);
            h.btnDismiss.setOnClickListener(v -> promptDismissReport(r));
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        class VH extends RecyclerView.ViewHolder {
            MaterialCardView card;
            TextView tvSeverity, tvAutoPill, tvStatus, tvReason, tvMeta, tvDetails;
            TextView tvPostTitle, tvPostAuthor, tvPostDesc, tvResolution;
            TextView btnInspect, btnTakedown, btnTakedownDisable, btnDisableAuthor, btnDeletePost, btnDismiss;

            VH(@NonNull View v) {
                super(v);
                card = v.findViewById(R.id.cardAdminReport);
                tvSeverity = v.findViewById(R.id.tvReportSeverity);
                tvAutoPill = v.findViewById(R.id.tvReportAutoPill);
                tvStatus = v.findViewById(R.id.tvReportStatus);
                tvReason = v.findViewById(R.id.tvReportReason);
                tvMeta = v.findViewById(R.id.tvReportMeta);
                tvDetails = v.findViewById(R.id.tvReportDetails);
                tvPostTitle = v.findViewById(R.id.tvReportPostTitle);
                tvPostAuthor = v.findViewById(R.id.tvReportPostAuthor);
                tvPostDesc = v.findViewById(R.id.tvReportPostDesc);
                tvResolution = v.findViewById(R.id.tvReportResolution);
                btnInspect = v.findViewById(R.id.btnReportInspect);
                btnTakedown = v.findViewById(R.id.btnReportTakedown);
                btnTakedownDisable = v.findViewById(R.id.btnReportTakedownDisable);
                btnDisableAuthor = v.findViewById(R.id.btnReportDisableAuthor);
                btnDeletePost = v.findViewById(R.id.btnReportDeletePost);
                btnDismiss = v.findViewById(R.id.btnReportDismiss);
            }
        }
    }

    // =========================================================================
    // Adapter 2: Community Posts Moderation
    // =========================================================================

    private class PostAdapter extends RecyclerView.Adapter<PostAdapter.VH> {
        private final List<InfoItem> data = new ArrayList<>();

        void submit(List<InfoItem> list) {
            data.clear();
            if (list != null) data.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_admin_post, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            InfoItem item = data.get(position);
            boolean takenDown = item.isTakenDown();
            List<PostReport> reports = store.getReportsForInfo(item.id);
            ContentModerationHelper.AnalysisResult analysis = ContentModerationHelper.analyze(item.title, item.description);
            UserProfile authorProfile = store.findUserByKey(item.authorKey);
            boolean authorDisabled = authorProfile != null && authorProfile.isDisabled();

            h.card.setStrokeColor(ContextCompat.getColor(AdminDashboardActivity.this,
                    (takenDown || analysis.isHighRisk()) ? R.color.coral_border : R.color.line));

            if (takenDown) {
                h.tvStatus.setText("\uD83D\uDEAB Taken Down");
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_urgent);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.coral_text));
            } else {
                h.tvStatus.setText("Active");
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_verified);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.green));
            }

            if (analysis.isFlagged()) {
                h.tvRisk.setVisibility(View.VISIBLE);
                h.tvRisk.setText(analysis.isHighRisk() ? "\u26A0 High Violence Risk" : "\u26A0 Potential Abuse");
            } else {
                h.tvRisk.setVisibility(View.GONE);
            }

            if (!reports.isEmpty()) {
                h.tvReportsPill.setVisibility(View.VISIBLE);
                h.tvReportsPill.setText("\uD83D\uDEA9 " + reports.size() + (reports.size() == 1 ? " Report" : " Reports"));
            } else {
                h.tvReportsPill.setVisibility(View.GONE);
            }

            h.tvTitle.setText(safe(item.title));
            String authorTag = safe(item.author) + (authorDisabled ? " [Disabled]" : "");
            h.tvMeta.setText(authorTag + " \u00B7 " + safe(item.category) + " \u00B7 " + safe(item.location)
                    + " \u00B7 " + DateTimeUtils.formatRelativeOrDateTime(item.created));
            h.tvDesc.setText(safe(item.description));

            if (takenDown) {
                h.tvTakedownInfo.setVisibility(View.VISIBLE);
                String by = item.takenDownBy != null ? " by " + item.takenDownBy : "";
                h.tvTakedownInfo.setText("Taken down" + by + ": " + safe(item.takedownReason));
            } else if (analysis.isFlagged()) {
                h.tvTakedownInfo.setVisibility(View.VISIBLE);
                h.tvTakedownInfo.setText("Safety Filter: " + analysis.summary);
            } else {
                h.tvTakedownInfo.setVisibility(View.GONE);
            }

            h.btnInspect.setOnClickListener(v -> {
                Intent intent = new Intent(AdminDashboardActivity.this, UpdateDetailActivity.class);
                intent.putExtra(UpdateDetailActivity.EXTRA_INFO_ID, item.id);
                startActivity(intent);
            });

            if (takenDown) {
                h.btnTakedownToggle.setText("Restore Post");
                h.btnTakedownToggle.setBackgroundResource(R.drawable.bg_btn_edit);
                h.btnTakedownToggle.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.blue_2));
                h.btnTakedownToggle.setOnClickListener(v -> promptRestorePost(item.id));
            } else {
                h.btnTakedownToggle.setText("\uD83D\uDEAB Takedown");
                h.btnTakedownToggle.setBackgroundResource(R.drawable.bg_btn_delete);
                h.btnTakedownToggle.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.coral_text));
                String defaultReason = analysis.isFlagged()
                        ? "Violent/harmful content detected (" + analysis.summary + ")."
                        : "Violates InfoChain community safety guidelines.";
                h.btnTakedownToggle.setOnClickListener(v -> promptTakedownPost(item.id, defaultReason, null));
            }

            h.btnDelete.setOnClickListener(v -> promptPermanentDeletePost(item.id, item.title, null));

            boolean canDisable = item.authorKey != null && !item.authorKey.isEmpty()
                    && !item.authorKey.equals(store.getCurrentUserKey())
                    && (authorProfile == null || !authorProfile.isAdmin());
            h.btnDisableAuthor.setVisibility(canDisable ? View.VISIBLE : View.GONE);
            h.btnDisableAuthor.setText(authorDisabled ? "Reactivate Author" : "Disable Author");
            h.btnDisableAuthor.setOnClickListener(v ->
                    promptToggleDisableUser(item.authorKey, item.author, authorDisabled,
                            "Account suspended for posting violent/harmful content: " + safe(item.title), null));

            boolean hasAudit = item.moderationHistory != null && !item.moderationHistory.isEmpty();
            h.btnAuditLog.setVisibility(hasAudit ? View.VISIBLE : View.GONE);
            h.btnAuditLog.setOnClickListener(v -> showPostAuditLog(item));
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        class VH extends RecyclerView.ViewHolder {
            MaterialCardView card;
            TextView tvStatus, tvRisk, tvReportsPill, tvTitle, tvMeta, tvDesc, tvTakedownInfo;
            TextView btnInspect, btnTakedownToggle, btnDelete, btnDisableAuthor, btnAuditLog;

            VH(@NonNull View v) {
                super(v);
                card = v.findViewById(R.id.cardAdminPost);
                tvStatus = v.findViewById(R.id.tvAdminPostStatus);
                tvRisk = v.findViewById(R.id.tvAdminPostRisk);
                tvReportsPill = v.findViewById(R.id.tvAdminPostReportsPill);
                tvTitle = v.findViewById(R.id.tvAdminPostTitle);
                tvMeta = v.findViewById(R.id.tvAdminPostMeta);
                tvDesc = v.findViewById(R.id.tvAdminPostDesc);
                tvTakedownInfo = v.findViewById(R.id.tvAdminPostTakedownInfo);
                btnInspect = v.findViewById(R.id.btnAdminPostInspect);
                btnTakedownToggle = v.findViewById(R.id.btnAdminPostTakedownToggle);
                btnDelete = v.findViewById(R.id.btnAdminPostDelete);
                btnDisableAuthor = v.findViewById(R.id.btnAdminPostDisableAuthor);
                btnAuditLog = v.findViewById(R.id.btnAdminPostAuditLog);
            }
        }
    }

    // =========================================================================
    // Adapter 3: Community Users Moderation
    // =========================================================================

    private class UserAdapter extends RecyclerView.Adapter<UserAdapter.VH> {
        private final List<UserProfile> data = new ArrayList<>();

        void submit(List<UserProfile> list) {
            data.clear();
            if (list != null) data.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_admin_user, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            UserProfile u = data.get(position);
            String name = u.name != null && !u.name.isEmpty() ? u.name : "Community Member";
            h.tvInitial.setText(name.substring(0, 1).toUpperCase(Locale.getDefault()));
            h.tvName.setText(name);
            h.tvRole.setVisibility(u.isAdmin() ? View.VISIBLE : View.GONE);
            h.tvMeta.setText((u.location != null && !u.location.isEmpty() ? u.location : "No area")
                    + " \u00B7 " + safe(u.userKey));

            boolean isDisabled = u.isDisabled();
            h.card.setStrokeColor(ContextCompat.getColor(AdminDashboardActivity.this,
                    isDisabled ? R.color.coral_border : R.color.line));

            if (isDisabled) {
                h.tvStatus.setText("Disabled");
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_urgent);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.coral_text));
            } else {
                h.tvStatus.setText("Active");
                h.tvStatus.setBackgroundResource(R.drawable.bg_badge_verified);
                h.tvStatus.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.green));
            }

            int totalPosts = 0;
            int takenDownPosts = 0;
            for (InfoItem item : store.getInfos()) {
                if (item != null && u.userKey != null && u.userKey.equals(item.authorKey)) {
                    totalPosts++;
                    if (item.isTakenDown()) takenDownPosts++;
                }
            }
            int reportsAgainst = 0;
            for (PostReport r : store.getPostReports()) {
                if (r != null && u.userKey != null && u.userKey.equals(r.postAuthorKey)) {
                    reportsAgainst++;
                }
            }
            h.tvStats.setText("Posts: " + totalPosts + " \u00B7 Taken down: " + takenDownPosts
                    + " \u00B7 Reports received: " + reportsAgainst);

            if (isDisabled && u.disabledReason != null && !u.disabledReason.trim().isEmpty()) {
                h.tvReason.setVisibility(View.VISIBLE);
                String by = u.disabledBy != null ? " (by " + u.disabledBy + ")" : "";
                h.tvReason.setText("Disabled reason" + by + ": " + u.disabledReason.trim());
            } else {
                h.tvReason.setVisibility(View.GONE);
            }

            boolean isSelf = u.userKey != null && u.userKey.equals(store.getCurrentUserKey());
            if (u.isAdmin() || isSelf) {
                h.btnToggleDisable.setVisibility(View.GONE);
            } else {
                h.btnToggleDisable.setVisibility(View.VISIBLE);
                if (isDisabled) {
                    h.btnToggleDisable.setText("Reactivate Account");
                    h.btnToggleDisable.setBackgroundResource(R.drawable.bg_btn_edit);
                    h.btnToggleDisable.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.blue_2));
                } else {
                    h.btnToggleDisable.setText("\uD83D\uDEAB Disable Account");
                    h.btnToggleDisable.setBackgroundResource(R.drawable.bg_btn_delete);
                    h.btnToggleDisable.setTextColor(ContextCompat.getColor(AdminDashboardActivity.this, R.color.coral_text));
                }
                h.btnToggleDisable.setOnClickListener(v ->
                        promptToggleDisableUser(u.userKey, name, isDisabled, null, null));
            }
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        class VH extends RecyclerView.ViewHolder {
            MaterialCardView card;
            TextView tvInitial, tvName, tvRole, tvMeta, tvStatus, tvStats, tvReason, btnToggleDisable;

            VH(@NonNull View v) {
                super(v);
                card = v.findViewById(R.id.cardAdminUser);
                tvInitial = v.findViewById(R.id.tvAdminUserInitial);
                tvName = v.findViewById(R.id.tvAdminUserName);
                tvRole = v.findViewById(R.id.tvAdminUserRole);
                tvMeta = v.findViewById(R.id.tvAdminUserMeta);
                tvStatus = v.findViewById(R.id.tvAdminUserStatus);
                tvStats = v.findViewById(R.id.tvAdminUserStats);
                tvReason = v.findViewById(R.id.tvAdminUserDisableReason);
                btnToggleDisable = v.findViewById(R.id.btnAdminUserToggleDisable);
            }
        }
    }
}
