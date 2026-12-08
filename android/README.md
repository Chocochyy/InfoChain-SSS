# InfoChain-SSS Native Android App (Java + XML + Firebase)

Native Android implementation of **InfoChain-SSS** built on the **Wispdroid** Gradle starter template (`com.infochain.sss`).

## Stack
- **Language:** Java 17 (zero Kotlin)
- **UI:** Android XML Views + Material Components + ViewPager2
- **Gradle / SDK:** Gradle 8.5, AGP 8.2.2, `minSdk 24`, `compileSdk 34`, `targetSdk 34`
- **Firebase:** Firebase BoM (`firebase-auth`, `firebase-firestore`, `firebase-storage`) + Google Sign-In

## Firebase Setup (Required for Live Cloud Sync)
1. In Firebase Console (`infochain-d7ec7`), register an Android app with package name **`com.infochain.sss`**.
2. Add your debug SHA-1 fingerprint (run `.\gradlew.bat signingReport` to get it) if using Google Sign-In.
3. Download `google-services.json` and place it at `android/app/google-services.json` (gitignored; see `android/app/google-services.json.example`).
4. Ensure **Email/Password** & **Google** Auth, **Cloud Firestore** (using root `firestore.rules`), and **Firebase Storage** (using root `storage.rules`) are enabled in Firebase Console.

## Build & Install
```powershell
cd android
.\gradlew.bat assembleDebug
```
Debug APK output:
`android/app/build/outputs/apk/debug/app-debug.apk`

To install on a connected device via ADB:
```powershell
.\gradlew.bat installDebug
```
