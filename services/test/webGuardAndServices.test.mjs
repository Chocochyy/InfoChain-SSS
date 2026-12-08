import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { createRequire } from "node:module";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, "../..");
const require = createRequire(import.meta.url);

const {
  OPT_IN_ENV_KEY,
  BUILD_OPT_IN_ENV_KEY,
  isProductionFirebaseTarget,
  evaluateLegacyWebFirebaseGuard,
  assertLegacyWebBuildAllowed,
} = require("../../lib/legacyWebGuard.js");

const nextConfigFactory = require("../../next.config.js");

const PROD_ENV = {
  NODE_ENV: "development",
  NEXT_PUBLIC_FIREBASE_API_KEY: "AIzaFakeKey",
  NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN: "infochain-d7ec7.firebaseapp.com",
  NEXT_PUBLIC_FIREBASE_PROJECT_ID: "infochain-d7ec7",
  NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET: "infochain-d7ec7.firebasestorage.app",
  NEXT_PUBLIC_FIREBASE_APP_ID: "1:123456:web:abcdef",
};

const DEMO_ENV = {
  NODE_ENV: "development",
  NEXT_PUBLIC_FIREBASE_API_KEY: "demo-key",
  NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN: "demo-infochain-sss.firebaseapp.com",
  NEXT_PUBLIC_FIREBASE_PROJECT_ID: "demo-infochain-sss",
  NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET: "demo-infochain-sss.appspot.com",
  NEXT_PUBLIC_FIREBASE_APP_ID: "1:demo:web:123",
};

test("H4-1: Guard blocks legacy Next.js connection to infochain-d7ec7 and any non-demo Firebase project by default", () => {
  assert.equal(isProductionFirebaseTarget(PROD_ENV), true);
  assert.equal(isProductionFirebaseTarget(DEMO_ENV), false);

  const prodGuard = evaluateLegacyWebFirebaseGuard(PROD_ENV);
  assert.equal(prodGuard.allowed, false);
  assert.equal(prodGuard.blocked, true);
  assert.match(prodGuard.reason, /H4 GUARD/);

  // Fail-closed on any other non-demo live Firebase project
  const otherLive = evaluateLegacyWebFirebaseGuard({
    ...PROD_ENV,
    NEXT_PUBLIC_FIREBASE_PROJECT_ID: "another-live-project",
    NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN: "another-live-project.firebaseapp.com",
    NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET: "another-live-project.firebasestorage.app",
  });
  assert.equal(otherLive.allowed, false);
  assert.equal(otherLive.blocked, true);

  // Also fail-closed in NODE_ENV=production without opt-in even if project is demo-*
  const prodNode = evaluateLegacyWebFirebaseGuard({ ...DEMO_ENV, NODE_ENV: "production" });
  assert.equal(prodNode.allowed, false);
  assert.equal(prodNode.blocked, true);

  // Isolated demo-* emulator project in dev mode is allowed
  const demoDev = evaluateLegacyWebFirebaseGuard(DEMO_ENV);
  assert.equal(demoDev.allowed, true);
  assert.equal(demoDev.blocked, false);

  // Unconfigured env runs offline/local mode without blocking
  const emptyEnv = evaluateLegacyWebFirebaseGuard({ NODE_ENV: "development" });
  assert.equal(emptyEnv.allowed, false);
  assert.equal(emptyEnv.blocked, false);

  // Explicit opt-in allows connection after web v2 migration
  const optedIn = evaluateLegacyWebFirebaseGuard({
    ...PROD_ENV,
    NODE_ENV: "production",
    [OPT_IN_ENV_KEY]: "true",
  });
  assert.equal(optedIn.allowed, true);
  assert.equal(optedIn.blocked, false);
});

test("H4-2: next.config.js fails closed on production build or production Firebase target without explicit opt-in", () => {
  const saved = { ...process.env };
  try {
    // Default production build MUST throw
    delete process.env[OPT_IN_ENV_KEY];
    delete process.env[BUILD_OPT_IN_ENV_KEY];
    delete process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID;
    assert.throws(
      () => nextConfigFactory("phase-production-build"),
      /H4 GUARD/
    );

    // Dev server targeting infochain-d7ec7 without opt-in MUST throw
    process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID = "infochain-d7ec7";
    assert.throws(
      () => nextConfigFactory("phase-development-server"),
      /H4 GUARD/
    );

    // Only setting one of the two opt-in flags still fails closed
    process.env[BUILD_OPT_IN_ENV_KEY] = "true";
    assert.throws(
      () => nextConfigFactory("phase-production-build"),
      /H4 GUARD/
    );

    // Setting BOTH explicit opt-in flags permits production build
    process.env[OPT_IN_ENV_KEY] = "true";
    const cfg = nextConfigFactory("phase-production-build");
    assert.equal(cfg.reactStrictMode, true);
  } finally {
    for (const k of Object.keys(process.env)) {
      if (!(k in saved)) delete process.env[k];
    }
    Object.assign(process.env, saved);
  }
});

test("H4-3: lib/firebase.js refuses to initialize Firebase App when pointed at infochain-d7ec7 without opt-in", async () => {
  const saved = { ...process.env };
  try {
    Object.assign(process.env, PROD_ENV);
    delete process.env[OPT_IN_ENV_KEY];
    const modUrl = pathToFileURL(path.join(ROOT, "lib/firebase.js")).href + `?t=${Date.now()}`;
    const fb = await import(modUrl);
    assert.equal(fb.firebaseBlockedByGuard, true);
    assert.equal(fb.isFirebaseConfigured, false);
    assert.equal(fb.app, null);
    assert.equal(fb.db, null);
    assert.equal(fb.auth, null);
    assert.equal(fb.storage, null);
  } finally {
    for (const k of Object.keys(process.env)) {
      if (!(k in saved)) delete process.env[k];
    }
    Object.assign(process.env, saved);
  }
});

