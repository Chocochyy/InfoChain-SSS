'use strict';

const admin = require('firebase-admin');

if (!admin.apps.length) {
  admin.initializeApp();
}

const { onInfoCreated, onInfoUpdated, onInfoDeleted } = require('./src/triggers/infoTriggers');
const { onReplyWritten } = require('./src/triggers/replyTriggers');
const { guardUserRegistration, validateEmailEligibility } = require('./src/auth/registrationGuard');
const { refreshRollingUserStats } = require('./src/triggers/scheduledStats');

module.exports = {
  onInfoCreated,
  onInfoUpdated,
  onInfoDeleted,
  onReplyWritten,
  guardUserRegistration,
  validateEmailEligibility,
  refreshRollingUserStats,
};
