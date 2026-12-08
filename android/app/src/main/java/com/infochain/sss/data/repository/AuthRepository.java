package com.infochain.sss.data.repository;

import android.content.Context;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.auth.UserInfo;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.infochain.sss.InfoChainApp;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public class AuthRepository {

    // Synchronized with functions/src/config/disposableDomains.js (server enforces authoritatively via beforeUserCreated)
    private static final Set<String> DISPOSABLE_DOMAINS = new HashSet<>(Arrays.asList(
            "10minutemail.com", "10minutemail.net", "10minutemail.org", "10minmail.com",
            "20minutemail.com", "33mail.com", "anonaddy.me", "burnermail.io",
            "crazymailing.com", "deadaddress.com", "discard.email", "discardmail.com",
            "disposableemailaddresses.com", "dispostable.com", "dodgeit.com", "dropmail.me",
            "emailondeck.com", "fakeinbox.com", "fakemail.net", "fakemailgenerator.com",
            "getairmail.com", "getnada.com", "getonemail.com", "grr.la",
            "guerrillamail.biz", "guerrillamail.com", "guerrillamail.de", "guerrillamail.info",
            "guerrillamail.net", "guerrillamail.org", "guerrillamailblock.com", "harakirimail.com",
            "inboxalias.com", "inboxbear.com", "inboxkitten.com", "incognitomail.org",
            "jetable.org", "mailcatch.com", "maildrop.cc", "mailexpire.com",
            "mailinator.com", "mailinator.net", "mailinator.org", "mailinator2.com",
            "mailnesia.com", "mailnull.com", "mailsac.com", "mailtemp.info",
            "mintemail.com", "minuteinbox.com", "mohmal.com", "moakt.com",
            "mytemp.email", "nada.email", "nada.ltd", "nowmymail.com",
            "pokemail.net", "sharklasers.com", "spam4.me", "spambox.us",
            "spamgourmet.com", "spamherelots.com", "spamhole.com", "temp-mail.io",
            "temp-mail.org", "tempail.com", "tempemail.net", "tempinbox.com",
            "tempmail.com", "tempmail.de", "tempmail.net", "tempmailaddress.com",
            "tempr.email", "throwawaymail.com", "tmpmail.net", "tmpmail.org",
            "trash-mail.com", "trashmail.at", "trashmail.com", "trashmail.de",
            "trashmail.me", "trashmail.net", "wegwerfmail.de", "yopmail.com",
            "yopmail.fr", "yopmail.net"
    ));

    private static final Pattern STRICT_EMAIL_PATTERN = Pattern.compile(
            "^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$"
    );

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.US);
    }

    public static boolean isValidEmailSyntax(String email) {
        String normalized = normalizeEmail(email);
        if (normalized.isEmpty() || normalized.length() > 254) return false;
        if (!STRICT_EMAIL_PATTERN.matcher(normalized).matches()) return false;
        int at = normalized.indexOf('@');
        if (at <= 0 || at >= normalized.length() - 3) return false;
        String local = normalized.substring(0, at);
        String domain = normalized.substring(at + 1);
        if (local.length() > 64 || local.startsWith(".") || local.endsWith(".") || local.contains("..")) {
            return false;
        }
        int lastDot = domain.lastIndexOf('.');
        return lastDot > 0 && domain.length() - lastDot - 1 >= 2;
    }

    public static boolean isDisposableEmail(String email) {
        String normalized = normalizeEmail(email);
        if (normalized.isEmpty()) return false;
        int at = normalized.lastIndexOf('@');
        if (at < 0 || at >= normalized.length() - 1) return false;
        String domain = normalized.substring(at + 1);
        if (DISPOSABLE_DOMAINS.contains(domain)) return true;
        for (String blocked : DISPOSABLE_DOMAINS) {
            if (domain.endsWith("." + blocked)) return true;
        }
        return false;
    }

    public boolean isEmailVerifiedOrOAuth(FirebaseUser user) {
        if (user == null) return false;
        if (user.isEmailVerified()) return true;
        for (UserInfo info : user.getProviderData()) {
            if (info != null && GoogleAuthProvider.PROVIDER_ID.equals(info.getProviderId())) {
                return true;
            }
        }
        return false;
    }

    public interface AuthCallback {
        void onSuccess(FirebaseUser user);
        void onError(String message);
    }

    private static final String TAG = "AuthRepository";
    private volatile String lastVerificationEmailError = null;

    public static String formatVerificationEmailFailureNotice(String formattedError) {
        String detail = (formattedError != null && !formattedError.trim().isEmpty())
                ? formattedError.trim()
                : "unknown delivery error";
        return "Account created, but we could not send the verification email ("
                + detail + "). Tap Resend verification email below.";
    }

    public void recordVerificationEmailError(String formattedError) {
        lastVerificationEmailError = formatVerificationEmailFailureNotice(formattedError);
    }

    public String consumeLastVerificationEmailError() {
        String err = lastVerificationEmailError;
        lastVerificationEmailError = null;
        return err;
    }

    public boolean isAvailable() {
        return InfoChainApp.isFirebaseReady();
    }

    public FirebaseUser getCurrentUser() {
        if (!isAvailable()) return null;
        return FirebaseAuth.getInstance().getCurrentUser();
    }

    public void registerWithEmail(String name, String email, String password, AuthCallback callback) {
        if (!isAvailable()) {
            callback.onError("Firebase is not configured. Add app/google-services.json and rebuild.");
            return;
        }
        String normalizedEmail = normalizeEmail(email);
        if (!isValidEmailSyntax(normalizedEmail)) {
            callback.onError("Please enter a valid email address.");
            return;
        }
        if (isDisposableEmail(normalizedEmail)) {
            callback.onError("Disposable or temporary email addresses are not allowed. Please use a permanent email.");
            return;
        }
        lastVerificationEmailError = null;
        FirebaseAuth.getInstance()
                .createUserWithEmailAndPassword(normalizedEmail, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser user = result.getUser();
                    if (user == null) {
                        callback.onSuccess(null);
                        return;
                    }
                    // M2: Surface sendEmailVerification failures instead of firing-and-forgetting
                    Runnable sendVerificationThenFinish = () -> user.sendEmailVerification()
                            .addOnSuccessListener(v -> callback.onSuccess(user))
                            .addOnFailureListener(err -> {
                                String formatted = formatAuthError(err);
                                android.util.Log.w(TAG, "Initial sendEmailVerification failed: " + formatted, err);
                                recordVerificationEmailError(formatted);
                                callback.onSuccess(user);
                            });

                    if (name != null && !name.trim().isEmpty()) {
                        UserProfileChangeRequest req = new UserProfileChangeRequest.Builder()
                                .setDisplayName(name.trim())
                                .build();
                        user.updateProfile(req).addOnCompleteListener(t -> sendVerificationThenFinish.run());
                    } else {
                        sendVerificationThenFinish.run();
                    }
                })
                .addOnFailureListener(e -> callback.onError(formatAuthError(e)));
    }

    public void loginWithEmail(String email, String password, AuthCallback callback) {
        if (!isAvailable()) {
            callback.onError("Firebase is not configured. Add app/google-services.json and rebuild.");
            return;
        }
        String normalizedEmail = normalizeEmail(email);
        FirebaseAuth.getInstance()
                .signInWithEmailAndPassword(normalizedEmail, password)
                .addOnSuccessListener(result -> callback.onSuccess(result.getUser()))
                .addOnFailureListener(e -> callback.onError(formatAuthError(e)));
    }

    public GoogleSignInClient buildGoogleSignInClient(Context context) {
        int webClientIdRes = context.getResources().getIdentifier(
                "default_web_client_id", "string", context.getPackageName());
        GoogleSignInOptions.Builder builder = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail();
        if (webClientIdRes != 0) {
            builder.requestIdToken(context.getString(webClientIdRes));
        }
        return GoogleSignIn.getClient(context, builder.build());
    }

    public void signInWithGoogleIdToken(String idToken, AuthCallback callback) {
        if (!isAvailable()) {
            callback.onError("Firebase is not configured. Add app/google-services.json and rebuild.");
            return;
        }
        if (idToken == null || idToken.isEmpty()) {
            callback.onError("Google Sign-In requires Web Client ID in google-services.json and SHA-1 registered in Firebase Console.");
            return;
        }
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        FirebaseAuth.getInstance()
                .signInWithCredential(credential)
                .addOnSuccessListener(result -> callback.onSuccess(result.getUser()))
                .addOnFailureListener(e -> callback.onError(formatAuthError(e)));
    }

    public void sendEmailVerification(AuthCallback callback) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            if (callback != null) callback.onError("No signed-in user.");
            return;
        }
        user.sendEmailVerification()
                .addOnSuccessListener(v -> { if (callback != null) callback.onSuccess(user); })
                .addOnFailureListener(e -> { if (callback != null) callback.onError(formatAuthError(e)); });
    }

    public void reloadAndRefreshToken(AuthCallback callback) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            if (callback != null) callback.onError("No signed-in user.");
            return;
        }
        user.reload()
                .addOnSuccessListener(v -> user.getIdToken(true)
                        .addOnSuccessListener(r -> { if (callback != null) callback.onSuccess(user); })
                        .addOnFailureListener(e -> { if (callback != null) callback.onError(formatAuthError(e)); }))
                .addOnFailureListener(e -> { if (callback != null) callback.onError(formatAuthError(e)); });
    }

    public void sendPasswordReset(String email, AuthCallback callback) {
        if (!isAvailable()) {
            callback.onError("Firebase is not configured. Add app/google-services.json and rebuild.");
            return;
        }
        String normalizedEmail = normalizeEmail(email);
        FirebaseAuth.getInstance()
                .sendPasswordResetEmail(normalizedEmail)
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(formatAuthError(e)));
    }

    public void updateDisplayName(String name) {
        FirebaseUser user = getCurrentUser();
        if (user == null || name == null) return;
        UserProfileChangeRequest req = new UserProfileChangeRequest.Builder()
                .setDisplayName(name.trim())
                .build();
        user.updateProfile(req);
    }

    public void signOut(Context context) {
        if (isAvailable()) {
            FirebaseAuth.getInstance().signOut();
            try {
                buildGoogleSignInClient(context).signOut();
            } catch (Exception ignored) {
            }
        }
    }

    public static String formatAuthError(Exception err) {
        if (err instanceof FirebaseNetworkException) {
            return "Network error. Please check your internet connection and try again.";
        }
        if (err instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) err).getErrorCode();
            switch (code) {
                case "ERROR_EMAIL_ALREADY_IN_USE":
                    return "This email is already registered. Sign in instead.";
                case "ERROR_INVALID_EMAIL":
                    return "Please enter a valid email address.";
                case "ERROR_WEAK_PASSWORD":
                    return "Password must be at least 6 characters.";
                case "ERROR_WRONG_PASSWORD":
                case "ERROR_USER_NOT_FOUND":
                case "ERROR_INVALID_CREDENTIAL":
                    return "Email or password is incorrect.";
                case "ERROR_USER_DISABLED":
                    return "This account has been disabled.";
                case "ERROR_TOO_MANY_REQUESTS":
                    return "Too many attempts. Please wait a moment and try again.";
                case "ERROR_OPERATION_NOT_ALLOWED":
                    return "This sign-in method is not enabled in Firebase Console (Authentication -> Sign-in method).";
                default:
                    return err.getMessage() != null ? err.getMessage() : "Authentication failed (" + code + ").";
            }
        }
        return err != null && err.getMessage() != null ? err.getMessage() : "Authentication failed.";
    }
}
