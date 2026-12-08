"use client";

import React, { createContext, useContext, useState, useEffect, useRef, useCallback, useMemo } from "react";
import { useRouter, usePathname } from "next/navigation";
import {
  PAGES,
  PAGE_ROUTES,
  ROUTE_TO_PAGE,
  POINTS,
  CAT_ICONS,
  ACHIEVEMENTS_CONFIG,
  DEFAULT_PROFILE,
  createSeedInfos,
  loadLocal,
  saveLocal,
} from "@/lib/constants";
import {
  userKeyFor,
  reconcileLedger,
  getLeaderboard,
  getUserStats,
} from "@/lib/contributionEngine";
import { isFirebaseConfigured } from "@/lib/firebase";
import {
  registerWithEmail,
  loginWithEmail,
  loginWithGoogle,
  resolveGoogleRedirect,
  updateFirebaseDisplayName,
  logoutUser,
  subscribeToAuthState,
  formatAuthError,
} from "@/services/authService";
import {
  subscribeToInfos,
  saveInfoDocument,
  updateInfoFields,
  deleteInfoDocument,
  deleteField,
  subscribeToPublicUsers,
  savePublicUserDocument,
  subscribeToLedger,
  saveLedgerTransaction,
  deleteLedgerTransaction,
  subscribeToAchievements,
  saveUserAchievement,
} from "@/services/firestoreService";
import {
  uploadUpdateMedia,
  uploadUserAvatar,
  deleteStorageFileByUrl,
} from "@/services/storageService";

const InfoChainContext = createContext(null);

