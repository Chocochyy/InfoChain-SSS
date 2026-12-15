package com.infochain.sss;

import android.app.Application;
import android.util.Log;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.storage.FirebaseStorage;
import com.infochain.sss.data.repository.AppStore;

public class InfoChainApp extends Application {
    private static final String TAG = "InfoChainApp";
    private static final String EMU_PROJECT_ID = "demo-infochain-sss";
    private static final String EMU_STORAGE_BUCKET = "demo-infochain-sss.appspot.com";
    private static boolean firebaseReady = false;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            boolean useEmulator = BuildConfig.DEBUG && BuildConfig.USE_FIREBASE_EMULATOR;
            FirebaseApp active = null;
            if (useEmulator) {
                FirebaseOptions baseOpts = FirebaseOptions.fromResource(this);
                String apiKey = baseOpts != null && baseOpts.getApiKey() != null
                        ? baseOpts.getApiKey() : "fake-api-key";
                String appId = baseOpts != null && baseOpts.getApplicationId() != null
                        ? baseOpts.getApplicationId() : "1:000000000000:android:0000000000000000";
                if (!FirebaseApp.getApps(this).isEmpty()) {
                    FirebaseApp.getInstance().delete();
                }
                FirebaseOptions emuOpts = new FirebaseOptions.Builder()
                        .setProjectId(EMU_PROJECT_ID)
                        .setStorageBucket(EMU_STORAGE_BUCKET)
                        .setApiKey(apiKey)
                        .setApplicationId(appId)
                        .build();
                active = FirebaseApp.initializeApp(this, emuOpts);
            } else {
                FirebaseApp app = FirebaseApp.initializeApp(this);
                if (app != null || !FirebaseApp.getApps(this).isEmpty()) {
                    active = app != null ? app : FirebaseApp.getInstance();
                }
            }

            if (active != null) {
                firebaseReady = true;
                AppCheckInstaller.installIfEnabled(this, useEmulator);
                FirebaseFirestore db = FirebaseFirestore.getInstance();
                if (useEmulator) {
                    String host = BuildConfig.FIREBASE_EMULATOR_HOST;
                    FirebaseAuth.getInstance().useEmulator(host, BuildConfig.FIREBASE_AUTH_PORT);
                    db.useEmulator(host, BuildConfig.FIREBASE_FIRESTORE_PORT);
                    FirebaseFirestoreSettings settings = new FirebaseFirestoreSettings.Builder(db.getFirestoreSettings())
                            .setPersistenceEnabled(false)
                            .build();
                    db.setFirestoreSettings(settings);
                    FirebaseStorage.getInstance().useEmulator(host, BuildConfig.FIREBASE_STORAGE_PORT);
                    Log.i(TAG, "Firebase Emulators enabled on " + host
                            + " (Auth:" + BuildConfig.FIREBASE_AUTH_PORT
                            + ", Firestore:" + BuildConfig.FIREBASE_FIRESTORE_PORT
                            + ", Storage:" + BuildConfig.FIREBASE_STORAGE_PORT + ")");
                } else {
                    FirebaseFirestoreSettings settings = new FirebaseFirestoreSettings.Builder()
                            .setPersistenceEnabled(true)
                            .build();
                    db.setFirestoreSettings(settings);
                }

                Log.i(TAG, "Firebase initialized successfully for project: "
                        + active.getOptions().getProjectId());
            } else {
                firebaseReady = false;
                Log.w(TAG, "Firebase not configured (google-services.json missing). Running in offline mode.");
            }
        } catch (Exception e) {
            firebaseReady = false;
            Log.w(TAG, "Firebase init skipped: " + e.getMessage());
        }

        AppStore.getInstance().init(this);
    }

    public static boolean isFirebaseReady() {
        return firebaseReady;
    }
}
