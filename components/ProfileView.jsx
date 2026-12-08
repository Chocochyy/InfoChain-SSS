"use client";

import React, { useState, useEffect, useRef } from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { CATEGORIES, isInfoActive } from "@/lib/constants";
import Avatar from "@/components/Avatar";

export default function ProfileView() {
  const {
    authState,
    profile,
    infos,
    currentUserStats,
    isOwnContribution,
    saveProfilePreferences,
    uploadAvatar,
    logout,
    setRankingTab,
    go,
    openDetail,
  } = useInfoChain();

  const [name, setName] = useState(profile.name || "");
  const [location, setLocation] = useState(profile.location || "");
  const [timePreference, setTimePreference] = useState(
    profile.timePreference || "Any time"
  );
  const [selectedCats, setSelectedCats] = useState(profile.categories || []);
  const fileInputRef = useRef(null);

  useEffect(() => {
    setName(profile.name || "");
    setLocation(profile.location || "");
    setTimePreference(profile.timePreference || "Any time");
    setSelectedCats(profile.categories || []);
  }, [profile]);

  const { current, next, progressPct, pointsToNext } = currentUserStats.titleInfo;
  const mine = infos
    .filter((i) => isOwnContribution(i.authorKey, i.author))
    .sort((a, b) => (b.created || 0) - (a.created || 0));

  const toggleCategory = (catKey) => {
    setSelectedCats((prev) =>
      prev.includes(catKey)
        ? prev.filter((k) => k !== catKey)
        : [...prev, catKey]
    );
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    saveProfilePreferences({
      name,
      location,
      categories: selectedCats,
      timePreference,
    });
  };

  const handleFileChange = (e) => {
    const file = e.target.files?.[0];
    if (file) uploadAvatar(file);
  };

  return (
    <>
      <div className="page-head">
        <h1>Profile &amp; Preferences</h1>
        <p>
          Manage your identity, reputation summary, and local update
          preferences.
        </p>
      </div>

      <div className="panel-card">
        <div
          className="profile-row"
          style={{ marginBottom: 18, flexWrap: "wrap" }}
        >
          <div
            style={{ position: "relative", cursor: "pointer" }}
            onClick={() => fileInputRef.current?.click()}
            title="Change profile picture"
          >
            <Avatar
              name={profile.name}
              imgUrl={profile.avatarUrl}
              className="avatar-lg"
            />
            <div
              style={{
                position: "absolute",
                bottom: -2,
                right: -2,
                background: "var(--blue)",
                color: "#fff",
                width: 20,
                height: 20,
                borderRadius: "50%",
                display: "grid",
                placeItems: "center",
                fontSize: 12,
                border: "2px solid #fff",
              }}
            >
              ✎
            </div>
          </div>
          <input
            ref={fileInputRef}
            type="file"
            id="avatarUpload"
            accept="image/*"
            style={{ display: "none" }}
            onChange={handleFileChange}
          />

          <div style={{ minWidth: 0, flex: 1 }}>
            <strong>{profile.name || "Guest User"}</strong>
            <small>
              {authState.currentUser?.email ||
                "Information receiver & provider"}
            </small>
            <div
              style={{
                marginTop: 6,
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
                style={{
                  fontSize: 12,
                  fontWeight: 700,
                  color: "var(--blue-2)",
                }}
              >
                {currentUserStats.totalScore} pts · #
                {currentUserStats.globalRank}
              </span>
            </div>
          </div>

          <button
            type="button"
            className="btn btn-danger btn-sm"
            onClick={logout}
          >
            Sign out
          </button>
        </div>

        <div
          style={{
            background: "#f8fafc",
            border: "1px solid var(--line-2)",
            borderRadius: 12,
            padding: 12,
            marginBottom: 18,
          }}
        >
          <div
            style={{
              display: "flex",
              justifyContent: "space-between",
              fontSize: 12,
              fontWeight: 700,
              marginBottom: 6,
            }}
          >
            <span>
              {next
                ? `Progress to ${next.badge} ${next.title}`
                : "👑 Maximum Level"}
            </span>
            <span>{progressPct}%</span>
          </div>
          <div className="progress-track light">
            <div
              className="progress-fill blue"
              style={{ width: `${progressPct}%` }}
            />
          </div>
          <div
            style={{
              display: "flex",
              justifyContent: "space-between",
              alignItems: "center",
              marginTop: 8,
              gap: 8,
              flexWrap: "wrap",
            }}
          >
            <small style={{ color: "var(--muted)" }}>
              {next ? `${pointsToNext} pts needed` : "Community Icon"} ·{" "}
              {currentUserStats.achievements.filter((a) => a.unlocked).length}/7
              badges
            </small>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => {
                setRankingTab("dashboard");
                go("Ranking");
              }}
            >
              View Contribution Dashboard →
            </button>
          </div>
        </div>

        <form className="profile-form" onSubmit={handleSubmit}>
          <div className="field">
            <label htmlFor="pname">Display name</label>
            <input
              id="pname"
              name="name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              maxLength={60}
              required
            />
            <small>Shown when you post an update.</small>
          </div>

          <div className="field">
            <label htmlFor="plocation">Your area</label>
            <input
              id="plocation"
              name="location"
              value={location}
              onChange={(e) => setLocation(e.target.value)}
              placeholder="e.g. Cikarang"
              required
            />
            <small>Used to match updates near you. GPS is not enabled.</small>
          </div>

          <div className="field">
            <label htmlFor="ptime">When do you usually check?</label>
            <select
              id="ptime"
              name="timePreference"
              value={timePreference}
              onChange={(e) => setTimePreference(e.target.value)}
            >
              <option value="Any time">Any time</option>
              <option value="Morning (06:00–12:00)">
                Morning (06:00–12:00)
              </option>
              <option value="Afternoon (12:00–18:00)">
                Afternoon (12:00–18:00)
              </option>
              <option value="Evening (18:00–00:00)">
                Evening (18:00–00:00)
              </option>
            </select>
            <small>Each update still has its own start and expiry time.</small>
          </div>

          <div className="field">
            <label>Kinds of updates you want to see</label>
            {CATEGORIES.slice(1).map((c) => (
              <label key={c.key} className="checkbox-row">
                <input
                  type="checkbox"
                  name="pcat"
                  value={c.key}
                  checked={selectedCats.includes(c.key)}
                  onChange={() => toggleCategory(c.key)}
                />
                {c.icon} {c.key}
              </label>
            ))}
          </div>

          <button className="btn btn-primary" type="submit">
            Save preferences
          </button>
        </form>
        <div className="footnote">
          Profile name and avatar sync to Firebase; local preferences are saved
          in this browser.
        </div>
      </div>

      <div className="panel-card" style={{ marginTop: 16 }}>
        <h3>Your updates ({mine.length})</h3>
        {mine.length > 0 ? (
          mine.map((i) => (
            <div
              key={i.id}
              className="notif-item"
              onClick={() => openDetail(i.id)}
            >
              <div className="notif-icon">{i.icon || "📌"}</div>
              <div style={{ flex: 1, minWidth: 0 }}>
                <strong>{i.title}</strong>
                <p>
                  {i.location} · {i.category}
                </p>
                <small>
                  {isInfoActive(i) ? "Active now" : "Expired"} · ▲{" "}
                  {Object.keys(i.likes || {}).length} · 💬{" "}
                  {Object.keys(i.replies || {}).length}
                </small>
              </div>
            </div>
          ))
        ) : (
          <div className="empty-state" style={{ padding: "20px 8px" }}>
            <div className="empty-icon">✍️</div>
            <strong>No updates yet</strong>
            <p>Tap &quot;＋ Post an update&quot; to share your first one.</p>
          </div>
        )}
      </div>
    </>
  );
}
