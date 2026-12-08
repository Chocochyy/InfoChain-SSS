"use client";

import React from "react";

export default function Avatar({ name, imgUrl, className = "avatar-btn" }) {
  const initial = (name || "G").slice(0, 1).toUpperCase();
  if (imgUrl) {
    return (
      <div
        className={className}
        style={{ backgroundImage: `url(${imgUrl})`, color: "transparent" }}
      >
        {initial}
      </div>
    );
  }
  return <div className={className}>{initial}</div>;
}
