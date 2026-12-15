package com.infochain.sss.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseUser;
import com.infochain.sss.R;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.AuthRepository;
import com.infochain.sss.ui.main.MainActivity;

public class EmailVerificationActivity extends AppCompatActivity {

    private AppStore store;
    private TextView tvEmail, tvStatus;
    private MaterialButton btnRefresh, btnResend;
    private ProgressBar pbLoading;
    private CountDownTimer resendTimer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = AppStore.getInstance();

        FirebaseUser user = store.getAuthRepo().getCurrentUser();
        if (user == null) {
            openAuth();
            return;
        }
        if (store.getAuthRepo().isEmailVerifiedOrOAuth(user)) {
            store.applyFirebaseUser(user);
            openMain();
            return;
        }

        setContentView(R.layout.activity_email_verification);

        tvEmail = findViewById(R.id.tvVerifyEmailAddress);
        tvStatus = findViewById(R.id.tvVerifyStatus);
        btnRefresh = findViewById(R.id.btnRefreshVerification);
        btnResend = findViewById(R.id.btnResendVerification);
        pbLoading = findViewById(R.id.pbVerifyLoading);

        String email = user.getEmail() != null ? user.getEmail() : "your email address";
        tvEmail.setText(email);

        // M2: Surface any initial verification email delivery failure from registration
        String initialSendErr = store.getAuthRepo().consumeLastVerificationEmailError();
        if (initialSendErr != null && !initialSendErr.isEmpty()) {
            showNotice(initialSendErr, true);
        }

        btnRefresh.setOnClickListener(v -> checkVerificationStatus(false));
        btnResend.setOnClickListener(v -> resendEmail());
        findViewById(R.id.btnVerifySignOut).setOnClickListener(v -> {
            store.signOut(this);
            openAuth();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (store.getAuthRepo().getCurrentUser() != null) {
            checkVerificationStatus(true);
        }
    }

    private void checkVerificationStatus(boolean silent) {
        if (!silent) {
            setLoading(true);
            tvStatus.setVisibility(View.GONE);
        }
        store.getAuthRepo().reloadAndRefreshToken(new AuthRepository.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                setLoading(false);
                if (user != null && store.getAuthRepo().isEmailVerifiedOrOAuth(user)) {
                    store.applyFirebaseUser(user);
                    Toast.makeText(EmailVerificationActivity.this, "Email verified! Welcome to InfoChain.", Toast.LENGTH_SHORT).show();
                    openMain();
                } else if (!silent) {
                    showNotice("Email is not verified yet. Please click the verification link in your inbox (or spam folder), then tap Refresh again.", true);
                }
            }

            @Override
            public void onError(String message) {
                setLoading(false);
                if (!silent) {
                    showNotice(message, true);
                }
            }
        });
    }

    private void resendEmail() {
        btnResend.setEnabled(false);
        tvStatus.setVisibility(View.GONE);
        store.getAuthRepo().sendEmailVerification(new AuthRepository.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                showNotice("Verification email sent! Please check your inbox and spam folder.", false);
                startResendCooldown();
            }

            @Override
            public void onError(String message) {
                btnResend.setEnabled(true);
                showNotice(message, true);
            }
        });
    }

    private void startResendCooldown() {
        if (resendTimer != null) resendTimer.cancel();
        resendTimer = new CountDownTimer(30000L, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                long sec = Math.max(1, millisUntilFinished / 1000L);
                btnResend.setText("Resend available in " + sec + "s");
            }

            @Override
            public void onFinish() {
                btnResend.setEnabled(true);
                btnResend.setText("Resend verification email");
            }
        }.start();
    }

    private void setLoading(boolean busy) {
        btnRefresh.setEnabled(!busy);
        pbLoading.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnRefresh.setText(busy ? "" : "Refresh verification status");
    }

    private void showNotice(String msg, boolean isError) {
        tvStatus.setText(msg);
        tvStatus.setBackgroundResource(isError ? R.drawable.bg_error_box : R.drawable.bg_notice_info);
        tvStatus.setTextColor(ContextCompat.getColor(this, isError ? R.color.coral_text : R.color.blue_2));
        tvStatus.setVisibility(View.VISIBLE);
    }

    private void openMain() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void openAuth() {
        Intent i = new Intent(this, AuthActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (resendTimer != null) resendTimer.cancel();
    }
}
