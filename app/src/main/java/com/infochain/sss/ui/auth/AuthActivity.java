package com.infochain.sss.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseUser;
import com.infochain.sss.R;
import com.infochain.sss.data.repository.AppStore;
import com.infochain.sss.data.repository.AuthRepository;
import com.infochain.sss.ui.main.MainActivity;

public class AuthActivity extends AppCompatActivity {

    private TextView tvError;
    private MaterialButton btnGoogle;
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

        tvError = findViewById(R.id.tvAuthError);
        btnGoogle = findViewById(R.id.btnGoogleSignIn);
        pbLoading = findViewById(R.id.pbAuthLoading);

        btnGoogle.setOnClickListener(v -> handleGoogleSignIn());
    }

    private void handleGoogleSignIn() {
        hideError();
        if (!store.getAuthRepo().isAvailable()) {
            showError("Firebase is not configured. Place google-services.json in app/ and rebuild.");
            return;
        }
        setLoading(true);
        Intent signInIntent = store.getAuthRepo().buildGoogleSignInClient(this).getSignInIntent();
        googleLauncher.launch(signInIntent);
    }

    private void setLoading(boolean busy) {
        btnGoogle.setEnabled(!busy);
        pbLoading.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnGoogle.setText(busy ? "" : "Continue with Google");
        btnGoogle.setIconResource(busy ? 0 : R.drawable.ic_google);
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
