export const PAGES = ["Home", "Explore", "Ranking", "Updates", "Profile"];

export const PAGE_ROUTES = {
  Home: "/",
  Explore: "/explore",
  Ranking: "/ranking",
  Updates: "/updates",
  Profile: "/profile",
};

export const ROUTE_TO_PAGE = {
  "/": "Home",
  "/explore": "Explore",
  "/ranking": "Ranking",
  "/updates": "Updates",
  "/profile": "Profile",
};

export const POINTS = {
  VALID_REPLY: 5,
  LIKE_UPVOTE: 2,
  HELPFUL: 10,
  VERIFIED: 15,
};

export const REPUTATION_LEVELS = [
  { min: 0, max: 49, title: "Newcomer", badge: "🌱", color: "#475569", bg: "#f1f5f9" },
  { min: 50, max: 149, title: "Contributor", badge: "✨", color: "#1d4ed8", bg: "#dbeafe" },
  { min: 150, max: 349, title: "Knowledge Seeker", badge: "🧭", color: "#0369a1", bg: "#e0f2fe" },
  { min: 350, max: 699, title: "Knowledge Keeper", badge: "🛡️", color: "#6d28d9", bg: "#ede9fe" },
  { min: 700, max: 1199, title: "Trusted Mind", badge: "💎", color: "#0f766e", bg: "#ccfbf1" },
  { min: 1200, max: Infinity, title: "Community Icon", badge: "👑", color: "#b45309", bg: "#fef3c7" },
];

export const CATEGORIES = [
  { key: "All", icon: "🌐" },
  { key: "Road Closure", icon: "🚧" },
  { key: "Flood & Weather", icon: "🌧️" },
  { key: "Accident", icon: "🚑" },
  { key: "Road Maintenance", icon: "🛠️" },
  { key: "Public Event", icon: "🎪" },
  { key: "Emergency", icon: "🆘" },
];

export const CAT_ICONS = {
  "Road Closure": "🚧",
  "Flood & Weather": "🌧️",
  Accident: "🚑",
  "Road Maintenance": "🛠️",
  "Public Event": "🎪",
  Emergency: "🆘",
};

export const ACHIEVEMENTS_CONFIG = [
  {
    id: "first_voice",
    icon: "🗣️",
    name: "First Voice",
    desc: "Publish your first local update or valid community reply.",
    popupMsg: "You shared your first voice with the community!",
    reward: 10,
    check: (s) => s.totalContributions >= 1,
    progress: (s) => ({ cur: Math.min(s.totalContributions, 1), target: 1, unit: "contribution" }),
  },
  {
    id: "conversation_starter",
    icon: "💬",
    name: "Conversation Starter",
    desc: "Add helpful context by posting 3 valid replies.",
    popupMsg: "Your replies are sparking helpful discussions!",
    reward: 15,
    check: (s) => s.validReplies >= 3,
    progress: (s) => ({ cur: Math.min(s.validReplies, 3), target: 3, unit: "valid replies" }),
  },
  {
    id: "helpful_mind",
    icon: "🤝",
    name: "Helpful Mind",
    desc: "Receive your first Helpful Contribution mark from peers.",
    popupMsg: "Your contribution helped the community!",
    reward: 10,
    check: (s) => s.helpfulContributions >= 1,
    progress: (s) => ({ cur: Math.min(s.helpfulContributions, 1), target: 1, unit: "helpful mark" }),
  },
  {
    id: "problem_solver",
    icon: "🧩",
    name: "Problem Solver",
    desc: "Earn 3 Helpful Contribution marks across updates or replies.",
    popupMsg: "Neighbors rely on your practical solutions!",
    reward: 20,
    check: (s) => s.helpfulContributions >= 3,
    progress: (s) => ({ cur: Math.min(s.helpfulContributions, 3), target: 3, unit: "helpful marks" }),
  },
  {
    id: "knowledge_sharer",
    icon: "✅",
    name: "Knowledge Sharer",
    desc: "Share information verified by another community member.",
    popupMsg: "Your update was verified by the community!",
    reward: 15,
    check: (s) => s.verifiedContributions >= 1,
    progress: (s) => ({ cur: Math.min(s.verifiedContributions, 1), target: 1, unit: "verified post" }),
  },
  {
    id: "consistency_keeper",
    icon: "📅",
    name: "Consistency Keeper",
    desc: "Stay active and contribute across 3 different calendar days.",
    popupMsg: "Your steady participation keeps InfoChain reliable!",
    reward: 20,
    check: (s) => s.activeDays >= 3,
    progress: (s) => ({ cur: Math.min(s.activeDays, 3), target: 3, unit: "active days" }),
  },
  {
    id: "community_favorite",
    icon: "❤️",
    name: "Community Favorite",
    desc: "Receive 5 upvotes from fellow community members.",
    popupMsg: "The community appreciates your updates!",
    reward: 25,
    check: (s) => s.likesReceived >= 5,
    progress: (s) => ({ cur: Math.min(s.likesReceived, 5), target: 5, unit: "upvotes received" }),
  },
];