export function InfoChainProvider({ children }) {
  const router = useRouter();
  const pathname = usePathname();

  const [hydrated, setHydrated] = useState(false);
  const [authState, setAuthState] = useState({
    isLoggedIn: false,
    currentUser: null,
    usersList: [],
  });
  const [infos, setInfos] = useState([]);
  const [profile, setProfile] = useState(DEFAULT_PROFILE);
  const [publicUsers, setPublicUsers] = useState({});
  const [ledgerMap, setLedgerMap] = useState({});
  const [unlockedAchievements, setUnlockedAchievements] = useState({});

  const [filter, setFilter] = useState("All");
  const [query, setQuery] = useState("");
  const [rankingPeriod, setRankingPeriod] = useState("weekly");
  const [rankingTab, setRankingTab] = useState("leaderboard");
  const [swipeAnim, setSwipeAnim] = useState("");

  const [modal, setModal] = useState(null); // null | "add" | "detail"
  const [selectedId, setSelectedId] = useState(null);
  const [focusReplyOnOpen, setFocusReplyOnOpen] = useState(false);

  const [loading, setLoading] = useState(true);
  const [connError, setConnError] = useState(false);

  const [toastMsg, setToastMsg] = useState("");
  const [toastVisible, setToastVisible] = useState(false);
  const toastTimerRef = useRef(null);

  const [activeAchievementPopup, setActiveAchievementPopup] = useState(null);
  const [achievementExiting, setAchievementExiting] = useState(false);
  const achievementQueueRef = useRef([]);
  const achievementAutoTimerRef = useRef(null);
  const achievementExitTimerRef = useRef(null);

  const lastReplyAtRef = useRef({});
  const initialSyncCompletedRef = useRef(false);
  const seededRef = useRef(false);

  const currentPage = ROUTE_TO_PAGE[pathname] || "Home";

  const notify = useCallback((msg) => {
    setToastMsg(msg);
    setToastVisible(true);
    if (toastTimerRef.current) clearTimeout(toastTimerRef.current);
    toastTimerRef.current = setTimeout(() => {
      setToastVisible(false);
    }, 2800);
  }, []);

  const showNextAchievementPopup = useCallback(() => {
    if (!achievementQueueRef.current.length) {
      setActiveAchievementPopup(null);
      setAchievementExiting(false);
      return;
    }
    const nextAch = achievementQueueRef.current.shift();
    setAchievementExiting(false);
    setActiveAchievementPopup(nextAch);
    if (achievementAutoTimerRef.current) clearTimeout(achievementAutoTimerRef.current);
    if (achievementExitTimerRef.current) clearTimeout(achievementExitTimerRef.current);
    achievementAutoTimerRef.current = setTimeout(() => {
      setAchievementExiting(true);
      achievementExitTimerRef.current = setTimeout(() => {
        setActiveAchievementPopup(null);
        setAchievementExiting(false);
        showNextAchievementPopup();
      }, 240);
    }, 4200);
  }, []);

  const dismissAchievementPopup = useCallback(() => {
    if (achievementAutoTimerRef.current) clearTimeout(achievementAutoTimerRef.current);
    if (achievementExitTimerRef.current) clearTimeout(achievementExitTimerRef.current);
    setAchievementExiting(true);
    achievementExitTimerRef.current = setTimeout(() => {
      setActiveAchievementPopup(null);
      setAchievementExiting(false);
      showNextAchievementPopup();
    }, 240);
  }, [showNextAchievementPopup]);

  const enqueueAchievementPopup = useCallback(
    (cfg) => {
      if (!cfg) return;
      if (activeAchievementPopup?.id === cfg.id) return;
      if (achievementQueueRef.current.some((a) => a.id === cfg.id)) return;
      achievementQueueRef.current.push(cfg);
      if (!activeAchievementPopup) {
        showNextAchievementPopup();
      }
    },
    [activeAchievementPopup, showNextAchievementPopup]
  );

  // Hydrate initial state from localStorage on client mount
  useEffect(() => {
    const savedAuth = loadLocal("ic_auth_v5", {
      isLoggedIn: false,
      currentUser: null,
      usersList: [],
    });
    const savedProfile = {
      ...DEFAULT_PROFILE,
      ...loadLocal("ic_profile_v2", DEFAULT_PROFILE),
    };
    const savedInfos = loadLocal("ic_infos_v2", createSeedInfos());
    const savedPublicUsers = loadLocal("ic_users_public_v1", {});
    const savedLedger = loadLocal("ic_ledger_v1", {});
    const savedAchievements = loadLocal("ic_achievements_v1", {});

    // Dev shortcut: ?dev=1 skips login for testing
    const params = new URLSearchParams(window.location.search);
    if (params.get("dev") === "1" && !savedAuth.isLoggedIn) {
      savedAuth.isLoggedIn = true;
      savedAuth.currentUser = {
        name: savedProfile.name || "Guest User",
        email: "dev@local",
        uid: "dev-local",
      };
      if (!savedAuth.usersList.length) {
        savedAuth.usersList.push(savedAuth.currentUser);
      }
    }

    if (savedAuth.isLoggedIn && savedAuth.currentUser?.name) {
      savedProfile.name = savedAuth.currentUser.name;
    }

    const { ledger: reconciled } = reconcileLedger(savedInfos, savedLedger);
    setAuthState(savedAuth);
    setProfile(savedProfile);
    setInfos(savedInfos);
    setPublicUsers(savedPublicUsers);
    setLedgerMap(reconciled);
    setUnlockedAchievements(savedAchievements);
    setHydrated(true);

    if (!isFirebaseConfigured) {
      setLoading(false);
      initialSyncCompletedRef.current = true;
    }
  }, []);

  const currentUserKey = useMemo(() => {
    return userKeyFor(profile.name, authState.currentUser?.email);
  }, [profile.name, authState.currentUser?.email]);

  const ensurePublicUser = useCallback(
    (name, email, avatarUrl, syncCloud = true, uid = null, prefs = null) => {
      if (!name && !email) return null;
      const key = userKeyFor(name, email);
      setPublicUsers((prevMap) => {
        const prev = prevMap[key] || {};
        const record = {
          userKey: key,
          uid: uid || prev.uid || authState.currentUser?.uid || null,
          name: (name || prev.name || "Community Member").trim(),
          email: email || prev.email || "",
          avatarUrl: avatarUrl !== undefined ? avatarUrl : prev.avatarUrl || null,
          location: prefs?.location ?? prev.location ?? profile.location ?? DEFAULT_PROFILE.location,
          categories: prefs?.categories ?? prev.categories ?? profile.categories ?? DEFAULT_PROFILE.categories,
          timePreference: prefs?.timePreference ?? prev.timePreference ?? profile.timePreference ?? DEFAULT_PROFILE.timePreference,
          joinedAt: prev.joinedAt || Date.now(),
          updatedAt: Date.now(),
        };
        const nextMap = { ...prevMap, [key]: record };
        saveLocal("ic_users_public_v1", nextMap);
        if (syncCloud && isFirebaseConfigured && record.uid) {
          savePublicUserDocument(key, {
            userKey: record.userKey,
            uid: record.uid,
            name: record.name,
            avatarUrl: record.avatarUrl || null,
            location: record.location,
            categories: record.categories,
            timePreference: record.timePreference,
            joinedAt: record.joinedAt,
            updatedAt: record.updatedAt,
          }).catch(() => {});
        }
        return nextMap;
      });
      return key;
    },
    [authState.currentUser?.uid, profile.location, profile.categories, profile.timePreference]
  );

  // Apply Firebase Auth user to local state
  const applyFirebaseUser = useCallback(
    (fbUser, { showToast = false } = {}) => {
      if (!fbUser) return;
      const email = (fbUser.email || "").trim();
      const name = (
        fbUser.displayName ||
        (email ? email.split("@")[0] : "Community Member")
      ).trim();
      const photo = fbUser.photoURL || null;
      const uid = fbUser.uid;
      const providerId = fbUser.providerData?.[0]?.providerId || "password";

      setAuthState((prev) => {
        const prevEmail = prev.currentUser?.email || "";
        const usersList = [...(prev.usersList || [])];
        const existingIdx = usersList.findIndex((u) => u.email === email);
        const userObj = {
          uid,
          name,
          email,
          provider: providerId.includes("google") ? "google" : "password",
          photoURL: photo,
        };
        if (existingIdx >= 0) {
          usersList[existingIdx] = { ...usersList[existingIdx], ...userObj };
        } else if (email) {
          usersList.push(userObj);
        }
        const next = { isLoggedIn: true, currentUser: userObj, usersList };
        saveLocal("ic_auth_v5", next);

        setProfile((prevProf) => {
          const nextProf = {
            ...prevProf,
            name: name || prevProf.name,
            avatarUrl:
              prevEmail !== email
                ? photo || null
                : prevProf.avatarUrl || photo || null,
          };
          saveLocal("ic_profile_v2", nextProf);
          ensurePublicUser(nextProf.name, email, nextProf.avatarUrl, true, uid);
          return nextProf;
        });

        return next;
      });

      if (showToast) {
        notify(`Signed in as ${name}`);
      }
    },
    [ensurePublicUser, notify]
  );

  // Subscribe to Firebase Auth state & handle redirect result
  useEffect(() => {
    if (!hydrated || !isFirebaseConfigured) return;

    resolveGoogleRedirect()
      .then((user) => {
        if (user) applyFirebaseUser(user, { showToast: true });
      })
      .catch((err) => {
        if (err?.code) notify(formatAuthError(err));
      });

    const unsub = subscribeToAuthState((fbUser) => {
      if (fbUser) {
        applyFirebaseUser(fbUser, { showToast: false });
      }
    });

    return () => unsub();
  }, [hydrated, applyFirebaseUser, notify]);

  // Subscribe to Firestore real-time collections
  useEffect(() => {
    if (!hydrated || !isFirebaseConfigured) return;

    const loadingTimeout = setTimeout(() => {
      setLoading(false);
      initialSyncCompletedRef.current = true;
    }, 2500);

    const unsubInfos = subscribeToInfos(
      (cloudInfos) => {
        clearTimeout(loadingTimeout);
        if (cloudInfos.length > 0) {
          setInfos(cloudInfos);
          saveLocal("ic_infos_v2", cloudInfos);
          setLedgerMap((prev) => {
            const { ledger, changed } = reconcileLedger(cloudInfos, prev);
            if (changed) saveLocal("ic_ledger_v1", ledger);
            return ledger;
          });
        } else if (!seededRef.current) {
          seededRef.current = true;
          const seed = createSeedInfos();
          setInfos(seed);
          saveLocal("ic_infos_v2", seed);
          if (authState.currentUser?.uid) {
            seed.forEach((item) => {
              saveInfoDocument(item).catch(() => {});
            });
          }
        }
        initialSyncCompletedRef.current = true;
        setLoading(false);
        setConnError(false);
      },
      (err) => {
        console.error("Firestore infos sync failed:", err);
        setConnError(true);
        setLoading(false);
        initialSyncCompletedRef.current = true;
      }
    );

    const unsubUsers = subscribeToPublicUsers(
      (cloudUsers) => {
        setPublicUsers((prev) => {
          const merged = { ...prev, ...cloudUsers };
          saveLocal("ic_users_public_v1", merged);
          return merged;
        });
        const myCloud = cloudUsers[currentUserKey];
        if (myCloud && authState.isLoggedIn) {
          setProfile((prevProf) => {
            const synced = {
              ...prevProf,
              name: myCloud.name || prevProf.name,
              avatarUrl: myCloud.avatarUrl !== undefined ? myCloud.avatarUrl : prevProf.avatarUrl,
              location: myCloud.location || prevProf.location,
              categories: Array.isArray(myCloud.categories) ? myCloud.categories : prevProf.categories,
              timePreference: myCloud.timePreference || prevProf.timePreference,
            };
            saveLocal("ic_profile_v2", synced);
            return synced;
          });
        }
      },
      () => {}
    );

    const unsubLedger = subscribeToLedger(
      (cloudLedger) => {
        setLedgerMap(() => {
          saveLocal("ic_ledger_v1", cloudLedger);
          return cloudLedger;
        });
      },
      () => {}
    );

    const unsubAchievements = subscribeToAchievements(
      (cloudAch) => {
        setUnlockedAchievements((prev) => {
          const merged = { ...prev };
          Object.entries(cloudAch).forEach(([uKey, aMap]) => {
            merged[uKey] = { ...(merged[uKey] || {}), ...aMap };
          });
          saveLocal("ic_achievements_v1", merged);
          return merged;
        });
      },
      () => {}
    );

    return () => {
      clearTimeout(loadingTimeout);
      unsubInfos();
      unsubUsers();
      unsubLedger();
      unsubAchievements();
    };
  }, [hydrated]);

  // Body modal scroll lock + Escape key close
  useEffect(() => {
    if (typeof document === "undefined") return;
    if (modal) document.body.classList.add("modal-open");
    else document.body.classList.remove("modal-open");

    const onKeyDown = (e) => {
      if (e.key === "Escape" && modal) {
        setModal(null);
        setSelectedId(null);
      }
    };
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.classList.remove("modal-open");
    };
  }, [modal]);

  const recordTransaction = useCallback((tx) => {
    if (!tx || !tx.id || !tx.userKey) return false;
    let added = false;
    setLedgerMap((prev) => {
      if (prev[tx.id]) return prev;
      added = true;
      const next = { ...prev, [tx.id]: tx };
      saveLocal("ic_ledger_v1", next);
      if (isFirebaseConfigured) {
        saveLedgerTransaction(tx).catch(() => {});
      }
      return next;
    });
    return added;
  }, []);

  const removeTransaction = useCallback((txId) => {
    setLedgerMap((prev) => {
      if (!prev[txId]) return prev;
      const next = { ...prev };
      delete next[txId];
      saveLocal("ic_ledger_v1", next);
      if (isFirebaseConfigured) {
        deleteLedgerTransaction(txId).catch(() => {});
      }
      return next;
    });
  }, []);

  const checkAndGrantAchievements = useCallback(
    (userKey, { notifyUser = true, overrideInfos, overrideLedger } = {}) => {
      if (!userKey || userKey === "guest") return [];
      const snapshotState = {
        infos: overrideInfos || infos,
        ledgerMap: overrideLedger || ledgerMap,
        publicUsers,
        authState,
        profile,
        unlockedAchievements,
      };
      const stats = getUserStats(snapshotState, userKey);
      const userName =
        publicUsers[userKey]?.name || profile.name || "Community Member";
      const newlyUnlocked = [];

      ACHIEVEMENTS_CONFIG.forEach((cfg) => {
        const met = cfg.check(stats);
        const existing = unlockedAchievements[userKey]?.[cfg.id];
        if (met && !existing) {
          const now = Date.now();
          const record = { unlockedAt: now, notified: true };
          newlyUnlocked.push(cfg);

          setUnlockedAchievements((prev) => {
            const next = {
              ...prev,
              [userKey]: { ...(prev[userKey] || {}), [cfg.id]: record },
            };
            saveLocal("ic_achievements_v1", next);
            return next;
          });

          recordTransaction({
            id: `tx_ach_${cfg.id}_${userKey}`,
            userKey,
            userName,
            type: "achievement",
            achievementId: cfg.id,
            points: cfg.reward,
            targetType: "achievement",
            targetId: cfg.id,
            actorKey: userKey,
            createdAt: now,
          });

          if (isFirebaseConfigured) {
            saveUserAchievement(userKey, cfg.id, record).catch(() => {});
          }

          if (notifyUser && authState.isLoggedIn && userKey === currentUserKey) {
            enqueueAchievementPopup(cfg);
          }
        }
      });

      return newlyUnlocked;
    },
    [
      infos,
      ledgerMap,
      publicUsers,
      authState,
      profile,
      unlockedAchievements,
      currentUserKey,
      recordTransaction,
      enqueueAchievementPopup,
    ]
  );

  // Navigation
  const go = useCallback(
    (targetPage, dir = "") => {
      const normalized = PAGES.includes(targetPage) ? targetPage : "Home";
      const oldIdx = PAGES.indexOf(currentPage);
      const newIdx = PAGES.indexOf(normalized);
      if (oldIdx !== newIdx) {
        setSwipeAnim(dir || (newIdx > oldIdx ? "anim-next" : "anim-prev"));
        if (typeof window !== "undefined") {
          window.scrollTo({ top: 0, behavior: "instant" });
        }
      } else {
        setSwipeAnim("");
      }
      setModal(null);
      setSelectedId(null);
      setFilter("All");
      setQuery("");
      router.push(PAGE_ROUTES[normalized]);
    },
    [currentPage, router]
  );

  const handleSetQuery = useCallback(
    (val, fromTopBar = false) => {
      setQuery(val);
      if (fromTopBar && val.trim() && currentPage !== "Home" && currentPage !== "Explore") {
        router.push("/explore");
      }
    },
    [currentPage, router]
  );

  // Auth actions
  const register = useCallback(
    async (name, email, password) => {
      if (isFirebaseConfigured) {
        try {
          const fbUser = await registerWithEmail(name, email, password);
          applyFirebaseUser(fbUser, { showToast: false });
          notify("Account created! Welcome to InfoChain.");
          router.push("/");
          return;
        } catch (err) {
          throw new Error(formatAuthError(err));
        }
      }

      // Offline/local fallback
      const existing = authState.usersList.find((u) => u.email === email);
      if (existing) {
        throw new Error("This email is already registered. Sign in instead.");
      }
      const newUser = { name, email, password, uid: `local_${Date.now()}` };
      const next = {
        isLoggedIn: true,
        currentUser: newUser,
        usersList: [...authState.usersList, newUser],
      };
      setAuthState(next);
      saveLocal("ic_auth_v5", next);
      setProfile((prev) => {
        const nextProf = { ...prev, name };
        saveLocal("ic_profile_v2", nextProf);
        return nextProf;
      });
      ensurePublicUser(name, email, null, false, newUser.uid);
      notify("Account created.");
      router.push("/");
    },
    [authState.usersList, applyFirebaseUser, ensurePublicUser, notify, router]
  );

  const login = useCallback(
    async (email, password) => {
      if (isFirebaseConfigured) {
        try {
          const fbUser = await loginWithEmail(email, password);
          applyFirebaseUser(fbUser, { showToast: true });
          router.push("/");
          return;
        } catch (err) {
          throw new Error(formatAuthError(err));
        }
      }

      const found = authState.usersList.find(
        (u) => u.email === email && u.password === password
      );
      if (!found) {
        throw new Error("Email or password is incorrect.");
      }
      const next = { ...authState, isLoggedIn: true, currentUser: found };
      setAuthState(next);
      saveLocal("ic_auth_v5", next);
      setProfile((prev) => {
        const nextProf = { ...prev, name: found.name };
        saveLocal("ic_profile_v2", nextProf);
        return nextProf;
      });
      router.push("/");
    },
    [authState, applyFirebaseUser, router]
  );

  const loginGoogle = useCallback(async () => {
    try {
      const fbUser = await loginWithGoogle();
      if (fbUser) {
        applyFirebaseUser(fbUser, { showToast: true });
        router.push("/");
      }
    } catch (err) {
      throw new Error(formatAuthError(err));
    }
  }, [applyFirebaseUser, router]);

  const logout = useCallback(async () => {
    setModal(null);
    setSelectedId(null);
    setAuthState((prev) => {
      const next = { ...prev, isLoggedIn: false, currentUser: null };
      saveLocal("ic_auth_v5", next);
      return next;
    });
    if (isFirebaseConfigured) {
      await logoutUser().catch(() => {});
    }
    router.push("/");
  }, [router]);

  // Helpers
  const isOwnContribution = useCallback(
    (authorKey, authorName) => {
      if (authorKey) return authorKey === currentUserKey;
      return Boolean(authorName && profile.name && authorName === profile.name);
    },
    [currentUserKey, profile.name]
  );

  const matchesProfile = useCallback(
    (item) => {
      const loc = (profile.location || "").toLowerCase();
      const itemLoc = (item.location || "").toLowerCase();
      const locOk = !loc || itemLoc.includes(loc) || loc.includes(itemLoc);
      const catOk =
        !profile.categories?.length || profile.categories.includes(item.category);
      return locOk && catOk;
    },
    [profile.location, profile.categories]
  );

  const persistInfoItem = useCallback(
    (updatedItem, nextList, patchFields = null) => {
      saveLocal("ic_infos_v2", nextList);
      if (!isFirebaseConfigured) return Promise.resolve();
      const op = patchFields
        ? updateInfoFields(updatedItem.id, patchFields).catch((err) => {
            if (err?.code === "not-found") {
              return saveInfoDocument(updatedItem);
            }
            throw err;
          })
        : saveInfoDocument(updatedItem);
      return op.catch((err) => {
        console.error("Firestore write failed:", err);
        setConnError(true);
        notify("Could not save to cloud. Check your connection.");
        throw err;
      });
    },
    [notify]
  );

  // Engagement actions
  const toggleLikeInfo = useCallback(
    (id) => {
      const item = infos.find((x) => x.id === id);
      if (!item) return;
      if (isOwnContribution(item.authorKey, item.author)) {
        notify("You cannot upvote your own contribution.");
        return;
      }
      const likes = { ...(item.likes || {}) };
      const txId = `tx_like_info_${item.id}_${currentUserKey}`;
      let patch;
      if (likes[currentUserKey]) {
        delete likes[currentUserKey];
        patch = { [`likes.${currentUserKey}`]: deleteField() };
        removeTransaction(txId);
        notify("Upvote removed.");
      } else {
        const ts = Date.now();
        likes[currentUserKey] = ts;
        patch = { [`likes.${currentUserKey}`]: ts };
        if (item.authorKey) {
          recordTransaction({
            id: txId,
            userKey: item.authorKey,
            userName: item.author || "Member",
            type: "like",
            points: POINTS.LIKE_UPVOTE,
            targetType: "info",
            targetId: item.id,
            actorKey: currentUserKey,
            createdAt: ts,
          });
        }
        notify(
          item.authorKey
            ? `Upvoted! +${POINTS.LIKE_UPVOTE} pts to ${item.author}`
            : "Upvoted!"
        );
      }
      const updated = { ...item, likes };
      const nextList = infos.map((x) => (x.id === id ? updated : x));
      setInfos(nextList);
      if (item.authorKey) {
        checkAndGrantAchievements(item.authorKey, { notifyUser: true, overrideInfos: nextList });
      }
      persistInfoItem(updated, nextList, patch).catch(() => {});
    },
    [
      infos,
      currentUserKey,
      isOwnContribution,
      removeTransaction,
      recordTransaction,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  const markHelpfulInfo = useCallback(
    (id) => {
      const item = infos.find((x) => x.id === id);
      if (!item) return;
      if (isOwnContribution(item.authorKey, item.author)) {
        notify("You cannot mark your own contribution as helpful.");
        return;
      }
      const helpfulBy = { ...(item.helpfulBy || {}) };
      if (helpfulBy[currentUserKey]) {
        notify("You already marked this update as helpful.");
        return;
      }
      const ts = Date.now();
      const alreadyAwarded = Boolean(
        item.helpfulAwarded || Object.keys(helpfulBy).length > 0
      );
      helpfulBy[currentUserKey] = ts;

      let awarded = false;
      if (!alreadyAwarded && item.authorKey) {
        awarded = recordTransaction({
          id: `tx_helpful_info_${item.id}`,
          userKey: item.authorKey,
          userName: item.author || "Member",
          type: "helpful",
          points: POINTS.HELPFUL,
          targetType: "info",
          targetId: item.id,
          actorKey: currentUserKey,
          createdAt: ts,
        });
      }

      const updated = { ...item, helpfulBy, helpfulAwarded: true };
      const nextList = infos.map((x) => (x.id === id ? updated : x));
      setInfos(nextList);
      if (item.authorKey) {
        checkAndGrantAchievements(item.authorKey, { notifyUser: true, overrideInfos: nextList });
      }
      persistInfoItem(updated, nextList, {
        [`helpfulBy.${currentUserKey}`]: ts,
        helpfulAwarded: true,
      }).catch(() => {});
      notify(
        awarded
          ? `Marked helpful! +${POINTS.HELPFUL} pts awarded to ${item.author}.`
          : "Marked helpful! (Helpful bonus is awarded once per contribution.)"
      );
    },
    [
      infos,
      currentUserKey,
      isOwnContribution,
      recordTransaction,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  const verifyInfo = useCallback(
    (id) => {
      const item = infos.find((x) => x.id === id);
      if (!item) return;
      if (isOwnContribution(item.authorKey, item.author)) {
        notify("Self-verification is not allowed. Another member must verify.");
        return;
      }
      if (item.verified) {
        notify("This information is already verified.");
        return;
      }
      const ts = Date.now();
      let awarded = false;
      if (item.authorKey) {
        awarded = recordTransaction({
          id: `tx_verified_info_${item.id}`,
          userKey: item.authorKey,
          userName: item.author || "Member",
          type: "verified",
          points: POINTS.VERIFIED,
          targetType: "info",
          targetId: item.id,
          actorKey: currentUserKey,
          createdAt: ts,
        });
      }

      const updated = {
        ...item,
        verified: true,
        verifiedBy: currentUserKey,
        verifiedAt: ts,
      };
      const nextList = infos.map((x) => (x.id === id ? updated : x));
      setInfos(nextList);
      if (item.authorKey) {
        checkAndGrantAchievements(item.authorKey, { notifyUser: true, overrideInfos: nextList });
      }
      checkAndGrantAchievements(currentUserKey, { notifyUser: true, overrideInfos: nextList });
      persistInfoItem(updated, nextList, {
        verified: true,
        verifiedBy: currentUserKey,
        verifiedAt: ts,
      }).catch(() => {});
      notify(
        awarded
          ? `Information verified! +${POINTS.VERIFIED} pts awarded to ${item.author}.`
          : "Information marked as verified."
      );
    },
    [
      infos,
      currentUserKey,
      isOwnContribution,
      recordTransaction,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  const submitReply = useCallback(
    (infoId, rawText) => {
      const item = infos.find((x) => x.id === infoId);
      if (!item) return false;
      const clean = (rawText || "").trim().replace(/\s+/g, " ");

      if (clean.length < 10) {
        notify("Reply must be at least 10 characters to be valid.");
        return false;
      }
      if (clean.split(" ").filter((w) => w.length >= 2).length < 2) {
        notify("Please write a meaningful reply with at least 2 words.");
        return false;
      }
      if (/(.)\1{5,}/.test(clean)) {
        notify("Repeated character spam is not allowed.");
        return false;
      }

      const now = Date.now();
      if (
        lastReplyAtRef.current[currentUserKey] &&
        now - lastReplyAtRef.current[currentUserKey] < 15000
      ) {
        const waitSec = Math.ceil(
          (15000 - (now - lastReplyAtRef.current[currentUserKey])) / 1000
        );
        notify(`Please wait ${waitSec}s before posting another reply.`);
        return false;
      }

      const replies = { ...(item.replies || {}) };
      const duplicate = Object.values(replies).some(
        (r) =>
          r &&
          r.authorKey === currentUserKey &&
          String(r.text || "").trim().toLowerCase() === clean.toLowerCase()
      );
      if (duplicate) {
        notify("Duplicate reply detected on this update.");
        return false;
      }

      lastReplyAtRef.current[currentUserKey] = now;
      const replyId = "r" + now;
      replies[replyId] = {
        id: replyId,
        text: clean,
        author: profile.name || "Community Member",
        authorKey: currentUserKey,
        created: now,
        isValid: true,
        likes: {},
        helpfulBy: {},
        helpfulAwarded: false,
      };

      let earnedPoints = false;
      if (!isOwnContribution(item.authorKey, item.author)) {
        earnedPoints = recordTransaction({
          id: `tx_reply_${item.id}_${currentUserKey}`,
          userKey: currentUserKey,
          userName: profile.name || "Community Member",
          type: "reply",
          points: POINTS.VALID_REPLY,
          targetType: "info",
          targetId: item.id,
          replyId,
          actorKey: currentUserKey,
          createdAt: now,
        });
      }

      const updated = { ...item, replies };
      const nextList = infos.map((x) => (x.id === infoId ? updated : x));
      setInfos(nextList);
      checkAndGrantAchievements(currentUserKey, { notifyUser: true, overrideInfos: nextList });
      persistInfoItem(updated, nextList, {
        [`replies.${replyId}`]: replies[replyId],
      }).catch(() => {});

      if (earnedPoints) {
        notify(`Valid reply posted! +${POINTS.VALID_REPLY} pts earned.`);
      } else if (isOwnContribution(item.authorKey, item.author)) {
        notify("Reply posted (own-update replies don't earn reply points).");
      } else {
        notify("Reply posted! (Valid reply bonus is once per update.)");
      }
      return true;
    },
    [
      infos,
      currentUserKey,
      profile.name,
      isOwnContribution,
      recordTransaction,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  const toggleLikeReply = useCallback(
    (infoId, replyId) => {
      const item = infos.find((x) => x.id === infoId);
      const rep = item?.replies?.[replyId];
      if (!item || !rep) return;
      if (isOwnContribution(rep.authorKey, rep.author)) {
        notify("You cannot upvote your own reply.");
        return;
      }
      const repLikes = { ...(rep.likes || {}) };
      const txId = `tx_like_reply_${item.id}_${rep.id}_${currentUserKey}`;
      let patch;
      if (repLikes[currentUserKey]) {
        delete repLikes[currentUserKey];
        patch = { [`replies.${replyId}.likes.${currentUserKey}`]: deleteField() };
        removeTransaction(txId);
        notify("Upvote removed.");
      } else {
        const ts = Date.now();
        repLikes[currentUserKey] = ts;
        patch = { [`replies.${replyId}.likes.${currentUserKey}`]: ts };
        if (rep.authorKey) {
          recordTransaction({
            id: txId,
            userKey: rep.authorKey,
            userName: rep.author || "Member",
            type: "like",
            points: POINTS.LIKE_UPVOTE,
            targetType: "reply",
            targetId: item.id,
            replyId: rep.id,
            actorKey: currentUserKey,
            createdAt: ts,
          });
        }
        notify(`Reply upvoted! +${POINTS.LIKE_UPVOTE} pts to ${rep.author}`);
      }

      const updated = {
        ...item,
        replies: {
          ...item.replies,
          [replyId]: { ...rep, likes: repLikes },
        },
      };
      const nextList = infos.map((x) => (x.id === infoId ? updated : x));
      setInfos(nextList);
      if (rep.authorKey) {
        checkAndGrantAchievements(rep.authorKey, { notifyUser: true, overrideInfos: nextList });
      }
      persistInfoItem(updated, nextList, patch).catch(() => {});
    },
    [
      infos,
      currentUserKey,
      isOwnContribution,
      removeTransaction,
      recordTransaction,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  const markHelpfulReply = useCallback(
    (infoId, replyId) => {
      const item = infos.find((x) => x.id === infoId);
      const rep = item?.replies?.[replyId];
      if (!item || !rep) return;
      if (isOwnContribution(rep.authorKey, rep.author)) {
        notify("You cannot mark your own reply as helpful.");
        return;
      }
      const repHelpful = { ...(rep.helpfulBy || {}) };
      if (repHelpful[currentUserKey]) {
        notify("You already marked this reply as helpful.");
        return;
      }
      const ts = Date.now();
      const alreadyAwarded = Boolean(
        rep.helpfulAwarded || Object.keys(repHelpful).length > 0
      );
      repHelpful[currentUserKey] = ts;

      let awarded = false;
      if (!alreadyAwarded && rep.authorKey) {
        awarded = recordTransaction({
          id: `tx_helpful_reply_${item.id}_${rep.id}`,
          userKey: rep.authorKey,
          userName: rep.author || "Member",
          type: "helpful",
          points: POINTS.HELPFUL,
          targetType: "reply",
          targetId: item.id,
          replyId: rep.id,
          actorKey: currentUserKey,
          createdAt: ts,
        });
      }

      const updated = {
        ...item,
        replies: {
          ...item.replies,
          [replyId]: { ...rep, helpfulBy: repHelpful, helpfulAwarded: true },
        },
      };
      const nextList = infos.map((x) => (x.id === infoId ? updated : x));
      setInfos(nextList);
      if (rep.authorKey) {
        checkAndGrantAchievements(rep.authorKey, { notifyUser: true, overrideInfos: nextList });
      }
      persistInfoItem(updated, nextList, {
        [`replies.${replyId}.helpfulBy.${currentUserKey}`]: ts,
        [`replies.${replyId}.helpfulAwarded`]: true,
      }).catch(() => {});
      notify(
        awarded
          ? `Marked helpful! +${POINTS.HELPFUL} pts awarded to ${rep.author}.`
          : "Marked helpful! (Helpful bonus is awarded once per reply.)"
      );
    },
    [
      infos,
      currentUserKey,
      isOwnContribution,
      recordTransaction,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  // Create new info post (uploads media to Firebase Storage)
  const createInfo = useCallback(
    async ({
      title,
      category,
      audience,
      location,
      start,
      end,
      description,
      source,
      urgency,
      photoBlob,
      audioBlob,
      videoBlob,
    }) => {
      const infoId = "i" + Date.now();
      let mediaUrl = null;
      let audioUrl = null;
      let videoUrl = null;

      if (photoBlob) {
        mediaUrl = await uploadUpdateMedia(infoId, "photo", photoBlob);
      }
      if (audioBlob) {
        audioUrl = await uploadUpdateMedia(infoId, "audio", audioBlob);
      }
      if (videoBlob) {
        videoUrl = await uploadUpdateMedia(infoId, "video", videoBlob);
        if (!videoUrl && videoBlob.size > 2.5 * 1024 * 1024) {
          notify(
            "Video is larger than 2.5 MB for browser fallback — use Download Video to keep a copy."
          );
        }
      }

      const item = {
        id: infoId,
        title: title.trim(),
        category,
        icon: CAT_ICONS[category] || "📌",
        location: location.trim(),
        start,
        end,
        audience: audience.trim(),
        description: description.trim(),
        source,
        author: profile.name || "Guest User",
        authorKey: currentUserKey,
        authorUid: authState.currentUser?.uid || null,
        authorEmail: authState.currentUser?.email || null,
        status: "Active",
        urgent: urgency === "urgent",
        verified: false,
        likes: {},
        helpfulBy: {},
        helpfulAwarded: false,
        replies: {},
        created: Date.now(),
        mediaUrl,
        audioUrl,
        videoUrl,
      };

      const nextList = [item, ...infos];
      setInfos(nextList);
      const savedLocally = saveLocal("ic_infos_v2", nextList);
      if (!savedLocally && item.videoUrl && item.videoUrl.startsWith("data:")) {
        item.videoUrl = null;
        saveLocal("ic_infos_v2", nextList);
        notify("Video was too large for browser storage. Post saved without video.");
      }

      ensurePublicUser(
        profile.name,
        authState.currentUser?.email,
        profile.avatarUrl,
        true,
        authState.currentUser?.uid
      );
      checkAndGrantAchievements(currentUserKey, {
        notifyUser: true,
        overrideInfos: nextList,
      });

      setModal(null);
      setSelectedId(null);
      setFilter("All");
      setQuery("");
      if (currentPage !== "Home") {
        router.push("/");
      }

      try {
        await persistInfoItem(item, nextList);
        notify(
          isFirebaseConfigured
            ? "Update posted successfully."
            : "Update saved in this browser."
        );
      } catch {
        notify("Saved locally — cloud sync failed.");
      }
    },
    [
      infos,
      profile.name,
      profile.avatarUrl,
      currentUserKey,
      authState.currentUser,
      currentPage,
      router,
      ensurePublicUser,
      checkAndGrantAchievements,
      persistInfoItem,
      notify,
    ]
  );

  const deleteInfo = useCallback(
    async (id) => {
      if (typeof window !== "undefined") {
        const ok = window.confirm("Delete this update? This cannot be undone.");
        if (!ok) return;
      }
      const target = infos.find((x) => x.id === id);
      const nextList = infos.filter((x) => x.id !== id);
      setInfos(nextList);
      saveLocal("ic_infos_v2", nextList);
      setModal(null);
      setSelectedId(null);

      if (isFirebaseConfigured) {
        try {
          await deleteInfoDocument(id);
          if (target?.mediaUrl) deleteStorageFileByUrl(target.mediaUrl);
          if (target?.audioUrl) deleteStorageFileByUrl(target.audioUrl);
          if (target?.videoUrl) deleteStorageFileByUrl(target.videoUrl);
        } catch (err) {
          console.error("Firestore delete failed:", err);
          notify("Could not delete from cloud.");
          return;
        }
      }
      notify("Update deleted.");
    },
    [infos, notify]
  );

  // Profile actions
  const saveProfilePreferences = useCallback(
    async ({ name, location, categories, timePreference }) => {
      const cleanName = name.trim();
      const nextProfile = {
        ...profile,
        name: cleanName,
        location: location.trim(),
        categories,
        timePreference: timePreference || "Any time",
      };
      setProfile(nextProfile);
      saveLocal("ic_profile_v2", nextProfile);

      if (authState.currentUser) {
        setAuthState((prev) => {
          const updatedCurrent = { ...prev.currentUser, name: cleanName };
          const updatedList = (prev.usersList || []).map((u) =>
            u.email === updatedCurrent.email ? { ...u, name: cleanName } : u
          );
          const next = { ...prev, currentUser: updatedCurrent, usersList: updatedList };
          saveLocal("ic_auth_v5", next);
          return next;
        });
        if (isFirebaseConfigured) {
          updateFirebaseDisplayName(cleanName).catch(() => {});
        }
      }

      ensurePublicUser(
        cleanName,
        authState.currentUser?.email,
        nextProfile.avatarUrl,
        true,
        authState.currentUser?.uid,
        {
          location: nextProfile.location,
          categories: nextProfile.categories,
          timePreference: nextProfile.timePreference,
        }
      );
      notify("Preferences saved.");
    },
    [profile, authState.currentUser, ensurePublicUser, notify]
  );

  const uploadAvatar = useCallback(
    async (file) => {
      if (!file) return;
      const objUrl = URL.createObjectURL(file);
      try {
        const img = new Image();
        await new Promise((resolve, reject) => {
          img.onload = resolve;
          img.onerror = () => reject(new Error("Could not load selected image."));
          img.src = objUrl;
        });

        const canvas = document.createElement("canvas");
        const size = 150;
        canvas.width = size;
        canvas.height = size;
        const ctx = canvas.getContext("2d");

        const minDim = Math.min(img.width, img.height);
        const startX = (img.width - minDim) / 2;
        const startY = (img.height - minDim) / 2;
        ctx.drawImage(img, startX, startY, minDim, minDim, 0, 0, size, size);

        const blob = await new Promise((resolve, reject) => {
          canvas.toBlob(
            (b) => (b ? resolve(b) : reject(new Error("Image encoding failed."))),
            "image/jpeg",
            0.8
          );
        });

        const url = await uploadUserAvatar(
          authState.currentUser?.uid || currentUserKey,
          blob
        );
        const nextProfile = { ...profile, avatarUrl: url };
        setProfile(nextProfile);
        saveLocal("ic_profile_v2", nextProfile);
        ensurePublicUser(
          nextProfile.name,
          authState.currentUser?.email,
          url,
          true,
          authState.currentUser?.uid
        );
        notify("Profile picture updated.");
      } catch (err) {
        console.error(err);
        notify("Failed to process image.");
      } finally {
        URL.revokeObjectURL(objUrl);
      }
    },
    [profile, authState.currentUser, currentUserKey, ensurePublicUser, notify]
  );

  const openAdd = useCallback(() => {
    setSelectedId(null);
    setFocusReplyOnOpen(false);
    setModal("add");
  }, []);

  const openDetail = useCallback((id, focusReply = false) => {
    setSelectedId(id);
    setFocusReplyOnOpen(Boolean(focusReply));
    setModal("detail");
  }, []);

  const closeModal = useCallback(() => {
    setModal(null);
    setSelectedId(null);
    setFocusReplyOnOpen(false);
  }, []);

  const inspectAchievement = useCallback(
    (achId) => {
      const stats = getUserStats(
        { infos, ledgerMap, publicUsers, authState, profile, unlockedAchievements },
        currentUserKey
      );
      const a = stats.achievements.find((x) => x.id === achId);
      if (!a) return;
      if (a.unlocked) {
        notify(`${a.icon} ${a.name} — Unlocked! (+${a.reward} pts)`);
      } else {
        notify(`${a.icon} ${a.name}: ${a.req} (+${a.reward} pts reward)`);
      }
    },
    [infos, ledgerMap, publicUsers, authState, profile, unlockedAchievements, currentUserKey, notify]
  );

  const selectedInfo = useMemo(
    () => infos.find((x) => x.id === selectedId) || null,
    [infos, selectedId]
  );

  const engineState = useMemo(
    () => ({ infos, ledgerMap, publicUsers, authState, profile, unlockedAchievements }),
    [infos, ledgerMap, publicUsers, authState, profile, unlockedAchievements]
  );

  const currentUserStats = useMemo(
    () => getUserStats(engineState, currentUserKey),
    [engineState, currentUserKey]
  );

  const getLeaderboardForPeriod = useCallback(
    (period) => getLeaderboard(engineState, period),
    [engineState]
  );

  const filteredInfos = useMemo(() => {
    const q = query.toLowerCase();
    return infos
      .filter((i) => {
        if (filter !== "All" && i.category !== filter) return false;
        if (!q) return true;
        return [i.title, i.category, i.location, i.description, i.audience, i.author]
          .join(" ")
          .toLowerCase()
          .includes(q);
      })
      .sort((a, b) => (b.created || 0) - (a.created || 0))
      .slice(0, 50);
  }, [infos, filter, query]);

  const value = {
    hydrated,
    authState,
    infos,
    filteredInfos,
    profile,
    publicUsers,
    ledgerMap,
    unlockedAchievements,
    currentUserKey,
    currentUserStats,
    currentPage,
    filter,
    setFilter,
    query,
    setQuery: handleSetQuery,
    rankingPeriod,
    setRankingPeriod,
    rankingTab,
    setRankingTab,
    swipeAnim,
    setSwipeAnim,
    modal,
    selectedInfo,
    focusReplyOnOpen,
    loading,
    connError,
    toastMsg,
    toastVisible,
    activeAchievementPopup,
    achievementExiting,
    dismissAchievementPopup,
    notify,
    go,
    register,
    login,
    loginGoogle,
    logout,
    isOwnContribution,
    matchesProfile,
    toggleLikeInfo,
    markHelpfulInfo,
    verifyInfo,
    submitReply,
    toggleLikeReply,
    markHelpfulReply,
    createInfo,
    deleteInfo,
    saveProfilePreferences,
    uploadAvatar,
    openAdd,
    openDetail,
    closeModal,
    inspectAchievement,
    getLeaderboardForPeriod,
  };

  return (
    <InfoChainContext.Provider value={value}>
      {children}
    </InfoChainContext.Provider>
  );
}

export function useInfoChain() {
  const ctx = useContext(InfoChainContext);
  if (!ctx) {
    throw new Error("useInfoChain must be used within InfoChainProvider");
  }
  return ctx;
}
