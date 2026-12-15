package com.infochain.sss.ui.main;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.infochain.sss.R;
import com.infochain.sss.data.engine.ContributionEngine;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.StorageRepository;
import com.infochain.sss.ui.admin.AdminDashboardActivity;
import com.infochain.sss.ui.auth.AuthActivity;
import com.infochain.sss.ui.common.InfoAdapter;
import com.infochain.sss.ui.post.AddUpdateActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.UiUtils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ProfileFragment extends Fragment implements AppStore.StateListener {

    private final AppStore store = AppStore.getInstance();
    private final InfoAdapter myAdapter = new InfoAdapter();
    private final Map<String, Chip> catChips = new LinkedHashMap<>();

    private ImageView ivAvatar;
    private TextView tvInitial, tvName, tvEmail, tvBadgePill, tvLocationPill;
    private TextView tvPoints, tvRank, tvBadgesCount, tvNext, tvPct, tvMyUpdatesTitle, tvAdminModerationSummary;
    private ProgressBar pbProgress;
    private LinearLayout layoutAchStrip, layoutEmpty, cardAdminModeration;
    private TextInputEditText etName, etLocation;
    private Spinner spTime;
    private ChipGroup chipGroupCats;
    private boolean prefsPopulated = false;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadSelectedAvatar(uri);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        ivAvatar = v.findViewById(R.id.ivProfileAvatar);
        tvInitial = v.findViewById(R.id.tvProfileAvatarInitial);
        tvName = v.findViewById(R.id.tvProfileName);
        tvEmail = v.findViewById(R.id.tvProfileEmail);
        tvBadgePill = v.findViewById(R.id.tvProfileBadgePill);
        tvLocationPill = v.findViewById(R.id.tvProfileLocationPill);
        tvPoints = v.findViewById(R.id.tvProfilePoints);
        tvRank = v.findViewById(R.id.tvProfileRank);
        tvBadgesCount = v.findViewById(R.id.tvProfileBadgesCount);
        tvNext = v.findViewById(R.id.tvProfileNext);
        tvPct = v.findViewById(R.id.tvProfilePct);
        pbProgress = v.findViewById(R.id.pbProfileProgress);
        layoutAchStrip = v.findViewById(R.id.layoutProfileAchStrip);
        layoutEmpty = v.findViewById(R.id.layoutProfileEmpty);
        cardAdminModeration = v.findViewById(R.id.cardAdminModeration);
        tvAdminModerationSummary = v.findViewById(R.id.tvAdminModerationSummary);
        tvMyUpdatesTitle = v.findViewById(R.id.tvMyUpdatesTitle);
        etName = v.findViewById(R.id.etPrefName);
        etLocation = v.findViewById(R.id.etPrefLocation);
        spTime = v.findViewById(R.id.spTimePreference);
        chipGroupCats = v.findViewById(R.id.chipGroupProfileCats);

        RecyclerView rv = v.findViewById(R.id.rvMyUpdates);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(myAdapter);

        ArrayAdapter<String> timeAdapter = new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_dropdown_item, Constants.TIME_PREFERENCES);
        spTime.setAdapter(timeAdapter);

        chipGroupCats.removeAllViews();
        catChips.clear();
        for (String cat : Constants.POST_CATEGORIES) {
            Chip chip = new Chip(requireContext());
            chip.setText(Constants.iconForCategory(cat) + " " + cat);
            UiUtils.styleFilterChip(chip, requireContext(), false);
            catChips.put(cat, chip);
            chipGroupCats.addView(chip);
        }

        v.findViewById(R.id.btnChangeAvatar).setOnClickListener(btn -> pickImageLauncher.launch("image/*"));
        v.findViewById(R.id.btnSavePrefs).setOnClickListener(btn -> savePrefs());
        v.findViewById(R.id.btnProfilePostFirst).setOnClickListener(btn ->
                startActivity(new Intent(requireContext(), AddUpdateActivity.class)));

        View.OnClickListener openDash = btn -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToRankingDashboard();
            }
        };
        v.findViewById(R.id.btnOpenDashboard).setOnClickListener(openDash);
        v.findViewById(R.id.btnSeeAllAch).setOnClickListener(openDash);
        v.findViewById(R.id.btnOpenAdminDashboard).setOnClickListener(btn ->
                startActivity(new Intent(requireContext(), AdminDashboardActivity.class)));

        v.findViewById(R.id.btnSignOut).setOnClickListener(btn -> new AlertDialog.Builder(requireContext())
                .setTitle("Sign out?")
                .setMessage("You will need to sign in again to post or interact with local updates.")
                .setPositiveButton("Sign out", (d, w) -> {
                    store.signOut(requireContext());
                    Intent i = new Intent(requireContext(), AuthActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                    requireActivity().finish();
                })
                .setNegativeButton("Cancel", null)
                .show());

        refresh();
    }

    private void savePrefs() {
        String name = etName.getText() != null ? etName.getText().toString().trim() : "";
        String loc = etLocation.getText() != null ? etLocation.getText().toString().trim() : "";
        if (name.isEmpty()) {
            etName.setError("Display name cannot be empty.");
            return;
        }
        String timePref = spTime.getSelectedItem() != null ? spTime.getSelectedItem().toString() : "Any time";
        List<String> selected = new ArrayList<>();
        for (Map.Entry<String, Chip> e : catChips.entrySet()) {
            if (e.getValue().isChecked()) selected.add(e.getKey());
        }
        prefsPopulated = false;
        store.saveProfilePreferences(name, loc, timePref, selected, (ok, msg) -> {
            if (isAdded()) {
                refresh();
                Toast.makeText(requireContext(), msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
            }
        });
    }

    private void uploadSelectedAvatar(Uri uri) {
        try {
            InputStream is = requireContext().getContentResolver().openInputStream(uri);
            Bitmap src = BitmapFactory.decodeStream(is);
            if (is != null) is.close();
            if (src == null) return;

            int minDim = Math.min(src.getWidth(), src.getHeight());
            int x = (src.getWidth() - minDim) / 2;
            int y = (src.getHeight() - minDim) / 2;
            Bitmap cropped = Bitmap.createBitmap(src, x, y, minDim, minDim);
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, 150, 150, true);

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos);
            byte[] bytes = baos.toByteArray();

            Toast.makeText(requireContext(), "Uploading avatar...", Toast.LENGTH_SHORT).show();
            String uid = store.getCurrentProfile().uid != null
                    ? store.getCurrentProfile().uid
                    : store.getCurrentUserKey();

            store.getStorageRepo().uploadAvatarBytes(uid, bytes, new StorageRepository.UploadCallback() {
                @Override
                public void onProgress(int percent) {
                    if (isAdded() && tvNext != null) {
                        tvNext.setText("Uploading avatar... " + percent + "%");
                    }
                }

                @Override
                public void onSuccess(String downloadUrl) {
                    store.updateAvatarUrl(downloadUrl, (ok, msg) -> {
                        if (isAdded()) {
                            refresh();
                            Toast.makeText(requireContext(), msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
                        }
                    });
                }

                @Override
                public void onError(String message) {
                    if (isAdded()) {
                        refresh();
                        Toast.makeText(requireContext(), "Upload failed: " + message, Toast.LENGTH_LONG).show();
                    }
                }
            });
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Failed to process image.", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        store.addListener(this);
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
        UserProfile p = store.getCurrentProfile();
        ContributionEngine.UserStats stats = store.getCurrentUserStats();
        ContributionEngine.TitleInfo ti = stats.titleInfo;

        tvName.setText(p.name != null && !p.name.isEmpty() ? p.name : "Guest User");
        tvEmail.setText(p.email != null && !p.email.isEmpty() ? p.email : "Information receiver & provider");
        tvBadgePill.setText(ti.current.badge + " " + ti.current.title);
        UiUtils.applyPillColors(tvBadgePill, ti.current.bgHex, ti.current.colorHex);
        tvLocationPill.setText("\uD83D\uDEE1 Trust " + stats.trustScore + " \u00B7 " + (p.location != null && !p.location.isEmpty() ? p.location : "All areas"));

        UiUtils.bindAvatar(requireContext(), p.name, p.avatarUrl, ivAvatar, tvInitial);

        int unlockedCount = 0;
        for (ContributionEngine.AchievementProgress ap : stats.achievements) {
            if (ap.unlocked) unlockedCount++;
        }
        tvPoints.setText(String.valueOf(stats.totalScore));
        tvRank.setText("#" + stats.globalRank);
        tvBadgesCount.setText(unlockedCount + "/" + stats.achievements.size());

        tvNext.setText(ti.next != null
                ? "Next: " + ti.next.badge + " " + ti.next.title + " (" + ti.pointsToNext + " pts left)"
                : "\uD83D\uDC51 Maximum Level Reached");
        tvPct.setText(ti.progressPct + "%");
        pbProgress.setProgress(ti.progressPct);

        if (cardAdminModeration != null) {
            boolean isAdmin = store.isCurrentUserAdmin();
            cardAdminModeration.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            if (isAdmin && tvAdminModerationSummary != null) {
                int openRep = store.getOpenPostReportsCount();
                int tdCount = store.getTakenDownInfosCount();
                int disUsers = store.getDisabledUsersCount();
                tvAdminModerationSummary.setText(openRep + " open report" + (openRep == 1 ? "" : "s")
                        + " \u00B7 " + tdCount + " taken down \u00B7 "
                        + disUsers + " disabled account" + (disUsers == 1 ? "" : "s"));
            }
        }

        // Achievement showcase strip
        layoutAchStrip.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        for (ContributionEngine.AchievementProgress ap : stats.achievements) {
            LinearLayout badgeCard = new LinearLayout(requireContext());
            badgeCard.setOrientation(LinearLayout.VERTICAL);
            badgeCard.setGravity(Gravity.CENTER);
            badgeCard.setBackgroundResource(ap.unlocked ? R.drawable.bg_ach_unlocked : R.drawable.bg_ach_locked);
            int pH = (int) (12 * density);
            int pV = (int) (10 * density);
            badgeCard.setPadding(pH, pV, pH, pV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (116 * density), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (8 * density);
            badgeCard.setLayoutParams(lp);
            badgeCard.setAlpha(ap.unlocked ? 1f : 0.65f);

            TextView ico = new TextView(requireContext());
            ico.setText(ap.config.icon);
            ico.setTextSize(22f);

            TextView title = new TextView(requireContext());
            title.setText(ap.config.name);
            title.setTextSize(11.5f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setTextColor(ContextCompat.getColor(requireContext(), ap.unlocked ? R.color.blue_2 : R.color.ink_body));
            title.setGravity(Gravity.CENTER);
            title.setMinLines(2);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setPadding(0, (int) (4 * density), 0, (int) (2 * density));

            TextView state = new TextView(requireContext());
            state.setText(ap.unlocked ? "\u2713 Unlocked" : ap.pct + "%");
            state.setTextSize(10f);
            state.setTypeface(null, android.graphics.Typeface.BOLD);
            state.setTextColor(ContextCompat.getColor(requireContext(), ap.unlocked ? R.color.green : R.color.muted));

            badgeCard.addView(ico);
            badgeCard.addView(title);
            badgeCard.addView(state);
            badgeCard.setOnClickListener(v -> Toast.makeText(requireContext(),
                    ap.config.icon + " " + ap.config.name + ": " + (ap.unlocked ? "Unlocked!" : ap.reqText),
                    Toast.LENGTH_SHORT).show());
            layoutAchStrip.addView(badgeCard);
        }

        if (!prefsPopulated) {
            prefsPopulated = true;
            etName.setText(p.name);
            etLocation.setText(p.location);
            for (int i = 0; i < Constants.TIME_PREFERENCES.length; i++) {
                if (Constants.TIME_PREFERENCES[i].equals(p.timePreference)) {
                    spTime.setSelection(i);
                    break;
                }
            }
            for (Map.Entry<String, Chip> e : catChips.entrySet()) {
                e.getValue().setChecked(p.categories != null && p.categories.contains(e.getKey()));
            }
        }

        List<InfoItem> mine = new ArrayList<>();
        for (InfoItem i : store.getInfos()) {
            if (store.isOwnContribution(i.authorUid, i.authorKey, i.author)) mine.add(i);
        }
        tvMyUpdatesTitle.setText("YOUR UPDATES (" + mine.size() + ")");
        myAdapter.submitList(mine);
        layoutEmpty.setVisibility(mine.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