test("H4-4: Web storage upload validator resolves audio/webm mismatch and aligns 1:1 with storage.rules", async () => {
  const constantsUrl = pathToFileURL(path.join(ROOT, "lib/constants.js")).href;
  const { AUDIO_MIME_CANDIDATES } = await import(constantsUrl);

  // Extract pure functions from services/storageService.js by checking contracts directly via dynamic import
  // Note: services/storageService.js imports `@/lib/firebase` (Next.js alias), so we evaluate its pure logic
  // by verifying source exports and testing a local ESM shim without Next.js bundler.
  const storageSrc = fs.readFileSync(path.join(ROOT, "services/storageService.js"), "utf8");
  assert.doesNotMatch(storageSrc, /convertBlobToBase64|readAsDataURL/, "storageService must not fall back to base64 data URLs");

  const stripped = storageSrc
    .replace(/import[\s\S]*?from\s+"firebase\/storage";\s*/g, "")
    .replace(/import[\s\S]*?from\s+"@\/lib\/firebase";\s*/g, "const auth = null; const storage = null; const ref = () => {}; const uploadBytes = async () => {}; const getDownloadURL = async () => {}; const deleteObject = async () => {};");
  const mod = await import(`data:text/javascript;base64,${Buffer.from(stripped).toString("base64")}`);

  // Every AUDIO_MIME_CANDIDATE in lib/constants.js must pass storage validator & match storage.rules regex!
  assert.ok(AUDIO_MIME_CANDIDATES.length >= 2);
  for (const cand of AUDIO_MIME_CANDIDATES) {
    const res = mod.validateAndResolveMediaUpload({
      infoId: "info_web_1",
      kind: "audio",
      mimeType: cand,
      sizeBytes: 12000,
      uid: "uid-alice",
      nowMs: 1700000000000,
    });
    assert.match(res.path, /^updates\/uid-alice\/info_web_1\/audio_1700000000000\.(m4a|aac|mp3|mp4)$/);
    assert.match(res.contentType, /^audio\/(mp4|m4a|x-m4a|aac|mpeg|3gpp)$/);
    assert.equal(res.customMetadata.ownerUid, "uid-alice");
    assert.equal(res.customMetadata.infoId, "info_web_1");
  }

  // audio/webm and audio/ogg MUST be rejected (prevents storage.rules filename/MIME mismatch)
  assert.throws(
    () => mod.validateAndResolveMediaUpload({ infoId: "i1", kind: "audio", mimeType: "audio/webm;codecs=opus", sizeBytes: 5000, uid: "uid-alice" }),
    /Unsupported audio format/
  );
  assert.throws(
    () => mod.validateAndResolveMediaUpload({ infoId: "i1", kind: "audio", mimeType: "audio/ogg", sizeBytes: 5000, uid: "uid-alice" }),
    /Unsupported audio format/
  );

  // Zero-byte and oversized uploads rejected
  assert.throws(
    () => mod.validateAndResolveMediaUpload({ infoId: "i1", kind: "photo", mimeType: "image/jpeg", sizeBytes: 0, uid: "uid-alice" }),
    /empty/i
  );
  assert.throws(
    () => mod.validateAndResolveMediaUpload({ infoId: "i1", kind: "audio", mimeType: "audio/mp4", sizeBytes: 6 * 1024 * 1024, uid: "uid-alice" }),
    /5 MB/
  );

  // Video with codecs parameter strips codecs cleanly and uses valid storage.rules path
  const vid = mod.validateAndResolveMediaUpload({
    infoId: "info_vid_1",
    kind: "video",
    mimeType: "video/webm;codecs=vp9,opus",
    sizeBytes: 500000,
    uid: "uid-alice",
    nowMs: 1700000000001,
  });
  assert.equal(vid.path, "updates/uid-alice/info_vid_1/video_1700000000001.webm");
  assert.equal(vid.contentType, "video/webm");

  // Avatar path uses avatars/{uid}/profile.{ext}
  const av = mod.validateAndResolveMediaUpload({
    infoId: null,
    kind: "avatar",
    mimeType: "image/png",
    sizeBytes: 10000,
    uid: "uid-alice",
  });
  assert.equal(av.path, "avatars/uid-alice/profile.png");
  assert.equal(av.contentType, "image/png");
});

test("H4-5: Web firestoreService & authService contracts match hardened rules (no client ledger/email writes)", () => {
  const fsSrc = fs.readFileSync(path.join(ROOT, "services/firestoreService.js"), "utf8");
  assert.match(fsSrc, /email:\s*deleteField\(\)/, "savePublicUserDocument must scrub email field");
  assert.match(fsSrc, /serverUpdatedAt:\s*serverTimestamp\(\)/, "writes must include serverUpdatedAt");
  assert.match(fsSrc, /saveLedgerTransaction[\s\S]*deprecated/, "ledger client write must be guarded no-op");
  assert.match(fsSrc, /saveUserAchievement[\s\S]*deprecated/, "achievement client write must be guarded no-op");

  const authSrc = fs.readFileSync(path.join(ROOT, "services/authService.js"), "utf8");
  assert.match(authSrc, /sendEmailVerification\(credential\.user\)/, "registerWithEmail must send verification email");
  assert.match(authSrc, /export function isEmailVerifiedOrOAuth/, "authService must export verification helper");
});
