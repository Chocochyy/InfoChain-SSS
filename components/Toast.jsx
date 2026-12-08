"use client";

import React from "react";
import { useInfoChain } from "@/context/InfoChainContext";

export default function Toast() {
  const { toastMsg, toastVisible } = useInfoChain();

  return (
    <div
      id="toast"
      className={`toast${toastVisible ? "" : " hidden"}`}
      role="status"
    >
      {toastMsg}
    </div>
  );
}
