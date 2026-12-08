"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";

export default function AchievementPopup() {
  const {
    activeAchievementPopup,
    achievementExiting,
    dismissAchievementPopup,
  } = useInfoChain();

  return (
    <div id="achievementLayer" className="ach-popup-layer" aria-live="polite">
      {activeAchievementPopup && (
        <div
          className={`ach-popup${achievementExiting ? " is-exiting" : ""}`}
          role="status"
          aria-label={`Achievement Unlocked: ${activeAchievementPopup.name}`}
        >
          <div className="ach-popup-row">
            <div className="ach-popup-emblem">{activeAchievementPopup.icon}</div>
            <div className="ach-popup-body">
              <div className="ach-popup-kicker">🏆 ACHIEVEMENT UNLOCKED!</div>
              <div className="ach-popup-title">{activeAchievementPopup.name}</div>
              <p className="ach-popup-msg">{activeAchievementPopup.popupMsg}</p>
              <span className="ach-popup-reward">
                +{activeAchievementPopup.reward} Contribution Score
              </span>
            </div>
            <button
              type="button"
              className="ach-popup-close"
              onClick={dismissAchievementPopup}
              aria-label="Dismiss achievement notification"
            >
              ×
            </button>
          </div>
          <div className="ach-popup-bar">
            <div className="ach-popup-bar-fill" />
          </div>
        </div>
      )}
    </div>
  );
}
