# InfoChain-SSS — Runbook Deploy Tahap A (Pre-Deploy Hardening)

> **PERINGATAN KERAS**: Dokumen ini adalah **rencana operasional**. **JANGAN** menjalankan perintah `firebase deploy` apa pun sebelum mendapat persetujuan eksplisit dari pemilik project (`infochain-d7ec7`) dan sebelum APK baru mencapai adopsi yang aman.

---

## 1. Prasyarat Sebelum Deploy Rules

1. **Verifikasi Emulator Lokal Lolos**:
   ```powershell
   cd rules-tests
   npm run test:rules
   ```
   Pastikan `UNEXPECTED_FAIL=0` pada emulator `demo-infochain-sss`.
2. **Rilis APK Tahap A Terlebih Dahulu (WAJIB SEBELUM DEPLOY RULES)**:
   - APK lama **akan gagal** pada rules Tahap A (baca anonim sebelum login, penulisan `ledger` sebelum `infos` tanpa `WriteBatch`, `infos.create` dengan `authorEmail` / tanpa `serverCreatedAt`, dan upload Storage ke path lama `updates/{infoId}/...`).
   - Pastikan APK baru (`versionCode` dinaikkan) sudah didistribusikan ke pengguna.
   - Terapkan mekanisme **forced update / minimum version check** (misalnya via Firebase Remote Config `min_supported_version_code`) dan tunggu adopsi pengguna sebelum rules di-deploy.
3. **Backup Rules Produksi Saat Ini**:
   - Buka **Firebase Console → `infochain-d7ec7` → Firestore Database → Rules**, salin isi rules aktif ke `backups/firestore.rules.pre-tahap-a.bak`.
   - Buka **Firebase Console → `infochain-d7ec7` → Storage → Rules**, salin isi rules aktif ke `backups/storage.rules.pre-tahap-a.bak`.
   - (Atau simpan snapshot via Firebase Console revision history.)

---

## 2. Urutan Deploy (JANGAN JALANKAN TANPA PERSETUJUAN)

> **STATUS**: `DIBLOKIR — JANGAN JALANKAN TANPA PERSETUJUAN PEMILIK PROJECT`

1. **Pastikan akun CLI login & target project eksplisit**:
   ```powershell
   # JANGAN JALANKAN TANPA PERSETUJUAN
   npx firebase login
   ```
2. **Deploy `firestore.rules` terlebih dahulu**:
   ```powershell
   # JANGAN JALANKAN TANPA PERSETUJUAN
   npx firebase deploy --only firestore:rules --project infochain-d7ec7
   ```
3. **Verifikasi cepat aplikasi Android (login, baca feed, buat post, like/unlike, reply, profil) selama 10–15 menit**.
4. **Deploy `storage.rules` berikutnya**:
   ```powershell
   # JANGAN JALANKAN TANPA PERSETUJUAN
   npx firebase deploy --only storage --project infochain-d7ec7
   ```
   *(Path lama `updates/{infoId}/{legacyFile}` dan `avatars/{userId}/{legacyFile}` tetap `read-only` untuk user yang login selama masa transisi.)*

---

## 3. Prosedur Backup & Rollback Darurat

### Persiapan File Backup (sebelum deploy)
```powershell
New-Item -ItemType Directory -Force -Path backups | Out-Null
# Salin manual isi rules produksi saat ini dari Firebase Console ke:
# - backups/firestore.rules.pre-tahap-a.bak
# - backups/storage.rules.pre-tahap-a.bak
```

### Rollback Cepat (jika kriteria rollback terpenuhi)
- **Opsi 1 (Tercepat — Firebase Console)**:
  - Buka **Firestore Database → Rules → History** → pilih revisi sebelum deploy Tahap A → klik **Restore / Publish**.
  - Buka **Storage → Rules → History** → pilih revisi sebelum deploy Tahap A → klik **Restore / Publish**.
- **Opsi 2 (CLI dari file backup)**:
  ```powershell
  # JANGAN JALANKAN TANPA PERSETUJUAN / HANYA SAAT ROLLBACK DARURAT
  Copy-Item backups\firestore.rules.pre-tahap-a.bak firestore.rules -Force
  npx firebase deploy --only firestore:rules --project infochain-d7ec7

  Copy-Item backups\storage.rules.pre-tahap-a.bak storage.rules -Force
  npx firebase deploy --only storage --project infochain-d7ec7
  ```

---

## 4. Pemantauan Pasca-Deploy & Kriteria Rollback

