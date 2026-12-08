package com.infochain.sss;

import android.content.Context;
import android.util.Log;

import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory;

/**
 * Debug-variant Firebase App Check installer.
 * Opt-in via `-PenableAppCheck=true` (and disabled on local emulator) so QA builds
 * can register a Debug App Check token without breaking default local developer workflows.
 */
final class AppCheckInstaller {
    private static final String TAG = "AppCheckInstaller";

    private AppCheckInstaller() {}

    static void installIfEnabled(Context context, boolean useEmulator) {
        if (useEmulator || !BuildConfig.ENABLE_APP_CHECK) {
            Log.i(TAG, "App Check debug provider skipped (useEmulator=" + useEmulator
                    + ", enableAppCheck=" + BuildConfig.ENABLE_APP_CHECK + ").");
            return;
        }
        try {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
            );
            Log.i(TAG, "Firebase App Check Debug provider installed for QA testing.");
        } catch (Exception e) {
            Log.w(TAG, "Could not install Debug App Check provider: " + e.getMessage());
        }
    }
}
