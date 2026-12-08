import {
  createUserWithEmailAndPassword,
  signInWithEmailAndPassword,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  sendEmailVerification,
  signOut,
  updateProfile,
  onAuthStateChanged,
} from "firebase/auth";
import { auth, googleProvider } from "@/lib/firebase";

/**
 * H4: Matches hardened firestore.rules / storage.rules `isVerifiedUser()` contract:
 * email must be verified OR authenticated via Google OAuth (`google.com`).
 */
export function isEmailVerifiedOrOAuth(user) {
  if (!user) return false;
  if (user.emailVerified === true) return true;
  return Array.isArray(user.providerData)
    && user.providerData.some((p) => p && p.providerId === "google.com");
}

export async function resendVerificationEmail() {
  if (!auth?.currentUser) {
    throw new Error("No signed-in user.");
  }
  await sendEmailVerification(auth.currentUser);
}

export function formatAuthError(err) {
  const code = err?.code || "";
  switch (code) {
    case "auth/email-already-in-use":
      return "This email is already registered. Sign in instead.";
    case "auth/invalid-email":
      return "Please enter a valid email address.";
    case "auth/weak-password":
      return "Password must be at least 6 characters.";
    case "auth/user-not-found":
    case "auth/wrong-password":
    case "auth/invalid-credential":
      return "Email or password is incorrect.";
    case "auth/too-many-requests":
      return "Too many attempts. Please wait a moment and try again.";
    case "auth/popup-closed-by-user":
      return "Google sign-in was cancelled before completing.";
    case "auth/cancelled-popup-request":
      return "Previous sign-in popup was cancelled. Please try again.";
    case "auth/popup-blocked":
      return "Popup was blocked by the browser. Redirecting to Google...";
    case "auth/unauthorized-domain":
      return "This domain or IP is not authorized in Firebase Console (Authentication -> Settings -> Authorized domains). Use localhost or an authorized HTTPS domain.";
    case "auth/operation-not-allowed":
      return "This sign-in method is not enabled in Firebase Console (Authentication -> Sign-in method).";
    case "auth/network-request-failed":
      return "Network error during authentication. Check your internet connection.";
    default:
      return err?.message || "Authentication failed. Please try again.";
  }
}

export async function registerWithEmail(name, email, password) {
  if (!auth) {
    throw new Error("Firebase Authentication is not configured.");
  }
  const credential = await createUserWithEmailAndPassword(auth, email, password);
  if (credential.user && name) {
    await updateProfile(credential.user, { displayName: name });
  }
  if (credential.user && !isEmailVerifiedOrOAuth(credential.user)) {
    await sendEmailVerification(credential.user);
  }
  return credential.user;
}

export async function loginWithEmail(email, password) {
  if (!auth) {
    throw new Error("Firebase Authentication is not configured.");
  }
  const credential = await signInWithEmailAndPassword(auth, email, password);
  return credential.user;
}

export async function loginWithGoogle() {
  if (!auth || !googleProvider) {
    throw new Error("Firebase Authentication is not configured.");
  }
  try {
    const result = await signInWithPopup(auth, googleProvider);
    return result.user;
  } catch (err) {
    if (err?.code === "auth/popup-blocked") {
      await signInWithRedirect(auth, googleProvider);
      return null;
    }
    throw err;
  }
}

export async function resolveGoogleRedirect() {
  if (!auth) return null;
  const result = await getRedirectResult(auth);
  return result?.user || null;
}

export async function updateFirebaseDisplayName(displayName) {
  if (!auth?.currentUser) return;
  await updateProfile(auth.currentUser, { displayName });
}

export async function logoutUser() {
  if (!auth) return;
  await signOut(auth);
}

export function subscribeToAuthState(callback) {
  if (!auth) return () => {};
  return onAuthStateChanged(auth, callback);
}
