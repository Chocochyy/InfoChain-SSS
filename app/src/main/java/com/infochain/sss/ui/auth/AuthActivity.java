package com.infochain.sss.ui.auth;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.Patterns;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseUser;
import com.infochain.sss.R;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.AuthRepository;
import com.infochain.sss.ui.main.MainActivity;

public class AuthActivity extends AppCompatActivity {

    private boolean isRegistering = false;
    private long lastRegisterAttemptAt = 0L;
    private static final long REGISTER_COOLDOWN_MS = 10_000L;
    private TextView tvTitle, tvSubtitle, tvError, tvToggleMode, tvForgotPassword;
    private TextInputLayout tilName, tilEmail, tilPassword;
    private TextInputEditText etName, etEmail, etPassword;
    private MaterialButton btnModeLogin, btnModeRegister, btnSubmit, btnGoogle;
    private ProgressBar pbLoading;
    private AppStore store;

    private final ActivityResultLauncher<Intent> googleLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_CANCELED && result.getData() == null) {
                    setLoading(false);
                    showError("Google sign-in was cancelled.");
                    return;
                }
                Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(result.getData());
                try {
                    GoogleSignInAccount account = task.getResult(ApiException.class);
                    if (account != null) {
                        store.getAuthRepo().signInWithGoogleIdToken(account.getIdToken(), new AuthRepository.AuthCallback() {
                            @Override
                            public void onSuccess(FirebaseUser user) {
                                store.applyFirebaseUser(user);
                                Toast.makeText(AuthActivity.this, "Signed in as " + store.getCurrentProfile().name, Toast.LENGTH_SHORT).show();
                                openMain();
                            }

                            @Override
                            public void onError(String message) {
                                setLoading(false);
                                showError(message);
                            }
                        });
                    } else {
                        setLoading(false);
                        showError("Google sign-in was cancelled.");
                    }
                } catch (ApiException e) {
                    setLoading(false);
                    int code = e.getStatusCode();
                    if (code == GoogleSignInStatusCodes.SIGN_IN_CANCELLED || code == CommonStatusCodes.CANCELED) {
                        showError("Google sign-in was cancelled.");
                    } else if (code == CommonStatusCodes.DEVELOPER_ERROR) {
                        showError("Google sign-in configuration error (code 10). Register debug SHA-1/SHA-256 and re-download google-services.json in Firebase Console.");
                    } else {
                        showError("Google sign-in failed (code " + code + "). Ensure Google Sign-In and SHA-1/SHA-256 are configured in Firebase Console.");
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = AppStore.getInstance();

        if (store.isLoggedIn()) {
            if (store.isCurrentUserDisabled()) {
                Intent disabledIntent = new Intent(this, AccountDisabledActivity.class);
                disabledIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(disabledIntent);
                finish();
            } else if (store.isVerifiedSession()) {
                openMain();
            } else {
                openEmailVerification();
            }
            return;
        }

        setContentView(R.layout.activity_auth);

        tvTitle = findViewById(R.id.tvAuthTitle);
        tvSubtitle = findViewById(R.id.tvAuthSubtitle);
        tvError = findViewById(R.id.tvAuthError);
        tvToggleMode = findViewById(R.id.tvToggleMode);
        tvForgotPassword = findViewById(R.id.tvForgotPassword);
        tilName = findViewById(R.id.tilName);
        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);
        etName = findViewById(R.id.etName);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        btnModeLogin = findViewById(R.id.btnModeLogin);
        btnModeRegister = findViewById(R.id.btnModeRegister);
        btnSubmit = findViewById(R.id.btnSubmitAuth);
        btnGoogle = findViewById(R.id.btnGoogleSignIn);
        pbLoading = findViewById(R.id.pbAuthLoading);

        btnModeLogin.setOnClickListener(v -> setRegisterMode(false));
        btnModeRegister.setOnClickListener(v -> setRegisterMode(true));
        tvToggleMode.setOnClickListener(v -> setRegisterMode(!isRegistering));
        tvForgotPassword.setOnClickListener(v -> showForgotPasswordDialog());
        btnSubmit.setOnClickListener(v -> handleEmailSubmit());
        btnGoogle.setOnClickListener(v -> handleGoogleSignIn());

        setRegisterMode(false);
    }

    private void setRegisterMode(boolean register) {
        isRegistering = register;
        hideError();
        tilName.setError(null);
        tilEmail.setError(null);
        tilPassword.setError(null);

        tilName.setVisibility(register ? View.VISIBLE : View.GONE);
        tvForgotPassword.setVisibility(register ? View.GONE : View.VISIBLE);

        tvTitle.setText(register ? "Create your account" : "Welcome back");
        tvSubtitle.setText(register
                ? "Join your local community to share and verify real-time updates."
                : "Sign in to view and share trusted local updates.");
        btnSubmit.setText(register ? "Create account" : "Sign in");
        tvToggleMode.setText(register
                ? "Already have an account? Sign in"
                : "Don't have an account? Create one");

        int white = ContextCompat.getColor(this, R.color.white);
        int blue = ContextCompat.getColor(this, R.color.blue);
        int muted = ContextCompat.getColor(this, R.color.muted);

        btnModeLogin.setBackgroundTintList(ColorStateList.valueOf(register ? Color.TRANSPARENT : white));
        btnModeLogin.setTextColor(register ? muted : blue);
        btnModeRegister.setBackgroundTintList(ColorStateList.valueOf(register ? white : Color.TRANSPARENT));
        btnModeRegister.setTextColor(register ? blue : muted);
    }

    private void showForgotPasswordDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        input.setHint("you@example.com");
        if (etEmail.getText() != null && !etEmail.getText().toString().trim().isEmpty()) {
            input.setText(etEmail.getText().toString().trim());
        }
        FrameLayout container = new FrameLayout(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Reset password")
                .setMessage("Enter your registered email address to receive a Firebase password reset link.")
                .setView(container)
                .setPositiveButton("Send reset email", (d, w) -> {
                    String email = AuthRepository.normalizeEmail(input.getText().toString());
                    if (!AuthRepository.isValidEmailSyntax(email)) {
                        showError("Please enter a valid email address for password reset.");
                        return;
                    }
                    setLoading(true);
                    store.getAuthRepo().sendPasswordReset(email, new AuthRepository.AuthCallback() {
                        @Override
                        public void onSuccess(FirebaseUser user) {
                            setLoading(false);
                            Toast.makeText(AuthActivity.this, "Password reset email sent to " + email, Toast.LENGTH_LONG).show();
                        }

                        @Override
                        public void onError(String message) {
                            setLoading(false);
                            showError(message);
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void handleEmailSubmit() {
        hideError();
        tilName.setError(null);
        tilEmail.setError(null);
        tilPassword.setError(null);

        String name = etName.getText() != null ? etName.getText().toString().trim() : "";
        String email = AuthRepository.normalizeEmail(etEmail.getText() != null ? etEmail.getText().toString() : "");
        String password = etPassword.getText() != null ? etPassword.getText().toString() : "";

        if (isRegistering && name.length() < 3) {
            tilName.setError("Display name must be at least 3 characters.");
            return;
        }
        if (!AuthRepository.isValidEmailSyntax(email)) {
            tilEmail.setError("Please enter a valid email address.");
            return;
        }
        if (isRegistering && AuthRepository.isDisposableEmail(email)) {
            tilEmail.setError("Temporary or disposable email providers are not allowed. Use a valid email address.");
            return;
        }
        if (password.length() < 6) {
            tilPassword.setError("Password must be at least 6 characters.");
            return;
        }
        if (isRegistering) {
            long now = System.currentTimeMillis();
            if (lastRegisterAttemptAt > 0 && now - lastRegisterAttemptAt < REGISTER_COOLDOWN_MS) {
                long waitSec = Math.max(1L, (REGISTER_COOLDOWN_MS - (now - lastRegisterAttemptAt) + 999L) / 1000L);
                showError("Please wait " + waitSec + "s before attempting another registration.");
                return;
            }
            lastRegisterAttemptAt = now;
        }

        setLoading(true);
        AuthRepository.AuthCallback cb = new AuthRepository.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user) {
                if (store.getAuthRepo().isEmailVerifiedOrOAuth(user)) {
                    store.applyFirebaseUser(user);
                    Toast.makeText(AuthActivity.this,
                            isRegistering ? "Account created! Welcome to InfoChain." : "Signed in!",
                            Toast.LENGTH_SHORT).show();
                    openMain();
                } else {
                    Toast.makeText(AuthActivity.this,
                            isRegistering
                                    ? "Account created! Please verify your email to continue."
                                    : "Please verify your email address before accessing InfoChain.",
                            Toast.LENGTH_LONG).show();
                    openEmailVerification();
                }
            }

            @Override
            public void onError(String message) {
                setLoading(false);
                showError(message);
            }
        };

        if (isRegistering) {
            store.getAuthRepo().registerWithEmail(name, email, password, cb);
        } else {
            store.getAuthRepo().loginWithEmail(email, password, cb);
        }
    }

    private void handleGoogleSignIn() {
        hideError();
        if (!store.getAuthRepo().isAvailable()) {
            showError("Firebase is not configured. Place google-services.json in android/app/ and rebuild.");
            return;
        }
        setLoading(true);
        Intent signInIntent = store.getAuthRepo().buildGoogleSignInClient(this).getSignInIntent();
        googleLauncher.launch(signInIntent);
    }

    private void setLoading(boolean busy) {
        btnSubmit.setEnabled(!busy);
        btnGoogle.setEnabled(!busy);
        btnModeLogin.setEnabled(!busy);
        btnModeRegister.setEnabled(!busy);
        pbLoading.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnSubmit.setText(busy ? "" : (isRegistering ? "Create account" : "Sign in"));
    }

    private void showError(String msg) {
        tvError.setText(msg);
        tvError.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        tvError.setVisibility(View.GONE);
    }

    private void openEmailVerification() {
        Intent intent = new Intent(this, EmailVerificationActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    private void openMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
}
