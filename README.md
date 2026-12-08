# InfoChain — Local Updates Network (SSS Concept)

> Powered by the **SSS Concept** (*Somebody + Somewhere + Right Time = Knows Something*) — built with **Next.js (App Router)**, **JavaScript (JSX)**, and **Firebase** (Firestore, Authentication, Storage).

---

## Tech Stack

- **Framework:** Next.js (App Router) with React 19
- **Language:** JavaScript (JSX) — no TypeScript
- **Database:** Firebase Firestore (real-time `onSnapshot` sync with offline/local fallback)
- **Authentication:** Firebase Authentication (Email/Password & Google Sign-In)
- **File & Media Storage:** Firebase Storage (photos, audio recordings, video recordings, profile avatars)
- **Styling:** Custom CSS (`app/globals.css`)

---

## Features

- **5-Page App Router Navigation:**
  - **Home (`/`):** Hero metrics, category filters, and real-time local updates feed.
  - **Explore (`/explore`):** Instant keyword, category, and location search.
  - **Ranking (`/ranking`):** Weekly / Monthly / All-Time leaderboard podium, Reputation Titles, 7-day Contribution History chart, and Achievement Badges with animated unlock popups.
  - **Updates (`/updates`):** Personalized feed matching your saved area and selected categories (SSS matching).
  - **Profile (`/profile`):** Profile avatar upload (compressed & stored in Firebase Storage), display name, area, time preference, category interests, and personal update history.
- **Post Updates with Rich Media:**
  - Capture photos (front/rear camera switching), record audio with live level meter + pause/resume, and record synchronized video + audio directly in the browser.
  - Media uploads to Firebase Storage with download URLs saved in Firestore.
- **Community Engagement & Fair-Play Contribution Engine:**
  - Upvote (`+2 pts`), Valid Reply (`+5 pts`, anti-spam & cooldown), Helpful Mark (`+10 pts`), Peer Verification (`+15 pts`), and 7 unlockable Achievements.
- **Responsive Desktop & Mobile UX:**
  - Sticky top bar, 3-column desktop layout, mobile bottom navigation bar, floating action button (FAB), and horizontal touch-swipe navigation on mobile.

---

## Project Structure

```text
InfoChain-SSS/
├── app/
│   ├── layout.js          # Root layout + InfoChainProvider + AppShell
│   ├── page.js            # Home route (/)
│   ├── globals.css        # Full application stylesheet
│   ├── explore/page.js    # Explore & search route (/explore)
│   ├── ranking/page.js    # Leaderboard & contribution dashboard (/ranking)
│   ├── updates/page.js    # Personalized SSS updates route (/updates)
│   ├── profile/page.js    # Profile & preferences route (/profile)
│   └── login/page.js      # Dedicated authentication route (/login)
├── components/
│   ├── AchievementPopup.jsx
│   ├── AddInfoModal.jsx
│   ├── AppShell.jsx
│   ├── AuthScreen.jsx
│   ├── Avatar.jsx
│   ├── ContributionDashboard.jsx
│   ├── DetailModal.jsx
│   ├── EmptyState.jsx
│   ├── ExploreView.jsx
│   ├── HomeView.jsx
│   ├── InfoCard.jsx
│   ├── MediaCapture.jsx
│   ├── ProfileView.jsx
│   ├── RankingView.jsx
│   ├── RightColumn.jsx
│   ├── SkeletonFeed.jsx
│   ├── Toast.jsx
│   └── UpdatesView.jsx
├── context/
│   └── InfoChainContext.jsx
├── lib/
│   ├── firebase.js            # Centralized Firebase SDK initialization
│   ├── constants.js           # Categories, points, levels, achievements, helpers
│   └── contributionEngine.js  # Ledger reconciliation, rankings, stats
├── services/
│   ├── authService.js         # Firebase Auth operations
│   ├── firestoreService.js    # Firestore CRUD & real-time listeners
│   └── storageService.js      # Firebase Storage media & avatar uploads
├── public/
├── firestore.rules            # Firestore security rules
├── storage.rules              # Firebase Storage security rules
├── .env.example               # Environment variables template
├── .env.local                 # Local Firebase credentials (gitignored)
├── next.config.js
├── jsconfig.json
├── package.json
├── server.ps1
├── start-server.bat
└── README.md
```

---

## Firebase Setup

1. Create or open your project in the [Firebase Console](https://console.firebase.google.com/).
2. Enable **Authentication** -> **Sign-in method** -> enable **Email/Password** and **Google**.
   - Under **Authentication -> Settings -> Authorized domains**, ensure `localhost` (and your production domain) is listed.
3. Enable **Firestore Database** and deploy the security rules from `firestore.rules`.
4. Enable **Firebase Storage** and deploy the security rules from `storage.rules`.
5. Copy `.env.example` to `.env.local` and set your Firebase Web App credentials:

```env
NEXT_PUBLIC_FIREBASE_API_KEY=...
NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN=...
NEXT_PUBLIC_FIREBASE_PROJECT_ID=...
NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET=...
NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID=...
NEXT_PUBLIC_FIREBASE_APP_ID=...
```

> Never commit `.env.local` or private service account keys to version control.

---

## How to Run

### Option 1: Using the existing Windows launcher
Double-click `start-server.bat` or run:
```powershell
.\server.ps1
```

### Option 2: Using npm directly
```bash
npm install
npm run dev
```

Open `http://localhost:3000` in your browser.

### Production Build
```bash
npm run build
npm start
```
