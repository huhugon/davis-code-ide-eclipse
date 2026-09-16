const BUNDLE = '../davis-code-ide-plugin/web/js/davis-progress.iife.js';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function mount() {
  const timers = new Map();
  let nextTimer = 0;
  const element = () => ({
    style: {}, classList: { add() {} }, textContent: '',
    querySelector() { return this.verb ??= { textContent: '' }; },
    appendChild(child) { this.child = child; }, remove() {},
  });
  const container = element();
  const sandbox = {
    document: { hidden: false, createElement: element },
    setInterval(fn) { timers.set(++nextTimer, fn); return nextTimer; },
    clearInterval(id) { timers.delete(id); },
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(fs.readFileSync(path.join(__dirname, BUNDLE), 'utf8'), sandbox);
  let stalled = 0;
  const progress = sandbox.DavisProgress.createDavisProgress(container, {
    verbs: { thinking: ['Working'], suffix: '...' }, onStall() { stalled++; },
  });
  return {
    progress, container, timers,
    advance(ms) { for (let t = 0; t < ms; t += 50) for (const fn of timers.values()) fn(); },
    stalled: () => stalled,
  };
}

for (const mode of ['requesting', 'responding', 'tool-use']) {
  test(mode + ': silence beyond 45s, 60s and 5min retains progress until explicit completion', () => {
    const h = mount();
    h.progress.setMode(mode); h.progress.start();
    h.advance(610_000);
    assert.equal(h.container.child.style.display, 'flex');
    assert.equal(h.stalled(), 1);
    h.progress.noteActivity();
    h.advance(50);
    assert.equal(h.container.child.style.display, 'flex');
    h.progress.setMode('idle'); h.progress.stop();
    assert.equal(h.container.child.style.display, 'none');
    h.advance(610_000);
    assert.equal(h.container.child.style.display, 'none');
    h.progress.destroy();
    assert.equal(h.timers.size, 0);
  });
}

test('finishing one message does not stop another progress instance', () => {
  const first = mount(), second = mount();
  for (const h of [first, second]) {
    h.progress.setMode('tool-use'); h.progress.start(); h.advance(50_000);
  }
  first.progress.stop();
  assert.equal(first.container.child.style.display, 'none');
  assert.equal(second.container.child.style.display, 'flex');
  first.progress.destroy(); second.progress.destroy();
});


const RETRY_UI_SOURCE = "../davis-code-ide-plugin/web/js/chatview.js";
const RETRY_FIXTURES = "../davis-code-ide-plugin/src/test/resources/protocol_fixtures";

function retryHarness() {
  const h = mount();
  const events = [];
  const element = { querySelector() { return { __davisInstance: h.progress }; } };
  const sandbox = {
    document: { getElementById(id) { return id === 'req_ai' ? element : null; } },
    davisOnStreamStart() { this.__davisStreamActive = true; },
    davisOnStreamEnd() { this.__davisStreamActive = false; },
    davisHilEnter() { this.__davisHilActive = true; },
    davisSetMode(mode) { h.progress.setMode(mode); },
    davisNoteActivity() { events.push('activity'); h.progress.noteActivity(); },
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  const source = process.env.RETRY_UI_BASELINE || fs.readFileSync(path.join(__dirname, RETRY_UI_SOURCE), 'utf8');
  const marker = '// Retry status affects rendering only;';
  assert.ok(source.includes(marker), 'retry rendering integration exists');
  vm.runInContext(source.substring(source.indexOf(marker)), sandbox);
  h.progress.setMode('requesting'); h.progress.start();
  sandbox.davisOnStreamStart('req_ai');
  const fixture = JSON.parse(fs.readFileSync(path.join(__dirname, RETRY_FIXTURES, 'chat.retry_status_waiting_main.s2c.json'), 'utf8'));
  function send(patch = {}, options = {}) {
    const data = { ...fixture.data, ...options, retryStatus: { ...fixture.data.retryStatus, ...patch } };
    sandbox.davisApplyRetryStatus('req_ai', 'stream-a', data);
  }
  return { ...h, sandbox, events, send, text() { return h.container.child.querySelector().textContent; } };
}

test('retry override preserves spinner delay, stall timer and current base hint', () => {
  const h = retryHarness();
  h.progress.setHint('기존 작업');
  h.advance(250); h.send();
  assert.equal(h.container.child.style.display, 'none');
  h.advance(50);
  assert.equal(h.container.child.style.display, 'flex');
  assert.equal(h.text(), '요청 제한(429) · 10초 대기 중');
  h.advance(2650); h.send({ sequence: 2 }); h.advance(50);
  assert.equal(h.stalled(), 1);
  assert.deepEqual(h.events, []);
  h.progress.setHint('최신 작업');
  h.send({ sequence: 3, phase: 'recovered' });
  assert.match(h.text(), /최신 작업/);
  assert.doesNotMatch(h.text(), /요청 제한/);
  h.send({ sequence: 4 });
  assert.doesNotMatch(h.text(), /요청 제한/, 'closed call cannot resurrect');
});

test('retry ordering, lanes and malformed events leave ordinary progress intact', () => {
  const h = retryHarness(); h.advance(300); h.send();
  const initial = h.text();
  h.send({ sequence: 1, waitSeconds: 22 }); assert.equal(h.text(), initial);
  for (const patch of [{ version: 2 }, { sequence: true }, { attempt: 0 }, { waitSeconds: Infinity }, { reason: '<script>' }]) {
    h.send({ sequence: 10, ...patch }); assert.equal(h.text(), initial);
  }
  h.send({ sequence: 10 }, { streamRole: 'sub', taskId: 'other' }); assert.equal(h.text(), initial);
  h.send({ sequence: 10 }, { isReplay: true }); assert.equal(h.text(), initial);
  h.send({ sequence: 1, callId: 'new-call', reason: 'server_error', statusCode: 503 });
  assert.match(h.text(), /서버 오류\(503\)/);
  h.send({ sequence: 2, phase: 'recovered' }); assert.match(h.text(), /서버 오류/);
  h.sandbox.davisApplyRetryStatus('req_ai', 'old-stream', {retryStatus: {version: 1, sequence: 99, attempt: 1, callId:'old', phase:'waiting', reason:'timeout', waitSeconds:1}});
  assert.match(h.text(), /서버 오류/);
});

test('HIL, end and new stream clear retry without restoring old status', () => {
  const h = retryHarness(); h.advance(300); h.send();
  h.sandbox.davisHilEnter(); assert.doesNotMatch(h.text(), /요청 제한/);
  h.sandbox.__davisHilActive = false; h.send({sequence: 2});
  assert.doesNotMatch(h.text(), /요청 제한/);
  h.sandbox.davisOnStreamStart('req_ai'); h.send(); assert.match(h.text(), /요청 제한/);
  h.sandbox.davisOnStreamEnd(); h.send({sequence: 3}); assert.doesNotMatch(h.text(), /요청 제한/);
  h.sandbox.davisOnStreamStart('other_ai'); h.send(); assert.doesNotMatch(h.text(), /요청 제한/);
});
