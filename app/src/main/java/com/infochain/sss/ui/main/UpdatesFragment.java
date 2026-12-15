package com.infochain.sss.ui.main;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.ui.common.InfoAdapter;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;
import com.infochain.sss.util.UiUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class UpdatesFragment extends Fragment implements AppStore.StateListener {

    private final AppStore store = AppStore.getInstance();
    private final InfoAdapter adapter = new InfoAdapter();
    private TextView tvSubtitle, tvUrgentCount, tvActiveCount, tvTotalCount;
    private TextView btnAll, btnUrgent, btnActive, btnExpired;
    private ChipGroup chipGroup;
    private LinearLayout layoutEmpty;

    private String statusFilter = "all";
    private String selectedCategory = "All";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_updates, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        tvSubtitle = v.findViewById(R.id.tvUpdatesSubtitle);
        tvUrgentCount = v.findViewById(R.id.tvUpdatesUrgentCount);
        tvActiveCount = v.findViewById(R.id.tvUpdatesActiveCount);
        tvTotalCount = v.findViewById(R.id.tvUpdatesTotalCount);
        btnAll = v.findViewById(R.id.btnStatusAll);
        btnUrgent = v.findViewById(R.id.btnStatusUrgent);
        btnActive = v.findViewById(R.id.btnStatusActive);
        btnExpired = v.findViewById(R.id.btnStatusExpired);
        chipGroup = v.findViewById(R.id.chipGroupUpdates);
        layoutEmpty = v.findViewById(R.id.layoutUpdatesEmpty);

        RecyclerView rv = v.findViewById(R.id.rvUpdatesFeed);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        View.OnClickListener goPrefs = btn -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(4);
            }
        };
        v.findViewById(R.id.btnUpdatesPrefs).setOnClickListener(goPrefs);
        v.findViewById(R.id.btnUpdatesAdjustPrefs).setOnClickListener(goPrefs);

        btnAll.setOnClickListener(b -> { statusFilter = "all"; updateStatusTabs(); refresh(); });
        btnUrgent.setOnClickListener(b -> { statusFilter = "urgent"; updateStatusTabs(); refresh(); });
        btnActive.setOnClickListener(b -> { statusFilter = "active"; updateStatusTabs(); refresh(); });
        btnExpired.setOnClickListener(b -> { statusFilter = "expired"; updateStatusTabs(); refresh(); });

        updateStatusTabs();
        refresh();
    }

    private void updateStatusTabs() {
        int blue = ContextCompat.getColor(requireContext(), R.color.blue);
        int body = ContextCompat.getColor(requireContext(), R.color.ink_body);
        styleTab(btnAll, "all".equals(statusFilter), blue, body);
        styleTab(btnUrgent, "urgent".equals(statusFilter), blue, body);
        styleTab(btnActive, "active".equals(statusFilter), blue, body);
        styleTab(btnExpired, "expired".equals(statusFilter), blue, body);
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

    private void buildCategoryChips() {
        chipGroup.removeAllViews();
        for (String cat : Constants.CATEGORIES) {
            Chip chip = new Chip(requireContext());
            chip.setText(Constants.iconForCategory(cat) + " " + cat);
            UiUtils.styleFilterChip(chip, requireContext(), cat.equals(selectedCategory));
            chip.setOnClickListener(v -> {
                selectedCategory = cat;
                refresh();
            });
            chipGroup.addView(chip);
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
        buildCategoryChips();

        String area = store.getCurrentProfile().location;
        tvSubtitle.setText("Relevant alerts for " + (area != null && !area.isEmpty() ? area : "All areas") + " and your saved categories.");

        List<InfoItem> areaMatched = new ArrayList<>();
        int urgentCnt = 0;
        int activeCnt = 0;
        for (InfoItem i : store.getPublicInfos()) {
            if (store.matchesProfile(i)) {
                areaMatched.add(i);
                if (i.urgent) urgentCnt++;
                if (DateTimeUtils.isInfoActive(i)) activeCnt++;
            }
        }

        tvUrgentCount.setText(String.valueOf(urgentCnt));
        tvActiveCount.setText(String.valueOf(activeCnt));
        tvTotalCount.setText(String.valueOf(areaMatched.size()));

        List<InfoItem> filtered = new ArrayList<>();
        for (InfoItem i : areaMatched) {
            if (!"All".equals(selectedCategory) && !selectedCategory.equals(i.category)) continue;
            boolean isLive = DateTimeUtils.isInfoActive(i);
            if ("urgent".equals(statusFilter) && !i.urgent) continue;
            if ("active".equals(statusFilter) && !isLive) continue;
            if ("expired".equals(statusFilter) && (isLive || DateTimeUtils.isInfoUpcoming(i))) continue;
            filtered.add(i);
        }

        // Prioritize Urgent + Active first, then Active, then newest
        Collections.sort(filtered, (a, b) -> {
            int pa = priorityScore(a);
            int pb = priorityScore(b);
            if (pb != pa) return Integer.compare(pb, pa);
            return Long.compare(b.created, a.created);
        });

        adapter.submitList(filtered);
        layoutEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private int priorityScore(InfoItem item) {
        int score = 0;
        if (item.urgent) score += 4;
        if (DateTimeUtils.isInfoActive(item)) score += 2;
        if (item.verified) score += 1;
        return score;
    }
}
