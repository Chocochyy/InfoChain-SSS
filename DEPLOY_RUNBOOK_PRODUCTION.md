# InfoChain-SSS — Production Firebase Configuration & Deployment Runbook

**Target Firebase Production Project**: `infochain-d7ec7`
**Storage Bucket**: `infochain-d7ec7.firebasestorage.app`
**Android Package**: `com.infochain.sss`
**Isolated Emulator Project**: `demo-infochain-sss` (opt-in debug Gradle flag `-PuseFirebaseEmulator=true`; default is **`false`** so production builds can NEVER accidentally point at an emulator).

> **SAFETY NOTICE**: Nothing in this repository has been auto-deployed to `infochain-d7ec7`. Execute the steps below in order once you approve production rollout.

---

## 1. Root Cause of Production `PERMISSION_DENIED` & False "Offline" Banner

1. **Firestore Rules Not Yet Deployed**: Production `infochain-d7ec7` still had stale/restrictive Firestore rules deployed in Firebase Console (the hardened rules in `firestore.rules` were kept undeployed pending approval).
2. **False "Offline" Indicator (Fixed in Android)**: Previously `AppStore.java` collapsed ALL Firestore listener errors into a single `connError = true` flag and `MainActivity` always rendered `"Offline"`. Now `AppStore.ConnStatus` explicitly differentiates:
   - `LIVE` -> green `"Live"` pill
   - `CONNECTING` -> `"Syncing"` pill
   - `OFFLINE_NETWORK` (verified via `ConnectivityManager` or `UNAVAILABLE`) -> `"Offline"` pill + network error banner
   - `PERMISSION_DENIED` -> `"Access Denied"` pill + exact permission error banner (`Firestore access denied (PERMISSION_DENIED). Confirm your email is verified and Firestore Security Rules are deployed...`)
   - `UNAUTHENTICATED` -> `"Sign In"` pill

---

## 2. Pre-Deployment Firebase Console Checklist

### 2.1 Firebase Authentication & Google Sign-In
- [x] **Debug Google Sign-In Verified Live on Xiaomi `2201117PG`**: Google Sign-In already succeeded in live physical-device testing against `infochain-d7ec7` using the existing `android/app/google-services.json` Web Client ID (`759193797181-4tftt89qsiddnfsppgdd262o5n1hmda9.apps.googleusercontent.com`) and registered debug SHA-1/SHA-256 in Firebase Console. **Do NOT repeat debug SHA registration or modify existing OAuth credentials.**
- [ ] In Firebase Console (`infochain-d7ec7` -> **Authentication -> Sign-in method**):
  - Confirm **Email/Password** and **Google** providers remain enabled.
- [ ] Before Play Store / Release distribution only (**Project Settings -> Your apps -> Android `com.infochain.sss`**):
  - Register your **Release keystore SHA-1 & SHA-256** (debug keystore SHA-1 `37:A8:5F:00:CB:65:B1:84:E6:A4:64:FD:5F:EA:DF:6D:AB:25:E1:CF` and SHA-256 `0D:11:A8:35:4A:68:F6:C8:E5:08:40:AE:D9:EA:82:24:5D:BF:37:0F:FD:2A:6A:A0:16:04:B9:8E:7F:86:CD:68` are already configured).
- [ ] In **Authentication -> Templates -> Email address verification**:
  - Verify sender name, action URL, and spam-friendly wording.

### 2.2 Firebase Billing & Identity Platform (Required for Cloud Functions & Auth Blocking)
- [ ] Upgrade `infochain-d7ec7` to **Blaze (Pay-as-you-go)** plan (required for Cloud Functions v2 `functions/` deployment).
- [ ] Enable **Firebase Authentication with Identity Platform** (required for the server-side `guardUserRegistration` `beforeUserCreated` Auth Blocking Function that blocks disposable emails before account creation).
  - *Honest fallback note*: Until Identity Platform is enabled, `validateEmailEligibility` callable + Android client disposable-domain validation + `firestore.rules` / `storage.rules` `isVerifiedUser()` enforcement still prevent unverified accounts from accessing any Firestore or Storage data, while `beforeUserCreated` requires Identity Platform to intercept raw REST signup calls.

