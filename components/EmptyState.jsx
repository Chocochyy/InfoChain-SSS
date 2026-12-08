"use client";

import React from "react";

export default function EmptyState({ icon, title, msg, ctaLabel, onCta }) {
  return (
    <div className="card empty-state">
      <div className="empty-icon">{icon}</div>
      <strong>{title}</strong>
      <p>{msg}</p>
      {ctaLabel && onCta && (
        <button type="button" className="btn btn-primary btn-sm" onClick={onCta}>
          {ctaLabel}
        </button>
      )}
    </div>
  );
}
