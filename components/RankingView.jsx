"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { POINTS } from "@/lib/constants";
import Avatar from "@/components/Avatar";
import ContributionDashboard from "@/components/ContributionDashboard";

function PodiumSlot({ row, slotRank, currentUserKey }) {
  const medals = { 1: "🥇 #1", 2: "🥈 #2", 3: "🥉 #3" };

  if (!row) {
    return (
      <div className={`podium-slot rank-${slotRank} podium-empty`}>
        <div className="podium-medal">{medals[slotRank]}</div>
        <div className="podium-avatar">?</div>
        <div className="podium-name" style={{ color: "var(--muted)" }}>
          Open spot
        </div>
        <div className="podium-pts" style={{ color: "var(--muted-2)" }}>
          0 pts
        </div>
      </div>
    );
  }

  const isMe = row.userKey === currentUserKey;
  return (
    <div className={`podium-slot rank-${slotRank}${isMe ? " is-me" : ""}`}>
      <div className="podium-medal">{medals[slotRank]}</div>
      <Avatar
        name={row.name}
        imgUrl={row.avatarUrl}
        className="podium-avatar"
      />
      <div className="podium-name" title={row.name}>
        {row.name}
        {isMe ? " (You)" : ""}
      </div>
      <span
        className="title-pill"
        style={{
          background: row.titleInfo.current.bg,
          color: row.titleInfo.current.color,
          fontSize: 10,
          padding: "2px 7px",
        }}
      >
        {row.titleInfo.current.badge} {row.titleInfo.current.title}
      </span>
      <div className="podium-pts">{row.score} pts</div>
    </div>
  );
}