### 2.3 Firebase App Check Phased Rollout Plan & Firestore TTL
- **App Check SDK Preparation (Implemented, Enforcement OFF)**:
  - Android release builds install `PlayIntegrityAppCheckProviderFactory` (`android/app/src/release/java/com/infochain/sss/AppCheckInstaller.java`).
  - Android debug QA builds support opt-in `DebugAppCheckProviderFactory` via `-PenableAppCheck=true` (`android/app/src/debug/java/com/infochain/sss/AppCheckInstaller.java`, skipped on local emulators).
  - **DO NOT enable Production App Check enforcement yet.** Phased rollout steps:
    1. Deploy client build with Play Integrity provider and register release SHA-256 in Play Console / Firebase Console -> App Check.
    2. Monitor **Unenforced (Metrics-only)** request telemetry in Firebase Console -> App Check for Firestore, Storage, Auth, and Functions until verified token rate reaches >99%.
    3. Only after explicit approval and verified Play Integrity telemetry, enable enforcement per service.
- [ ] **M1 — Enable Firestore TTL Policy on `registrationRateLimits.expireAt`**:
  `guardUserRegistration` writes a 24-hour `expireAt` Firestore `Timestamp` on every `registrationRateLimits/{docId}` document. Enable automatic TTL cleanup in production:
  ```powershell
  gcloud firestore fields ttls update expireAt --collection-group=registrationRateLimits --enable-ttl --project=infochain-d7ec7
  ```
- [ ] **M3 — Verify Production Storage Bucket**:
  Confirm `infochain-d7ec7.firebasestorage.app` exists in Firebase Console -> Storage (matches `android/app/google-services.json`, `firestore.rules`, and `functions/src/triggers/infoTriggers.js` `PRODUCTION_STORAGE_BUCKET`).

### 2.4 Legacy Next.js Web Client Decision & Fail-Closed Production Guard (H4)
- **Primary Production Client**: Native Android application (`android/`, package `com.infochain.sss`).
- **Next.js Web App Status (`app/`, `components/`, `context/`, `services/`)**: Legacy companion prototype (no `.env.local` targeting `infochain-d7ec7` is committed).
  - The service layer (`services/authService.js`, `services/firestoreService.js`, `services/storageService.js`) and `lib/constants.js` (`AUDIO_MIME_CANDIDATES`) have been aligned with the hardened Firebase contracts (`sendEmailVerification`, `isEmailVerifiedOrOAuth`, `serverTimestamp()`, `infos/{infoId}/replies` subcollection helpers, UID-scoped Storage paths without base64 fallback, rejection of unsupported `audio/webm`/`audio/ogg`, and guarded no-ops on server-owned `ledger`/`achievements`).
  - **Enforced Fail-Closed Production Guard (`lib/legacyWebGuard.js`, `lib/firebase.js`, `next.config.js`)**:
    - `lib/firebase.js` **refuses to initialize Firebase** (`isFirebaseConfigured = false`, `firebaseBlockedByGuard = true`, `app = null`) whenever pointed at `infochain-d7ec7` (or any non-`demo-*` project / `NODE_ENV=production`) unless `NEXT_PUBLIC_ALLOW_LEGACY_WEB_PRODUCTION=true` is explicitly set.
    - `next.config.js` **throws `[H4 GUARD]` and aborts `next build` / production server startup** unless BOTH `ALLOW_LEGACY_WEB_PRODUCTION_BUILD=true` AND `NEXT_PUBLIC_ALLOW_LEGACY_WEB_PRODUCTION=true` are explicitly set after web v2 UI migration (`context/InfoChainContext.jsx`) is completed and QA-approved.
    - Android Firebase configuration (`android/app/google-services.json`, `android/app/build.gradle`) is completely unaffected.

