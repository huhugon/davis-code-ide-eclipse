"use strict";
var DavisProgress = (() => {
  var __defProp = Object.defineProperty;
  var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
  var __getOwnPropNames = Object.getOwnPropertyNames;
  var __hasOwnProp = Object.prototype.hasOwnProperty;
  var __export = (target, all) => {
    for (var name in all)
      __defProp(target, name, { get: all[name], enumerable: true });
  };
  var __copyProps = (to, from, except, desc) => {
    if (from && typeof from === "object" || typeof from === "function") {
      for (let key of __getOwnPropNames(from))
        if (!__hasOwnProp.call(to, key) && key !== except)
          __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
    }
    return to;
  };
  var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

  // progress.ts
  var progress_exports = {};
  __export(progress_exports, {
    createDavisProgress: () => createDavisProgress
  });
  var SPINNER_FRAMES = ["\xB7", "\u25E6", "\u25CB", "\u25C9", "\u25CF", "\u25CF", "\u25C9", "\u25CB", "\u25E6", "\xB7"];
  var FRAME_INTERVAL_MS = 150;
  var CLOCK_INTERVAL_MS = 50;
  var STALL_THRESHOLD_MS = 3e3;
  var DEBOUNCE_DURATION_MS = 300;
  function createDavisProgress(container, opts) {
    const { verbs, reducedMotion = false, onStall } = opts;
    let currentMode = "idle";
    let currentHint = null;
    let currentVerb = "";
    let isRunning = false;
    let isVisible = false;
    let clockMs = 0;
    let stallTimerMs = 0;
    let stallNotified = false;
    let startTimeMs = 0;
    let elapsedSecs = 0;
    let tokenCount = 0;
    let clockInterval = null;
    let containerIsHidden = false;
    let progressElement = null;
    const SUFFIX = verbs.suffix ?? " \uC911\u2026";
    function getAllVerbs() {
      const all = [];
      Object.entries(verbs).forEach(([key, list]) => {
        if (key !== "suffix" && Array.isArray(list)) {
          all.push(...list);
        }
      });
      return all;
    }
    function applySuffix(text) {
      const trimmedSuffix = SUFFIX.trim();
      if (text.endsWith(SUFFIX) || text.endsWith(trimmedSuffix)) {
        return text;
      }
      return text + SUFFIX;
    }
    function pickRandomVerb() {
      const all = getAllVerbs();
      return all[Math.floor(Math.random() * all.length)];
    }
    function updateDOM() {
      const isShowing = isRunning && isVisible && currentMode !== "idle";
      if (!progressElement) {
        progressElement = document.createElement("div");
        progressElement.className = "davis-progress";
        progressElement.innerHTML = `
        <span class="davis-progress__glyph" role="status" aria-label="Processing indicator"></span>
        <span class="davis-progress__verb"></span>
        <span class="davis-progress__meta"></span>
      `;
        container.appendChild(progressElement);
      }
      const progress = progressElement;
      if (!isShowing) {
        progress.style.display = "none";
        return;
      }
      progress.style.display = "flex";
      const frameIndex = Math.floor(clockMs / FRAME_INTERVAL_MS) % SPINNER_FRAMES.length;
      const glyph = progress.querySelector(
        ":scope > .davis-progress__glyph"
      );
      if (glyph) {
        glyph.textContent = SPINNER_FRAMES[frameIndex];
      }
      const verb = progress.querySelector(":scope > .davis-progress__verb");
      if (verb) {
        const displayText = currentHint || currentVerb;
        verb.textContent = applySuffix(displayText);
        const shimmerPos = Math.floor(clockMs / CLOCK_INTERVAL_MS % 20);
        verb.setAttribute("data-glimmer-pos", String(shimmerPos));
      }
      const meta = progress.querySelector(":scope > .davis-progress__meta");
      if (meta) {
        if (elapsedSecs >= 30) {
          const mins = Math.floor(elapsedSecs / 60);
          const secs = elapsedSecs % 60;
          const timeStr = mins > 0 ? `${mins}:${secs.toString().padStart(2, "0")}` : `${secs}s`;
          meta.textContent = `(${timeStr} \xB7 ${tokenCount} \uD1A0\uD070)`;
        } else {
          meta.textContent = "";
        }
      }
      if (stallTimerMs >= STALL_THRESHOLD_MS && !stallNotified) {
        stallNotified = true;
        progress.classList.add("davis-progress--stalled");
        onStall?.();
      } else if (stallTimerMs < STALL_THRESHOLD_MS) {
        progress.classList.remove("davis-progress--stalled");
        stallNotified = false;
      }
      progress.className = `davis-progress davis-progress--${currentMode}`;
      if (stallTimerMs >= STALL_THRESHOLD_MS) {
        progress.classList.add("davis-progress--stalled");
      }
    }
    function tick() {
      if (!isRunning) {
        return;
      }
      if (document.hidden && !containerIsHidden) {
        containerIsHidden = true;
        return;
      }
      if (!document.hidden && containerIsHidden) {
        containerIsHidden = false;
      }
      if (containerIsHidden) {
        return;
      }
      clockMs += CLOCK_INTERVAL_MS;
      stallTimerMs += CLOCK_INTERVAL_MS;
      elapsedSecs = Math.floor(clockMs / 1e3);
      if (clockMs >= DEBOUNCE_DURATION_MS) {
        isVisible = true;
      }
      updateDOM();
    }
    return {
      setMode(mode) {
        currentMode = mode;
        if (mode !== "idle") {
          stallTimerMs = 0;
          stallNotified = false;
        }
        updateDOM();
      },
      setHint(text) {
        currentHint = text;
        if (text !== null) {
          stallTimerMs = 0;
          stallNotified = false;
        }
        updateDOM();
      },
      start() {
        if (isRunning) {
          return;
        }
        isRunning = true;
        isVisible = false;
        clockMs = 0;
        stallTimerMs = 0;
        stallNotified = false;
        startTimeMs = Date.now();
        currentVerb = pickRandomVerb();
        elapsedSecs = 0;
        tokenCount = 0;
        if (clockInterval === null) {
          clockInterval = window.setInterval(() => {
            tick();
          }, CLOCK_INTERVAL_MS);
        }
        updateDOM();
      },
      stop() {
        isRunning = false;
        currentMode = "idle";
        updateDOM();
      },
      noteActivity() {
        stallTimerMs = 0;
        stallNotified = false;
      },
      setMetadata(elapsed, tokens) {
        elapsedSecs = elapsed;
        tokenCount = tokens;
        updateDOM();
      },
      destroy() {
        isRunning = false;
        if (clockInterval !== null) {
          clearInterval(clockInterval);
          clockInterval = null;
        }
        if (progressElement) {
          progressElement.remove();
          progressElement = null;
        }
      }
    };
  }
  return __toCommonJS(progress_exports);
})();