// H4: Aligned strictly with storage.rules validAudioUpload() and filename extensions (m4a|aac|mp3|mp4)
export const AUDIO_MIME_CANDIDATES = [
  "audio/mp4;codecs=mp4a.40.2",
  "audio/mp4",
  "audio/aac",
  "audio/mpeg",
];

export const VIDEO_MIME_CANDIDATES = [
  "video/webm;codecs=vp9,opus",
  "video/webm;codecs=vp8,opus",
  "video/webm;codecs=h264,opus",
  "video/webm",
  "video/mp4;codecs=avc1.42E01E,mp4a.40.2",
  "video/mp4",
];

export function todayAt(h) {
  const d = new Date();
  d.setHours(h, 0, 0, 0);
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function createSeedInfos() {
  const now = Date.now();
  return [
    {
      id: "i1",
      title: "Road closure on Merdeka Street",
      category: "Road Closure",
      icon: "🚧",
      location: "Merdeka Street, Cikarang",
      start: todayAt(9),
      end: todayAt(17),
      audience: "Drivers and commuters",
      description:
        "The road is temporarily closed for maintenance. Please allow extra travel time and follow on-site signs.",
      source: "Local community report",
      status: "Active",
      urgent: true,
      verified: false,
      likes: {},
      helpfulBy: {},
      replies: {},
      created: now - 1000 * 60 * 18,
    },
    {
      id: "i2",
      title: "Flooding near the Old Market",
      category: "Flood & Weather",
      icon: "🌧️",
      location: "Old Market, Cikarang",
      start: todayAt(7),
      end: todayAt(20),
      audience: "Residents and pedestrians nearby",
      description:
        "Water is covering part of the street after heavy rain. Avoid the low-lying section if possible.",
      source: "Community report",
      status: "Active",
      urgent: true,
      verified: false,
      likes: {},
      helpfulBy: {},
      replies: {},
      created: now - 1000 * 60 * 42,
    },
    {
      id: "i3",
      title: "Road maintenance in progress",
      category: "Road Maintenance",
      icon: "🛠️",
      location: "Jababeka Boulevard",
      start: todayAt(8),
      end: todayAt(18),
      audience: "Drivers and public transport users",
      description:
        "One lane is being repaired. Traffic may move slowly during working hours.",
      source: "Public works notice",
      status: "Active",
      urgent: false,
      verified: true,
      likes: {},
      helpfulBy: {},
      replies: {},
      created: now - 1000 * 60 * 90,
    },
    {
      id: "i4",
      title: "Community health event",
      category: "Public Event",
      icon: "🎪",
      location: "Cikarang Community Hall",
      start: todayAt(10),
      end: todayAt(15),
      audience: "Local residents",
      description:
        "A free community health information event is taking place today. Check with the organizer for availability.",
      source: "Organizer announcement",
      status: "Active",
      urgent: false,
      verified: true,
      likes: {},
      helpfulBy: {},
      replies: {},
      created: now - 1000 * 60 * 130,
    },
    {
      id: "i5",
      title: "Minor traffic accident reported",
      category: "Accident",
      icon: "🚑",
      location: "Near the east entrance, Jababeka",
      start: todayAt(8),
      end: todayAt(12),
      audience: "Drivers passing the east entrance",
      description:
        "Traffic is moving slowly near the entrance. Please drive carefully and follow instructions from authorities.",
      source: "Community report",
      status: "Active",
      urgent: true,
      verified: false,
      likes: {},
      helpfulBy: {},
      replies: {},
      created: now - 1000 * 60 * 160,
    },
  ];
}

export const DEFAULT_PROFILE = {
  name: "Guest User",
  location: "Cikarang",
  categories: ["Road Closure", "Flood & Weather", "Accident"],
  timePreference: "Any time",
  avatarUrl: null,
};

export function formatDateTime(s) {
  return s
    ? new Date(s).toLocaleString([], {
        month: "short",
        day: "numeric",
        hour: "2-digit",
        minute: "2-digit",
      })
    : "Not set";
}

export function formatTimeOnly(s) {
  return s
    ? new Date(s).toLocaleTimeString([], {
        hour: "2-digit",
        minute: "2-digit",
      })
    : "Not set";
}

export function isInfoActive(i) {
  if (!i?.start || !i?.end) return false;
  const now = Date.now();
  return new Date(i.start).getTime() <= now && new Date(i.end).getTime() >= now;
}

export function formatDuration(totalSeconds) {
  const s = Math.max(0, Math.floor(totalSeconds || 0));
  const mins = Math.floor(s / 60);
  const secs = s % 60;
  return `${String(mins).padStart(2, "0")}:${String(secs).padStart(2, "0")}`;
}

export function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return "0 B";
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function loadLocal(key, fallback) {
  if (typeof window === "undefined") return fallback;
  try {
    const raw = window.localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

export function saveLocal(key, value) {
  if (typeof window === "undefined") return false;
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
    return true;
  } catch (err) {
    console.warn(`localStorage write failed for ${key}:`, err);
    return false;
  }
}
