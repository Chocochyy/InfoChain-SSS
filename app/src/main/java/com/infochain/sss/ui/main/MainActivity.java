package com.infochain.sss.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.infochain.sss.R;
import com.infochain.sss.data.model.AchievementConfig;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.StorageRepository;
import com.infochain.sss.ui.admin.AdminDashboardActivity;
import com.infochain.sss.ui.auth.AccountDisabledActivity;
import com.infochain.sss.ui.auth.AuthActivity;
import com.infochain.sss.ui.auth.EmailVerificationActivity;
import com.infochain.sss.ui.post.AddUpdateActivity;

public class MainActivity extends AppCompatActivity
        implements AppStore.StateListener, AppStore.AchievementUnlockListener {

    private ViewPager2 viewPager;
    private BottomNavigationView bottomNav;
    private TextView tvConnBanner, tvTopAvatarInitial, tvLivePill, tvTopAdminBadge;
    private View viewLiveDot, btnTopAdmin;
    private LinearLayout layoutLivePill, achievementBanner;
    private ImageView ivTopAvatar;
    private TextView tvAchIcon, tvAchTitle, tvAchMsg, tvAchReward;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AppStore store;

    private final int[] navIds = {
            R.id.nav_home,
            R.id.nav_explore,
            R.id.nav_ranking,
            R.id.nav_updates,
            R.id.nav_profile
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = AppStore.getInstance();

        if (!store.isLoggedIn()) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        if (!store.isVerifiedSession()) {
            startActivity(new Intent(this, EmailVerificationActivity.class));
            finish();
            return;
        }
        if (store.isCurrentUserDisabled()) {
            startActivity(new Intent(this, AccountDisabledActivity.class));
            finish();
            return;
        }

        setContentView(R.layout.activity_main);

        viewPager = findViewById(R.id.viewPager);
        bottomNav = findViewById(R.id.bottomNav);
        tvConnBanner = findViewById(R.id.tvConnBanner);
        tvTopAvatarInitial = findViewById(R.id.tvTopAvatarInitial);
        ivTopAvatar = findViewById(R.id.ivTopAvatar);
        layoutLivePill = findViewById(R.id.layoutLivePill);
        viewLiveDot = findViewById(R.id.viewLiveDot);
        tvLivePill = findViewById(R.id.tvLivePill);
        btnTopAdmin = findViewById(R.id.btnTopAdmin);
        tvTopAdminBadge = findViewById(R.id.tvTopAdminBadge);
        achievementBanner = findViewById(R.id.achievementBanner);
        tvAchIcon = findViewById(R.id.tvAchIcon);
        tvAchTitle = findViewById(R.id.tvAchTitle);
        tvAchMsg = findViewById(R.id.tvAchMsg);
        tvAchReward = findViewById(R.id.tvAchReward);

        FloatingActionButton fab = findViewById(R.id.fabPost);
        fab.setOnClickListener(v -> startActivity(new Intent(this, AddUpdateActivity.class)));

        findViewById(R.id.btnTopAvatar).setOnClickListener(v -> navigateToTab(4));
        findViewById(R.id.tvBrandMark).setOnClickListener(v -> navigateToTab(0));
        findViewById(R.id.btnTopSearch).setOnClickListener(v -> navigateToExploreAndSearch());
        btnTopAdmin.setOnClickListener(v -> startActivity(new Intent(this, AdminDashboardActivity.class)));
        achievementBanner.setOnClickListener(v -> achievementBanner.setVisibility(View.GONE));

        viewPager.setOffscreenPageLimit(4);
        viewPager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                switch (position) {
                    case 0: return new HomeFragment();
                    case 1: return new ExploreFragment();
                    case 2: return new RankingFragment();
                    case 3: return new UpdatesFragment();
                    default: return new ProfileFragment();
                }
            }

            @Override
            public int getItemCount() {
                return 5;
            }
        });

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                if (position >= 0 && position < navIds.length) {
                    bottomNav.setSelectedItemId(navIds[position]);
                }
            }
        });

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            for (int i = 0; i < navIds.length; i++) {
                if (navIds[i] == id) {
                    if (viewPager.getCurrentItem() != i) {
                        viewPager.setCurrentItem(i, true);
                    }
                    return true;
                }
            }
            return false;
        });

        updateChrome();
    }

    public void navigateToTab(int index) {
        if (index >= 0 && index < navIds.length) {
            viewPager.setCurrentItem(index, true);
        }
    }

    public void navigateToExploreAndSearch() {
        navigateToTab(1);
        viewPager.postDelayed(() -> {
            Fragment f = getSupportFragmentManager().findFragmentByTag("f1");
            if (f instanceof ExploreFragment) {
                ((ExploreFragment) f).focusSearch();
            }
        }, 180);
    }

    public void navigateToRankingDashboard() {
        store.setPendingRankingTab(1);
        navigateToTab(2);
        viewPager.postDelayed(() -> {
            Fragment f = getSupportFragmentManager().findFragmentByTag("f2");
            if (f instanceof RankingFragment) {
                ((RankingFragment) f).selectDashboardTab();
            }
        }, 120);
    }

    @Override
    protected void onStart() {
        super.onStart();
        store.addListener(this);
        store.addAchievementListener(this);
        updateChrome();
    }

    @Override
    protected void onStop() {
        super.onStop();
        store.removeListener(this);
        store.removeAchievementListener(this);
    }

    @Override
    public void onStateChanged() {
        if (!store.isLoggedIn()) {
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        if (!store.isVerifiedSession()) {
            Intent intent = new Intent(this, EmailVerificationActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        if (store.isCurrentUserDisabled()) {
            Intent intent = new Intent(this, AccountDisabledActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        updateChrome();
    }

    private void updateChrome() {
        AppStore.ConnStatus status = store.getConnStatus();
        boolean err = store.isConnError();
        tvConnBanner.setVisibility(err ? View.VISIBLE : View.GONE);
        if (err) {
            String detail = store.getConnErrorMessage();
            tvConnBanner.setText(detail != null && !detail.isEmpty()
                    ? detail
                    : "Cannot reach Cloud Firestore. Check your connection.");
            layoutLivePill.setBackgroundResource(R.drawable.bg_offline_pill_dark);
            viewLiveDot.setVisibility(View.GONE);
            if (status == AppStore.ConnStatus.PERMISSION_DENIED) {
                tvLivePill.setText("Access Denied");
                tvLivePill.setTextColor(ContextCompat.getColor(this, R.color.coral_border));
            } else if (status == AppStore.ConnStatus.UNAUTHENTICATED) {
                tvLivePill.setText("Sign In");
                tvLivePill.setTextColor(ContextCompat.getColor(this, R.color.amber_bg));
            } else if (status == AppStore.ConnStatus.OFFLINE_NETWORK) {
                tvLivePill.setText("Offline");
                tvLivePill.setTextColor(ContextCompat.getColor(this, R.color.amber_bg));
            } else {
                tvLivePill.setText("Sync Error");
                tvLivePill.setTextColor(ContextCompat.getColor(this, R.color.amber_bg));
            }
        } else if (status == AppStore.ConnStatus.CONNECTING) {
            layoutLivePill.setBackgroundResource(R.drawable.bg_live_pill_dark);
            viewLiveDot.setVisibility(View.VISIBLE);
            tvLivePill.setText("Syncing");
            tvLivePill.setTextColor(ContextCompat.getColor(this, R.color.blue_border));
        } else {
            layoutLivePill.setBackgroundResource(R.drawable.bg_live_pill_dark);
            viewLiveDot.setVisibility(View.VISIBLE);
            tvLivePill.setText("Live");
            tvLivePill.setTextColor(ContextCompat.getColor(this, R.color.live_pill_text));
        }

        UserProfile p = store.getCurrentProfile();
        String initial = (p.name != null && !p.name.isEmpty())
                ? p.name.substring(0, 1).toUpperCase(java.util.Locale.getDefault())
                : "G";
        tvTopAvatarInitial.setText(initial);

        if (p.avatarUrl != null && !p.avatarUrl.isEmpty()) {
            ivTopAvatar.setVisibility(View.VISIBLE);
            tvTopAvatarInitial.setVisibility(View.GONE);
            Glide.with(this).load(StorageRepository.resolveDisplayUrl(p.avatarUrl)).circleCrop().into(ivTopAvatar);
        } else {
            ivTopAvatar.setVisibility(View.GONE);
            tvTopAvatarInitial.setVisibility(View.VISIBLE);
        }

        if (btnTopAdmin != null) {
            boolean isAdmin = store.isCurrentUserAdmin();
            btnTopAdmin.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            if (isAdmin && tvTopAdminBadge != null) {
                int openReports = store.getOpenPostReportsCount();
                if (openReports > 0) {
                    tvTopAdminBadge.setVisibility(View.VISIBLE);
                    tvTopAdminBadge.setText(openReports > 99 ? "99+" : String.valueOf(openReports));
                } else {
                    tvTopAdminBadge.setVisibility(View.GONE);
                }
            }
        }

        int unread = store.getUnreadUpdatesCount();
        BadgeDrawable badge = bottomNav.getOrCreateBadge(R.id.nav_updates);
        badge.setBackgroundColor(ContextCompat.getColor(this, R.color.blue));
        badge.setBadgeTextColor(ContextCompat.getColor(this, R.color.white));
        if (unread > 0) {
            badge.setVisible(true);
            badge.setNumber(unread);
        } else {
            badge.setVisible(false);
        }
    }

    @Override
    public void onAchievementUnlocked(AchievementConfig ach) {
        tvAchIcon.setText(ach.icon);
        tvAchTitle.setText(ach.name);
        tvAchMsg.setText(ach.popupMsg);
        tvAchReward.setText(ach.reward > 0 ? "+" + ach.reward + " pts" : "Badge Unlocked");
        achievementBanner.setVisibility(View.VISIBLE);
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> achievementBanner.setVisibility(View.GONE), 4200);
    }
}