export default function RankingView() {
  const {
    profile,
    currentUserKey,
    currentUserStats,
    rankingPeriod,
    setRankingPeriod,
    rankingTab,
    setRankingTab,
    getLeaderboardForPeriod,
  } = useInfoChain();

  const { current, next, progressPct, pointsToNext } = currentUserStats.titleInfo;
  const lb = getLeaderboardForPeriod(rankingPeriod);
  const periodLabel =
    rankingPeriod === "weekly"
      ? "Weekly"
      : rankingPeriod === "monthly"
      ? "Monthly"
      : "All-Time";

  return (
    <>
      <div className="page-head">
        <h1>Ranking &amp; Contributions</h1>
        <p>
          Real community scores earned from verified updates, helpful
          contributions, replies, and upvotes.
        </p>
      </div>

      <section className="rank-hero">
        <div className="rank-hero-top">
          <div className="rank-hero-user">
            <Avatar
              name={profile.name}
              imgUrl={profile.avatarUrl}
              className="avatar-lg"
            />
            <div style={{ minWidth: 0 }}>
              <div
                style={{
                  fontSize: "15.5px",
                  fontWeight: 800,
                  whiteSpace: "nowrap",
                  overflow: "hidden",
                  textOverflow: "ellipsis",
                }}
              >
                {profile.name || "Guest User"}
              </div>
              <div
                style={{
                  marginTop: 4,
                  display: "flex",
                  gap: 6,
                  flexWrap: "wrap",
                  alignItems: "center",
                }}
              >
                <span
                  className="title-pill"
                  style={{ background: current.bg, color: current.color }}
                >
                  {current.badge} {current.title}
                </span>
                <span
                  style={{ fontSize: 12, color: "#bfdbfe", fontWeight: 700 }}
                >
                  Rank #{currentUserStats.globalRank}
                </span>
              </div>
            </div>
          </div>
          <div className="rank-hero-score">
            <strong>{currentUserStats.totalScore} pts</strong>
            <span>{currentUserStats.weeklyScore} this week</span>
          </div>
        </div>

        <div className="progress-wrap">
          <div className="progress-meta">
            <span>
              {next ? `Next: ${next.badge} ${next.title}` : "👑 Maximum Level"}
            </span>
            <span>
              {next ? `${pointsToNext} pts left (${progressPct}%)` : "100%"}
            </span>
          </div>
          <div className="progress-track">
            <div className="progress-fill" style={{ width: `${progressPct}%` }} />
          </div>
        </div>
      </section>

      <div className="sub-tabs" role="tablist">
        <button
          type="button"
          className={`sub-tab${rankingTab === "leaderboard" ? " active" : ""}`}
          onClick={() => setRankingTab("leaderboard")}
        >
          🏆 Leaderboard
        </button>
        <button
          type="button"
          className={`sub-tab${rankingTab === "dashboard" ? " active" : ""}`}
          onClick={() => setRankingTab("dashboard")}
        >
          📊 My Dashboard
        </button>
      </div>

      {rankingTab === "leaderboard" ? (
        <>
          <div className="filters" style={{ marginBottom: 4 }}>
            <button
              type="button"
              className={`chip${rankingPeriod === "weekly" ? " active" : ""}`}
              onClick={() => setRankingPeriod("weekly")}
            >
              📅 Weekly
            </button>
            <button
              type="button"
              className={`chip${rankingPeriod === "monthly" ? " active" : ""}`}
              onClick={() => setRankingPeriod("monthly")}
            >
              🗓️ Monthly
            </button>
            <button
              type="button"
              className={`chip${rankingPeriod === "all" ? " active" : ""}`}
              onClick={() => setRankingPeriod("all")}
            >
              🏛️ All-Time
            </button>
          </div>

          <div className="podium" aria-label="Top 3 contributors">
            <PodiumSlot
              row={lb[1] || null}
              slotRank={2}
              currentUserKey={currentUserKey}
            />
            <PodiumSlot
              row={lb[0] || null}
              slotRank={1}
              currentUserKey={currentUserKey}
            />
            <PodiumSlot
              row={lb[2] || null}
              slotRank={3}
              currentUserKey={currentUserKey}
            />
          </div>

          <div className="panel-card">
            <h3>
              {periodLabel} standings ({lb.length}{" "}
              {lb.length === 1 ? "member" : "members"})
            </h3>
            {lb.length > 0 ? (
              <div className="lb-list">
                {lb.map((r) => {
                  const isMe = r.userKey === currentUserKey;
                  return (
                    <div
                      key={r.userKey}
                      className={`lb-row${isMe ? " is-me" : ""}`}
                    >
                      <div className="lb-pos">#{r.rank}</div>
                      <Avatar
                        name={r.name}
                        imgUrl={r.avatarUrl}
                        className="avatar-btn"
                      />
                      <div className="lb-info">
                        <div className="lb-name-row">
                          <span className="lb-name">{r.name}</span>
                          {isMe && <span className="lb-you">You</span>}
                        </div>
                        <div style={{ marginTop: 3 }}>
                          <span
                            className="title-pill"
                            style={{
                              background: r.titleInfo.current.bg,
                              color: r.titleInfo.current.color,
                              fontSize: "10.5px",
                              padding: "2px 7px",
                            }}
                          >
                            {r.titleInfo.current.badge}{" "}
                            {r.titleInfo.current.title}
                          </span>
                        </div>
                      </div>
                      <div className="lb-score">
                        <strong>{r.score}</strong>
                        <span>pts</span>
                      </div>
                    </div>
                  );
                })}
              </div>
            ) : (
              <p style={{ fontSize: 13, color: "var(--muted)", margin: 0 }}>
                No contributors recorded yet. Post an update or reply to get
                started!
              </p>
            )}
          </div>

          <div className="panel-card">
            <h3>How contribution points work</h3>
            <div className="points-guide">
              <div className="points-item">
                <span>💬 Valid Reply</span>
                <strong>+{POINTS.VALID_REPLY} pts</strong>
              </div>
              <div className="points-item">
                <span>▲ Received Upvote</span>
                <strong>+{POINTS.LIKE_UPVOTE} pts</strong>
              </div>
              <div className="points-item">
                <span>🤝 Helpful Contribution</span>
                <strong>+{POINTS.HELPFUL} pts</strong>
              </div>
              <div className="points-item">
                <span>✓ Verified Information</span>
                <strong>+{POINTS.VERIFIED} pts</strong>
              </div>
            </div>
            <div className="footnote">
              Fair-play rules: Self-likes and self-verification are blocked.
              Helpful and Verified bonuses are awarded once per contribution,
              and duplicate or spam replies do not generate extra points.
            </div>
          </div>
        </>
      ) : (
        <ContributionDashboard stats={currentUserStats} />
      )}
    </>
  );
}
