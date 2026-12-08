'use strict';

const { beforeUserCreated } = require('firebase-functions/v2/identity');
const { onCall, HttpsError } = require('firebase-functions/v2/https');
const { getFirestore, FieldValue, Timestamp } = require('firebase-admin/firestore');
const crypto = require('crypto');
const {
  validateRegistrationEmail,
  extractDomain,
} = require('../config/disposableDomains');

const RATE_LIMIT_WINDOW_MS = 15 * 60 * 1000; // 15 minutes
const RATE_LIMIT_TTL_MS = 24 * 60 * 60 * 1000; // 24 hours Firestore TTL retention
const MAX_ATTEMPTS_PER_KEY_WINDOW = 10;

// M1: Major public email providers must NEVER be globally rate-limited when IP is missing.
const PUBLIC_EMAIL_DOMAINS = new Set([
  'gmail.com',
  'googlemail.com',
  'outlook.com',
  'hotmail.com',
  'live.com',
  'msn.com',
  'yahoo.com',
  'ymail.com',
  'icloud.com',
  'me.com',
  'mac.com',
  'proton.me',
  'protonmail.com',
  'aol.com',
  'zoho.com',
  'gmx.com',
  'mail.com',
]);

function hashKey(raw) {
  return crypto.createHash('sha256').update(String(raw || 'unknown')).digest('hex').slice(0, 32);
}

/**
 * M1: Computes a safe rate-limiting bucket key.
 * - Uses source IP when available (`ip:<addr>`).
 * - When IP is absent, falls back to normalized email (`email:<addr>`) for major public
 *   email providers (gmail.com, outlook.com, etc.) so unrelated legitimate users are never
 *   globally throttled. Custom private domains fall back to `dom:<domain>`.
 */
function resolveRegistrationRateKey(ipAddress, normalizedEmail) {
  const ip = typeof ipAddress === 'string' ? ipAddress.trim() : '';
  if (ip) return `ip:${ip}`;
  const domain = extractDomain(normalizedEmail);
  if (!domain || PUBLIC_EMAIL_DOMAINS.has(domain)) {
    return `email:${normalizedEmail || 'unknown'}`;
  }
  return `dom:${domain}`;
}

async function checkAndRecordRegistrationRate(db, keyRaw, now = Date.now()) {
  const docId = `reg_${hashKey(keyRaw)}`;
  const ref = db.collection('registrationRateLimits').doc(docId);
  return db.runTransaction(async (t) => {
    const snap = await t.get(ref);
    const data = snap.exists ? snap.data() || {} : {};
    const attempts = Array.isArray(data.attempts)
      ? data.attempts.filter((ts) => typeof ts === 'number' && now - ts < RATE_LIMIT_WINDOW_MS)
      : [];
    if (attempts.length >= MAX_ATTEMPTS_PER_KEY_WINDOW) {
      return { allowed: false, count: attempts.length };
    }
    attempts.push(now);
    t.set(ref, {
      attempts,
      expireAt: Timestamp.fromMillis(now + RATE_LIMIT_TTL_MS),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { allowed: true, count: attempts.length };
  });
}

/**
 * Firebase Authentication Blocking Function (`beforeUserCreated`).
 * Executes server-side BEFORE an account is persisted in Firebase Auth.
 * Blocks invalid syntax, disposable/temporary email domains, and burst signup abuse.
 *
 * NOTE: Production deployment of Auth Blocking Functions requires upgrading
 * Firebase Authentication to Identity Platform (Blaze plan).
 */
const guardUserRegistration = beforeUserCreated(async (event) => {
  const user = event.data || {};
  const email = user.email || '';

  const check = validateRegistrationEmail(email);
  if (!check.allowed) {
    throw new HttpsError('invalid-argument', check.reason, { code: check.code });
  }

  // Enforce burst rate limit per source IP (when available) or safe non-public fallback
  try {
    const db = getFirestore();
    const rateKey = resolveRegistrationRateKey(event.ipAddress, check.normalizedEmail);
    const rate = await checkAndRecordRegistrationRate(db, rateKey);
    if (!rate.allowed) {
      throw new HttpsError(
        'resource-exhausted',
        'Too many registration attempts from this network. Please try again in 15 minutes.'
      );
    }
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    // Do not block legitimate users if rate-limit store has a transient error
  }
});

/**
 * Server-side callable pre-flight validation endpoint (`validateEmailEligibility`).
 * Allows clients to validate against the authoritative server blocklist before
 * calling createUserWithEmailAndPassword, and works even in environments where
 * Identity Platform blocking functions are pending activation.
 */
const validateEmailEligibility = onCall(async (request) => {
  const rawEmail = request.data && request.data.email;
  const check = validateRegistrationEmail(rawEmail);
  return {
    allowed: check.allowed,
    code: check.code,
    reason: check.reason,
    normalizedEmail: check.normalizedEmail,
  };
});

module.exports = {
  PUBLIC_EMAIL_DOMAINS,
  resolveRegistrationRateKey,
  checkAndRecordRegistrationRate,
  guardUserRegistration,
  validateEmailEligibility,
};
