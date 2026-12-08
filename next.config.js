const path = require("path");
const { assertLegacyWebBuildAllowed, isProductionFirebaseTarget } = require("./lib/legacyWebGuard");

/** @type {(phase: string) => import('next').NextConfig} */
module.exports = (phase) => {
  // H4: Fail-closed build & server guard preventing accidental production rollout
  // of the legacy Next.js client against infochain-d7ec7 without explicit opt-in.
  if (
    phase === "phase-production-build" ||
    phase === "phase-production-server" ||
    isProductionFirebaseTarget(process.env)
  ) {
    assertLegacyWebBuildAllowed(process.env, phase);
  }

  return {
    reactStrictMode: true,
    outputFileTracingRoot: path.join(__dirname),
    images: {
      unoptimized: true,
    },
  };
};