### 2.5 Reward Policy Clarification, Public Profile Privacy & Node Runtime (M5, M7, L4)
- **M7 — Report-Level Helpful Definition**: Report-level `Helpful` (`infos/{infoId}.helpfulBy`) is explicitly defined as a **non-scoring community appreciation signal (`+0 pts`)**. Points are awarded strictly by Cloud Functions for confirmed reports (`+10`), valid peer comments (`+3`), helpful/progress reply bonuses (`+5`), peer report confirmations (`+3`), and verified resolutions (`+10`).
- **M5 — Public Profile Email Privacy & Remaining `userKey` Migration Risk**:
  - `firestore.rules` strictly **forbids** storing `email` on `users/{userKey}` on both `create` and `update` (`!('email' in data)`). Android `FirestoreRepository.savePublicUser()` and web `savePublicUserDocument()` also attach `FieldValue.delete()` on `email` so existing legacy documents are scrubbed automatically without blocking updates. Existing production documents are **not** modified prior to approval.
  - **Residual Risk (Separate from `email` field block)**: Document IDs in `users/{userKey}` (`u_<sanitized_email>`) remain derived from sanitized email addresses for backward compatibility with existing `infos.authorKey`, `ledger.userKey`, and `userStats/{userKey}`. Verified community users who read `users/{userKey}` can still infer an account's email structure from the document key until a UID-key migration is executed.
  - **Planned Future Non-Destructive Migration (Not Executed Yet)**:
    1. Create opaque `users/{uid}` and `userStats/{uid}` mirror documents via an idempotent Admin SDK backfill script while keeping `users/{userKey}` read-compatible.
    2. Ship an Android release that reads/writes `users/{uid}` and `userStats/{uid}` (using `authorUid` already stored on all reports/replies).
    3. Restrict legacy `users/{userKey}` reads in `firestore.rules` to owner-only once older app builds are retired.
- **L4 — Cloud Functions Node.js Runtime Compatibility (Node 24 Local vs Node 20 Target)**:
  - **Current Configuration**: `functions/package.json` pins `"engines": { "node": "20" }` with `firebase-functions@^5.1.1` and `firebase-admin@^12.7.0`.
  - **Observed Local Behavior**: The developer machine runs host Node `v24.15.0`. Firebase CLI (`firebase-tools@13.35.1`) logs a warning (`Your requested "node" version "20" doesn't match your global version "24". Using node@24 from host.`) and executes local unit/emulator tests cleanly under Node 24; however, Node 24 is **not** a supported Cloud Functions Gen2 production runtime for `firebase-functions@5.x`, and blindly bumping `firebase-functions` to v6+ introduces breaking trigger API changes.
  - **Safe Compatibility Recommendation**:
    1. **Keep `"engines": { "node": "20" }` and `firebase-functions@^5.1.1` for this release** — Cloud Functions Gen2 builds and runs cleanly on Google Cloud's Node 20 LTS runtime with zero breaking changes.
    2. Use **Node 20 LTS** (e.g., via `nvm-windows` / CI runner `node-version: 20`) for final pre-deployment verification and `firebase deploy --only functions` to guarantee 1:1 runtime parity with Cloud Functions Gen2.
    3. Plan any upgrade to Node 22 LTS + `firebase-functions@6.x` as a separate post-launch maintenance PR with full emulator regression verification.

---

## 3. Exact Production Deployment Order & Commands

Run all commands from the repository root (`InfoChain-SSS/`):

### Step 1: Authenticate & Select Production Project
```powershell
firebase login
firebase use infochain-d7ec7
```

### Step 2: Deploy Firestore Indexes First (Non-Breaking)
```powershell
firebase deploy --only firestore:indexes --project infochain-d7ec7
```
Wait for indexes to show **Enabled** in Firebase Console -> Firestore -> Indexes.

