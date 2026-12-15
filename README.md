# InfoChain-SSS (Android)

Native Android application for **InfoChain**, a local community updates network built around the **SSS Concept** (*Somebody + Somewhere + Right Time = Knows Something*).

> **Android APK only** — pre-built APKs are published on the [GitHub Releases](https://github.com/Chocochyy/InfoChain-SSS/releases) page.

---

## Key Features

- **5-Tab Mobile Navigation:**
  - **Home:** Real-time local updates feed with category filters (`Road Closure`, `Flood & Weather`, `Accident`, `Road Maintenance`, `Public Event`, `Emergency`).
  - **Explore:** Instant search across updates by keyword, category, and location.
  - **Ranking:** Community leaderboard (`Overall`, `Reporters`, `Helpers`, `Verifiers`), 6 reputation levels, contribution stats, and 7 unlockable achievements.
  - **Updates:** Personalized SSS feed matched to your saved area, time preference, and selected categories.
  - **Profile:** Avatar upload, display name, area, time preference, category interests, and personal report history.
- **Rich Media Reports:** Post local updates with photo capture/gallery picker, audio recording, or video recording, with media upload support via Cloudinary (unsigned preset) or Firebase Storage.
- **Authentication & Verification:** Email/Password sign-up with email verification screen (`EmailVerificationActivity`) and Google Sign-In via Firebase Authentication.
- **Community Verification & Lifecycle:** Report statuses (`OPEN`, `CONFIRMED`, `IN_PROGRESS`, `RESOLVED`, `INVALID`, `EXPIRED`, `TAKEN_DOWN`), peer replies, confirmations, and helpful marks.
- **Post Reporting & Safety Moderation:**
  - Users can report violent, abusive, graphic, or harmful posts directly from feed cards (`InfoAdapter`) or post details (`UpdateDetailActivity`) with standardized violation reasons and details.
  - Pre-submission safety screening (`ContentModerationHelper`) warns users drafting violent/abusive content and automatically flags submitted risky posts to the Admin Moderation queue.
  - **Admin Moderation Dashboard (`AdminDashboardActivity`):** Accessible from the top bar shield icon and Profile tab for admin accounts (`users/{userKey}.role == "admin"` or Firebase Auth `admin: true` claim). Admins can review issue/violence reports, perform **soft takedowns** (hiding posts from public feeds, redacting author view, and recording an audit trail), **restore** or **permanently delete** posts, and **disable or reactivate** offending user accounts (`AccountDisabledActivity` immediately locks out disabled accounts).

---

## Tech Stack

- **Platform:** Native Android (`com.infochain.sss`)
- **Language:** Java 17
- **UI:** Android XML Views, Material Components `1.11.0`, ConstraintLayout, RecyclerView, ViewPager2, SwipeRefreshLayout
- **Build System:** Gradle `8.5` (Wrapper), Android Gradle Plugin `8.2.2`
- **SDK Targets:** `minSdk 24`, `compileSdk 34`, `targetSdk 34`
- **Backend Services:** Firebase Android BoM `33.1.2` (Authentication, Cloud Firestore with offline persistence, Storage, App Check), Google Play Services Auth `21.2.0`
- **Media & Images:** Glide `4.16.0`, Cloudinary unsigned upload support (`StorageRepository`)
- **Testing:** JUnit `4.13.2` (unit tests), AndroidX Test (`androidTest`)

---

## Install Pre-built APK

1. Open [GitHub Releases](https://github.com/Chocochyy/InfoChain-SSS/releases) and download the latest `InfoChain-SSS-v*.apk`.
2. Transfer or download the APK onto an Android device running **Android 7.0 (API 24) or higher**.
3. Allow installation from unknown sources if prompted, then install and open **InfoChain**.

---

## Build from Source

### Prerequisites

- **JDK 17**
- **Android Studio** (or Android SDK command-line tools with API 34 platform and build-tools installed)
- A **Firebase project** configured for package name `com.infochain.sss`

### 1. Clone the Repository

```bash
git clone https://github.com/Chocochyy/InfoChain-SSS.git
cd InfoChain-SSS
```

### 2. Configure Firebase (`google-services.json`)

1. In the [Firebase Console](https://console.firebase.google.com/), add an Android app with package name **`com.infochain.sss`**.
2. Add your debug SHA-1 fingerprint if using Google Sign-In (`./gradlew signingReport` or `.\gradlew.bat signingReport`).
3. Download `google-services.json` and place it at:
   ```text
   app/google-services.json
   ```
   *(This file is gitignored; see `app/google-services.json.example` for reference.)*
4. Enable **Firebase Authentication** (Email/Password and Google) and **Cloud Firestore** in your Firebase project.

> **Offline fallback:** If `google-services.json` is missing or Firebase fails to initialize, `InfoChainApp` logs a warning and starts in local offline mode.

### 3. Optional Gradle Properties

You can override build flags via `-P` on the Gradle command line or in `gradle.properties` (defaults are defined in `app/build.gradle`):

| Property | Default | Description |
| --- | --- | --- |
| `cloudinaryCloudName` | *(configured in `app/build.gradle`)* | Cloudinary cloud name for unsigned media/avatar uploads |
| `cloudinaryUploadPreset` | *(configured in `app/build.gradle`)* | Cloudinary unsigned upload preset |
| `useFirebaseEmulator` | `false` | Route debug builds to local Firebase Emulators |
| `enableAppCheck` | `false` (debug), `true` (release) | Toggle Firebase App Check in debug builds |
| `firebaseEmulatorHost` | `127.0.0.1` | Emulator host address when `useFirebaseEmulator=true` |
| `firebaseAuthPort` | `9099` | Auth Emulator port |
| `firebaseFirestorePort` | `8080` | Firestore Emulator port |
| `firebaseStoragePort` | `9199` | Storage Emulator port |

### 4. Build the APK

**Linux / macOS:**

```bash
./gradlew assembleDebug
```

**Windows (PowerShell / CMD):**

```powershell
.\gradlew.bat assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

To install directly onto a connected Android device via ADB:

```bash
./gradlew installDebug
```

---

## Testing

Run the local JUnit 4 unit test suite (`ContributionEngineTest`, `ModelAndUtilTest`, `ModerationTest`):

```bash
./gradlew testDebugUnitTest
```

Run instrumentation tests on a connected device/emulator (requires Firebase Emulator when running `EmulatorEndToEndInstrumentedTest`):

```bash
./gradlew connectedDebugAndroidTest -PuseFirebaseEmulator=true
```

---

## Project Structure

```text
InfoChain-SSS/
├── app/
│   ├── build.gradle                     # App module config, BuildConfig flags, dependencies
│   ├── google-services.json.example     # Firebase config template
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # Activities, permissions, FileProvider
│       │   ├── java/com/infochain/sss/
│       │   │   ├── InfoChainApp.java    # Application bootstrap (Firebase + AppStore)
│       │   │   ├── data/
│       │   │   │   ├── engine/          # ContributionEngine (points, levels, achievements)
│       │   │   │   ├── model/           # InfoItem, PostReport, ReplyItem, UserProfile, ...
│       │   │   │   └── repository/      # AppStore, AuthRepository, FirestoreRepository, StorageRepository
│       │   │   ├── ui/
│       │   │   │   ├── admin/           # AdminDashboardActivity (reports, takedowns, account disable)
│       │   │   │   ├── auth/            # AuthActivity, EmailVerificationActivity, AccountDisabledActivity
│       │   │   │   ├── main/            # MainActivity + Home, Explore, Ranking, Updates, Profile fragments
│       │   │   │   ├── post/            # AddUpdateActivity (camera/audio/video capture + safety check)
│       │   │   │   ├── detail/          # UpdateDetailActivity (replies, confirmations, post reporting)
│       │   │   │   └── common/          # InfoAdapter, PostReportDialogHelper
│       │   │   └── util/                # Constants, ContentModerationHelper, DateTimeUtils, ReportFormValidator, UiUtils
│       │   └── res/                     # XML layouts, drawables, menus, colors, strings, themes
│       ├── debug/                       # Debug App Check & network security config
│       ├── release/                     # Release Play Integrity App Check
│       ├── test/                        # JUnit 4 unit tests
│       └── androidTest/                 # Android instrumentation tests
├── gradle/                              # Gradle Wrapper files
├── build.gradle                         # Top-level plugin declarations
├── gradle.properties                    # AndroidX & JVM heap settings
├── settings.gradle                      # Gradle repositories & module includes
├── gradlew / gradlew.bat                # Gradle Wrapper scripts
└── README.md
```

---

## Admin Setup & Firestore Security Rules

1. **Grant Admin Access:** In Firebase Console → Firestore Database → `users/{userKey}`, add string field `role: "admin"` on your admin user document (or set Firebase Auth custom claim `{ "admin": true }`).
2. **Firestore Security Rules for Moderation:** Ensure your Firebase project's Firestore Rules include:
   - `isAdmin()`: `request.auth.token.admin == true || get(/databases/$(database)/documents/users/$(myUserKey())).data.role == 'admin'`
   - `isNotDisabled()`: `!(get(/databases/$(database)/documents/users/$(myUserKey())).data.get('disabled', false) == true)`
   - `postReports/{reportId}`: `allow create: if isVerifiedUser() && isNotDisabled() && request.resource.data.reporterUid == request.auth.uid;` and `allow read, update, delete: if isAdmin();` (plus `allow read: if isVerifiedUser() && resource.data.reporterUid == request.auth.uid;`)
   - `infos/{infoId}`: allow admins (`isAdmin()`) to `update` moderation fields (`takenDown`, `moderationStatus`, `lifecycleStatus`, `takedownReason`, `takenDownBy`, `takenDownByKey`, `takenDownAt`, `moderationHistory`, `updatedAt`, `serverUpdatedAt`) and `delete` posts.
   - `users/{userKey}`: allow admins (`isAdmin()`) to `update` account suspension fields (`disabled`, `disabledReason`, `disabledAt`, `disabledBy`, `disabledByKey`, `updatedAt`, `serverUpdatedAt`) while preventing non-admins from modifying `role` or `disabled*`.
