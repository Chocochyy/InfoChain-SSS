import { POINTS, REPUTATION_LEVELS, ACHIEVEMENTS_CONFIG } from "@/lib/constants";

export function userKeyFor(name, email) {
  if (email && String(email).trim()) {
    return "u_" + String(email).trim().toLowerCase().replace(/[^a-z0-9]/g, "_");
  }
  if (name && String(name).trim()) {
    return "n_" + String(name).trim().toLowerCase().replace(/[^a-z0-9]/g, "_");
  }
  return "guest";
}

export function getTitleInfo(score) {
  const s = Math.max(0, Number(score) || 0);
  const idx = REPUTATION_LEVELS.findIndex((lvl) => s >= lvl.min && s <= lvl.max);
  const current = REPUTATION_LEVELS[idx >= 0 ? idx : 0];
  const next = idx >= 0 && idx < REPUTATION_LEVELS.length - 1 ? REPUTATION_LEVELS[idx + 1] : null;
  if (!next) {
    return { current, next: null, progressPct: 100, pointsToNext: 0 };
  }
  const span = next.min - current.min;
  const gained = s - current.min;
  const progressPct = Math.max(0, Math.min(100, Math.round((gained / span) * 100)));
  return { current, next, progressPct, pointsToNext: Math.max(0, next.min - s) };
}

export function reconcileLedger(infos, existingLedger) {
  const nextLedger = { ...(existingLedger || {}) };
  let changed = false;
  const validLikeIds = new Set();

  (infos || []).forEach((item) => {
    if (!item) return;
    if (item.authorKey) {
      Object.entries(item.likes || {}).forEach(([likerKey, ts]) => {
        if (!likerKey || likerKey === item.authorKey) return;
        const txId = `tx_like_info_${item.id}_${likerKey}`;
        validLikeIds.add(txId);
        if (!nextLedger[txId]) {
          nextLedger[txId] = {
            id: txId,
            userKey: item.authorKey,
            userName: item.author || "Member",
            type: "like",
            points: POINTS.LIKE_UPVOTE,
            targetType: "info",
            targetId: item.id,
            actorKey: likerKey,
            createdAt: Number(ts) || item.created || Date.now(),
          };
          changed = true;
        }
      });

      const helpfulEntries = Object.entries(item.helpfulBy || {}).filter(
        ([k]) => k && k !== item.authorKey
      );
      if (helpfulEntries.length > 0) {
        helpfulEntries.sort((a, b) => (a[1] || 0) - (b[1] || 0));
        const [firstHelper, ts] = helpfulEntries[0];
        const txId = `tx_helpful_info_${item.id}`;
        if (!nextLedger[txId]) {
          nextLedger[txId] = {
            id: txId,
            userKey: item.authorKey,
            userName: item.author || "Member",
            type: "helpful",
            points: POINTS.HELPFUL,
            targetType: "info",
            targetId: item.id,
            actorKey: firstHelper,
            createdAt: Number(ts) || item.created || Date.now(),
          };
          changed = true;
        }
      }

      if (item.verified && item.verifiedBy && item.verifiedBy !== item.authorKey) {
        const txId = `tx_verified_info_${item.id}`;
        if (!nextLedger[txId]) {
          nextLedger[txId] = {
            id: txId,
            userKey: item.authorKey,
            userName: item.author || "Member",
            type: "verified",
            points: POINTS.VERIFIED,
            targetType: "info",
            targetId: item.id,
            actorKey: item.verifiedBy,
            createdAt: Number(item.verifiedAt) || item.created || Date.now(),
          };
          changed = true;
        }
      }
    }

    Object.values(item.replies || {}).forEach((rep) => {
      if (!rep || !rep.authorKey) return;
      if (rep.isValid !== false && rep.authorKey !== item.authorKey) {
        const txId = `tx_reply_${item.id}_${rep.authorKey}`;
        if (!nextLedger[txId]) {
          nextLedger[txId] = {
            id: txId,
            userKey: rep.authorKey,
            userName: rep.author || "Member",
            type: "reply",
            points: POINTS.VALID_REPLY,
            targetType: "info",
            targetId: item.id,
            replyId: rep.id,
            actorKey: rep.authorKey,
            createdAt: Number(rep.created) || Date.now(),
          };
          changed = true;
        }
      }

      Object.entries(rep.likes || {}).forEach(([likerKey, ts]) => {
        if (!likerKey || likerKey === rep.authorKey) return;
        const txId = `tx_like_reply_${item.id}_${rep.id}_${likerKey}`;
        validLikeIds.add(txId);
        if (!nextLedger[txId]) {
          nextLedger[txId] = {
            id: txId,
            userKey: rep.authorKey,
            userName: rep.author || "Member",
            type: "like",
            points: POINTS.LIKE_UPVOTE,
            targetType: "reply",
            targetId: item.id,
            replyId: rep.id,
            actorKey: likerKey,
            createdAt: Number(ts) || rep.created || Date.now(),
          };
          changed = true;
        }
      });

      const repHelpful = Object.entries(rep.helpfulBy || {}).filter(
        ([k]) => k && k !== rep.authorKey
      );
      if (repHelpful.length > 0) {
        repHelpful.sort((a, b) => (a[1] || 0) - (b[1] || 0));
        const [firstHelper, ts] = repHelpful[0];
        const txId = `tx_helpful_reply_${item.id}_${rep.id}`;
        if (!nextLedger[txId]) {
          nextLedger[txId] = {
            id: txId,
            userKey: rep.authorKey,
            userName: rep.author || "Member",
            type: "helpful",
            points: POINTS.HELPFUL,
            targetType: "reply",
            targetId: item.id,
            replyId: rep.id,
            actorKey: firstHelper,
            createdAt: Number(ts) || rep.created || Date.now(),
          };
          changed = true;
        }
      }
    });
  });

  const infoMap = Object.fromEntries((infos || []).map((x) => [x.id, x]));
  Object.keys(nextLedger).forEach((txId) => {
    const tx = nextLedger[txId];
    if (tx && tx.type === "like" && infoMap[tx.targetId] && !validLikeIds.has(txId)) {
      delete nextLedger[txId];
      changed = true;
    }
  });

  return { ledger: nextLedger, changed };
}

