"use client";

import React, { useEffect, useRef } from "react";
import { usePathname } from "next/navigation";
import { useInfoChain } from "@/context/InfoChainContext";
import { PAGES, isInfoActive } from "@/lib/constants";
import AuthScreen from "@/components/AuthScreen";
import RightColumn from "@/components/RightColumn";
import AddInfoModal from "@/components/AddInfoModal";
import DetailModal from "@/components/DetailModal";
import Toast from "@/components/Toast";
import AchievementPopup from "@/components/AchievementPopup";

const SIDE_ITEMS = [
  { page: "Home", icon: "⌂", label: "Home" },
  { page: "Explore", icon: "⌕", label: "Explore" },
  { page: "Ranking", icon: "🏆", label: "Ranking" },
  { page: "Updates", icon: "🔔", label: "Updates" },
  { page: "Profile", icon: "◉", label: "Profile" },
];

export default function AppShell({ children }) {
  const pathname = usePathname();
  const {
    hydrated,
    authState,
    infos,
    profile,
    currentPage,
    query,
    setQuery,
    swipeAnim,
    setSwipeAnim,
    modal,
    selectedInfo,
    connError,
    matchesProfile,
    go,
    openAdd,
  } = useInfoChain();

  const swipeRef = useRef({
    active: false,
    startX: 0,
    startY: 0,
    startTime: 0,
    locked: "",
  });

  // Clear swipe animation class after animation completes
  useEffect(() => {
    if (!swipeAnim) return;
    const t = setTimeout(() => setSwipeAnim(""), 260);
    return () => clearTimeout(t);
  }, [swipeAnim, setSwipeAnim]);

  // Horizontal touch swipe navigation on mobile between the 5 main pages
  useEffect(() => {
    const onTouchStart = (e) => {
      if (!authState.isLoggedIn || modal || window.innerWidth > 820) return;
      if (!e.touches || e.touches.length !== 1) return;
      const t = e.touches[0];
      const target = e.target;
      if (
        target?.closest?.(
          ".filters, input, textarea, select, audio, video, [data-no-swipe]"
        )
      ) {
        swipeRef.current.active = false;
        return;
      }
      swipeRef.current = {
        active: true,
        startX: t.clientX,
        startY: t.clientY,
        startTime: Date.now(),
        locked: "",
      };
    };

    const onTouchMove = (e) => {
      const s = swipeRef.current;
      if (!s.active || !e.touches || e.touches.length !== 1) return;
      const dx = e.touches[0].clientX - s.startX;
      const dy = e.touches[0].clientY - s.startY;
      const absDx = Math.abs(dx);
      const absDy = Math.abs(dy);

      if (!s.locked) {
        if (absDy > 10 && absDy >= absDx * 1.1) {
          s.locked = "v";
          s.active = false;
        } else if (absDx > 16 && absDx > absDy * 1.35) {
          s.locked = "h";
        }
      }
    };

    const onTouchEnd = (e) => {
      const s = swipeRef.current;
      if (!s.active || s.locked !== "h") {
        s.active = false;
        return;
      }
      s.active = false;
      const t = e.changedTouches?.[0];
      if (!t) return;
      const dx = t.clientX - s.startX;
      const dy = t.clientY - s.startY;
      const absDx = Math.abs(dx);
      const absDy = Math.abs(dy);
      const elapsed = Date.now() - s.startTime;

      const isSwipe =
        absDx > absDy * 1.4 && (absDx >= 56 || (absDx >= 36 && elapsed < 280));
      if (!isSwipe) return;

      const idx = PAGES.indexOf(currentPage);
      if (dx < 0 && idx < PAGES.length - 1) {
        go(PAGES[idx + 1], "anim-next");
      } else if (dx > 0 && idx > 0) {
        go(PAGES[idx - 1], "anim-prev");
      }
    };

    const onTouchCancel = () => {
      swipeRef.current.active = false;
      swipeRef.current.locked = "";
    };

    document.addEventListener("touchstart", onTouchStart, { passive: true });
    document.addEventListener("touchmove", onTouchMove, { passive: true });
    document.addEventListener("touchend", onTouchEnd, { passive: true });
    document.addEventListener("touchcancel", onTouchCancel, { passive: true });
    return () => {
      document.removeEventListener("touchstart", onTouchStart);
      document.removeEventListener("touchmove", onTouchMove);
      document.removeEventListener("touchend", onTouchEnd);
      document.removeEventListener("touchcancel", onTouchCancel);
    };
  }, [authState.isLoggedIn, modal, currentPage, go]);

  if (!hydrated) {
    return <div id="root" style={{ minHeight: "100vh" }} />;
  }

  // Dedicated /login route or unauthenticated state
  if (!authState.isLoggedIn || pathname === "/login") {
    return (
      <>
        <AuthScreen />
        <Toast />
      </>
    );
  }

  const unreadUpdates = infos.filter(
    (i) => matchesProfile(i) && isInfoActive(i)
  ).length;
  const animClass = swipeAnim ? ` ${swipeAnim}` : "";

  return (
    <>
      <div id="root">
        <div id="shellRoot">
          {connError && (
            <div className="conn-banner">
              ⚠ Can&apos;t reach the server. Showing last saved updates — new
              posts may not sync.
            </div>
          )}

          <header className="topbar">
            <div className="topbar-inner">
              <div
                className="brand"
                onClick={() => go("Home")}
                style={{ cursor: "pointer" }}
              >
                <div className="brand-mark">⛓</div>
                <div className="brand-text">
                  <span>InfoChain</span>
                  <span className="brand-tag">Local updates network</span>
                </div>
              </div>

              <div className="top-search">
                <span className="top-search-icon">⌕</span>
                <input
                  aria-label="Search updates"
                  placeholder="Search updates or places…"
                  value={query}
                  onChange={(e) => setQuery(e.target.value, true)}
                />
                {query && (
                  <button
                    type="button"
                    className="top-search-clear"
                    onClick={() => setQuery("", true)}
                    aria-label="Clear search"
                  >
                    ×
                  </button>
                )}
              </div>

              <div className="top-actions">
                <div className="live-pill">
                  <span className="live-dot" />
                  Live
                </div>
                <button
                  type="button"
                  className="avatar-btn"
                  aria-label="Open profile"
                  onClick={() => go("Profile")}
                  style={
                    profile.avatarUrl
                      ? {
                          backgroundImage: `url(${profile.avatarUrl})`,
                          color: "transparent",
                        }
                      : undefined
                  }
                >
                  {(profile.name || "G").slice(0, 1).toUpperCase()}
                </button>
              </div>
            </div>
          </header>

          <div className="app">
            <aside className="sidebar">
              {SIDE_ITEMS.map((item) => {
                const unread = item.page === "Updates" ? unreadUpdates : 0;
                return (
                  <button
                    key={item.page}
                    type="button"
                    className={`side-btn${currentPage === item.page ? " active" : ""}`}
                    onClick={() => go(item.page)}
                  >
                    <span className="side-icon">{item.icon}</span>
                    <span>{item.label}</span>
                    {unread > 0 && <span className="side-badge">{unread}</span>}
                  </button>
                );
              })}

              <div className="side-sep" />
              <div className="side-tip">
                <strong>Updates that fit you.</strong>
                See what matters near your area, earn reputation points, and
                help others stay informed.
              </div>
            </aside>

            <main id="mainStage" className={`main${animClass}`}>
              {children}
            </main>

            <RightColumn />
          </div>

          <button
            type="button"
            className="fab"
            onClick={openAdd}
            aria-label="Post an update"
          >
            ＋
          </button>

          <nav className="mobile-nav" aria-label="Primary navigation">
            {SIDE_ITEMS.map((item) => {
              const unread = item.page === "Updates" ? unreadUpdates : 0;
              return (
                <button
                  key={item.page}
                  type="button"
                  className={currentPage === item.page ? "active" : ""}
                  onClick={() => go(item.page)}
                >
                  <span className="nav-ico">{item.icon}</span>
                  <span className="nav-lbl">{item.label}</span>
                  {unread > 0 && (
                    <span className="nav-badge">
                      {unread > 99 ? "99+" : unread}
                    </span>
                  )}
                </button>
              );
            })}
          </nav>
        </div>

        <div id="modalRoot">
          {modal === "add" && <AddInfoModal />}
          {modal === "detail" && selectedInfo && (
            <DetailModal item={selectedInfo} />
          )}
        </div>
      </div>

      <AchievementPopup />
      <Toast />
    </>
  );
}
