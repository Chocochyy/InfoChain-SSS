"use client";

import React, { useState, useRef, useEffect } from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { POINTS, formatDateTime, isInfoActive } from "@/lib/constants";

export default function DetailModal({ item }) {
  const {
    currentUserKey,
    focusReplyOnOpen,
    isOwnContribution,
    toggleLikeInfo,
    markHelpfulInfo,
    verifyInfo,
    submitReply,
    toggleLikeReply,
    markHelpfulReply,
    deleteInfo,
    closeModal,
  } = useInfoChain();

  const [replyText, setReplyText] = useState("");
  const [isClosing, setIsClosing] = useState(false);
  const replyInputRef = useRef(null);
  const backdropStartedRef = useRef(false);

  useEffect(() => {
    if (focusReplyOnOpen && replyInputRef.current) {
      setTimeout(() => replyInputRef.current?.focus(), 60);
    }
  }, [focusReplyOnOpen]);

  if (!item) return null;

  const isMine = isOwnContribution(item.authorKey, item.author);
  const likesObj = item.likes || {};
  const likeCount = Object.keys(likesObj).length;
  const iLiked = Boolean(likesObj[currentUserKey]);
  const helpfulObj = item.helpfulBy || {};
  const helpfulCount = Object.keys(helpfulObj).length;
  const iHelpful = Boolean(helpfulObj[currentUserKey]);
  const replies = Object.values(item.replies || {})
    .filter(Boolean)
    .sort((a, b) => (a.created || 0) - (b.created || 0));
  const isLive = isInfoActive(item);

  const triggerClose = () => {
    if (isClosing) return;
    setIsClosing(true);
    setTimeout(() => closeModal(), 175);
  };

  const handleReplySubmit = (e) => {
    e.preventDefault();
    const ok = submitReply(item.id, replyText);
    if (ok) setReplyText("");
  };

  return (
    <div
      id="activeOverlay"
      className={`overlay${isClosing ? " is-closing" : ""}`}
      onPointerDown={(e) => {
        backdropStartedRef.current = e.target === e.currentTarget;
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget && backdropStartedRef.current) {
          triggerClose();
        }
        backdropStartedRef.current = false;
      }}
    >
      <section
        className="modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="detail-title"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-head">
          <div style={{ minWidth: 0 }}>
            <h2 id="detail-title">{item.title}</h2>
            <p>
              {item.category} · Posted by{" "}
              {item.author || item.source || "Community"}
            </p>
          </div>
          <button
            type="button"
            className="modal-close"
            onClick={triggerClose}
            aria-label="Close"
          >
            ×
          </button>
        </div>

        <div className="modal-scroll">
          <div className="detail-meta">
            {item.urgent && (
              <span className="badge badge-urgent">⚠ Urgent</span>
            )}
            {item.verified ? (
              <span className="badge badge-verified">✓ Verified Info</span>
            ) : (
              <span className="badge">Not independently verified</span>
            )}
            <span className={`badge${isLive ? " badge-live" : ""}`}>
              {isLive ? "Active now" : "Outside active time"}
            </span>
            <span className="badge badge-author">
              👤 {item.author || "Community"}
            </span>
          </div>

          <p className="detail-copy">{item.description}</p>

          {item.mediaUrl && (
            <div style={{ marginTop: 14 }}>
              <img
                src={item.mediaUrl}
                alt="Update media"
                style={{
                  width: "100%",
                  borderRadius: 12,
                  maxHeight: 300,
                  objectFit: "cover",
                }}
              />
            </div>
          )}

          {item.videoUrl && (
            <div style={{ marginTop: 14 }}>
              <video
                controls
                playsInline
                src={item.videoUrl}
                style={{
                  width: "100%",
                  borderRadius: 12,
                  maxHeight: 300,
                  background: "#000",
                }}
              />
            </div>
          )}

          {item.audioUrl && (
            <div style={{ marginTop: 14 }}>
              <audio
                controls
                src={item.audioUrl}
                style={{ width: "100%", marginTop: 4 }}
              />
            </div>
          )}

          <div className="detail-sss">
            <h3
              style={{
                fontSize: 12,
                textTransform: "uppercase",
                letterSpacing: ".06em",
                color: "var(--muted)",
                margin: "0 0 12px",
                fontWeight: 800,
              }}
            >
              Who, where, when
            </h3>
            <div
              className="info-sss"
              style={{ marginTop: 0, paddingTop: 0, borderTop: 0 }}
            >
              <div className="sss-cell">
                <div className="sss-label">Who</div>
                <div className="sss-value">{item.audience}</div>
              </div>
              <div className="sss-cell">
                <div className="sss-label">Where</div>
                <div className="sss-value">{item.location}</div>
              </div>
              <div className="sss-cell">
                <div className="sss-label">When</div>
                <div className="sss-value">
                  {formatDateTime(item.start)} – {formatDateTime(item.end)}
                </div>
              </div>
            </div>
          </div>

          <div className="engage-bar" style={{ marginTop: 8 }}>
            <button
              type="button"
              className={`engage-btn${iLiked ? " active" : ""}`}
              onClick={() => toggleLikeInfo(item.id)}
              disabled={isMine}
            >
              ▲ Upvote ({likeCount})
            </button>
            <button
              type="button"
              className={`engage-btn${iHelpful ? " helpful-done" : ""}`}
              onClick={() => markHelpfulInfo(item.id)}
              disabled={isMine}
            >
              🤝 Helpful ({helpfulCount})
            </button>
            {!item.verified && !isMine && (
              <button
                type="button"
                className="engage-btn"
                onClick={() => verifyInfo(item.id)}
              >
                ✓ Verify Information (+{POINTS.VERIFIED} pts)
              </button>
            )}
          </div>

          <p className="detail-copy" style={{ marginTop: 12 }}>
            <strong>Source:</strong> {item.source || "Community report"}
            <br />
            <strong>Posted by:</strong> {item.author || "Community"}
            <br />
            <strong>Reminder:</strong> Community reports may be unverified.
            Check official sources before making safety-critical decisions.
          </p>

          <div className="reply-section">
            <h3>Community Replies ({replies.length})</h3>
            {replies.length > 0 ? (
              <div className="reply-list">
                {replies.map((r) => {
                  const rMine = isOwnContribution(r.authorKey, r.author);
                  const rLikes = Object.keys(r.likes || {}).length;
                  const rLiked = Boolean(r.likes && r.likes[currentUserKey]);
                  const rHelpful = Object.keys(r.helpfulBy || {}).length;
                  const rIHelpful = Boolean(
                    r.helpfulBy && r.helpfulBy[currentUserKey]
                  );
                  return (
                    <div key={r.id} className="reply-item">
                      <div className="reply-head">
                        <div className="reply-author">
                          👤 {r.author || "Community Member"}{" "}
                          {rMine && <span className="lb-you">You</span>}
                        </div>
                        <span className="reply-time">
                          {formatDateTime(r.created)}
                        </span>
                      </div>
                      <p className="reply-text">{r.text}</p>
                      <div className="reply-actions">
                        <button
                          type="button"
                          className={`engage-btn${rLiked ? " active" : ""}`}
                          style={{
                            minHeight: 28,
                            padding: "4px 9px",
                            fontSize: "11.5px",
                          }}
                          onClick={() => toggleLikeReply(item.id, r.id)}
                          disabled={rMine}
                        >
                          ▲ {rLikes}
                        </button>
                        <button
                          type="button"
                          className={`engage-btn${rIHelpful ? " helpful-done" : ""}`}
                          style={{
                            minHeight: 28,
                            padding: "4px 9px",
                            fontSize: "11.5px",
                          }}
                          onClick={() => markHelpfulReply(item.id, r.id)}
                          disabled={rMine}
                        >
                          🤝 Helpful ({rHelpful})
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            ) : (
              <p
                style={{
                  fontSize: 13,
                  color: "var(--muted)",
                  margin: "0 0 12px",
                }}
              >
                No replies yet. Share helpful context to earn +
                {POINTS.VALID_REPLY} Valid Reply points.
              </p>
            )}

            <form className="reply-form" onSubmit={handleReplySubmit}>
              <textarea
                ref={replyInputRef}
                id="replyInput"
                maxLength={400}
                value={replyText}
                onChange={(e) => setReplyText(e.target.value)}
                placeholder="Add a helpful update, detour tip, or confirmation (min. 10 characters)..."
              />
              <div className="reply-hint">
                <span>
                  Valid reply: +{POINTS.VALID_REPLY} pts (once per update, min
                  10 chars)
                </span>
                <button type="submit" className="btn btn-primary btn-sm">
                  Post Reply
                </button>
              </div>
            </form>
          </div>
        </div>

        <div className="modal-foot">
          {isMine && (
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => deleteInfo(item.id)}
            >
              Delete
            </button>
          )}
          <button
            type="button"
            className="btn btn-secondary"
            onClick={triggerClose}
          >
            Close
          </button>
        </div>
      </section>
    </div>
  );
}
