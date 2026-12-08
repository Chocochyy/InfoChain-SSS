import { initializeApp, getApps, getApp } from "firebase/app";
import { getFirestore } from "firebase/firestore";
import { getAuth, GoogleAuthProvider } from "firebase/auth";
import { getStorage } from "firebase/storage";
import guardModule from "./legacyWebGuard.js";

const { evaluateLegacyWebFirebaseGuard } = guardModule;

// Explicit NEXT_PUBLIC_* accesses ensure Next.js client bundling preserves every value
const envSnapshot = {
  NODE_ENV: process.env.NODE_ENV,
  NEXT_PUBLIC_FIREBASE_API_KEY: process.env.NEXT_PUBLIC_FIREBASE_API_KEY,
  NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN: process.env.NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN,
  NEXT_PUBLIC_FIREBASE_PROJECT_ID: process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID,
  NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET: process.env.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET,
  NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID: process.env.NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID,
  NEXT_PUBLIC_FIREBASE_APP_ID: process.env.NEXT_PUBLIC_FIREBASE_APP_ID,
  NEXT_PUBLIC_ALLOW_LEGACY_WEB_PRODUCTION: process.env.NEXT_PUBLIC_ALLOW_LEGACY_WEB_PRODUCTION,
};

const firebaseConfig = {
  apiKey: envSnapshot.NEXT_PUBLIC_FIREBASE_API_KEY,
  authDomain: envSnapshot.NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN,
  projectId: envSnapshot.NEXT_PUBLIC_FIREBASE_PROJECT_ID,
  storageBucket: envSnapshot.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: envSnapshot.NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID,
  appId: envSnapshot.NEXT_PUBLIC_FIREBASE_APP_ID,
};

export const firebaseGuardStatus = evaluateLegacyWebFirebaseGuard(envSnapshot);
export const firebaseBlockedByGuard = firebaseGuardStatus.blocked;
export const isFirebaseConfigured = firebaseGuardStatus.allowed;

let app = null;
let db = null;
let auth = null;
let storage = null;
let googleProvider = null;

if (firebaseGuardStatus.blocked) {
  console.error(firebaseGuardStatus.reason);
} else if (isFirebaseConfigured) {
  try {
    app = getApps().length > 0 ? getApp() : initializeApp(firebaseConfig);
    db = getFirestore(app);
    auth = getAuth(app);
    storage = getStorage(app);
    googleProvider = new GoogleAuthProvider();
    googleProvider.setCustomParameters({ prompt: "select_account" });
  } catch (err) {
    console.error("Firebase initialization failed:", err);
  }
}

export { app, db, auth, storage, googleProvider };
