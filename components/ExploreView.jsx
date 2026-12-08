"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { CATEGORIES } from "@/lib/constants";
import InfoCard from "@/components/InfoCard";
import EmptyState from "@/components/EmptyState";

export default function ExploreView() {
  const {
    filteredInfos,
    filter,
    setFilter,
    query,
    setQuery,
    openAdd,
  } = useInfoChain();

  const q = query.trim();
  const countMsg = q
    ? filteredInfos.length === 1
      ? `1 update matches “${q}”`
      : `${filteredInfos.length} updates match “${q}”`
    : `${filteredInfos.length} ${filteredInfos.length === 1 ? "update" : "updates"} total`;

  return (
    <>
      <div className="page-head">
        <h1>Explore</h1>
        <p>Search updates by keyword, category, or location.</p>
      </div>

      <div className="explore-search">
        <span className="explore-search-icon">⌕</span>
        <input
          type="search"
          id="exploreSearch"
          aria-label="Search updates"
          placeholder="Try “flood”, “Merdeka”, “road closure”…"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          autoComplete="off"
        />
        {q && (
          <button
            type="button"
            className="explore-search-clear"
            onClick={() => setQuery("")}
            aria-label="Clear search"
          >
            ×
          </button>
        )}
      </div>
      <div className="explore-count">{countMsg}</div>

      <div className="filters">
        {CATEGORIES.map((c) => (
          <button
            key={c.key}
            type="button"
            className={`chip${filter === c.key ? " active" : ""}`}
            onClick={() => setFilter(c.key)}
          >
            {c.icon} {c.key}
          </button>
        ))}
      </div>

      <div className="feed">
        {filteredInfos.length > 0 ? (
          filteredInfos.map((item) => <InfoCard key={item.id} item={item} />)
        ) : (
          <EmptyState
            icon="🔍"
            title={q ? `No updates match “${q}”` : "No matching updates"}
            msg={
              q
                ? "Try a broader keyword, or clear the search to see everything."
                : "Try a different category or post the first update for your area."
            }
            ctaLabel={q ? "Clear search" : "＋ Post an update"}
            onCta={q ? () => setQuery("") : openAdd}
          />
        )}
      </div>
    </>
  );
}
