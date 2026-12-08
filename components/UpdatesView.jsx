"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { formatDateTime, isInfoActive } from "@/lib/constants";

export default function UpdatesView() {
  const { infos, profile, matchesProfile, openDetail, go } = useInfoChain();

  const arr = infos
    .filter(matchesProfile)
    .sort((a, b) => (b.created || 0) - (a.created || 0));

  return (
    <>
      <div className="page-head">
        <h1>Updates</h1>
        <p>
          Local updates and alerts matching your saved area (
          {profile.location || "All areas"}) and categories.
        </p>
      </div>

      <div className="panel-card">
        <div className="notice notice-info">
          Tap any update to read full details, verify information, mark helpful,
          or join the discussion.
        </div>

        {arr.length > 0 ? (
          arr.map((i) => (
            <div
              key={i.id}
              className="notif-item"
              onClick={() => openDetail(i.id)}
            >
              <div className="notif-icon">{i.icon || "🔔"}</div>
              <div style={{ flex: 1, minWidth: 0 }}>
                <strong>{i.title}</strong>
                <p>
                  {i.location} · {i.category}
                </p>
                <small>
                  {formatDateTime(i.start)} ·{" "}
                  {isInfoActive(i) ? "Active now" : "Expired"} · Posted by{" "}
                  {i.author || "Community"}
                </small>
              </div>
            </div>
          ))
        ) : (
          <div className="empty-state" style={{ padding: "32px 8px" }}>
            <div className="empty-icon">🔔</div>
            <strong>No matching updates yet</strong>
            <p>
              No updates match your saved area and interests. Adjust your
              preferences or post an update for your area.
            </p>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => go("Profile")}
            >
              Change preferences
            </button>
          </div>
        )}
      </div>
    </>
  );
}