### Step 3: Deploy Cloud Functions (Trusted Rewards, Lifecycle, Reply Sync, Registration Guard)
```powershell
cd functions
npm ci
cd ..
firebase deploy --only functions --project infochain-d7ec7
```
Functions deployed:
- `onInfoCreated` (report quality validation & `statusHistory` init — no premature `+10`)
- `onInfoUpdated` (peer confirmation `+3`/`+10`, `OPEN -> CONFIRMED`, community/official resolution `+10`, `INVALID` flag reversal, `userStats` + `achievements` sync)
- `onInfoDeleted` (anti-farming reversal within 24h window + subcollection replies & Storage cleanup)
- `onReplyWritten` (`replyCount` sync, `+3` validated comment, `+5` helpful/progress bonus & safe reversal, `userStats` + `achievements` sync)
- `guardUserRegistration` (`beforeUserCreated` Auth Blocking Function — syntax, disposable email blocklist, rate limit with 24h TTL)
- `validateEmailEligibility` (callable pre-flight check)
- `refreshRollingUserStats` (M6 — daily scheduled Cloud Scheduler Gen2 function rolling over stale 7-day `weeklyPoints` and 30-day `monthlyPoints` in `userStats/{userKey}`)

*(Note: After deploying `guardUserRegistration`, link it in Firebase Console -> Authentication -> Settings -> Blocking functions -> Before account creation if prompted by Firebase CLI.)*

### Step 4: Run Idempotent Legacy Migration (Dry-Run First, Then Live)
Migrates any existing embedded `infos/{infoId}.replies` maps into `infos/{infoId}/replies/{replyId}` without duplicates, backfills lifecycle fields, marks historical legacy `ledger` transactions (`legacy: true`) without deleting or double-awarding, and computes `userStats/{userKey}` + `achievements/{userKey}`:
```powershell
# Authenticate Admin SDK with Google Application Default Credentials or service account:
# $env:GOOGLE_APPLICATION_CREDENTIALS = "path\to\service-account.json"
$env:GCLOUD_PROJECT = "infochain-d7ec7"

# 1. Dry run (no writes):
node functions/scripts/migrateRepliesAndLedger.mjs --dry-run

# 2. Live migration (100% idempotent — safe to re-run):
node functions/scripts/migrateRepliesAndLedger.mjs
```

### Step 5: Deploy Hardened Firestore & Storage Security Rules
```powershell
firebase deploy --only firestore:rules,storage --project infochain-d7ec7
```
Enforces:
- `isVerifiedUser()` (`email_verified == true || google.com`) on ALL Firestore & Storage reads/writes.
- **H1**: Strict report lifecycle transition rules — `INVALID` reports cannot be revived by author writes; `CONFIRMED`, `IN_PROGRESS`, and `RESOLVED` reports cannot be downgraded to `OPEN`; legacy `status` values are allowlisted.
- **H5**: Strict bucket & UID/infoId media URL ownership — report media URLs must match `infochain-d7ec7.firebasestorage.app` (or emulator `demo-infochain-sss.appspot.com`) AND `updates%2F<uid>%2F<infoId>%2F...`; avatar URLs must match the user's own `avatars%2F<uid>%2Fprofile.*` path OR `https://[a-z0-9-]+.googleusercontent.com/...`.
- **L2**: Storage rules validate custom `ownerUid` and `infoId` metadata when supplied, while keeping cross-account reads allowed for verified users.
- `infos/{infoId}/replies/{replyId}` author identity & ownership (`S6` & `T6f` closed), embedded `infos.replies` client writes blocked.
- `ledger/{txId}`, `achievements/{userKey}`, `userStats/{userKey}` strictly server-written (`allow create, update, delete: if false` for clients).

### Step 6: Build & Verify Default Production-Safe Android APK
```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug lintDebug
```
Confirm `BuildConfig.USE_FIREBASE_EMULATOR == false` (default) before installing or releasing.

---

## 4. Rollback Plan

1. **Security Rules Rollback**: In Firebase Console -> Firestore / Storage -> **Rules -> Version History**, restore the previous ruleset snapshot in one click.
2. **Cloud Functions Rollback**: Re-deploy a previous git commit via `firebase deploy --only functions --project infochain-d7ec7` or delete an individual trigger with `firebase functions:delete <name>`.
3. **Migration Safety**: The migration script NEVER deletes legacy embedded `infos.replies` or historical `ledger` documents; legacy data remains intact and readable during and after rollout.