export function getKnownUsers({ publicUsers, authState, profile, ledgerMap, infos }) {
  const map = {};
  const addU = (key, name, avatarUrl) => {
    if (!key || key === "guest") return;
    const prev = map[key] || {};
    map[key] = {
      userKey: key,
      name: name || prev.name || "Community Member",
      avatarUrl: avatarUrl !== undefined ? avatarUrl : prev.avatarUrl || null,
    };
  };

  Object.values(publicUsers || {}).forEach((u) => addU(u.userKey, u.name, u.avatarUrl));
  (authState?.usersList || []).forEach((u) => addU(userKeyFor(u.name, u.email), u.name, undefined));
  if (authState?.isLoggedIn && authState?.currentUser) {
    const meKey = userKeyFor(profile?.name || authState.currentUser.name, authState.currentUser.email);
    addU(meKey, profile?.name || authState.currentUser.name, profile?.avatarUrl);
  }
  Object.values(ledgerMap || {}).forEach((tx) => {
    if (tx && tx.userKey) addU(tx.userKey, tx.userName, undefined);
  });
  (infos || []).forEach((item) => {
    if (item?.authorKey) addU(item.authorKey, item.author, undefined);
    Object.values(item?.replies || {}).forEach((r) => {
      if (r?.authorKey) addU(r.authorKey, r.author, undefined);
    });
  });

  return map;
}

export function getScoreForPeriod(ledgerMap, userKey, period) {
  const now = Date.now();
  const cutoff =
    period === "weekly"
      ? now - 7 * 86400000
      : period === "monthly"
      ? now - 30 * 86400000
      : 0;
  let total = 0;
  Object.values(ledgerMap || {}).forEach((tx) => {
    if (!tx || tx.userKey !== userKey) return;
    if (cutoff && (Number(tx.createdAt) || 0) < cutoff) return;
    total += Number(tx.points) || 0;
  });
  return total;
}

