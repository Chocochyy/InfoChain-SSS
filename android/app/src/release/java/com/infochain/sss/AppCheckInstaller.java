package com.infochain.sss;

import android.content.Context;
import android.util.Log;

import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory;

/**
 * Release-variant Firebase App Check installer using Play Integrity.
 * Client token generation is prepared safely while Firebase Console enforcement
 * remains OFF until rollout metrics are verified and explicitly approved.
 */
final class AppCheckInstaller {
    private static final String TAG = "AppCheckInstaller";

    private AppCheckInstaller() {}

    static void installIfEnabled(Context context, boolean useEmulator) {
        if (!BuildConfig.ENABLE_APP_CHECK) {
            return;
        }
        try {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
            );
            Log.i(TAG, "Firebase App Check Play Integrity provider installed.");
        } catch (Exception e) {
            Log.w(TAG, "Could not install Play Integrity App Check provider: " + e.getMessage());
        }
    }
}
