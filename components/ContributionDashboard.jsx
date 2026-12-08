"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { POINTS } from "@/lib/constants";

export default function ContributionDashboard({ stats }) {
  const { inspectAchievement } = useInfoChain();

  const maxDayPts = Math.max(10, ...stats.history.map((h) => h.pts));
  const { current, next, progressPct, pointsToNext } = stats.titleInfo;

  return (
    <>
      <div className="stats-grid">
        <div className="stat-box">
          <small>Total Score</small>
          <strong>{stats.totalScore} pts</strong>
          <span>
            Rank #{stats.globalRank} of {Math.max(1, stats.totalUsers)}
          </span>
        </div>
        <div className="stat-box">
          <small>Current Title</small>
          <strong style={{ fontSize: 17 }}>
            {current.badge} {current.title}
          </strong>
          <span>
            {next ? `${pointsToNext} pts to ${next.title}` : "Max level reached"}
          </span>
        </div>
        <div className="stat-box">
          <small>Weekly / Monthly</small>
          <strong>
            {stats.weeklyScore} / {stats.monthlyScore}
          </strong>
          <span>Points earned (7d / 30d)</span>
        </div>
        <div className="stat-box">
          <small>Total Contributions</small>
          <strong>{stats.totalContributions}</strong>
          <span>
            {stats.totalPosts} posts · {stats.validReplies} valid replies
          </span>
        </div>
        <div className="stat-box">
          <small>Helpful Marks</small>
          <strong>{stats.helpfulContributions}</strong>
          <span>+{stats.helpfulContributions * POINTS.HELPFUL} pts earned</span>
        </div>
        <div className="stat-box">
          <small>Verified Info</small>
          <strong>{stats.verifiedContributions}</strong>
          <span>+{stats.verifiedContributions * POINTS.VERIFIED} pts earned</span>
        </div>
      </div>

      <div className="panel-card">
        <h3>Title progression</h3>
        <div
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            gap: 8,
            flexWrap: "wrap",
            marginBottom: 8,
          }}
        >
          <span
            className="title-pill"
            style={{ background: current.bg, color: current.color }}
          >
            {current.badge} {current.title}
          </span>
          <span
            style={{
              fontSize: "12.5px",
              fontWeight: 700,
              color: "var(--muted)",
            }}
          >
            {next
              ? `${stats.totalScore} / ${next.min} pts (${progressPct}%)`
              : `${stats.totalScore} pts · Max Tier`}
          </span>
        </div>
        <div className="progress-track light">
          <div
            className="progress-fill blue"
            style={{ width: `${progressPct}%` }}
          />
        </div>
        <div style={{ fontSize: 12, color: "var(--muted)", marginTop: 8 }}>
          {next ? (
            <>
              Earn <strong>{pointsToNext} more points</strong> to unlock{" "}
              <strong>
                {next.badge} {next.title}
              </strong>
              .
            </>
          ) : (
            "You have reached the highest InfoChain reputation level: Community Icon."
          )}
        </div>
      </div>

      <div className="panel-card">
        <h3>7-Day contribution history</h3>
        <div
          className="chart-bars"
          role="img"
          aria-label="7-day contribution points chart"
        >
          {stats.history.map((h, idx) => {
            const pct =
              h.pts > 0 ? Math.max(12, Math.round((h.pts / maxDayPts) * 100)) : 6;
            return (
              <div key={idx} className="chart-col">
                <div className="chart-val">{h.pts > 0 ? `+${h.pts}` : "0"}</div>
                <div className="chart-bar-bg">
                  <div
                    className={`chart-bar-fill${h.pts === 0 ? " zero" : ""}`}
                    style={{ height: `${pct}%` }}
                  />
                </div>
                <div className="chart-lbl">{h.label}</div>
              </div>
            );
          })}
        </div>
      </div>

      <div className="panel-card">
        <h3>
          Achievement badges (
          {stats.achievements.filter((a) => a.unlocked).length}/
          {stats.achievements.length} unlocked)
        </h3>
        <div className="ach-grid">
          {stats.achievements.map((a) => (
            <button
              key={a.id}
              type="button"
              className={`ach-card ${a.unlocked ? "unlocked" : "locked"}`}
              onClick={() => inspectAchievement(a.id)}
              style={{ textAlign: "left", width: "100%" }}
            >
              <div className="ach-top">
                <div className="ach-icon">{a.icon}</div>
                <span className={`ach-state ${a.unlocked ? "on" : "off"}`}>
                  {a.unlocked ? "✓ Unlocked" : `+${a.reward} pts`}
                </span>
              </div>
              <div className="ach-title">{a.name}</div>
              <p className="ach-desc">{a.desc}</p>
              <div
                className="progress-track light"
                style={{ height: 6, width: "100%" }}
              >
                <div
                  className="progress-fill blue"
                  style={{ width: `${a.pct}%` }}
                />
              </div>
              <div className="ach-req">
                {a.req} · Reward: +{a.reward} pts
              </div>
            </button>
          ))}
        </div>
      </div>
    </>
  );
}