export function getLeaderboard(state, period = "all") {
  const users = getKnownUsers(state);
  const rows = Object.values(users).map((u) => {
    const score = getScoreForPeriod(state.ledgerMap, u.userKey, period);
    const allTimeScore = getScoreForPeriod(state.ledgerMap, u.userKey, "all");
    const titleInfo = getTitleInfo(allTimeScore);
    return {
      ...u,
      score,
      allTimeScore,
      titleInfo,
    };
  });
  rows.sort((a, b) => {
    if (b.score !== a.score) return b.score - a.score;
    if (b.allTimeScore !== a.allTimeScore) return b.allTimeScore - a.allTimeScore;
    return a.name.localeCompare(b.name);
  });
  return rows.map((r, i) => ({ ...r, rank: i + 1 }));
}

export function getUserStats(state, userKey) {
  const { ledgerMap = {}, infos = [], unlockedAchievements = {} } = state;
  const txs = Object.values(ledgerMap).filter((tx) => tx && tx.userKey === userKey);
  const totalScore = txs.reduce((s, t) => s + (Number(t.points) || 0), 0);
  const weeklyScore = getScoreForPeriod(ledgerMap, userKey, "weekly");
  const monthlyScore = getScoreForPeriod(ledgerMap, userKey, "monthly");

  const userPosts = infos.filter((i) => i && i.authorKey === userKey);
  let validReplies = 0;
  const activeDayKeys = new Set();

  userPosts.forEach((p) => {
    if (p.created) activeDayKeys.add(new Date(p.created).toISOString().slice(0, 10));
  });

  infos.forEach((i) => {
    if (!i) return;
    if (i.verifiedBy === userKey && i.verifiedAt) {
      activeDayKeys.add(new Date(i.verifiedAt).toISOString().slice(0, 10));
    }
    Object.values(i.replies || {}).forEach((r) => {
      if (r && r.authorKey === userKey && r.isValid !== false) {
        validReplies++;
        if (r.created) activeDayKeys.add(new Date(r.created).toISOString().slice(0, 10));
      }
    });
  });

  const likesReceived = txs.filter((t) => t.type === "like").length;
  const helpfulContributions = txs.filter((t) => t.type === "helpful").length;
  const verifiedContributions = txs.filter((t) => t.type === "verified").length;
  const totalContributions = userPosts.length + validReplies;
  const activeDays = activeDayKeys.size;

  const allLb = getLeaderboard(state, "all");
  const myRow = allLb.find((r) => r.userKey === userKey);
  const globalRank = myRow ? myRow.rank : allLb.length + 1;
  const totalUsers = allLb.length;
  const titleInfo = getTitleInfo(totalScore);

  const history = [];
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  for (let d = 6; d >= 0; d--) {
    const start = today.getTime() - d * 86400000;
    const end = start + 86400000;
    const dayDate = new Date(start);
    const label = d === 0 ? "Today" : dayDate.toLocaleDateString([], { weekday: "short" });
    const pts = txs
      .filter((t) => (Number(t.createdAt) || 0) >= start && (Number(t.createdAt) || 0) < end)
      .reduce((s, t) => s + (Number(t.points) || 0), 0);
    history.push({ label, pts });
  }

  const metrics = {
    totalContributions,
    validReplies,
    helpfulContributions,
    verifiedContributions,
    activeDays,
    likesReceived,
  };

  const achievements = ACHIEVEMENTS_CONFIG.map((cfg) => {
    const prog = cfg.progress(metrics);
    const unlockedMap = unlockedAchievements[userKey] || {};
    const unlocked = Boolean(unlockedMap[cfg.id]) || cfg.check(metrics);
    return {
      id: cfg.id,
      icon: cfg.icon,
      name: cfg.name,
      desc: cfg.desc,
      popupMsg: cfg.popupMsg,
      reward: cfg.reward,
      req: `${prog.cur} / ${prog.target} ${prog.unit}`,
      pct: Math.min(100, Math.round((prog.cur / prog.target) * 100)),
      unlocked,
    };
  });

  return {
    totalScore,
    weeklyScore,
    monthlyScore,
    totalPosts: userPosts.length,
    validReplies,
    totalContributions,
    likesReceived,
    helpfulContributions,
    verifiedContributions,
    activeDays,
    globalRank,
    totalUsers,
    titleInfo,
    history,
    achievements,
  };
}
