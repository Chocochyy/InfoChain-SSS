import { ref, uploadBytes, getDownloadURL, deleteObject } from "firebase/storage";
import { auth, storage } from "@/lib/firebase";

const MAX_BYTES_BY_KIND = {
  photo: 8 * 1024 * 1024,
  audio: 5 * 1024 * 1024,
  video: 15 * 1024 * 1024,
  avatar: 5 * 1024 * 1024,
};

// H4: Strictly aligned 1:1 with storage.rules contentType and fileName regexes
const ALLOWED_MIME_EXT = {
  photo: {
    "image/jpeg": "jpg",
    "image/jpg": "jpg",
    "image/png": "png",
    "image/webp": "webp",
  },
  avatar: {
    "image/jpeg": "jpg",
    "image/jpg": "jpg",
    "image/png": "png",
    "image/webp": "webp",
  },
  video: {
    "video/mp4": "mp4",
    "video/quicktime": "mov",
    "video/webm": "webm",
    "video/3gpp": "mp4",
  },
  audio: {
    "audio/mp4": "m4a",
    "audio/m4a": "m4a",
    "audio/x-m4a": "m4a",
    "audio/aac": "aac",
    "audio/mpeg": "mp3",
    "audio/3gpp": "m4a",
  },
};

export function normalizeBaseMime(mime) {
  return String(mime || "")
    .split(";")[0]
    .trim()
    .toLowerCase();
}

export function extensionFromMime(mime, fallback, kind = null) {
  const base = normalizeBaseMime(mime);
  if (kind && ALLOWED_MIME_EXT[kind]) {
    return ALLOWED_MIME_EXT[kind][base] || fallback;
  }
  if (base === "video/webm") return "webm";
  if (base === "video/quicktime") return "mov";
  if (base === "video/mp4" || base === "video/3gpp") return "mp4";
  if (base === "audio/mp4" || base === "audio/m4a" || base === "audio/x-m4a" || base === "audio/3gpp") return "m4a";
  if (base === "audio/aac") return "aac";
  if (base === "audio/mpeg") return "mp3";
  if (base === "image/jpeg" || base === "image/jpg") return "jpg";
  if (base === "image/png") return "png";
  if (base === "image/webp") return "webp";
  return fallback;
}

/**
 * Pure validator matching hardened storage.rules before upload:
 * - Rejects zero-byte or oversized blobs
 * - Strips `;codecs=...` parameters so Storage contentType matches storage.rules
 * - Rejects unsupported MIME types (including `audio/webm` and `audio/ogg` which
 *   storage.rules blocks on `audio_{ts}.(m4a|aac|mp3|mp4)`)
 */
export function validateAndResolveMediaUpload({ infoId, kind, mimeType, sizeBytes, uid, nowMs = Date.now() }) {
  if (!uid || !/^[A-Za-z0-9_-]{1,128}$/.test(String(uid))) {
    throw new Error("Signed-in Firebase user UID is required to upload media.");
  }
  if (!sizeBytes || sizeBytes <= 0) {
    throw new Error("Selected media file is empty.");
  }
  const maxBytes = MAX_BYTES_BY_KIND[kind];
  if (!maxBytes) {
    throw new Error(`Unsupported media kind: ${kind}`);
  }
  if (sizeBytes > maxBytes) {
    throw new Error(`File exceeds the ${Math.round(maxBytes / (1024 * 1024))} MB upload limit.`);
  }

  const table = ALLOWED_MIME_EXT[kind];
  const baseMime = normalizeBaseMime(mimeType) ||
    (kind === "photo" || kind === "avatar" ? "image/jpeg" : kind === "audio" ? "audio/mp4" : "video/mp4");
  const ext = table[baseMime];
  if (!ext) {
    throw new Error(
      `Unsupported ${kind} format (${baseMime}). Allowed types: ${Object.keys(table).join(", ")}.`
    );
  }

  if (kind === "avatar") {
    return {
      path: `avatars/${uid}/profile.${ext}`,
      contentType: baseMime,
      customMetadata: { ownerUid: uid },
    };
  }

  const safeInfoId = String(infoId || `i${nowMs}`).replace(/[^A-Za-z0-9_-]/g, "_").slice(0, 80);
  return {
    path: `updates/${uid}/${safeInfoId}/${kind}_${nowMs}.${ext}`,
    contentType: baseMime,
    customMetadata: { ownerUid: uid, infoId: safeInfoId },
  };
}

/**
 * H4: Aligned with hardened storage.rules (`updates/{uid}/{infoId}/{kind}_{ts}.{ext}`).
 * Rejects zero-byte/oversized/unsupported-MIME files and never falls back to base64 `data:` URLs.
 */
export async function uploadUpdateMedia(infoId, kind, blob) {
  if (!blob) return null;
  if (!storage || !auth?.currentUser?.uid) {
    throw new Error("Signed-in Firebase Storage session is required to upload media.");
  }
  const resolved = validateAndResolveMediaUpload({
    infoId,
    kind,
    mimeType: blob.type,
    sizeBytes: blob.size,
    uid: auth.currentUser.uid,
  });

  const storageRef = ref(storage, resolved.path);
  await uploadBytes(storageRef, blob, {
    contentType: resolved.contentType,
    customMetadata: resolved.customMetadata,
  });
  return await getDownloadURL(storageRef);
}

/**
 * H4: Aligned with hardened storage.rules (`avatars/{uid}/profile.{ext}`).
 */
export async function uploadUserAvatar(userId, blob) {
  if (!blob) return null;
  if (!storage || !auth?.currentUser?.uid) {
    throw new Error("Signed-in Firebase Storage session is required to upload avatar.");
  }
  const resolved = validateAndResolveMediaUpload({
    infoId: null,
    kind: "avatar",
    mimeType: blob.type || "image/jpeg",
    sizeBytes: blob.size,
    uid: auth.currentUser.uid,
  });

  const storageRef = ref(storage, resolved.path);
  await uploadBytes(storageRef, blob, {
    contentType: resolved.contentType,
    customMetadata: resolved.customMetadata,
  });
  return await getDownloadURL(storageRef);
}

export async function deleteStorageFileByUrl(url) {
  if (!storage || !url || !url.startsWith("https://")) return;
  try {
    const fileRef = ref(storage, url);
    await deleteObject(fileRef);
  } catch (err) {
    console.warn("Could not delete remote storage file:", err);
  }
}
