package com.infochain.sss.ui.common;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputFilter;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.infochain.sss.R;
import com.infochain.sss.data.model.InfoItem;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.util.Constants;

/**
 * Reusable Material-styled dialog allowing community members to report violent,
 * abusive, graphic, or policy-violating posts directly to the Admin moderation queue.
 */
public final class PostReportDialogHelper {

    private PostReportDialogHelper() {}

    public static void showReportDialog(Context ctx, InfoItem item) {
        if (ctx == null || item == null || item.id == null) return;
        AppStore store = AppStore.getInstance();

        if (store.isCurrentUserDisabled()) {
            Toast.makeText(ctx, "Your account is disabled.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (store.isOwnContribution(item.authorUid, item.authorKey, item.author)) {
            Toast.makeText(ctx, "You cannot report your own post.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (store.hasCurrentUserReportedInfo(item.id)) {
            Toast.makeText(ctx, "You have already reported this post. Admins are reviewing it.", Toast.LENGTH_SHORT).show();
            return;
        }

        float density = ctx.getResources().getDisplayMetrics().density;
        int pad = (int) (18 * density);

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, (int) (10 * density), pad, (int) (4 * density));

        TextView tvDesc = new TextView(ctx);
        tvDesc.setText("Why are you reporting \"" + (item.title != null ? item.title : "this post") + "\"? "
                + "Reports are reviewed by admins who can take down violent posts or disable offending accounts.");
        tvDesc.setTextColor(ContextCompat.getColor(ctx, R.color.ink_body));
        tvDesc.setTextSize(13f);
        container.addView(tvDesc);

        RadioGroup radioGroup = new RadioGroup(ctx);
        radioGroup.setOrientation(RadioGroup.VERTICAL);
        LinearLayout.LayoutParams rgParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rgParams.topMargin = (int) (10 * density);
        radioGroup.setLayoutParams(rgParams);

        for (int i = 0; i < Constants.POST_REPORT_REASONS.length; i++) {
            RadioButton rb = new RadioButton(ctx);
            rb.setId(1000 + i);
            rb.setText(Constants.POST_REPORT_REASONS[i]);
            rb.setTextColor(ContextCompat.getColor(ctx, R.color.ink));
            rb.setTextSize(13.5f);
            radioGroup.addView(rb);
        }
        radioGroup.check(1000); // Default: Violence or Physical Threats
        container.addView(radioGroup);

        TextView tvDetailsLabel = new TextView(ctx);
        tvDetailsLabel.setText("Additional details (optional)");
        tvDetailsLabel.setTextColor(ContextCompat.getColor(ctx, R.color.ink_secondary));
        tvDetailsLabel.setTextSize(12.5f);
        tvDetailsLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams lblParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblParams.topMargin = (int) (12 * density);
        tvDetailsLabel.setLayoutParams(lblParams);
        container.addView(tvDetailsLabel);

        EditText etDetails = new EditText(ctx);
        etDetails.setHint("Describe the violent content, threat, or issue...");
        etDetails.setMinLines(2);
        etDetails.setMaxLines(4);
        etDetails.setFilters(new InputFilter[]{new InputFilter.LengthFilter(400)});
        etDetails.setTextSize(13.5f);
        container.addView(etDetails);

        new AlertDialog.Builder(ctx)
                .setTitle("\uD83D\uDEA9 Report Post")
                .setView(container)
                .setPositiveButton("Submit Report", (dialog, which) -> {
                    int checkedId = radioGroup.getCheckedRadioButtonId();
                    int idx = checkedId - 1000;
                    String selectedReason = (idx >= 0 && idx < Constants.POST_REPORT_REASONS.length)
                            ? Constants.POST_REPORT_REASONS[idx]
                            : Constants.REASON_VIOLENCE;
                    String details = etDetails.getText() != null ? etDetails.getText().toString().trim() : "";
                    store.submitPostReport(item.id, selectedReason, details, (ok, msg) ->
                            Toast.makeText(ctx, msg, ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
