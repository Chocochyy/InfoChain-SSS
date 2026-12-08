"use client";

import React, { useState } from "react";
import { useInfoChain } from "@/context/InfoChainContext";

export default function AuthScreen() {
  const { register, login, loginGoogle } = useInfoChain();

  const [isRegistering, setIsRegistering] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [errorMsg, setErrorMsg] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [googleLoading, setGoogleLoading] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg("");

    const cleanName = name.trim();
    const cleanEmail = email.trim();

    if (isRegistering && cleanName.length < 3) {
      setErrorMsg("Display name must be at least 3 characters.");
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(cleanEmail)) {
      setErrorMsg("Please enter a valid email.");
      return;
    }
    if (password.length < 6) {
      setErrorMsg("Password must be at least 6 characters.");
      return;
    }

    setSubmitting(true);
    try {
      if (isRegistering) {
        await register(cleanName, cleanEmail, password);
      } else {
        await login(cleanEmail, password);
      }
    } catch (err) {
      setErrorMsg(err?.message || "Authentication failed. Please try again.");
    } finally {
      setSubmitting(false);
    }
  };

  const handleGoogleClick = async () => {
    setErrorMsg("");
    setGoogleLoading(true);
    try {
      await loginGoogle();
    } catch (err) {
      setErrorMsg(err?.message || "Google Sign-In failed. Please try again.");
      setGoogleLoading(false);
    }
  };

  const toggleMode = () => {
    setIsRegistering((prev) => !prev);
    setShowPassword(false);
    setErrorMsg("");
  };

  return (
    <div className="auth-wrap">
      <div className="auth-card">
        <div className="auth-head">
          <div className="auth-mark">⛓</div>
          <h1>{isRegistering ? "Create your account" : "Welcome to InfoChain"}</h1>
          <p>
            {isRegistering
              ? "Sign up to post and see updates near you."
              : "Sign in to see updates near you."}
          </p>
        </div>

        {errorMsg && (
          <div id="auth-err" className="notice notice-error">
            {errorMsg}
          </div>
        )}

        <form className="auth-form" onSubmit={handleSubmit} noValidate>
          {isRegistering && (
            <div className="field">
              <label htmlFor="reg_name">Display name</label>
              <input
                id="reg_name"
                type="text"
                placeholder="Your name"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
                minLength={3}
              />
              <small>At least 3 characters</small>
            </div>
          )}

          <div className="field">
            <label htmlFor={isRegistering ? "reg_email" : "log_email"}>Email</label>
            <input
              id={isRegistering ? "reg_email" : "log_email"}
              type="email"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </div>

          <div className="field">
            <label htmlFor={isRegistering ? "reg_password" : "log_password"}>
              Password
            </label>
            <div className="pw-wrap">
              <input
                id={isRegistering ? "reg_password" : "log_password"}
                type={showPassword ? "text" : "password"}
                placeholder="••••••••"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                minLength={6}
              />
              <button
                id="togglePassBtn"
                type="button"
                className="pw-toggle"
                onClick={() => setShowPassword((prev) => !prev)}
              >
                {showPassword ? "Hide" : "Show"}
              </button>
            </div>
            <small>At least 6 characters</small>
          </div>

          <button
            type="submit"
            className="btn btn-primary"
            style={{ marginTop: 6 }}
            disabled={submitting}
          >
            {submitting
              ? "Please wait..."
              : isRegistering
              ? "Create account"
              : "Sign in"}
          </button>
        </form>

        <div className="auth-divider">or</div>

        <button
          id="googleSignInBtn"
          type="button"
          className="btn btn-google"
          onClick={handleGoogleClick}
          disabled={googleLoading}
        >
          {googleLoading ? (
            "Connecting to Google..."
          ) : (
            <>
              <svg
                width="18"
                height="18"
                viewBox="0 0 48 48"
                aria-hidden="true"
                style={{ flexShrink: 0 }}
              >
                <path
                  fill="#EA4335"
                  d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"
                />
                <path
                  fill="#4285F4"
                  d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"
                />
                <path
                  fill="#FBBC05"
                  d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"
                />
                <path
                  fill="#34A853"
                  d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"
                />
              </svg>
              <span>Continue with Google</span>
            </>
          )}
        </button>

        <div className="auth-switch">
          {isRegistering ? (
            <>
              Already have an account?{" "}
              <button type="button" onClick={toggleMode}>
                Sign in
              </button>
            </>
          ) : (
            <>
              New here?{" "}
              <button type="button" onClick={toggleMode}>
                Create an account
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  );
}
