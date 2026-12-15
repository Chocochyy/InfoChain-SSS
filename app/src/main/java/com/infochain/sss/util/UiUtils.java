package com.infochain.sss.util;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.android.material.chip.Chip;
import com.infochain.sss.R;
import com.infochain.sss.data.repository.StorageRepository;

public final class UiUtils {
    private UiUtils() {}

    public static void styleFilterChip(Chip chip, Context ctx, boolean checked) {
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int blue = ContextCompat.getColor(ctx, R.color.blue);
        int white = ContextCompat.getColor(ctx, R.color.white);
        int line = ContextCompat.getColor(ctx, R.color.line);
        int inkSec = ContextCompat.getColor(ctx, R.color.ink_secondary);

        chip.setCheckable(true);
        chip.setChecked(checked);
        chip.setCheckedIconVisible(false);
        chip.setChipBackgroundColor(new ColorStateList(states, new int[]{blue, white}));
        chip.setChipStrokeColor(new ColorStateList(states, new int[]{blue, line}));
        chip.setChipStrokeWidth(ctx.getResources().getDisplayMetrics().density);
        chip.setTextColor(new ColorStateList(states, new int[]{white, inkSec}));
        chip.setChipCornerRadius(999f);
        chip.setTextSize(12.5f);
        chip.setEnsureMinTouchTargetSize(false);
    }

    public static void bindAvatar(Context ctx, String name, String avatarUrl, ImageView iv, TextView tvInitial) {
        String initial = (name != null && !name.trim().isEmpty())
                ? name.trim().substring(0, 1).toUpperCase(java.util.Locale.getDefault())
                : "G";
        if (tvInitial != null) tvInitial.setText(initial);
        if (avatarUrl != null && !avatarUrl.trim().isEmpty()) {
            if (iv != null) {
                iv.setVisibility(View.VISIBLE);
                Glide.with(ctx).load(StorageRepository.resolveDisplayUrl(avatarUrl)).circleCrop().into(iv);
            }
            if (tvInitial != null) tvInitial.setVisibility(View.GONE);
        } else {
            if (iv != null) iv.setVisibility(View.GONE);
            if (tvInitial != null) tvInitial.setVisibility(View.VISIBLE);
        }
    }

    public static void applyPillColors(TextView tv, String bgHex, String textHex) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(999f);
        try {
            bg.setColor(Color.parseColor(bgHex));
        } catch (Exception e) {
            bg.setColor(Color.parseColor("#F1F5F9"));
        }
        tv.setBackground(bg);
        try {
            tv.setTextColor(Color.parseColor(textHex));
        } catch (Exception e) {
            tv.setTextColor(Color.parseColor("#334155"));
        }
    }
}
