package com.infochain.sss.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.ui.common.InfoAdapter;
import com.infochain.sss.ui.post.AddUpdateActivity;
import com.infochain.sss.util.Constants;
import com.infochain.sss.util.DateTimeUtils;
import com.infochain.sss.util.UiUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HomeFragment extends Fragment implements AppStore.StateListener {

    private final AppStore store = AppStore.getInstance();
    private final InfoAdapter adapter = new InfoAdapter();
    private SwipeRefreshLayout swipeHome;
    private TextView tvTotal, tvActive, tvNearby;
    private LinearLayout layoutSkeleton, layoutEmpty;
    private ChipGroup chipGroup;
    private String selectedCategory = "All";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        swipeHome = v.findViewById(R.id.swipeHome);
        tvTotal = v.findViewById(R.id.tvMetricTotal);
        tvActive = v.findViewById(R.id.tvMetricActive);
        tvNearby = v.findViewById(R.id.tvMetricNearby);
        layoutSkeleton = v.findViewById(R.id.layoutHomeSkeleton);
        layoutEmpty = v.findViewById(R.id.layoutHomeEmpty);
        chipGroup = v.findViewById(R.id.chipGroupHome);

        swipeHome.setColorSchemeResources(R.color.blue);
        swipeHome.setOnRefreshListener(() -> {
            refresh();
            swipeHome.setRefreshing(false);
        });

        RecyclerView rv = v.findViewById(R.id.rvHomeFeed);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        v.findViewById(R.id.btnHeroPost).setOnClickListener(btn ->
                startActivity(new Intent(requireContext(), AddUpdateActivity.class)));
        v.findViewById(R.id.btnHomeEmptyPost).setOnClickListener(btn ->
                startActivity(new Intent(requireContext(), AddUpdateActivity.class)));
        v.findViewById(R.id.btnHeroBrowse).setOnClickListener(btn -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(1);
            }
        });

        refresh();
    }

    private void buildCategoryChips(int totalCount, Map<String, Integer> counts) {
        chipGroup.removeAllViews();
        for (String cat : Constants.CATEGORIES) {
            Chip chip = new Chip(requireContext());
            int c = "All".equals(cat) ? totalCount : counts.getOrDefault(cat, 0);
            String label = Constants.iconForCategory(cat) + " " + cat + (c > 0 ? " (" + c + ")" : "");
            chip.setText(label);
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
        List<InfoItem> all = store.getPublicInfos();
        int active = 0;
        int nearby = 0;
        Map<String, Integer> catCounts = new HashMap<>();
        List<InfoItem> filtered = new ArrayList<>();
        for (InfoItem item : all) {
            boolean isLive = DateTimeUtils.isInfoActive(item);
            if (isLive) active++;
            if (isLive && store.matchesProfile(item)) nearby++;
            if (item.category != null) {
                catCounts.put(item.category, catCounts.getOrDefault(item.category, 0) + 1);
            }
            if ("All".equals(selectedCategory) || selectedCategory.equals(item.category)) {
                filtered.add(item);
            }
        }
        tvTotal.setText(String.valueOf(all.size()));
        tvActive.setText(String.valueOf(active));
        tvNearby.setText(String.valueOf(nearby));

        buildCategoryChips(all.size(), catCounts);
        adapter.submitList(filtered);
        boolean loading = store.isLoading();
        layoutSkeleton.setVisibility(loading && all.isEmpty() ? View.VISIBLE : View.GONE);
        layoutEmpty.setVisibility(!loading && filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
