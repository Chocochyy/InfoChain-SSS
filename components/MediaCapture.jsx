"use client";

import React, { useState, useRef, useEffect, useCallback } from "react";
import {
  AUDIO_MIME_CANDIDATES,
  VIDEO_MIME_CANDIDATES,
  formatDuration,
  formatBytes,
} from "@/lib/constants";
import { extensionFromMime } from "@/services/storageService";

function stopStream(stream) {
  if (!stream) return;
  try {
    stream.getTracks().forEach((t) => {
      try {
        t.onended = null;
        t.stop();
      } catch {}
    });
  } catch {}
}

function revokeObjectUrl(url) {
  if (url && typeof url === "string" && url.startsWith("blob:")) {
    try {
      URL.revokeObjectURL(url);
    } catch {}
  }
}

function pickSupportedMimeType(candidates) {
  if (
    typeof MediaRecorder === "undefined" ||
    typeof MediaRecorder.isTypeSupported !== "function"
  ) {
    return "";
  }
  for (const mime of candidates) {
    try {
      if (MediaRecorder.isTypeSupported(mime)) return mime;
    } catch {}
  }
  return "";
}

function triggerDownload(blob, filename) {
  if (!blob) return;
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1500);
}

function formatMediaError(err, deviceLabel = "camera/microphone") {
  const name = err?.name || "";
  switch (name) {
    case "NotAllowedError":
    case "PermissionDeniedError":
      return {
        title: "Permission denied",
        message: `Access to ${deviceLabel} was denied. Tap the lock/tune icon in your browser's address bar -> Permissions -> allow ${deviceLabel}, then try again.`,
      };
    case "NotFoundError":
    case "DevicesNotFoundError":
      return {
        title: "Device not found",
        message: `No ${deviceLabel} was detected on this device. Connect or enable your ${deviceLabel} and try again.`,
      };
    case "NotReadableError":
    case "TrackStartError":
      return {
        title: "Device already in use",
        message: `Your ${deviceLabel} is currently being used by another app (such as a call, camera app, or another browser tab). Close the other app and try again.`,
      };
    case "OverconstrainedError":
    case "ConstraintNotSatisfiedError":
      return {
        title: "Unsupported camera/audio settings",
        message: `The requested ${deviceLabel} settings are not supported by your device hardware.`,
      };
    case "SecurityError":
      return {
        title: "Security restriction (HTTPS required)",
        message: `Browser security blocked ${deviceLabel} access. Make sure you are accessing InfoChain via HTTPS or localhost.`,
      };
    case "NotSupportedError":
      return {
        title: "Not supported",
        message: `This browser does not support ${deviceLabel} capture or the required MediaRecorder format. Try updating Google Chrome.`,
      };
    case "AbortError":
      return {
        title: "Device interrupted",
        message: `Access to ${deviceLabel} was interrupted before it could start. Please try again.`,
      };
    default:
      return {
        title: `${deviceLabel} error`,
        message: err?.message || `Unable to access ${deviceLabel}.`,
      };
  }
}

async function acquireStreamWithFallback(
  constraintsList,
  { retryOnNotReadable = false } = {}
) {
  let lastErr = null;
  for (let i = 0; i < constraintsList.length; i++) {
    try {
      return await navigator.mediaDevices.getUserMedia(constraintsList[i]);
    } catch (err) {
      lastErr = err;
      if (
        retryOnNotReadable &&
        (err?.name === "NotReadableError" || err?.name === "TrackStartError")
      ) {
        await new Promise((r) => setTimeout(r, 180));
        try {
          return await navigator.mediaDevices.getUserMedia(constraintsList[i]);
        } catch (retryErr) {
          lastErr = retryErr;
        }
      }
      const fatal = [
        "NotAllowedError",
        "PermissionDeniedError",
        "SecurityError",
        "NotReadableError",
        "TrackStartError",
        "NotSupportedError",
      ];
      if (fatal.includes(lastErr?.name)) throw lastErr;
    }
  }
  throw lastErr || new Error("Could not acquire media stream.");
}

async function waitForVideoReady(videoEl) {
  if (!videoEl) return;
  videoEl.muted = true;
  videoEl.playsInline = true;
  if (videoEl.readyState < 1 || !videoEl.videoWidth) {
    await new Promise((resolve, reject) => {
      const timeoutId = setTimeout(() => {
        cleanup();
        resolve();
      }, 3000);
      const onLoaded = () => {
        cleanup();
        resolve();
      };
      const onErr = () => {
        cleanup();
        reject(new Error("Video preview failed to load."));
      };
      const cleanup = () => {
        clearTimeout(timeoutId);
        videoEl.removeEventListener("loadedmetadata", onLoaded);
        videoEl.removeEventListener("error", onErr);
      };
      videoEl.addEventListener("loadedmetadata", onLoaded, { once: true });
      videoEl.addEventListener("error", onErr, { once: true });
    });
  }
  try {
    await videoEl.play();
  } catch (playErr) {
    console.warn("video.play() warning:", playErr);
  }
}

