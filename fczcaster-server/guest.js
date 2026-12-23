(function () {
  const params = new URLSearchParams(window.location.search);
  const code = (params.get("code") || "").trim().toUpperCase();
  const apiUrl = new URL("api.php", window.location.href).toString();

  const codeLabel = document.getElementById("codeLabel");
  const statusText = document.getElementById("statusText");
  const dot = document.getElementById("dot");
  const joinBtn = document.getElementById("joinBtn");
  const muteBtn = document.getElementById("muteBtn");
  const leaveBtn = document.getElementById("leaveBtn");
  const nameInput = document.getElementById("nameInput");
  const liveOrb = document.getElementById("liveOrb");
  const callTimer = document.getElementById("callTimer");
  const muteLabel = document.getElementById("muteLabel");
  let meterTimer = null;
  let callStartedAt = 0;
  let removedByHost = false;
  let rejoining = false;
  let startMuted = false; // automatic rejoin of a guest who had muted their mic

  try {
    const saved = localStorage.getItem("fcz_guest_name");
    if (nameInput && saved) nameInput.value = saved;
  } catch (e) {}

  let client = null;
  let micTrack = null;
  let micMuted = false;
  let muteBusy = false;
  let keepAliveCtx = null;
  let keepAliveOsc = null;
  let keepAliveGain = null;
  let wakeLock = null;
  let myUid = null;
  let myGuestKey = ""; // proves this tab owns its slot (leave / heartbeat)
  let heartbeatTimer = null;
  let maxGuests = 5;

  codeLabel.textContent = code || "No code";

  function setStatus(text, kind) {
    statusText.textContent = text;
    dot.className = "dot" + (kind ? " " + kind : "");
  }

  function setMuteUi(enabled) {
    if (!muteBtn) return;
    muteBtn.disabled = !enabled || muteBusy;
    if (enabled && !muteBusy) {
      muteBtn.removeAttribute("disabled");
      muteBtn.style.opacity = "1";
      muteBtn.style.pointerEvents = "auto";
      muteBtn.style.cursor = "pointer";
    } else {
      muteBtn.setAttribute("disabled", "disabled");
      muteBtn.style.opacity = "0.55";
      muteBtn.style.pointerEvents = "none";
    }
    if (muteLabel) muteLabel.textContent = micMuted ? "Unmute" : "Mute";
    muteBtn.setAttribute("aria-label", micMuted ? "Unmute" : "Mute");
    document.body.classList.toggle("incall", !!enabled);
    document.body.classList.toggle("muted", !!enabled && micMuted);
    if (enabled) startMeter(); else stopMeter();
  }

  /** Orb pulses with the guest's own voice; the timer counts the call. ~10 updates/s, cheap. */
  function startMeter() {
    if (meterTimer) return;
    if (!callStartedAt) callStartedAt = Date.now();
    meterTimer = setInterval(function () {
      let v = 0;
      try {
        if (micTrack && !micMuted && micTrack.getVolumeLevel) v = Math.min(1, micTrack.getVolumeLevel() * 1.6);
      } catch (e) {}
      document.documentElement.style.setProperty("--lvl", v.toFixed(3));
      if (callTimer) {
        const s = Math.floor((Date.now() - callStartedAt) / 1000);
        const h = Math.floor(s / 3600);
        const mm = String(Math.floor((s % 3600) / 60)).padStart(2, "0");
        const ss = String(s % 60).padStart(2, "0");
        callTimer.textContent = (h > 0 ? h + ":" : "") + mm + ":" + ss;
      }
    }, 100);
  }

  function stopMeter() {
    if (meterTimer) {
      clearInterval(meterTimer);
      meterTimer = null;
    }
    callStartedAt = 0;
    document.documentElement.style.setProperty("--lvl", "0");
    if (callTimer) callTimer.textContent = "00:00";
  }

  async function api(action, body) {
    const res = await fetch(apiUrl, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(Object.assign({ action: action }, body || {})),
    });
    const data = await res.json();
    if (!data.ok) {
      throw new Error(data.error || "Request failed");
    }
    return data;
  }

  /** Near-silent tone keeps some mobile browsers from hard-suspending WebRTC audio. */
  function startKeepAliveAudio() {
    try {
      const Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx) return;
      if (!keepAliveCtx) {
        keepAliveCtx = new Ctx();
        keepAliveOsc = keepAliveCtx.createOscillator();
        keepAliveGain = keepAliveCtx.createGain();
        keepAliveGain.gain.value = 0.00001;
        keepAliveOsc.frequency.value = 440;
        keepAliveOsc.connect(keepAliveGain);
        keepAliveGain.connect(keepAliveCtx.destination);
        keepAliveOsc.start();
      }
      if (keepAliveCtx.state === "suspended") {
        keepAliveCtx.resume();
      }
    } catch (e) {
      console.warn("keepAlive audio", e);
    }
  }

  function stopKeepAliveAudio() {
    try {
      if (keepAliveOsc) keepAliveOsc.stop();
    } catch (e) {}
    try {
      if (keepAliveCtx) keepAliveCtx.close();
    } catch (e) {}
    keepAliveOsc = null;
    keepAliveGain = null;
    keepAliveCtx = null;
  }

  async function requestWakeLock() {
    try {
      if (navigator.wakeLock && navigator.wakeLock.request) {
        wakeLock = await navigator.wakeLock.request("screen");
        wakeLock.addEventListener("release", function () {
          wakeLock = null;
        });
      }
    } catch (e) {
      /* unsupported / denied — ignore */
    }
  }

  async function releaseWakeLock() {
    try {
      if (wakeLock) await wakeLock.release();
    } catch (e) {}
    wakeLock = null;
  }

  /** Re-attach remote/local audio after browser returns from background. */
  async function resumeCallAudio() {
    if (!client) return;
    startKeepAliveAudio();
    try {
      (client.remoteUsers || []).forEach(function (user) {
        if (user.audioTrack) {
          try {
            user.audioTrack.play();
          } catch (e) {}
        }
      });
    } catch (e) {}
    if (micTrack && !micMuted) {
      try {
        await micTrack.setEnabled(true);
      } catch (e) {}
      try {
        await micTrack.setMuted(false);
      } catch (e) {}
    }
  }

  /** A name needs at least one letter or number, in any language. The server checks this too. */
  function typedName() {
    const name = nameInput ? nameInput.value.trim().slice(0, 32) : "";
    return /[\p{L}\p{N}]/u.test(name) ? name : "";
  }

  function refreshNameUi() {
    const ok = !!typedName();
    document.body.classList.toggle("noname", !ok);
    if (ok && nameInput) {
      nameInput.classList.remove("need");
      nameInput.removeAttribute("aria-invalid");
    }
  }

  function askForName() {
    refreshNameUi();
    setStatus("Enter your name to join", "error");
    if (!nameInput) return;
    nameInput.classList.remove("need");
    void nameInput.offsetWidth; // restart the shake
    nameInput.classList.add("need");
    nameInput.setAttribute("aria-invalid", "true");
    nameInput.focus();
  }

  async function join() {
    if (!code) {
      setStatus("Invalid invite link", "error");
      return;
    }
    const guestName = typedName();
    if (!guestName) {
      askForName();
      return;
    }
    joinBtn.disabled = true;
    setStatus("Connecting…", "wait");
    try {
      try {
        localStorage.setItem("fcz_guest_name", guestName);
      } catch (e) {}
      if (nameInput) nameInput.disabled = true;
      const data = await api("join", { code: code, name: guestName });
      client = AgoraRTC.createClient({ mode: "rtc", codec: "vp8" });

      client.on("token-privilege-will-expire", renewToken);
      client.on("user-published", async function (user, mediaType) {
        try {
          await client.subscribe(user, mediaType);
          if (mediaType === "audio" && user.audioTrack) {
            user.audioTrack.play();
            startKeepAliveAudio();
            setStatus(connectedStatusText(), "live");
          }
        } catch (err) {
          console.error("subscribe failed", err);
        }
      });
      client.on("user-unpublished", function (user, mediaType) {
        if (mediaType === "audio" && user.audioTrack) {
          try {
            user.audioTrack.stop();
          } catch (e) {}
        }
      });

      myUid = data.uid;
      myGuestKey = data.guestKey || "";
      maxGuests = data.maxGuests || maxGuests;
      await client.join(data.appId, data.roomId, data.token, data.uid);
      micTrack = await AgoraRTC.createMicrophoneAudioTrack({
        AEC: true,
        ANS: true,
        AGC: true,
      });
      micMuted = startMuted;
      if (startMuted) {
        await micTrack.setEnabled(false); // Unmute enables and publishes it
      } else {
        await micTrack.setMuted(false);
        await client.publish([micTrack]);
      }
      startKeepAliveAudio();
      startHeartbeat();
      await requestWakeLock();
      leaveBtn.disabled = false;
      leaveBtn.removeAttribute("disabled");
      setMuteUi(true);
      setStatus(connectedStatusText(), "live");
    } catch (err) {
      console.error(err);
      setStatus(err.message || "Could not join", "error");
      joinBtn.disabled = /removed you/i.test(err.message || "");
      if (nameInput) nameInput.disabled = false;
      setMuteUi(false);
      await cleanup();
    }
  }

  function connectedStatusText() {
    if (micMuted) {
      return "Mic muted";
    }
    return "On air";
  }

  function startHeartbeat() {
    stopHeartbeat();
    if (!code || !myUid) return;
    heartbeatTimer = setInterval(function () {
      api("heartbeat", { code: code, uid: myUid, guestKey: myGuestKey }).catch(function (err) {
        console.warn("heartbeat", err);
        const msg = (err && err.message) || "";
        if (/removed you/i.test(msg)) {
          handleRemovedByHost();
        } else if (/has ended/i.test(msg)) {
          handleCallEnded();
        } else if (/not in call/i.test(msg)) {
          handleSlotLost();
        }
      });
    }, 8000);
  }

  /** Host ended the call: close the mic. The page used to keep saying "On air" for ever. */
  async function handleCallEnded() {
    if (!client) return;
    myUid = null; // slot already gone on the server
    await cleanup();
    micMuted = false;
    setMuteUi(false);
    leaveBtn.disabled = true;
    joinBtn.disabled = true;
    setStatus("Call ended by the host", "");
  }

  /** The server freed our slot (phone slept for minutes) but the call is still on: join again. */
  async function handleSlotLost() {
    if (!client || rejoining) return;
    rejoining = true;
    startMuted = micMuted; // never open a mic the guest had muted
    try {
      setStatus("Reconnecting…", "wait");
      myUid = null;
      await cleanup();
      await join();
    } finally {
      startMuted = false;
      rejoining = false;
    }
  }

  /** Agora tokens expire (2 h by default). Without this, guests dropped out of long shows. */
  async function renewToken() {
    if (!client || !myUid) return;
    try {
      const data = await api("renew", { code: code, uid: myUid, guestKey: myGuestKey });
      if (client && data.token) await client.renewToken(data.token);
    } catch (e) {
      console.warn("renew token", e);
    }
  }

  /** Host pressed Remove for this guest in FCZcaster. */
  async function handleRemovedByHost() {
    if (removedByHost) return;
    removedByHost = true;
    myUid = null; // slot already freed on the server — skip the leave call
    await cleanup();
    setMuteUi(false);
    leaveBtn.disabled = true;
    joinBtn.disabled = true;
    setStatus("Removed by the host", "error");
  }

  function stopHeartbeat() {
    if (heartbeatTimer) {
      clearInterval(heartbeatTimer);
      heartbeatTimer = null;
    }
  }

  async function toggleMute() {
    if (!micTrack || !client) {
      setStatus("Join first", "wait");
      return;
    }
    if (muteBusy) return;
    muteBusy = true;
    setMuteUi(true);
    const nextMuted = !micMuted;
    try {
      // Hard mute: stop sending audio to RJ (setMuted alone is not enough on some browsers).
      if (nextMuted) {
        try {
          await micTrack.setMuted(true);
        } catch (e) {
          console.warn("setMuted(true)", e);
        }
        try {
          await micTrack.setEnabled(false);
        } catch (e) {
          console.warn("setEnabled(false)", e);
        }
        try {
          await client.unpublish([micTrack]);
        } catch (e) {
          console.warn("unpublish", e);
        }
      } else {
        try {
          await micTrack.setEnabled(true);
        } catch (e) {
          console.warn("setEnabled(true)", e);
        }
        try {
          await micTrack.setMuted(false);
        } catch (e) {
          console.warn("setMuted(false)", e);
        }
        try {
          await client.publish([micTrack]);
        } catch (e) {
          console.warn("publish", e);
        }
      }
      micMuted = nextMuted;
      if (micMuted) {
        setStatus("Mic muted", "wait");
      } else {
        setStatus(connectedStatusText(), "live");
      }
    } catch (err) {
      console.error("toggleMute failed", err);
      setStatus("Try again", "error");
    } finally {
      muteBusy = false;
      setMuteUi(true);
    }
  }

  async function leave() {
    leaveBtn.disabled = true;
    setMuteUi(false);
    // Guest leave must NOT call api "end" — that kills the room for the RJ too.
    // Call "leave" so the slot frees for another guest (up to max_guests).
    await cleanup();
    setStatus("Call ended", "");
    joinBtn.disabled = false;
    if (nameInput) nameInput.disabled = false;
    micMuted = false;
    setMuteUi(false);
  }

  async function cleanup() {
    stopHeartbeat();
    await releaseWakeLock();
    stopKeepAliveAudio();
    // Free API slot before leaving Agora so the next guest can join promptly.
    if (code && myUid) {
      try {
        await api("leave", { code: code, uid: myUid, guestKey: myGuestKey });
      } catch (e) {
        console.warn("leave api", e);
      }
    }
    myUid = null;
    myGuestKey = "";
    try {
      if (client && micTrack) {
        try {
          await client.unpublish([micTrack]);
        } catch (e) {}
      }
    } catch (e) {}
    try {
      if (micTrack) {
        micTrack.stop();
        micTrack.close();
      }
    } catch (e) {}
    micTrack = null;
    try {
      if (client) {
        await client.leave();
      }
    } catch (e) {}
    client = null;
  }

  joinBtn.addEventListener("click", join);
  if (nameInput) {
    nameInput.addEventListener("input", function () {
      refreshNameUi();
      if (code && !client && !joinBtn.disabled) {
        if (typedName()) setStatus("Ready", "wait");
        else setStatus("Enter your name to join", "wait");
      }
    });
    nameInput.addEventListener("keydown", function (ev) {
      if (ev.key === "Enter" && !joinBtn.disabled) {
        ev.preventDefault();
        join();
      }
    });
  }
  if (muteBtn) {
    muteBtn.addEventListener("click", function (ev) {
      ev.preventDefault();
      toggleMute();
    });
  }
  leaveBtn.addEventListener("click", leave);

  document.addEventListener("visibilitychange", function () {
    if (document.visibilityState === "visible") {
      resumeCallAudio();
      if (client) requestWakeLock();
    } else if (client) {
      // Best-effort: keep silent audio running while the tab is hidden.
      startKeepAliveAudio();
    }
  });
  window.addEventListener("focus", function () {
    resumeCallAudio();
  });
  window.addEventListener("pageshow", function () {
    resumeCallAudio();
  });

  if (!code) {
    joinBtn.disabled = true;
    setMuteUi(false);
    setStatus("Invalid invite link", "error");
  } else {
    setMuteUi(false);
    refreshNameUi();
    setStatus(typedName() ? "Ready" : "Enter your name to join", "wait");
  }

  // Closing the tab frees the slot at once instead of after the stale timeout.
  window.addEventListener("pagehide", function (ev) {
    if (ev.persisted || !code || !myUid || !navigator.sendBeacon) return;
    navigator.sendBeacon(
      apiUrl,
      JSON.stringify({ action: "leave", code: code, uid: myUid, guestKey: myGuestKey })
    );
  });

  window.addEventListener("beforeunload", function () {
    if (micTrack) {
      try {
        micTrack.stop();
        micTrack.close();
      } catch (e) {}
    }
    stopKeepAliveAudio();
  });
})();