### Yang Harus Dipantau (0–24 jam pertama)
1. **Firebase Console → Firestore → Usage / Rules Monitor**: lonjakan `Denied requests` (`PERMISSION_DENIED`).
2. **Firebase Console → Storage → Usage**: lonjakan error `403 Forbidden` pada upload/read media.
3. **ADB Logcat pada perangkat uji**:
   ```powershell
   adb logcat -s InfoChainApp:V FirestoreRepository:V StorageRepository:V Firestore:W AndroidRuntime:E
   ```
   Periksa:
   - Tidak ada `PERMISSION_DENIED` pada `subscribeToInfos`, `subscribeToPublicUsers`, `subscribeToLedger`, `subscribeToAchievements` setelah login.
   - Tidak ada `PERMISSION_DENIED` pada `updateInfoAndLedgerBatch` (like, unlike, helpful, verify, reply).
   - Tidak ada crash (`AndroidRuntime:E`) atau retry-loop saat logout / token kedaluwarsa.

### Kriteria Rollback Segera
Lakukan rollback **segera** jika terjadi salah satu kondisi berikut:
- Pengguna dengan **APK baru (Tahap A)** mengalami `PERMISSION_DENIED` pada operasi inti (login/profil, baca feed, buat post, like/unlike, reply, upload avatar/media).
- Rasio `Denied` Firestore/Storage untuk APK baru melebihi **2%** dalam jendela 15 menit.
- Media lama gagal dimuat (403) oleh user yang sudah login.

---

## 5. Checklist Uji Manual Perangkat — Scenario 12 (Logout & Lifecycle Listener)

Karena teardown listener adalah perilaku client Android (bukan rules emulator), lakukan uji ini di perangkat fisik sebelum deploy:
1. Bersihkan Logcat: `adb logcat -c`.
2. **Login** dengan akun uji → masuk ke `MainActivity` → buka tab Home & Ranking → pastikan feed termuat tanpa `PERMISSION_DENIED`.
3. **Logout** dari tab Profile → verifikasi diarahkan kembali ke `AuthActivity`.
4. Pantau Logcat selama 15–30 detik:
   ```powershell
   adb logcat -d -s FirestoreRepository:V Firestore:W AndroidRuntime:E
   ```
   - Konfirmasi **tidak ada** error `PERMISSION_DENIED` berulang dan **tidak ada** crash (menandakan `stopCloudSync()` benar-benar memanggil `.remove()` pada 4 `ListenerRegistration`).
5. **Login ulang** (baik dengan akun sama maupun akun berbeda) → konfirmasi data feed & profil akun baru termuat bersih tanpa sisa avatar/profil akun sebelumnya.
6. **Uji `PERMISSION_DENIED` / Token Kedaluwarsa**:
   - Saat listener menerima `PERMISSION_DENIED` (atau koneksi terputus), pastikan `AppStore` hanya menandai `connError = true` dan menampilkan banner peringatan di `MainActivity` tanpa crash atau infinite retry-loop.

---

## 6. Risiko Sisa yang Masih Terbuka Setelah Tahap A (Honest Risk Register)

| No | Risiko Sisa | Severity | Penyebab | Solusi Target |
|---|---|---|---|---|
| 1 | **Fabrication achievement & poin achievement (+115 pts)** | **KRITIS** | `achievements` dan `ledger` (`type=='achievement'`) masih ditulis dari client | Tahap B: pindahkan ke Cloud Functions (Admin SDK) & kunci `allow write: if false` |
| 2 | **Impersonasi & penimpaan isi reply di embedded map** | **TINGGI** | `infos.replies` memakai key dinamis `r<ms>`; `rules.Set` CEL tidak bisa mengindeks key dinamis | Tahap B: pindahkan ke subkoleksi `infos/{infoId}/replies/{replyId}` |
| 3 | **Kebocoran email melalui `userKey` (`u_<email>`) ke sesama user login** | **TINGGI** | ID dokumen `users`/`achievements` dan field `authorKey`/`likes` masih memakai email tersanitasi | Tahap B: migrasi `userKey` → `request.auth.uid` dengan skrip Admin SDK |
| 4 | **Akun Email/Password belum wajib verifikasi email di rules** | **TINGGI** | `email_verified == true` sengaja ditunda sampai UI gerbang verifikasi email dirilis | Tahap B: tambah layar verifikasi + `reloadAndRefreshToken()`, lalu aktifkan `email_verified == true` |
| 5 | **Belum ada Firebase App Check** | **SEDANG** | SDK App Check belum dipasang dan enforcement belum diaktifkan | Tahap B: integrasi `firebase-appcheck-playintegrity` + debug provider |
| 6 | **Media yatim saat post dihapus & penghapusan akun Google Play** | **SEDANG** | Penghapusan file Storage dilakukan best-effort dari client; belum ada endpoint hapus akun penuh | Tahap B: Cloud Function `onDelete` pada `infos` + callable Admin SDK untuk hapus akun |
