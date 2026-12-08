"use strict";

/**
 * H4 Fail-Closed Production Guard for the Legacy Next.js Web Application.
 *
 * Android (`android/`, package `com.infochain.sss`) is the primary production
 * client. The Next.js web UI (`context/InfoChainContext.jsx`) has not completed
 * v2 migration to the hardened Firestore/Storage architecture and MUST NOT
 * connect to or build against production Firebase (`infochain-d7ec7`) unless
 * an operator explicitly opts in after completing web v2 migration.
 */

const PRODUCTION_PROJECT_IDS = new Set(["infochain-d7ec7"]);
const OPT_IN_ENV_KEY = "NEXT_PUBLIC_ALLOW_LEGACY_WEB_PRODUCTION";
const BUILD_OPT_IN_ENV_KEY = "ALLOW_LEGACY_WEB_PRODUCTION_BUILD";

function isDemoEmulatorProject(projectId) {
  const id = String(projectId || "").trim().toLowerCase();
  return id.startsWith("demo-");
}

function isProductionFirebaseTarget(env = process.env) {
  const projectId = String(env.NEXT_PUBLIC_FIREBASE_PROJECT_ID || "").trim().toLowerCase();
  const bucket = String(env.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET || "").trim().toLowerCase();
  const authDomain = String(env.NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN || "").trim().toLowerCase();

  if (PRODUCTION_PROJECT_IDS.has(projectId)) return true;
  if (bucket.includes("infochain-d7ec7") || authDomain.includes("infochain-d7ec7")) return true;
  // Fail-closed: any configured non-demo Firebase project is treated as live/production
  if (projectId && !isDemoEmulatorProject(projectId)) return true;
  return false;
}

function evaluateLegacyWebFirebaseGuard(env = process.env) {
  const hasCoreConfig = Boolean(
    env.NEXT_PUBLIC_FIREBASE_API_KEY &&
      env.NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN &&
      env.NEXT_PUBLIC_FIREBASE_PROJECT_ID &&
      env.NEXT_PUBLIC_FIREBASE_APP_ID
  );

  if (!hasCoreConfig) {
    return {
      allowed: false,
      blocked: false,
      reason: "Firebase environment variables are not configured (offline/local mode).",
    };
  }

  const optIn = String(env[OPT_IN_ENV_KEY] || "").trim().toLowerCase() === "true";
  const prodTarget = isProductionFirebaseTarget(env);
  const prodNodeEnv = String(env.NODE_ENV || "").trim().toLowerCase() === "production";

  if ((prodTarget || prodNodeEnv) && !optIn) {
    return {
      allowed: false,
      blocked: true,
      reason:
        `[H4 GUARD] Legacy Next.js web app is blocked from connecting to Firebase ` +
        `(projectId=${env.NEXT_PUBLIC_FIREBASE_PROJECT_ID || "unset"}, NODE_ENV=${env.NODE_ENV || "unset"}). ` +
        `Complete web v2 migration and explicitly set ${OPT_IN_ENV_KEY}=true to opt in.`,
    };
  }

  return {
    allowed: true,
    blocked: false,
    reason: optIn
      ? "Explicitly opted in via NEXT_PUBLIC_ALLOW_LEGACY_WEB_PRODUCTION=true."
      : "Allowed for isolated demo-* emulator project in non-production mode.",
  };
}

function assertLegacyWebBuildAllowed(env = process.env, phase = "") {
  const buildOptIn = String(env[BUILD_OPT_IN_ENV_KEY] || "").trim().toLowerCase() === "true";
  const runtimeOptIn = String(env[OPT_IN_ENV_KEY] || "").trim().toLowerCase() === "true";
  const prodTarget = isProductionFirebaseTarget(env);
  const isProdPhase =
    phase === "phase-production-build" ||
    phase === "phase-production-server" ||
    String(env.NODE_ENV || "").trim().toLowerCase() === "production" ||
    String(env.npm_lifecycle_event || "").trim().toLowerCase() === "build";

  if ((prodTarget || isProdPhase) && !(buildOptIn && runtimeOptIn)) {
    throw new Error(
      `[H4 GUARD] Blocked legacy Next.js production build/start ` +
        `(phase=${phase || "unknown"}, projectId=${env.NEXT_PUBLIC_FIREBASE_PROJECT_ID || "unset"}). ` +
        `The legacy Next.js UI has not completed v2 migration to hardened Firestore/Storage rules. ` +
        `After completing web v2 migration, set BOTH ${BUILD_OPT_IN_ENV_KEY}=true and ${OPT_IN_ENV_KEY}=true to opt in.`
    );
  }
  return true;
}

module.exports = {
  PRODUCTION_PROJECT_IDS,
  OPT_IN_ENV_KEY,
  BUILD_OPT_IN_ENV_KEY,
  isDemoEmulatorProject,
  isProductionFirebaseTarget,
  evaluateLegacyWebFirebaseGuard,
  assertLegacyWebBuildAllowed,
};
