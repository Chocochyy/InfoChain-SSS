"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { isInfoActive } from "@/lib/constants";
import Avatar from "@/components/Avatar";

export default function RightColumn() {
  const {
    profile,
    infos,
    currentUserStats,
    matchesProfile,
    setRankingTab,
    go,
    openDetail,
    openAdd,
  } = useInfoChain();

  const nearby = infos
    .filter((i) => matchesProfile(i) && isInfoActive(i))
    .sort((a, b) => (b.created || 0) - (a.created || 0))
    .slice(0, 4);

  return (
    <aside className="right-col">
      <div className="panel-card">
        <h3>Your standing</h3>
        <div className="profile-row">
          <Avatar
            name={profile.name}
            imgUrl={profile.avatarUrl}
            className="avatar-lg"
          />
          <div style={{ minWidth: 0, flex: 1 }}>
            <strong>{profile.name || "Guest User"}</strong>
            <small>
              {currentUserStats.titleInfo.current.badge}{" "}
              {currentUserStats.titleInfo.current.title} ·{" "}
              {currentUserStats.totalScore} pts
            </small>
          </div>
        </div>
        <div className="pref-row">
          <span>Global Rank</span>
          <strong>#{currentUserStats.globalRank}</strong>
        </div>
        <div className="pref-row">
          <span>Area</span>
          <strong>{profile.location || "Not set"}</strong>
        </div>
        <div className="pref-row">
          <span>Categories</span>
          <strong>{profile.categories.length}</strong>
        </div>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          style={{ width: "100%", marginTop: 14 }}
          onClick={() => {
            setRankingTab("dashboard");
            go("Ranking");
          }}
        >
          My Contributions →
        </button>
      </div>

      <div className="panel-card">
        <h3>Near you right now</h3>
        {nearby.length > 0 ? (
          <div className="digest-list">
            {nearby.map((i) => (
              <div
                key={i.id}
                className="digest-item"
                onClick={() => openDetail(i.id)}
              >
                <div className="digest-icon">{i.icon || "📌"}</div>
                <div style={{ minWidth: 0 }}>
                  <strong>{i.title}</strong>
                  <small>
                    {i.location} · {i.author || "Community"}
                  </small>
                </div>
              </div>
            ))}
          </div>
        ) : (
          <p
            style={{
              fontSize: "12.5px",
              color: "var(--muted)",
              margin: 0,
              lineHeight: 1.5,
            }}
          >
            No active updates match your area and interests right now.
          </p>
        )}
      </div>

      <div className="panel-card post-cta">
        <h3>Share something</h3>
        <p>
          Know about a closure, delay, or event? Post it so the right people see
          it.
        </p>
        <button type="button" className="btn btn-sm" onClick={openAdd}>
          ＋ Post an update
        </button>
      </div>
    </aside>
  );
}
