'use strict';

/**
 * Server-side maintainable disposable / temporary email domain blocklist.
 * Mirrors and supersedes the client-side pre-check so direct API/REST signups
 * cannot bypass protection.
 */

const DISPOSABLE_DOMAINS = new Set([
  '10minutemail.com',
  '10minutemail.net',
  '10minutemail.org',
  '10minmail.com',
  '20minutemail.com',
  '33mail.com',
  'anonaddy.me',
  'burnermail.io',
  'crazymailing.com',
  'deadaddress.com',
  'discard.email',
  'discardmail.com',
  'disposableemailaddresses.com',
  'dispostable.com',
  'dodgeit.com',
  'dropmail.me',
  'emailondeck.com',
  'fakeinbox.com',
  'fakemail.net',
  'fakemailgenerator.com',
  'getairmail.com',
  'getnada.com',
  'getonemail.com',
  'grr.la',
  'guerrillamail.biz',
  'guerrillamail.com',
  'guerrillamail.de',
  'guerrillamail.info',
  'guerrillamail.net',
  'guerrillamail.org',
  'guerrillamailblock.com',
  'harakirimail.com',
  'inboxalias.com',
  'inboxbear.com',
  'inboxkitten.com',
  'incognitomail.org',
  'jetable.org',
  'mailcatch.com',
  'maildrop.cc',
  'mailexpire.com',
  'mailinator.com',
  'mailinator.net',
  'mailinator.org',
  'mailinator2.com',
  'mailnesia.com',
  'mailnull.com',
  'mailsac.com',
  'mailtemp.info',
  'mintemail.com',
  'minuteinbox.com',
  'mohmal.com',
  'moakt.com',
  'mytemp.email',
  'nada.email',
  'nada.ltd',
  'nowmymail.com',
  'pokemail.net',
  'sharklasers.com',
  'spam4.me',
  'spambox.us',
  'spamgourmet.com',
  'spamherelots.com',
  'spamhole.com',
  'temp-mail.io',
  'temp-mail.org',
  'tempail.com',
  'tempemail.net',
  'tempinbox.com',
  'tempmail.com',
  'tempmail.de',
  'tempmail.net',
  'tempmailaddress.com',
  'tempr.email',
  'throwawaymail.com',
  'tmpmail.net',
  'tmpmail.org',
  'trash-mail.com',
  'trashmail.at',
  'trashmail.com',
  'trashmail.de',
  'trashmail.me',
  'trashmail.net',
  'wegwerfmail.de',
  'yopmail.com',
  'yopmail.fr',
  'yopmail.net',
]);

// Suspicious keyword patterns for throwaway subdomains (e.g., foo.mailinator.com)
function normalizeEmail(raw) {
  if (typeof raw !== 'string') return '';
  return raw.trim().toLowerCase();
}

function isValidEmailSyntax(email) {
  const normalized = normalizeEmail(email);
  if (!normalized || normalized.length > 254) return false;
  // Practical RFC-compliant regex rejecting consecutive dots and missing TLD
  const re = /^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/;
  if (!re.test(normalized)) return false;
  const parts = normalized.split('@');
  if (parts.length !== 2) return false;
  const [local, domain] = parts;
  if (!local || local.length > 64 || local.startsWith('.') || local.endsWith('.') || local.includes('..')) {
    return false;
  }
  const tld = domain.split('.').pop();
  return Boolean(tld && tld.length >= 2);
}

function extractDomain(email) {
  const normalized = normalizeEmail(email);
  const idx = normalized.lastIndexOf('@');
  return idx >= 0 ? normalized.slice(idx + 1) : '';
}

function isDisposableEmail(email) {
  const domain = extractDomain(email);
  if (!domain) return false;
  if (DISPOSABLE_DOMAINS.has(domain)) return true;
  // Subdomain matching: e.g., sub.mailinator.com
  for (const blocked of DISPOSABLE_DOMAINS) {
    if (domain.endsWith('.' + blocked)) return true;
  }
  return false;
}

function validateRegistrationEmail(rawEmail) {
  const email = normalizeEmail(rawEmail);
  if (!isValidEmailSyntax(email)) {
    return {
      allowed: false,
      code: 'invalid-email-syntax',
      reason: 'Please enter a valid email address.',
      normalizedEmail: email,
    };
  }
  if (isDisposableEmail(email)) {
    return {
      allowed: false,
      code: 'disposable-email-blocked',
      reason: 'Disposable or temporary email addresses are not allowed. Please use a permanent personal or work email.',
      normalizedEmail: email,
    };
  }
  return {
    allowed: true,
    code: 'ok',
    reason: '',
    normalizedEmail: email,
  };
}

module.exports = {
  DISPOSABLE_DOMAINS,
  normalizeEmail,
  isValidEmailSyntax,
  extractDomain,
  isDisposableEmail,
  validateRegistrationEmail,
};