export default function MediaCapture({
  onMediaChange,
  onRecordingStateChange,
}) {
  const [cameraFacingMode, setCameraFacingMode] = useState("environment");
  const [cameraActive, setCameraActive] = useState(false);
  const [photoBlob, setPhotoBlob] = useState(null);
  const [photoUrl, setPhotoUrl] = useState(null);

  const [audioRecState, setAudioRecState] = useState("idle"); // idle | recording | paused
  const [audioDurationSec, setAudioDurationSec] = useState(0);
  const [audioMeterPct, setAudioMeterPct] = useState(0);
  const [audioBlob, setAudioBlob] = useState(null);
  const [audioUrl, setAudioUrl] = useState(null);

  const [videoRecState, setVideoRecState] = useState("idle"); // idle | preview | recording | paused
  const [videoDurationSec, setVideoDurationSec] = useState(0);
  const [videoBlob, setVideoBlob] = useState(null);
  const [videoUrl, setVideoUrl] = useState(null);

  const [mediaAlert, setMediaAlert] = useState({ type: "", title: "", message: "" });
  const [mediaStatus, setMediaStatus] = useState("");

  const cameraPreviewRef = useRef(null);
  const photoCanvasRef = useRef(null);
  const videoRecPreviewRef = useRef(null);
  const audioPreviewRef = useRef(null);
  const videoPlaybackRef = useRef(null);

  const cameraStreamRef = useRef(null);
  const audioStreamRef = useRef(null);
  const audioRecorderRef = useRef(null);
  const audioChunksRef = useRef([]);
  const audioSelectedMimeRef = useRef("");
  const audioTimerRef = useRef(null);
  const audioAccumulatedMsRef = useRef(0);
  const audioSegmentStartMsRef = useRef(0);
  const audioCtxRef = useRef(null);
  const audioAnalyserRef = useRef(null);
  const audioMeterRafRef = useRef(null);
  const audioStateRef = useRef("idle");

  const videoStreamRef = useRef(null);
  const videoRecorderRef = useRef(null);
  const videoChunksRef = useRef([]);
  const videoSelectedMimeRef = useRef("");
  const videoTimerRef = useRef(null);
  const videoAccumulatedMsRef = useRef(0);
  const videoSegmentStartMsRef = useRef(0);
  const videoStateRef = useRef("idle");

  const photoUrlRef = useRef(null);
  const audioUrlRef = useRef(null);
  const videoUrlRef = useRef(null);

  useEffect(() => {
    audioStateRef.current = audioRecState;
  }, [audioRecState]);

  useEffect(() => {
    videoStateRef.current = videoRecState;
  }, [videoRecState]);

  useEffect(() => {
    if (onMediaChange) {
      onMediaChange({ photoBlob, audioBlob, videoBlob });
    }
  }, [photoBlob, audioBlob, videoBlob, onMediaChange]);

  useEffect(() => {
    const busy =
      audioRecState !== "idle" ||
      videoRecState === "recording" ||
      videoRecState === "paused";
    if (onRecordingStateChange) onRecordingStateChange(busy);
  }, [audioRecState, videoRecState, onRecordingStateChange]);

  const showAlert = useCallback((type, title, message) => {
    setMediaAlert({ type, title, message });
  }, []);

  const clearAlert = useCallback(() => {
    setMediaAlert({ type: "", title: "", message: "" });
  }, []);

  const showError = useCallback(
    (err, deviceLabel) => {
      console.error(`Media error (${deviceLabel}):`, err);
      const info = formatMediaError(err, deviceLabel);
      showAlert("error", info.title, info.message);
      setMediaStatus(`${info.title}.`);
    },
    [showAlert]
  );

  const checkMediaEnvironment = useCallback(
    ({ needsRecorder = false } = {}) => {
      const hasMediaDevices = Boolean(
        navigator.mediaDevices &&
          typeof navigator.mediaDevices.getUserMedia === "function"
      );
      if (!window.isSecureContext || !hasMediaDevices) {
        showAlert(
          "error",
          "Secure context required",
          "Your browser cannot access camera or microphone here. Use https:// or http://localhost in a modern browser like Google Chrome."
        );
        setMediaStatus("Blocked by browser security context (HTTPS required).");
        return false;
      }
      if (needsRecorder && typeof MediaRecorder === "undefined") {
        const err = new Error("MediaRecorder is not supported by this browser.");
        err.name = "NotSupportedError";
        throw err;
      }
      return true;
    },
    [showAlert]
  );

  const stopCameraPreview = useCallback(({ silent = false } = {}) => {
    stopStream(cameraStreamRef.current);
    cameraStreamRef.current = null;
    setCameraActive(false);
    if (cameraPreviewRef.current) {
      try {
        cameraPreviewRef.current.pause();
      } catch {}
      cameraPreviewRef.current.srcObject = null;
    }
    if (!silent) setMediaStatus("Camera stopped.");
  }, []);

  const stopAudioMeter = useCallback(() => {
    if (audioMeterRafRef.current) {
      cancelAnimationFrame(audioMeterRafRef.current);
      audioMeterRafRef.current = null;
    }
    if (audioCtxRef.current) {
      try {
        audioCtxRef.current.close();
      } catch {}
      audioCtxRef.current = null;
    }
    audioAnalyserRef.current = null;
    setAudioMeterPct(0);
  }, []);

  const stopAudioTimer = useCallback(() => {
    if (audioTimerRef.current) {
      clearInterval(audioTimerRef.current);
      audioTimerRef.current = null;
    }
  }, []);

  const cleanupAudioSession = useCallback(
    ({ keepResult = false } = {}) => {
      stopAudioTimer();
      stopAudioMeter();
      if (audioRecorderRef.current) {
        audioRecorderRef.current.ondataavailable = null;
        audioRecorderRef.current.onstop = null;
        audioRecorderRef.current.onerror = null;
        if (audioRecorderRef.current.state !== "inactive") {
          try {
            audioRecorderRef.current.stop();
          } catch {}
        }
        audioRecorderRef.current = null;
      }
      stopStream(audioStreamRef.current);
      audioStreamRef.current = null;
      audioChunksRef.current = [];
      audioStateRef.current = "idle";
      setAudioRecState("idle");
      if (!keepResult) {
        revokeObjectUrl(audioUrlRef.current);
        audioUrlRef.current = null;
        setAudioBlob(null);
        setAudioUrl(null);
        audioAccumulatedMsRef.current = 0;
        setAudioDurationSec(0);
      }
    },
    [stopAudioTimer, stopAudioMeter]
  );

  const stopVideoTimer = useCallback(() => {
    if (videoTimerRef.current) {
      clearInterval(videoTimerRef.current);
      videoTimerRef.current = null;
    }
  }, []);

  const cleanupVideoSession = useCallback(
    ({ keepResult = false } = {}) => {
      stopVideoTimer();
      if (videoRecorderRef.current) {
        videoRecorderRef.current.ondataavailable = null;
        videoRecorderRef.current.onstop = null;
        videoRecorderRef.current.onerror = null;
        if (videoRecorderRef.current.state !== "inactive") {
          try {
            videoRecorderRef.current.stop();
          } catch {}
        }
        videoRecorderRef.current = null;
      }
      stopStream(videoStreamRef.current);
      videoStreamRef.current = null;
      videoChunksRef.current = [];
      videoStateRef.current = "idle";
      setVideoRecState("idle");
      if (videoRecPreviewRef.current) {
        try {
          videoRecPreviewRef.current.pause();
        } catch {}
        videoRecPreviewRef.current.srcObject = null;
      }
      if (!keepResult) {
        revokeObjectUrl(videoUrlRef.current);
        videoUrlRef.current = null;
        setVideoBlob(null);
        setVideoUrl(null);
        videoAccumulatedMsRef.current = 0;
        setVideoDurationSec(0);
      }
    },
    [stopVideoTimer]
  );

  // Cleanup everything on unmount
  useEffect(() => {
    return () => {
      stopStream(cameraStreamRef.current);
      cleanupAudioSession({ keepResult: false });
      cleanupVideoSession({ keepResult: false });
      revokeObjectUrl(photoUrlRef.current);
    };
  }, [cleanupAudioSession, cleanupVideoSession]);

  // Attach live streams to video refs when mounted
  useEffect(() => {
    if (cameraActive && cameraStreamRef.current && cameraPreviewRef.current) {
      cameraPreviewRef.current.srcObject = cameraStreamRef.current;
      waitForVideoReady(cameraPreviewRef.current);
    }
  }, [cameraActive]);

  useEffect(() => {
    const isVidOpen =
      videoRecState === "preview" ||
      videoRecState === "recording" ||
      videoRecState === "paused";
    if (isVidOpen && videoStreamRef.current && videoRecPreviewRef.current) {
      videoRecPreviewRef.current.srcObject = videoStreamRef.current;
      waitForVideoReady(videoRecPreviewRef.current);
    }
  }, [videoRecState]);

  // ---- PHOTO CAMERA ----
  const openCamera = async (
    requestedFacing = cameraFacingMode,
    { isSwitch = false } = {}
  ) => {
    clearAlert();
    if (!checkMediaEnvironment()) return;

    if (videoStateRef.current === "recording" || videoStateRef.current === "paused") {
      showAlert("warn", "", "Stop the active video recording before opening the photo camera.");
      return;
    }
    if (videoStateRef.current === "preview") {
      cleanupVideoSession({ keepResult: Boolean(videoBlob) });
    }

    stopCameraPreview({ silent: true });
    const targetFacing = requestedFacing === "user" ? "user" : "environment";
    setCameraFacingMode(targetFacing);
    setMediaStatus("Requesting camera permission...");

    const constraintsList = isSwitch
      ? [
          { video: { facingMode: { exact: targetFacing }, width: { ideal: 1280 }, height: { ideal: 720 } }, audio: false },
          { video: { facingMode: { exact: targetFacing } }, audio: false },
          { video: { facingMode: { ideal: targetFacing } }, audio: false },
        ]
      : [
          { video: { facingMode: { ideal: targetFacing }, width: { ideal: 1280 }, height: { ideal: 720 } }, audio: false },
          { video: { facingMode: { ideal: targetFacing } }, audio: false },
          { video: true, audio: false },
        ];

    try {
      let stream = null;
      try {
        stream = await acquireStreamWithFallback(constraintsList, {
          retryOnNotReadable: isSwitch,
        });
      } catch (err) {
        if (
          isSwitch &&
          (err?.name === "OverconstrainedError" ||
            err?.name === "ConstraintNotSatisfiedError")
        ) {
          const devices = (await navigator.mediaDevices.enumerateDevices()).filter(
            (d) => d.kind === "videoinput"
          );
          if (devices.length <= 1) {
            showAlert("info", "", "Only one camera was detected on this device.");
            stream = await acquireStreamWithFallback([{ video: true, audio: false }]);
          } else {
            const targetIdx = targetFacing === "user" ? 0 : devices.length - 1;
            stream = await acquireStreamWithFallback([
              { video: { deviceId: { exact: devices[targetIdx].deviceId } }, audio: false },
            ]);
          }
        } else {
          throw err;
        }
      }

      cameraStreamRef.current = stream;
      const track = stream.getVideoTracks()[0];
      if (track) {
        const settings = track.getSettings ? track.getSettings() : {};
        if (settings.facingMode === "user" || settings.facingMode === "environment") {
          setCameraFacingMode(settings.facingMode);
        }
        track.onended = () => {
          stopCameraPreview({ silent: true });
          showAlert("warn", "", "Camera stream stopped unexpectedly.");
        };
      }
      setCameraActive(true);
      setMediaStatus("Camera live. Tap Capture to take a photo, or Switch Camera.");
    } catch (err) {
      stopCameraPreview({ silent: true });
      showError(err, "camera");
    }
  };

  const capturePhoto = () => {
    const video = cameraPreviewRef.current;
    const canvas = photoCanvasRef.current;
    if (!video || !canvas || !cameraStreamRef.current) {
      showAlert("warn", "", "Camera preview is not active. Tap Take Photo first.");
      return;
    }
    if (video.readyState < 2 || !video.videoWidth || !video.videoHeight) {
      showAlert("warn", "", "Camera is still initializing. Please wait a moment and tap Capture again.");
      return;
    }

    const maxSize = 960;
    let width = video.videoWidth;
    let height = video.videoHeight;
    if (width > height && width > maxSize) {
      height = Math.round(height * (maxSize / width));
      width = maxSize;
    } else if (height > maxSize) {
      width = Math.round(width * (maxSize / height));
      height = maxSize;
    }

    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext("2d");
    ctx.save();
    if (cameraFacingMode === "user") {
      ctx.translate(width, 0);
      ctx.scale(-1, 1);
    }
    ctx.drawImage(video, 0, 0, width, height);
    ctx.restore();

    canvas.toBlob(
      (blob) => {
        if (!blob || blob.size === 0) {
          showAlert("error", "Capture failed", "Could not encode photo frame. Please try again.");
          return;
        }
        revokeObjectUrl(photoUrlRef.current);
        const url = URL.createObjectURL(blob);
        photoUrlRef.current = url;
        setPhotoBlob(blob);
        setPhotoUrl(url);
        stopCameraPreview({ silent: true });
        setMediaStatus("Photo captured and ready.");
      },
      "image/jpeg",
      0.82
    );
  };

  const clearPhoto = () => {
    revokeObjectUrl(photoUrlRef.current);
    photoUrlRef.current = null;
    setPhotoBlob(null);
    setPhotoUrl(null);
    setMediaStatus("");
  };

  const downloadPhoto = () => {
    if (!photoBlob) return;
    const stamp = new Date().toISOString().replace(/[:.]/g, "-").slice(0, 19);
    triggerDownload(photoBlob, `infochain-photo-${stamp}.jpg`);
  };

  // ---- AUDIO RECORDING ----
  const startAudioMeter = (stream) => {
    stopAudioMeter();
    try {
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      audioCtxRef.current = ctx;
      const source = ctx.createMediaStreamSource(stream);
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 256;
      source.connect(analyser);
      audioAnalyserRef.current = analyser;
      const data = new Uint8Array(analyser.frequencyBinCount);

      const tick = () => {
        if (!audioAnalyserRef.current || audioStateRef.current === "idle") return;
        if (audioStateRef.current === "paused") {
          setAudioMeterPct(0);
        } else {
          analyser.getByteTimeDomainData(data);
          let sum = 0;
          for (let i = 0; i < data.length; i++) {
            const v = (data[i] - 128) / 128;
            sum += v * v;
          }
          const rms = Math.sqrt(sum / data.length);
          setAudioMeterPct(Math.min(100, Math.round(rms * 280)));
        }
        audioMeterRafRef.current = requestAnimationFrame(tick);
      };
      audioMeterRafRef.current = requestAnimationFrame(tick);
    } catch (err) {
      console.warn("Audio meter unavailable:", err);
    }
  };

  const startAudioRecording = async () => {
    clearAlert();
    try {
      if (!checkMediaEnvironment({ needsRecorder: true })) return;
    } catch (err) {
      showError(err, "microphone");
      return;
    }

    if (videoStateRef.current === "recording" || videoStateRef.current === "paused") {
      showAlert("warn", "", "Stop video recording before starting an audio-only recording.");
      return;
    }

    cleanupAudioSession({ keepResult: false });
    setMediaStatus("Requesting microphone permission...");

    try {
      const stream = await acquireStreamWithFallback([
        { audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } },
        { audio: true },
      ]);
      audioStreamRef.current = stream;

      const audioTracks = stream.getAudioTracks();
      if (!audioTracks.length) {
        const err = new Error("No audio input track available.");
        err.name = "NotFoundError";
        throw err;
      }

      const mime = pickSupportedMimeType(AUDIO_MIME_CANDIDATES);
      audioSelectedMimeRef.current = mime;
      const recOptions = mime ? { mimeType: mime, audioBitsPerSecond: 128000 } : {};
      let recorder;
      try {
        recorder = new MediaRecorder(stream, recOptions);
      } catch {
        recorder = new MediaRecorder(stream);
        audioSelectedMimeRef.current = recorder.mimeType || "";
      }
      audioRecorderRef.current = recorder;
      audioChunksRef.current = [];
      audioAccumulatedMsRef.current = 0;
      setAudioDurationSec(0);

      recorder.ondataavailable = (e) => {
        if (e.data && e.data.size > 0) audioChunksRef.current.push(e.data);
      };

      recorder.onerror = (ev) => {
        const recErr = ev?.error || new Error("Audio recording failed.");
        cleanupAudioSession({ keepResult: false });
        showError(recErr, "microphone");
      };

      recorder.onstop = () => {
        stopAudioTimer();
        stopAudioMeter();
        if (audioStateRef.current === "recording") {
          audioAccumulatedMsRef.current += Date.now() - audioSegmentStartMsRef.current;
        }
        const finalSec = Math.max(1, Math.round(audioAccumulatedMsRef.current / 1000));
        setAudioDurationSec(finalSec);
        audioStateRef.current = "idle";
        setAudioRecState("idle");

        const outMime = recorder.mimeType || audioSelectedMimeRef.current || "audio/webm";
        const blob = new Blob(audioChunksRef.current, { type: outMime });
        const hasData = audioChunksRef.current.length > 0 && blob.size > 0;

        stopStream(audioStreamRef.current);
        audioStreamRef.current = null;
        audioRecorderRef.current = null;
        audioChunksRef.current = [];

        if (!hasData) {
          revokeObjectUrl(audioUrlRef.current);
          audioUrlRef.current = null;
          setAudioBlob(null);
          setAudioUrl(null);
          showAlert(
            "error",
            "Empty recording",
            "No audio data was captured. Verify your microphone is not muted and try again."
          );
          setMediaStatus("Recording produced no audio data.");
          return;
        }

        revokeObjectUrl(audioUrlRef.current);
        const url = URL.createObjectURL(blob);
        audioUrlRef.current = url;
        setAudioBlob(blob);
        setAudioUrl(url);
        setMediaStatus(`Audio ready (${formatDuration(finalSec)}, ${formatBytes(blob.size)}).`);
      };

      audioTracks[0].onended = () => {
        if (audioStateRef.current === "recording" || audioStateRef.current === "paused") {
          stopAudioRecording();
          showAlert("warn", "", "Microphone stopped unexpectedly.");
        }
      };

      recorder.start(250);
      audioStateRef.current = "recording";
      setAudioRecState("recording");
      audioSegmentStartMsRef.current = Date.now();
      stopAudioTimer();
      audioTimerRef.current = setInterval(() => {
        const elapsedMs =
          audioStateRef.current === "recording"
            ? audioAccumulatedMsRef.current + (Date.now() - audioSegmentStartMsRef.current)
            : audioAccumulatedMsRef.current;
        setAudioDurationSec(Math.floor(elapsedMs / 1000));
      }, 250);
      startAudioMeter(stream);
      setMediaStatus("Recording audio... Use Pause, Resume, or Stop.");
    } catch (err) {
      cleanupAudioSession({ keepResult: false });
      showError(err, "microphone");
    }
  };

  const pauseAudioRecording = () => {
    const rec = audioRecorderRef.current;
    if (!rec || rec.state !== "recording") return;
    try {
      if (typeof rec.pause === "function") {
        rec.pause();
        audioAccumulatedMsRef.current += Date.now() - audioSegmentStartMsRef.current;
        audioStateRef.current = "paused";
        setAudioRecState("paused");
        setAudioDurationSec(Math.floor(audioAccumulatedMsRef.current / 1000));
        setMediaStatus("Audio recording paused. Tap Resume or Stop.");
      } else {
        showAlert("info", "", "Pause is not supported in this browser; tap Stop to finish recording.");
      }
    } catch (err) {
      showError(err, "microphone");
    }
  };

  const resumeAudioRecording = () => {
    const rec = audioRecorderRef.current;
    if (!rec || rec.state !== "paused") return;
    try {
      if (typeof rec.resume === "function") {
        rec.resume();
        audioSegmentStartMsRef.current = Date.now();
        audioStateRef.current = "recording";
        setAudioRecState("recording");
        setMediaStatus("Recording audio resumed...");
      }
    } catch (err) {
      showError(err, "microphone");
    }
  };

  const stopAudioRecording = () => {
    const rec = audioRecorderRef.current;
    if (rec && rec.state !== "inactive") {
      try {
        if (typeof rec.requestData === "function" && rec.state === "recording") {
          try {
            rec.requestData();
          } catch {}
        }
        rec.stop();
      } catch (err) {
        cleanupAudioSession({ keepResult: false });
        showError(err, "microphone");
      }
    }
  };

  const downloadAudio = () => {
    if (!audioBlob) return;
    const ext = extensionFromMime(audioBlob.type, "webm");
    const stamp = new Date().toISOString().replace(/[:.]/g, "-").slice(0, 19);
    triggerDownload(audioBlob, `infochain-audio-${stamp}.${ext}`);
  };

  const clearAudio = () => {
    cleanupAudioSession({ keepResult: false });
    setMediaStatus("");
  };

  // ---- VIDEO RECORDING ----
  const openVideoRecorder = async (
    requestedFacing = cameraFacingMode,
    { isSwitch = false } = {}
  ) => {
    clearAlert();
    try {
      if (!checkMediaEnvironment({ needsRecorder: true })) return;
    } catch (err) {
      showError(err, "camera/microphone");
      return;
    }

    if (audioStateRef.current === "recording" || audioStateRef.current === "paused") {
      showAlert("warn", "", "Stop the active audio recording before opening video recording.");
      return;
    }

    stopCameraPreview({ silent: true });
    cleanupVideoSession({ keepResult: Boolean(videoBlob && !isSwitch) });
    const targetFacing = requestedFacing === "user" ? "user" : "environment";
    setCameraFacingMode(targetFacing);
    setMediaStatus("Requesting camera and microphone permissions...");

    const audioCfg = { echoCancellation: true, noiseSuppression: true, autoGainControl: true };
    const constraintsList = isSwitch
      ? [
          { video: { facingMode: { exact: targetFacing }, width: { ideal: 1280 }, height: { ideal: 720 } }, audio: audioCfg },
          { video: { facingMode: { exact: targetFacing } }, audio: true },
          { video: { facingMode: { ideal: targetFacing } }, audio: true },
        ]
      : [
          { video: { facingMode: { ideal: targetFacing }, width: { ideal: 1280 }, height: { ideal: 720 } }, audio: audioCfg },
          { video: { facingMode: { ideal: targetFacing } }, audio: true },
          { video: true, audio: true },
        ];

    try {
      const stream = await acquireStreamWithFallback(constraintsList, {
        retryOnNotReadable: isSwitch,
      });
      videoStreamRef.current = stream;
      const vTracks = stream.getVideoTracks();
      const aTracks = stream.getAudioTracks();
      if (!vTracks.length || !aTracks.length) {
        throw new Error("Both camera and microphone tracks are required for video with audio.");
      }
      const settings = vTracks[0].getSettings ? vTracks[0].getSettings() : {};
      if (settings.facingMode === "user" || settings.facingMode === "environment") {
        setCameraFacingMode(settings.facingMode);
      }

      vTracks[0].onended = () => {
        if (videoStateRef.current === "recording" || videoStateRef.current === "paused") {
          stopVideoRecording();
        } else if (videoStateRef.current === "preview") {
          cleanupVideoSession({ keepResult: Boolean(videoBlob) });
        }
      };

      videoStateRef.current = "preview";
      setVideoRecState("preview");
      setMediaStatus("Video & mic preview ready. Tap Start Video to record.");
    } catch (err) {
      cleanupVideoSession({ keepResult: Boolean(videoBlob) });
      showError(err, "camera and microphone");
    }
  };

  const startVideoRecording = () => {
    clearAlert();
    if (!videoStreamRef.current || videoStateRef.current !== "preview") return;
    try {
      const mime = pickSupportedMimeType(VIDEO_MIME_CANDIDATES);
      videoSelectedMimeRef.current = mime;
      const recOptions = mime
        ? { mimeType: mime, videoBitsPerSecond: 1400000, audioBitsPerSecond: 128000 }
        : {};
      let recorder;
      try {
        recorder = new MediaRecorder(videoStreamRef.current, recOptions);
      } catch {
        recorder = new MediaRecorder(videoStreamRef.current);
        videoSelectedMimeRef.current = recorder.mimeType || "";
      }
      videoRecorderRef.current = recorder;
      videoChunksRef.current = [];
      videoAccumulatedMsRef.current = 0;
      setVideoDurationSec(0);

      recorder.ondataavailable = (e) => {
        if (e.data && e.data.size > 0) videoChunksRef.current.push(e.data);
      };

      recorder.onerror = (ev) => {
        const recErr = ev?.error || new Error("Video recording failed.");
        cleanupVideoSession({ keepResult: false });
        showError(recErr, "camera/microphone");
      };

      recorder.onstop = () => {
        stopVideoTimer();
        if (videoStateRef.current === "recording") {
          videoAccumulatedMsRef.current += Date.now() - videoSegmentStartMsRef.current;
        }
        const finalSec = Math.max(1, Math.round(videoAccumulatedMsRef.current / 1000));
        setVideoDurationSec(finalSec);
        videoStateRef.current = "idle";
        setVideoRecState("idle");

        const outMime = recorder.mimeType || videoSelectedMimeRef.current || "video/webm";
        const blob = new Blob(videoChunksRef.current, { type: outMime });
        const hasData = videoChunksRef.current.length > 0 && blob.size > 0;

        stopStream(videoStreamRef.current);
        videoStreamRef.current = null;
        videoRecorderRef.current = null;
        videoChunksRef.current = [];
        if (videoRecPreviewRef.current) {
          try {
            videoRecPreviewRef.current.pause();
          } catch {}
          videoRecPreviewRef.current.srcObject = null;
        }

        if (!hasData) {
          revokeObjectUrl(videoUrlRef.current);
          videoUrlRef.current = null;
          setVideoBlob(null);
          setVideoUrl(null);
          showAlert("error", "Empty video", "No video data was captured. Please try recording again.");
          setMediaStatus("Video recording failed.");
          return;
        }

        revokeObjectUrl(videoUrlRef.current);
        const url = URL.createObjectURL(blob);
        videoUrlRef.current = url;
        setVideoBlob(blob);
        setVideoUrl(url);
        setMediaStatus(
          `Video with audio ready (${formatDuration(finalSec)}, ${formatBytes(blob.size)}).`
        );
      };

      recorder.start(250);
      videoStateRef.current = "recording";
      setVideoRecState("recording");
      videoSegmentStartMsRef.current = Date.now();
      stopVideoTimer();
      videoTimerRef.current = setInterval(() => {
        const elapsedMs =
          videoStateRef.current === "recording"
            ? videoAccumulatedMsRef.current + (Date.now() - videoSegmentStartMsRef.current)
            : videoAccumulatedMsRef.current;
        setVideoDurationSec(Math.floor(elapsedMs / 1000));
      }, 250);
      setMediaStatus("Recording video with audio... Tap Pause or Stop when done.");
    } catch (err) {
      cleanupVideoSession({ keepResult: false });
      showError(err, "camera/microphone");
    }
  };

  const pauseVideoRecording = () => {
    const rec = videoRecorderRef.current;
    if (!rec || rec.state !== "recording") return;
    try {
      if (typeof rec.pause === "function") {
        rec.pause();
        videoAccumulatedMsRef.current += Date.now() - videoSegmentStartMsRef.current;
        videoStateRef.current = "paused";
        setVideoRecState("paused");
        setVideoDurationSec(Math.floor(videoAccumulatedMsRef.current / 1000));
        setMediaStatus("Video recording paused. Tap Resume or Stop.");
      } else {
        showAlert("info", "", "Pause is not supported in this browser; tap Stop to finish recording.");
      }
    } catch (err) {
      showError(err, "camera/microphone");
    }
  };

  const resumeVideoRecording = () => {
    const rec = videoRecorderRef.current;
    if (!rec || rec.state !== "paused") return;
    try {
      if (typeof rec.resume === "function") {
        rec.resume();
        videoSegmentStartMsRef.current = Date.now();
        videoStateRef.current = "recording";
        setVideoRecState("recording");
        setMediaStatus("Video recording resumed...");
      }
    } catch (err) {
      showError(err, "camera/microphone");
    }
  };

  const stopVideoRecording = () => {
    const rec = videoRecorderRef.current;
    if (rec && rec.state !== "inactive") {
      try {
        if (typeof rec.requestData === "function" && rec.state === "recording") {
          try {
            rec.requestData();
          } catch {}
        }
        rec.stop();
      } catch (err) {
        cleanupVideoSession({ keepResult: false });
        showError(err, "camera/microphone");
      }
    }
  };

  const switchCamera = async () => {
    const nextFacing = cameraFacingMode === "environment" ? "user" : "environment";
    if (videoRecState === "preview") {
      await openVideoRecorder(nextFacing, { isSwitch: true });
    } else if (cameraActive) {
      await openCamera(nextFacing, { isSwitch: true });
    }
  };

  const cancelVideoSession = () => {
    cleanupVideoSession({ keepResult: Boolean(videoBlob) });
    setMediaStatus("Video camera closed.");
  };

  const downloadVideo = () => {
    if (!videoBlob) return;
    const ext = extensionFromMime(videoBlob.type, "webm");
    const stamp = new Date().toISOString().replace(/[:.]/g, "-").slice(0, 19);
    triggerDownload(videoBlob, `infochain-video-${stamp}.${ext}`);
  };

  const clearVideo = () => {
    cleanupVideoSession({ keepResult: false });
    setMediaStatus("");
  };

  const isAudioBusy = audioRecState === "recording" || audioRecState === "paused";
  const isVidStageOpen =
    videoRecState === "preview" ||
    videoRecState === "recording" ||
    videoRecState === "paused";
  const hasAny =
    cameraActive ||
    Boolean(photoBlob) ||
    isAudioBusy ||
    Boolean(audioBlob) ||
    isVidStageOpen ||
    Boolean(videoBlob);

  return (
    <div className="field full media-capture-box">
      <label>Add photo, audio, and/or video (optional)</label>
      <div className="media-actions-bar">
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          onClick={() => openCamera()}
        >
          📷 Take Photo
        </button>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          onClick={startAudioRecording}
        >
          🎤 Record Audio
        </button>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          onClick={() => openVideoRecorder()}
        >
          🎥 Record Video
        </button>
      </div>

      <canvas ref={photoCanvasRef} style={{ display: "none" }} />

      {hasAny && (
        <div id="mediaPreview" style={{ marginTop: 8 }}>
          {/* Live Photo Camera Stage */}
          {cameraActive && (
            <div className="media-stage">
              <video
                ref={cameraPreviewRef}
                className={`media-video${cameraFacingMode === "user" ? " mirrored" : ""}`}
                autoPlay
                playsInline
                muted
              />
              <span className="media-stage-badge">
                {cameraFacingMode === "user" ? "Front Camera" : "Rear Camera"}
              </span>
              <div className="media-ctrl-row">
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={capturePhoto}
                >
                  📸 Capture
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={switchCamera}
                >
                  🔄 Switch Camera
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  onClick={() => stopCameraPreview()}
                >
                  ⏹ Stop Camera
                </button>
              </div>
            </div>
          )}

          {/* Captured Photo Result */}
          {photoBlob && photoUrl && (
            <div className="media-preview-card">
              <div className="media-preview-card-head">
                <span>📷 Captured Photo</span>
                <span>{formatBytes(photoBlob.size)}</span>
              </div>
              <img
                src={photoUrl}
                alt="Captured photo preview"
                style={{
                  width: "100%",
                  maxHeight: 240,
                  borderRadius: 10,
                  objectFit: "cover",
                  display: "block",
                }}
              />
              <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={downloadPhoto}
                >
                  ⬇ Save Photo
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => openCamera()}
                >
                  📷 Retake
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  onClick={clearPhoto}
                >
                  🗑 Remove
                </button>
              </div>
            </div>
          )}

          {/* Live Audio Recording Panel */}
          {isAudioBusy && (
            <div className="media-rec-panel">
              <div className="media-rec-head">
                <span style={{ display: "inline-flex", alignItems: "center", gap: 7 }}>
                  <span
                    className={`media-rec-dot${audioRecState === "paused" ? " paused" : ""}`}
                  />
                  <span>
                    {audioRecState === "paused" ? "Audio Paused" : "Recording Audio"}
                  </span>
                </span>
                <span className="media-timer">{formatDuration(audioDurationSec)}</span>
              </div>
              <div className="audio-meter" aria-hidden="true">
                <div
                  className="audio-meter-fill"
                  style={{ width: `${audioMeterPct}%` }}
                />
              </div>
              <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                {audioRecState === "recording" && (
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={pauseAudioRecording}
                  >
                    ⏸ Pause
                  </button>
                )}
                {audioRecState === "paused" && (
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={resumeAudioRecording}
                  >
                    ▶ Resume
                  </button>
                )}
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  onClick={stopAudioRecording}
                >
                  ⏹ Stop
                </button>
              </div>
            </div>
          )}

          {/* Recorded Audio Result */}
          {audioBlob && audioUrl && (
            <div className="media-preview-card">
              <div className="media-preview-card-head">
                <span>🎤 Recorded Audio</span>
                <span>
                  {formatDuration(audioDurationSec)} · {formatBytes(audioBlob.size)}
                </span>
              </div>
              <audio
                ref={audioPreviewRef}
                controls
                playsInline
                src={audioUrl}
                style={{ width: "100%", display: "block" }}
              />
              <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={downloadAudio}
                >
                  ⬇ Download Audio
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={startAudioRecording}
                >
                  🎤 Re-record
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  onClick={clearAudio}
                >
                  🗑 Remove
                </button>
              </div>
            </div>
          )}

          {/* Live Video Recording Stage */}
          {isVidStageOpen && (
            <div className="media-stage">
              <video
                ref={videoRecPreviewRef}
                className={`media-video${cameraFacingMode === "user" ? " mirrored" : ""}`}
                autoPlay
                playsInline
                muted
              />
              <span className="media-stage-badge">
                {(videoRecState === "recording" || videoRecState === "paused") && (
                  <span
                    className={`media-rec-dot${videoRecState === "paused" ? " paused" : ""}`}
                  />
                )}
                <span>
                  {videoRecState === "recording"
                    ? `REC ${formatDuration(videoDurationSec)}`
                    : videoRecState === "paused"
                    ? `PAUSED ${formatDuration(videoDurationSec)}`
                    : `${cameraFacingMode === "user" ? "Front" : "Rear"} Camera · Mic Ready`}
                </span>
              </span>
              <div className="media-ctrl-row">
                {videoRecState === "preview" && (
                  <>
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      onClick={startVideoRecording}
                    >
                      ⏺ Start Video
                    </button>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={switchCamera}
                    >
                      🔄 Switch Camera
                    </button>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={cancelVideoSession}
                    >
                      ✖ Close
                    </button>
                  </>
                )}
                {videoRecState === "recording" && (
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={pauseVideoRecording}
                  >
                    ⏸ Pause
                  </button>
                )}
                {videoRecState === "paused" && (
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={resumeVideoRecording}
                  >
                    ▶ Resume
                  </button>
                )}
                {(videoRecState === "recording" || videoRecState === "paused") && (
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    onClick={stopVideoRecording}
                  >
                    ⏹ Stop
                  </button>
                )}
              </div>
            </div>
          )}

          {/* Recorded Video Result */}
          {videoBlob && videoUrl && (
            <div className="media-preview-card">
              <div className="media-preview-card-head">
                <span>🎥 Recorded Video + Audio</span>
                <span>
                  {formatDuration(videoDurationSec)} · {formatBytes(videoBlob.size)}
                </span>
              </div>
              <video
                ref={videoPlaybackRef}
                controls
                playsInline
                src={videoUrl}
                style={{
                  width: "100%",
                  maxHeight: 240,
                  borderRadius: 10,
                  background: "#000",
                  display: "block",
                }}
              />
              <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={downloadVideo}
                >
                  ⬇ Download Video
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => openVideoRecorder()}
                >
                  🎥 Re-record
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  onClick={clearVideo}
                >
                  🗑 Remove
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {mediaAlert.type && (
        <div className={`media-alert ${mediaAlert.type}`} role="alert">
          {mediaAlert.title && <strong>{mediaAlert.title}: </strong>}
          {mediaAlert.message}
        </div>
      )}
      {mediaStatus && (
        <div style={{ fontSize: 12, color: "var(--muted)", marginTop: 6 }}>
          {mediaStatus}
        </div>
      )}
    </div>
  );
}
