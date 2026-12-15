package com.infochain.sss.ui.main;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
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

public class ExploreFragment extends Fragment implements AppStore.StateListener {

    private static final String[] SUGGESTIONS = {
            "Road Closure", "Flood", "Accident", "Maintenance", "Verified", "Urgent"
    };

    private final AppStore store = AppStore.getInstance();
    private final InfoAdapter adapter = new InfoAdapter();

    private EditText etSearch;
    private ImageView btnClearSearch;
    private TextView tvCount, tvEmptyTitle, tvEmptyMsg;
    private TextView btnSortLatest, btnSortPopular, btnSortRelevant;
    private LinearLayout layoutRecent, layoutEmpty;
    private ChipGroup chipGroupRecent, chipGroupSuggestions, chipGroupLocations, chipGroupExplore;

    private String selectedCategory = "All";
    private String selectedLocation = "All Areas";
    private String sortMode = "latest";
    private String query = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_explore, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        etSearch = v.findViewById(R.id.etExploreSearch);
        btnClearSearch = v.findViewById(R.id.btnClearSearch);
        tvCount = v.findViewById(R.id.tvExploreCount);
        tvEmptyTitle = v.findViewById(R.id.tvExploreEmptyTitle);
        tvEmptyMsg = v.findViewById(R.id.tvExploreEmptyMsg);
        layoutRecent = v.findViewById(R.id.layoutRecentSearches);
        layoutEmpty = v.findViewById(R.id.layoutExploreEmpty);
        chipGroupRecent = v.findViewById(R.id.chipGroupRecent);
        chipGroupSuggestions = v.findViewById(R.id.chipGroupSuggestions);
        chipGroupLocations = v.findViewById(R.id.chipGroupLocations);
        chipGroupExplore = v.findViewById(R.id.chipGroupExplore);
        btnSortLatest = v.findViewById(R.id.btnSortLatest);
        btnSortPopular = v.findViewById(R.id.btnSortPopular);
        btnSortRelevant = v.findViewById(R.id.btnSortRelevant);

