package com.infochain.sss.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.infochain.sss.R;
import com.infochain.sss.data.model.UserProfile;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.ui.main.MainActivity;
import com.infochain.sss.util.DateTimeUtils;

/**
 * Full-screen gate shown immediately when an administrator disables a user's account.
 * Prevents browsing, posting, or interacting while clearly displaying the suspension reason.
 */
public class AccountDisabledActivity extends AppCompatActivity implements AppStore.StateListener {

    private final AppStore store = AppStore.getInstance();
    private TextView tvReason;
    private TextView tvMeta;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_account_disabled);

        tvReason = findViewById(R.id.tvDisabledReason);
        tvMeta = findViewById(R.id.tvDisabledMeta);

        findViewById(R.id.btnDisabledSignOut).setOnClickListener(v -> {
            store.signOut(this);
            Intent intent = new Intent(this, AuthActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        bind();
    }

    @Override
    protected void onStart() {
        super.onStart();
        store.addListener(this);
        bind();
    }

    @Override
    protected void onStop() {
        super.onStop();
        store.removeListener(this);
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
        if (!store.isCurrentUserDisabled()) {
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        bind();
    }

    private void bind() {
        UserProfile p = store.getCurrentProfile();
        String reason = (p.disabledReason != null && !p.disabledReason.trim().isEmpty())
                ? p.disabledReason.trim()
                : "Your account violated InfoChain community safety guidelines.";
        tvReason.setText(reason);

        StringBuilder meta = new StringBuilder();
        if (p.email != null && !p.email.isEmpty()) {
            meta.append("Account: ").append(p.email);
        }
        if (p.disabledAt > 0) {
            if (meta.length() > 0) meta.append("\n");
            meta.append("Disabled: ").append(DateTimeUtils.formatRelativeOrDateTime(p.disabledAt));
        }
        if (p.disabledBy != null && !p.disabledBy.isEmpty()) {
            if (meta.length() > 0) meta.append(" \u00B7 ");
            meta.append("By ").append(p.disabledBy);
        }
        tvMeta.setText(meta.length() > 0 ? meta.toString() : "Please contact an InfoChain administrator if you believe this was a mistake.");
    }
}
