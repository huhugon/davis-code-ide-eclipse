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

  // webview/lib/davis-progress/progress.ts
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
    var _a;
    const { verbs, onStall } = opts;
    let currentMode = "idle";
    let currentHint = null;
    let currentVerb = "";
    let isRunning = false;
    let isVisible = false;
    let clockMs = 0;
    let stallTimerMs = 0;
    let stallNotified = false;
    let clockInterval = null;
    let containerIsHidden = false;
    let progressElement = null;
    const SUFFIX = (_a = verbs.suffix) != null ? _a : " \uC911\u2026";
    function getAllVerbs() {
      const all = [];
      Object.entries(verbs).forEach(([key, list]) => {
        if (key !== "suffix" && Array.isArray(list)) {
          all.push(...list);
        }
      });
      return all;
    }
    const PROGRESS_TAIL_RE = /\s*중\s*(?:\.{2,3}|…)?\s*$/;
    function applySuffix(text) {
      if (PROGRESS_TAIL_RE.test(text)) {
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
      if (stallTimerMs >= STALL_THRESHOLD_MS && !stallNotified) {
        stallNotified = true;
        progress.classList.add("davis-progress--stalled");
        onStall == null ? void 0 : onStall();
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
        currentVerb = pickRandomVerb();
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
