"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { formatDateTime, formatTimeOnly, isInfoActive } from "@/lib/constants";

export default function InfoCard({ item }) {
  const {
    currentUserKey,
    isOwnContribution,
    toggleLikeInfo,
    markHelpfulInfo,
    verifyInfo,
    openDetail,
    deleteInfo,
  } = useInfoChain();

  const isMine = isOwnContribution(item.authorKey, item.author);
  const likesObj = item.likes || {};
  const likeCount = Object.keys(likesObj).length;
  const iLiked = Boolean(likesObj[currentUserKey]);
  const helpfulObj = item.helpfulBy || {};
  const helpfulCount = Object.keys(helpfulObj).length;
  const iHelpful = Boolean(helpfulObj[currentUserKey]);
  const replyCount = Object.keys(item.replies || {}).length;
  const isLive = isInfoActive(item);

  return (
    <article className={`card info-card${item.urgent ? " urgent" : ""}`}>
      <div className="info-head">
        <div className="cat-icon">{item.icon || "📌"}</div>
        <div className="info-body">
          <div className="info-title">{item.title}</div>
          <div className="info-meta">
            <span>📍 {item.location}</span>
            <span>• {item.category}</span>
            <span>• {formatDateTime(item.created || Date.now())}</span>
          </div>
          <div className="badges">
            {item.urgent && (
              <span className="badge badge-urgent">⚠ Urgent</span>
            )}
            {item.verified ? (
              <span className="badge badge-verified">✓ Verified Info</span>
            ) : (
              <span className="badge">Community report</span>
            )}
            <span className={`badge${isLive ? " badge-live" : ""}`}>
              {isLive ? "Active now" : "Expired"}
            </span>
            <span className="badge badge-author">
              👤 {item.author || "Community"}
            </span>
          </div>
        </div>
      </div>

      <p className="info-desc">{item.description}</p>

      {item.mediaUrl && (
        <div style={{ marginTop: 12 }}>
          <img
            src={item.mediaUrl}
            alt="Update media"
            style={{
              width: "100%",
              borderRadius: 12,
              maxHeight: 280,
              objectFit: "cover",
            }}
          />
        </div>
      )}

      {item.videoUrl && (
        <div style={{ marginTop: 12 }}>
          <video
            controls
            playsInline
            src={item.videoUrl}
            style={{
              width: "100%",
              borderRadius: 12,
              maxHeight: 280,
              background: "#000",
            }}
          />
        </div>
      )}

      {item.audioUrl && (
        <div style={{ marginTop: 12 }}>
          <audio
            controls
            src={item.audioUrl}
            style={{ width: "100%", marginTop: 4 }}
          />
        </div>
      )}

      <div className="info-sss">
        <div className="sss-cell">
          <div className="sss-label">Who needs it</div>
          <div className="sss-value">{item.audience}</div>
        </div>
        <div className="sss-cell">
          <div className="sss-label">Where</div>
          <div className="sss-value">{item.location}</div>
        </div>
        <div className="sss-cell">
          <div className="sss-label">When</div>
          <div className="sss-value">
            {formatDateTime(item.start)} – {formatTimeOnly(item.end)}
          </div>
        </div>
      </div>

      <div className="engage-bar">
        <button
          type="button"
          className={`engage-btn${iLiked ? " active" : ""}`}
          onClick={() => toggleLikeInfo(item.id)}
          disabled={isMine}
          title={isMine ? "Cannot upvote your own post" : undefined}
        >
          ▲ {likeCount > 0 ? likeCount : "Upvote"}
        </button>
        <button
          type="button"
          className="engage-btn"
          onClick={() => openDetail(item.id, true)}
        >
          💬{" "}
          {replyCount > 0
            ? `${replyCount} ${replyCount === 1 ? "Reply" : "Replies"}`
            : "Reply"}
        </button>
        <button
          type="button"
          className={`engage-btn${iHelpful ? " helpful-done" : ""}`}
          onClick={() => markHelpfulInfo(item.id)}
          disabled={isMine}
          title={isMine ? "Cannot mark your own post helpful" : undefined}
        >
          🤝 {helpfulCount > 0 ? `Helpful (${helpfulCount})` : "Helpful"}
        </button>
        {!item.verified && !isMine && (
          <button
            type="button"
            className="engage-btn"
            onClick={() => verifyInfo(item.id)}
          >
            ✓ Verify
          </button>
        )}
      </div>

      <div className="info-foot">
        <span className="info-source">
          <strong>Source:</strong> {item.source || "Community"} ·{" "}
          <strong>Posted by:</strong> {item.author || "Community"}
        </span>
        <div className="info-actions">
          {isMine && (
            <button
              type="button"
              className="btn btn-danger btn-sm"
              onClick={() => deleteInfo(item.id)}
            >
              Delete
            </button>
          )}
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => openDetail(item.id)}
          >
            View details →
          </button>
        </div>
      </div>
    </article>
  );
}
