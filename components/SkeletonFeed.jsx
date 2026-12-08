"use client";

import React from "react";

export default function SkeletonFeed() {
  return (
    <>
      {[0, 1, 2].map((idx) => (
        <div key={idx} className="card skeleton-card">
          <div style={{ display: "flex", gap: 14, marginBottom: 14 }}>
            <div
              className="sk"
              style={{
                width: 46,
                height: 46,
                borderRadius: 13,
                flex: "0 0 46px",
                margin: 0,
              }}
            />
            <div style={{ flex: 1 }}>
              <div className="sk" style={{ width: "70%", margin: 0 }} />
              <div className="sk" style={{ width: "40%", marginTop: 10 }} />
            </div>
          </div>
          <div className="sk" style={{ width: "100%" }} />
          <div className="sk" style={{ width: "85%" }} />
          <div className="sk" style={{ width: "55%" }} />
        </div>
      ))}
    </>
  );
}
