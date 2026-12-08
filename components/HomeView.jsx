"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { CATEGORIES, isInfoActive } from "@/lib/constants";
import InfoCard from "@/components/InfoCard";
import SkeletonFeed from "@/components/SkeletonFeed";
import EmptyState from "@/components/EmptyState";

export default function HomeView() {
  const {
    infos,
    filteredInfos,
    filter,
    setFilter,
    loading,
    matchesProfile,
    openAdd,
    go,
  } = useInfoChain();

  const activeCount = infos.filter(isInfoActive).length;
  const relevantCount = infos.filter(
    (i) => matchesProfile(i) && isInfoActive(i)
  ).length;
  const counts = {};
  infos.forEach((i) => {
    counts[i.category] = (counts[i.category] || 0) + 1;
  });

  return (
    <>
      <section className="hero">
        <div className="hero-eyebrow">● Local updates, right now</div>
        <h1>
          Know what&apos;s happening
          <br />
          near you, right now.
        </h1>
        <p>
          Road closures, floods, events, and safety alerts for your area — shared
          by your community and local sources. Post your own update in seconds.
        </p>
        <div className="hero-cta">
          <button type="button" className="btn btn-primary" onClick={openAdd}>
            ＋ Post an update
          </button>
          <button
            type="button"
            className="btn btn-ghost"
            onClick={() => go("Explore")}
          >
            Browse all →
          </button>
        </div>
        <div className="hero-metrics">
          <div className="hero-metric">
            <div className="hero-metric-num">{infos.length}</div>
            <div className="hero-metric-label">Total updates</div>
          </div>
          <div className="hero-metric">
            <div className="hero-metric-num">{activeCount}</div>
            <div className="hero-metric-label">Active now</div>
          </div>
          <div className="hero-metric">
            <div className="hero-metric-num">{relevantCount}</div>
            <div className="hero-metric-label">Near your area</div>
          </div>
        </div>
      </section>

      <div className="section-head">
        <div>
          <h2>Latest updates</h2>
          <p>From your community and public sources</p>
        </div>
      </div>

      <div className="filters">
        {CATEGORIES.map((c) => (
          <button
            key={c.key}
            type="button"
            className={`chip${filter === c.key ? " active" : ""}`}
            onClick={() => setFilter(c.key)}
          >
            {c.icon} {c.key}
            {c.key !== "All" && counts[c.key] ? (
              <span className="chip-count">{counts[c.key]}</span>
            ) : null}
            {c.key === "All" ? (
              <span className="chip-count">{infos.length}</span>
            ) : null}
          </button>
        ))}
      </div>

      <div className="feed">
        {loading ? (
          <SkeletonFeed />
        ) : filteredInfos.length > 0 ? (
          filteredInfos.map((item) => <InfoCard key={item.id} item={item} />)
        ) : (
          <EmptyState
            icon="📭"
            title="No updates match that yet"
            msg="Try a different category or keyword — or post the first update for your area."
            ctaLabel="＋ Post an update"
            onCta={openAdd}
          />
        )}
      </div>
    </>
  );
}
