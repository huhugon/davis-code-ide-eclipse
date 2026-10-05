"use strict";
var AxgenticJobs = (() => {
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

  // webview/lib/axgentic-jobs/index.ts
  var index_exports = {};
  __export(index_exports, {
    EMPTY_JOB_STORE: () => EMPTY_JOB_STORE,
    JOB_RECENT_MAX: () => JOB_RECENT_MAX,
    JOB_RECENT_RETENTION_MS: () => JOB_RECENT_RETENTION_MS,
    JOB_STATES: () => JOB_STATES,
    JOB_STATE_CANCELLED: () => JOB_STATE_CANCELLED,
    JOB_STATE_COMPLETED: () => JOB_STATE_COMPLETED,
    JOB_STATE_FAILED: () => JOB_STATE_FAILED,
    JOB_STATE_LABEL: () => JOB_STATE_LABEL,
    JOB_STATE_ORPHANED: () => JOB_STATE_ORPHANED,
    JOB_STATE_RUNNING: () => JOB_STATE_RUNNING,
    JOB_STATE_TIMED_OUT: () => JOB_STATE_TIMED_OUT,
    JOB_TERMINAL_STATES: () => JOB_TERMINAL_STATES,
    applyJobEnvelope: () => applyJobEnvelope,
    buildJobCardModel: () => buildJobCardModel,
    canCancelJob: () => canCancelJob,
    describeJobResult: () => describeJobResult,
    findJob: () => findJob,
    formatBytes: () => formatBytes,
    formatChangedSummary: () => formatChangedSummary,
    formatElapsed: () => formatElapsed,
    isJobActive: () => isJobActive,
    isJobInfo: () => isJobInfo,
    jobElapsedMs: () => jobElapsedMs,
    jobStateLabel: () => jobStateLabel,
    jobTitle: () => jobTitle,
    jobToBackgroundTask: () => jobToBackgroundTask,
    recentFinishedTasks: () => recentFinishedTasks,
    replaceJobs: () => replaceJobs,
    upsertJob: () => upsertJob
  });

  // webview/lib/axgentic-jobs/jobs.ts
  var JOB_STATE_RUNNING = "running";
  var JOB_STATE_COMPLETED = "completed";
  var JOB_STATE_FAILED = "failed";
  var JOB_STATE_TIMED_OUT = "timed_out";
  var JOB_STATE_CANCELLED = "cancelled";
  var JOB_STATE_ORPHANED = "orphaned";
  var JOB_STATES = [
    JOB_STATE_RUNNING,
    JOB_STATE_COMPLETED,
    JOB_STATE_FAILED,
    JOB_STATE_TIMED_OUT,
    JOB_STATE_CANCELLED,
    JOB_STATE_ORPHANED
  ];
  var JOB_TERMINAL_STATES = new Set(
    JOB_STATES.filter((s) => s !== JOB_STATE_RUNNING)
  );
  var JOB_STATE_LABEL = {
    running: "\uC2E4\uD589 \uC911",
    completed: "\uC644\uB8CC",
    failed: "\uC2E4\uD328",
    timed_out: "\uC2DC\uAC04 \uCD08\uACFC",
    cancelled: "\uCDE8\uC18C\uB428",
    orphaned: "\uC911\uB2E8\uB428"
  };
  var EMPTY_JOB_STORE = Object.freeze({ jobs: Object.freeze([]) });
  function isRecord(v) {
    return typeof v === "object" && v !== null && !Array.isArray(v);
  }
  function isJobInfo(v) {
    return isRecord(v) && typeof v.jobId === "string" && v.jobId.length > 0 && typeof v.state === "string";
  }
  function isJobActive(job) {
    return !JOB_TERMINAL_STATES.has(job.state);
  }
  function sortJobs(jobs) {
    return jobs.map((job, idx) => {
      var _a;
      return { job, idx, t: (_a = toMs(job.startedAt)) != null ? _a : 0 };
    }).sort((a, b) => b.t - a.t || a.idx - b.idx).map((x) => x.job);
  }
  function upsertJob(store, incoming) {
    const idx = store.jobs.findIndex((j) => j.jobId === incoming.jobId);
    if (idx < 0) {
      return { jobs: sortJobs([...store.jobs, incoming]) };
    }
    const current = store.jobs[idx];
    if (!isJobActive(current) && isJobActive(incoming)) {
      return store;
    }
    const next = store.jobs.slice();
    next[idx] = incoming;
    return { jobs: sortJobs(next) };
  }
  function replaceJobs(store, jobs) {
    const valid = jobs.filter(isJobInfo);
    if (valid.length === 0 && store.jobs.length === 0) {
      return store;
    }
    return { jobs: sortJobs(valid) };
  }
  function applyJobEnvelope(store, envelope) {
    if (envelope.kind !== "job" || !isRecord(envelope.data)) {
      return store;
    }
    const data = envelope.data;
    switch (envelope.action) {
      case "job_status":
      case "job_cancel":
        return isJobInfo(data.job) ? upsertJob(store, data.job) : store;
      case "job_list":
        return Array.isArray(data.jobs) ? replaceJobs(store, data.jobs) : store;
      default:
        return store;
    }
  }
  function findJob(store, jobId) {
    var _a;
    return (_a = store.jobs.find((j) => j.jobId === jobId)) != null ? _a : null;
  }
  function jobToBackgroundTask(job) {
    const active = isJobActive(job);
    return {
      type: "job",
      id: job.jobId,
      chatId: job.chatId,
      active,
      finishedAt: active ? null : toMs(job.endedAt),
      job
    };
  }
  var JOB_RECENT_RETENTION_MS = 6e4;
  var JOB_RECENT_MAX = 3;
  function recentFinishedTasks(tasks, nowMs) {
    return tasks.filter((t) => {
      if (t.active || t.finishedAt === null) return false;
      const age = nowMs - t.finishedAt;
      return age >= 0 && age <= JOB_RECENT_RETENTION_MS;
    }).slice(0, JOB_RECENT_MAX);
  }
  function canCancelJob(job) {
    return job.state === JOB_STATE_RUNNING;
  }
  function toMs(iso) {
    if (!iso) return null;
    const t = new Date(iso).getTime();
    return Number.isNaN(t) ? null : t;
  }
  function formatBytes(bytes) {
    if (bytes === null || bytes === void 0 || Number.isNaN(bytes) || bytes < 0) return null;
    if (bytes < 1024) return `${Math.floor(bytes)} B`;
    const kb = bytes / 1024;
    if (kb < 1024) return `${kb.toFixed(1)} KB`;
    return `${(kb / 1024).toFixed(1)} MB`;
  }
  function formatElapsed(ms) {
    if (ms === null || ms === void 0 || Number.isNaN(ms) || ms < 0) return null;
    const secs = Math.floor(ms / 1e3);
    if (secs < 60) return `${secs}\uCD08`;
    const mins = Math.floor(secs / 60);
    if (mins < 60) return `${mins}\uBD84 ${secs % 60}\uCD08`;
    return `${Math.floor(mins / 60)}\uC2DC\uAC04 ${mins % 60}\uBD84`;
  }
  function jobElapsedMs(job, nowMs) {
    const started = toMs(job.startedAt);
    if (started === null) return null;
    const ended = isJobActive(job) ? null : toMs(job.endedAt);
    return Math.max(0, (ended != null ? ended : nowMs) - started);
  }
  function formatChangedSummary(summary) {
    if (!summary) return null;
    const parts = [];
    if (summary.created > 0) parts.push(`\uC0DD\uC131 ${summary.created}`);
    if (summary.modified > 0) parts.push(`\uC218\uC815 ${summary.modified}`);
    if (summary.deleted > 0) parts.push(`\uC0AD\uC81C ${summary.deleted}`);
    if (parts.length === 0) return "\uBCC0\uACBD \uC5C6\uC74C";
    return parts.join(" \xB7 ") + (summary.truncated ? " \uC678" : "");
  }
  var NOTIFY_PATTERN_SHOWN_CHARS = 40;
  function formatJobNotify(job) {
    const pattern = job.notifyPattern;
    if (typeof pattern !== "string" || !pattern) return null;
    const shown = pattern.length > NOTIFY_PATTERN_SHOWN_CHARS ? `${pattern.slice(0, NOTIFY_PATTERN_SHOWN_CHARS)}\u2026` : pattern;
    const count = typeof job.notifyCount === "number" && job.notifyCount > 0 ? job.notifyCount : 0;
    return `\uC54C\uB9BC: ${shown} (${count}\uD68C)`;
  }
  var REASON_TEXT = {
    timeout: "\uC2DC\uAC04 \uCD08\uACFC",
    user_cancel: "\uC0AC\uC6A9\uC790 \uCDE8\uC18C",
    runtime_shutdown: "\uB7F0\uD0C0\uC784 \uC885\uB8CC\uB85C \uC911\uB2E8",
    process_missing: "\uB7F0\uD0C0\uC784 \uC7AC\uC2DC\uC791 \uC911 \uD504\uB85C\uC138\uC2A4 \uC720\uC2E4",
    reaped: "\uB7F0\uD0C0\uC784 \uC7AC\uC2DC\uC791 \uC2DC \uC815\uB9AC\uB428"
  };
  function describeJobResult(job) {
    switch (job.state) {
      case JOB_STATE_RUNNING:
        return null;
      case JOB_STATE_COMPLETED:
      case JOB_STATE_FAILED:
        return job.exitCode === null || job.exitCode === void 0 ? JOB_STATE_LABEL[job.state] : `\uC885\uB8CC \uCF54\uB4DC ${job.exitCode}`;
      case JOB_STATE_TIMED_OUT:
        return job.timeoutSec > 0 ? `\uC2DC\uAC04 \uCD08\uACFC (${job.timeoutSec}\uCD08)` : REASON_TEXT.timeout;
      default:
        return job.reason && REASON_TEXT[job.reason] || jobStateLabel(job.state);
    }
  }
  function jobStateLabel(state) {
    var _a;
    return (_a = JOB_STATE_LABEL[state]) != null ? _a : state;
  }
  function jobTitle(job) {
    const t = (job.title || "").trim();
    if (t) return t;
    return (job.command || "").split(/\r?\n/, 1)[0].trim();
  }
  function buildJobCardModel(job, nowMs) {
    var _a;
    const active = isJobActive(job);
    const bytes = formatBytes(job.outputBytes);
    return {
      jobId: job.jobId,
      chatId: job.chatId,
      state: job.state,
      stateLabel: jobStateLabel(job.state),
      stateClass: `job-card-state-${job.state}`,
      active,
      ticking: active,
      title: jobTitle(job),
      command: job.command || "",
      cwd: job.cwd || "",
      elapsedText: formatElapsed(jobElapsedMs(job, nowMs)),
      outputText: bytes === null ? null : job.outputTruncated ? `${bytes} (\uC55E\uBD80\uBD84 \uC0DD\uB7B5)` : bytes,
      resultText: describeJobResult(job),
      changedText: formatChangedSummary(job.changedFilesSummary),
      notifyText: formatJobNotify(job),
      changedFiles: Array.isArray(job.changedFiles) ? job.changedFiles : [],
      outputPath: job.outputPath || "",
      outputTail: (_a = job.outputTail) != null ? _a : null,
      canCancel: canCancelJob(job)
    };
  }
  return __toCommonJS(index_exports);
})();
