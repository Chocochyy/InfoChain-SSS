'use strict';

/**
 * Central, single-source-of-truth reward, level, achievement, and anti-abuse
 * configuration for InfoChain-SSS.
 *
 * All point values, thresholds, levels, and trust weights live here so product
 * balancing never requires scattering magic numbers across triggers or clients.
 */

const REWARD_POINTS = Object.freeze({
  VALID_REPORT: 10,             // Awarded only once a report passes quality checks AND peer confirmation
  VALID_COMMENT: 3,             // Informative validated comment
  HELPFUL_COMMENT_BONUS: 5,     // Qualified helpful comment bonus (peer threshold)
  VALID_CONFIRMATION: 3,        // Non-author peer confirmation on a valid report
  VERIFIED_PROGRESS_UPDATE: 5,  // Progress update reply confirmed helpful by peer
  RESOLUTION_BONUS: 10,         // Community-confirmed or officially verified resolution
  ORDINARY_POST_LIKE: 0,        // Ordinary likes do not inflate contribution score
  ORDINARY_COMMENT_LIKE: 0,     // Ordinary comment likes do not inflate contribution score
});

const THRESHOLDS = Object.freeze({
  CONFIRMATION_TO_CONFIRM_REPORT: 1,
  HELPFUL_COMMENT_THRESHOLD: 1,
  RESOLUTION_CONFIRM_THRESHOLD: 1,
  INVALID_FLAG_THRESHOLD: 2,
  MIN_REPORT_TITLE_LEN: 5,
  MIN_REPORT_DESC_LEN: 15,
  MIN_COMMENT_LEN: 10,
  MIN_COMMENT_WORDS: 2,
  DELETE_FARMING_WINDOW_MS: 24 * 60 * 60 * 1000,
  RECIPROCAL_WINDOW_MS: 24 * 60 * 60 * 1000,
  MAX_RECIPROCAL_PAIR_AWARDS_PER_DAY: 3,
  DAILY_COMMENT_REWARD_CAP: 10,
  DAILY_CONFIRM_REWARD_CAP: 15,
});

const LEVELS = Object.freeze([
  { id: 'new_neighbor', name: 'New Neighbor', minPoints: 0 },
  { id: 'active_neighbor', name: 'Active Neighbor', minPoints: 50 },
  { id: 'helpful_neighbor', name: 'Helpful Neighbor', minPoints: 150 },
  { id: 'trusted_contributor', name: 'Trusted Contributor', minPoints: 350 },
  { id: 'community_champion', name: 'Community Champion', minPoints: 700 },
  { id: 'community_hero', name: 'Community Hero', minPoints: 1200 },
]);

const TRUST_CONFIG = Object.freeze({
  BASE_SCORE: 50,
  MIN_SCORE: 0,
  MAX_SCORE: 100,
  WEIGHT_CONFIRMED_REPORT: 6,
  WEIGHT_RESOLVED_REPORT: 5,
  WEIGHT_VALID_CONFIRMATION: 3,
  WEIGHT_HELPFUL_COMMENT: 3,
  WEIGHT_VERIFIED_PROGRESS: 4,
  PENALTY_INVALID_REPORT: -20,
  PENALTY_REVERSAL: -10,
  // H2: Benign peer unmarks reverse the bonus points without penalizing author Trust Score
  NON_PENALIZING_REVERSAL_SOURCES: Object.freeze([
    'helpful_unmark_reversal',
  ]),
  TIERS: [
    { min: 90, label: 'High-Trust Pillar' },
    { min: 75, label: 'Trusted Member' },
    { min: 60, label: 'Reliable Neighbor' },
    { min: 35, label: 'Building Trust' },
    { min: 0, label: 'Needs Review' },
  ],
});

const ACHIEVEMENTS = Object.freeze([
  {
    id: 'first_reporter',
    name: 'First Reporter',
    description: 'Submit your first community-confirmed local report.',
  },
  {
    id: 'helpful_neighbor',
    name: 'Helpful Neighbor',
    description: 'Receive 3 or more qualified helpful comment bonuses.',
  },
  {
    id: 'community_verifier',
    name: 'Community Verifier',
    description: 'Submit 5 or more valid report confirmations.',
  },
  {
    id: 'problem_solver',
    name: 'Problem Solver',
    description: 'Contribute to 2 or more resolved reports or verified progress updates.',
  },
  {
    id: 'active_contributor',
    name: 'Active Contributor',
    description: 'Reach 10 or more validated community contributions.',
  },
  {
    id: 'trusted_reporter',
    name: 'Trusted Reporter',
    description: 'Have 3+ confirmed reports with high Trust Reputation (75+) and zero invalid reports.',
  },
  {
    id: 'community_hero',
    name: 'Community Hero',
    description: 'Reach Community Hero level (1,200+ pts) with Trusted Member reputation (75+).',
  },
]);

const CONTRIBUTION_TYPES = Object.freeze({
  VALID_REPORT: 'valid_report',
  VALID_COMMENT: 'valid_comment',
  HELPFUL_COMMENT_BONUS: 'helpful_comment_bonus',
  VALID_CONFIRMATION: 'valid_confirmation',
  VERIFIED_PROGRESS_UPDATE: 'verified_progress_update',
  RESOLUTION_BONUS: 'resolution_bonus',
  REVERSAL: 'reversal',
});

const LIFECYCLE_STATUS = Object.freeze({
  OPEN: 'OPEN',
  CONFIRMED: 'CONFIRMED',
  IN_PROGRESS: 'IN_PROGRESS',
  RESOLVED: 'RESOLVED',
  INVALID: 'INVALID',
  EXPIRED: 'EXPIRED',
});

const RESOLUTION_TYPE = Object.freeze({
  NONE: 'NONE',
  COMMUNITY_CONFIRMED: 'COMMUNITY_CONFIRMED',
  OFFICIAL_VERIFIED: 'OFFICIAL_VERIFIED',
});

module.exports = {
  REWARD_POINTS,
  THRESHOLDS,
  LEVELS,
  TRUST_CONFIG,
  ACHIEVEMENTS,
  CONTRIBUTION_TYPES,
  LIFECYCLE_STATUS,
  RESOLUTION_TYPE,
};
