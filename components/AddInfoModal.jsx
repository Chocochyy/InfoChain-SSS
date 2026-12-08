"use client";

import React, { useState, useRef, useCallback } from "react";
import { useInfoChain } from "@/context/InfoChainContext";
import { CATEGORIES, todayAt } from "@/lib/constants";
import MediaCapture from "@/components/MediaCapture";

export default function AddInfoModal() {
  const { closeModal, createInfo, notify } = useInfoChain();

  const [title, setTitle] = useState("");
  const [category, setCategory] = useState("Road Closure");
  const [audience, setAudience] = useState("");
  const [location, setLocation] = useState("");
  const [start, setStart] = useState(() => todayAt(new Date().getHours()));
  const [end, setEnd] = useState(() => todayAt(Math.min(23, new Date().getHours() + 2)));
  const [description, setDescription] = useState("");
  const [source, setSource] = useState("Community report");
  const [urgency, setUrgency] = useState("normal");

  const [errors, setErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);
  const [isRecording, setIsRecording] = useState(false);
  const [isClosing, setIsClosing] = useState(false);

  const mediaRef = useRef({ photoBlob: null, audioBlob: null, videoBlob: null });
  const backdropStartedRef = useRef(false);

  const handleMediaChange = useCallback((blobs) => {
    mediaRef.current = blobs;
  }, []);

  const triggerClose = () => {
    if (isClosing) return;
    setIsClosing(true);
    setTimeout(() => closeModal(), 175);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const nextErr = {};
    if (!title.trim()) nextErr.title = "Please describe what's happening.";
    if (!audience.trim()) nextErr.audience = "Tell us who needs to know.";
    if (!location.trim()) nextErr.location = "Add the place this applies to.";
    if (!description.trim()) nextErr.description = "Add a short description.";
    if (!start || !end) nextErr.start = "Please set start and expiry times.";
    else if (new Date(end) <= new Date(start)) {
      nextErr.end = "Expiry must be after the start time.";
    }

    setErrors(nextErr);
    if (Object.keys(nextErr).length > 0) return;

    if (isRecording) {
      notify("Recording still in progress. Please stop your active recording before posting.");
      return;
    }

    setSubmitting(true);
    try {
      await createInfo({
        title,
        category,
        audience,
        location,
        start,
        end,
        description,
        source,
        urgency,
        photoBlob: mediaRef.current.photoBlob,
        audioBlob: mediaRef.current.audioBlob,
        videoBlob: mediaRef.current.videoBlob,
      });
    } catch (err) {
      console.error("Failed to create info:", err);
      notify("Could not post update. Please try again.");
      setSubmitting(false);
    }
  };

  return (
    <div
      id="activeOverlay"
      className={`overlay${isClosing ? " is-closing" : ""}`}
      onPointerDown={(e) => {
        backdropStartedRef.current = e.target === e.currentTarget;
      }}
      onClick={(e) => {
        if (e.target === e.currentTarget && backdropStartedRef.current) {
          triggerClose();
        }
        backdropStartedRef.current = false;
      }}
    >
      <section
        className="modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="add-title"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="modal-head">
          <div>
            <h2 id="add-title">Post an update</h2>
            <p>Fill in who needs to know, where, and when.</p>
          </div>
          <button
            type="button"
            className="modal-close"
            onClick={triggerClose}
            aria-label="Close"
          >
            ×
          </button>
        </div>

        <div className="modal-scroll">
          <div className="notice notice-info">
            Avoid posting private personal information. Only share what you have a
            reasonable basis to report.
          </div>

          <form id="addForm" onSubmit={handleSubmit} noValidate>
            <div className="form-grid">
              <div className={`field full${errors.title ? " has-err" : ""}`}>
                <label htmlFor="title">What&apos;s happening? *</label>
                <input
                  id="title"
                  name="title"
                  maxLength={100}
                  value={title}
                  onChange={(e) => setTitle(e.target.value)}
                  placeholder="e.g. Temporary road closure on Merdeka Street"
                />
                <div className="err">{errors.title || ""}</div>
              </div>

              <div className="field">
                <label htmlFor="category">Category *</label>
                <select
                  id="category"
                  name="category"
                  value={category}
                  onChange={(e) => setCategory(e.target.value)}
                >
                  {CATEGORIES.slice(1).map((c) => (
                    <option key={c.key} value={c.key}>
                      {c.icon} {c.key}
                    </option>
                  ))}
                </select>
                <div className="err" />
              </div>

              <div className={`field${errors.audience ? " has-err" : ""}`}>
                <label htmlFor="audience">Who needs to know? *</label>
                <input
                  id="audience"
                  name="audience"
                  maxLength={120}
                  value={audience}
                  onChange={(e) => setAudience(e.target.value)}
                  placeholder="e.g. Drivers and commuters"
                />
                <div className="err">{errors.audience || ""}</div>
              </div>

              <div className={`field full${errors.location ? " has-err" : ""}`}>
                <label htmlFor="location">Where? *</label>
                <input
                  id="location"
                  name="location"
                  maxLength={140}
                  value={location}
                  onChange={(e) => setLocation(e.target.value)}
                  placeholder="e.g. Merdeka Street, Cikarang"
                />
                <small>Use a clear place name. GPS is not used.</small>
                <div className="err">{errors.location || ""}</div>
              </div>

              <div className={`field${errors.start ? " has-err" : ""}`}>
                <label htmlFor="start">Starts at *</label>
                <input
                  type="datetime-local"
                  id="start"
                  name="start"
                  value={start}
                  onChange={(e) => setStart(e.target.value)}
                />
                <div className="err">{errors.start || ""}</div>
              </div>

              <div className={`field${errors.end ? " has-err" : ""}`}>
                <label htmlFor="end">Expires at *</label>
                <input
                  type="datetime-local"
                  id="end"
                  name="end"
                  value={end}
                  onChange={(e) => setEnd(e.target.value)}
                />
                <div className="err">{errors.end || ""}</div>
              </div>

              <div className={`field full${errors.description ? " has-err" : ""}`}>
                <label htmlFor="description">Details *</label>
                <textarea
                  id="description"
                  name="description"
                  maxLength={700}
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="Describe the situation, impact, and any safe action people should take."
                />
                <div className="err">{errors.description || ""}</div>
              </div>

              <div className="field">
                <label htmlFor="source">Source *</label>
                <select
                  id="source"
                  name="source"
                  value={source}
                  onChange={(e) => setSource(e.target.value)}
                >
                  <option>Community report</option>
                  <option>Official public notice</option>
                  <option>Organizer announcement</option>
                  <option>Public works notice</option>
                  <option>Weather authority</option>
                </select>
                <div className="err" />
              </div>

              <div className="field">
                <label htmlFor="urgency">Priority</label>
                <select
                  id="urgency"
                  name="urgency"
                  value={urgency}
                  onChange={(e) => setUrgency(e.target.value)}
                >
                  <option value="normal">Normal</option>
                  <option value="urgent">Urgent — needs attention</option>
                </select>
              </div>
            </div>

            <MediaCapture
              onMediaChange={handleMediaChange}
              onRecordingStateChange={setIsRecording}
            />
          </form>
        </div>

        <div className="modal-foot">
          <button
            type="button"
            className="btn btn-secondary"
            onClick={triggerClose}
          >
            Cancel
          </button>
          <button
            type="submit"
            form="addForm"
            className="btn btn-primary"
            id="submitBtn"
            disabled={submitting}
          >
            {submitting ? "Uploading & posting..." : "Post update"}
          </button>
        </div>
      </section>
    </div>
  );
}