        RecyclerView rv = v.findViewById(R.id.rvExploreFeed);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s != null ? s.toString().trim() : "";
                btnClearSearch.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                refresh();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        etSearch.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                if (!query.isEmpty()) {
                    store.addRecentSearch(query);
                    buildRecentChips();
                }
                hideKeyboard();
                return true;
            }
            return false;
        });

        btnClearSearch.setOnClickListener(btn -> {
            etSearch.setText("");
            refresh();
        });

        v.findViewById(R.id.btnClearRecent).setOnClickListener(btn -> {
            store.clearRecentSearches();
            buildRecentChips();
        });

        v.findViewById(R.id.btnExploreReset).setOnClickListener(btn -> {
            selectedCategory = "All";
            selectedLocation = "All Areas";
            sortMode = "latest";
            etSearch.setText("");
            updateSortTabs();
            refresh();
        });

        btnSortLatest.setOnClickListener(b -> { sortMode = "latest"; updateSortTabs(); refresh(); });
        btnSortPopular.setOnClickListener(b -> { sortMode = "popular"; updateSortTabs(); refresh(); });
        btnSortRelevant.setOnClickListener(b -> { sortMode = "relevant"; updateSortTabs(); refresh(); });

        buildSuggestionsChips();
        updateSortTabs();
        refresh();
    }

    public void focusSearch() {
        if (etSearch == null || !isAdded()) return;
        etSearch.requestFocus();
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideKeyboard() {
        if (etSearch == null || !isAdded()) return;
        InputMethodManager imm = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }

    private void updateSortTabs() {
        int blue = ContextCompat.getColor(requireContext(), R.color.blue);
        int muted = ContextCompat.getColor(requireContext(), R.color.ink_body);

        setSortTabStyle(btnSortLatest, "latest".equals(sortMode), blue, muted);
        setSortTabStyle(btnSortPopular, "popular".equals(sortMode), blue, muted);
        setSortTabStyle(btnSortRelevant, "relevant".equals(sortMode), blue, muted);
    }

    private void setSortTabStyle(TextView tv, boolean active, int blue, int muted) {
        if (active) {
            tv.setBackgroundResource(R.drawable.bg_sub_tab_active);
            tv.setTextColor(blue);
        } else {
            tv.setBackground(null);
            tv.setTextColor(muted);
        }
    }

    private void buildRecentChips() {
        List<String> recents = store.getRecentSearches();
        chipGroupRecent.removeAllViews();
        if (recents.isEmpty()) {
            layoutRecent.setVisibility(View.GONE);
            return;
        }
        layoutRecent.setVisibility(View.VISIBLE);
        for (String term : recents) {
            Chip chip = new Chip(requireContext());
            chip.setText("\uD83D\uDD52 " + term);
            UiUtils.styleFilterChip(chip, requireContext(), term.equalsIgnoreCase(query));
            chip.setOnClickListener(v -> {
                etSearch.setText(term);
                etSearch.setSelection(term.length());
            });
            chipGroupRecent.addView(chip);
        }
    }

    private void buildSuggestionsChips() {
        chipGroupSuggestions.removeAllViews();
        for (String s : SUGGESTIONS) {
            Chip chip = new Chip(requireContext());
            chip.setText(s);
            UiUtils.styleFilterChip(chip, requireContext(), false);
            chip.setOnClickListener(v -> {
                etSearch.setText(s);
                etSearch.setSelection(s.length());
                store.addRecentSearch(s);
                buildRecentChips();
            });
            chipGroupSuggestions.addView(chip);
        }
    }

    private void buildLocationChips() {
        chipGroupLocations.removeAllViews();
        List<String> locs = new ArrayList<>();
        locs.add("All Areas");
        locs.addAll(store.getDistinctLocations());
        if (!locs.contains(selectedLocation)) {
            selectedLocation = "All Areas";
        }
        for (String loc : locs) {
            Chip chip = new Chip(requireContext());
            chip.setText("All Areas".equals(loc) ? "All Areas" : ("\uD83D\uDCCD " + loc));
            UiUtils.styleFilterChip(chip, requireContext(), loc.equals(selectedLocation));
            chip.setOnClickListener(v -> {
                selectedLocation = loc;
                refresh();
            });
            chipGroupLocations.addView(chip);
        }
    }

    private void buildCategoryChips() {
        chipGroupExplore.removeAllViews();
        for (String cat : Constants.CATEGORIES) {
            Chip chip = new Chip(requireContext());
            chip.setText(Constants.iconForCategory(cat) + " " + cat);
            UiUtils.styleFilterChip(chip, requireContext(), cat.equals(selectedCategory));
            chip.setOnClickListener(btn -> {
                selectedCategory = cat;
                refresh();
            });
            chipGroupExplore.addView(chip);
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
        buildRecentChips();
        buildLocationChips();
        buildCategoryChips();

        String q = query.toLowerCase(java.util.Locale.ROOT);
        String locFilter = selectedLocation.toLowerCase(java.util.Locale.ROOT);
        List<InfoItem> filtered = new ArrayList<>();
        for (InfoItem i : store.getPublicInfos()) {
            if (!"All".equals(selectedCategory) && !selectedCategory.equals(i.category)) continue;
            if (!"All Areas".equals(selectedLocation)) {
                String il = i.location != null ? i.location.toLowerCase(java.util.Locale.ROOT) : "";
                if (!il.contains(locFilter)) continue;
            }
            if ("relevant".equals(sortMode) && !store.matchesProfile(i)) continue;
            if (!q.isEmpty()) {
                String statusWord = i.verified ? "verified " : "";
                if (i.urgent) statusWord += "urgent ";
                if (DateTimeUtils.isInfoActive(i)) statusWord += "active ";
                String haystack = (i.title + " " + i.category + " " + i.location + " "
                        + i.description + " " + i.audience + " " + i.source + " "
                        + i.author + " " + statusWord).toLowerCase(java.util.Locale.ROOT);
                if (!haystack.contains(q)) continue;
            }
            filtered.add(i);
        }

        if ("popular".equals(sortMode)) {
            Collections.sort(filtered, (a, b) -> Integer.compare(engagementScore(b), engagementScore(a)));
        } else {
            Collections.sort(filtered, (a, b) -> Long.compare(b.created, a.created));
        }

        adapter.submitList(filtered);
        layoutEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        if (filtered.isEmpty()) {
            tvEmptyTitle.setText(q.isEmpty() ? "No matching updates" : "No updates match \u201C" + query + "\u201D");
            tvEmptyMsg.setText(q.isEmpty()
                    ? "Try selecting a different area, category, or sort filter."
                    : "Try a broader keyword, or clear your filters to see everything.");
        }

        tvCount.setText(q.isEmpty()
                ? filtered.size() + (filtered.size() == 1 ? " update found" : " updates found")
                : filtered.size() + (filtered.size() == 1 ? " update matches \u201C" : " updates match \u201C") + query + "\u201D");
    }

    private int engagementScore(InfoItem item) {
        int likes = item.likes != null ? item.likes.size() : 0;
        int replies = item.replies != null ? item.replies.size() : 0;
        int helpful = item.helpfulBy != null ? item.helpfulBy.size() : 0;
        return likes * 2 + replies * 2 + helpful * 3 + (item.verified ? 2 : 0) + (item.urgent ? 1 : 0);
    }
}
