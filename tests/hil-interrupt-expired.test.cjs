// Runtime 이 끝낸 확인 요청(chat/interrupt_expired 의 interruptIds)과 일치하는 카드·대기열 항목만
// 응답 없이 닫는지, 같은 대화의 다른 스트림(슬래시 커맨드 등)은 확인 카드를 건드리지 않는지 검사한다.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const PLUGIN = path.join(__dirname, '../davis-code-ide-plugin');
const SOURCE = fs.readFileSync(path.join(PLUGIN, 'web/js/chatview.js'), 'utf8');
const JAVA = fs.readFileSync(path.join(PLUGIN,
  'src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java'), 'utf8');

function slice(source, from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, 'slice ' + from);
  return source.slice(start, end);
}

function harness() {
  const all = [];
  function element(tag) {
    const e = {
      tag, style: {}, children: [], attrs: {}, textContent: '', parentNode: null,
      appendChild(child) { this.children.push(child); child.parentNode = this; return child; },
      removeChild(child) {
        this.children = this.children.filter(c => c !== child);
        child.parentNode = null;
        const i = all.indexOf(child); if (i >= 0) all.splice(i, 1);
      },
      setAttribute(k, v) { this.attrs[k] = v; }, getAttribute(k) { return this.attrs[k]; },
      addEventListener() {}, focus() {},
      querySelector() { return null; },
    };
    all.push(e);
    return e;
  }
  const content = element('div'); content.id = 'content';
  const replies = [];
  const modes = [];
  const progress = { setMode(mode) { modes.push(mode); } };
  const sandbox = {
    console: { debug() {} },
    JSON,
    formatToolName: name => name,
    document: {
      createElement: element,
      getElementById: id => all.find(e => e.id === id && (e === content || e.parentNode)) || null,
      querySelector: () => null,
    },
    davisToolApprovalResponse(...args) { replies.push(['tool', ...args]); },
    davisUserAnswer(...args) { replies.push(['question', ...args]); },
    dPlanApprovalResponse(...args) { replies.push(['plan', ...args]); },
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(
    'var __davisStreamingMode = null; var __davisStreamingInstance = null;\n'
      + slice(SOURCE, 'function isHilUiOpen()', 'window.davisSetHint = function')
      + slice(SOURCE, 'window.davisHilEnter = function', 'window.davisOnStreamStart = function')
      + slice(SOURCE, '// DC-631: HIL (Human-In-the-Loop) user_question widget', '// ========== Turn Review Panel'),
    sandbox);
  sandbox.__davisStreamingInstance = progress;
  sandbox.davisSetMode('tool-use');
  const s = sandbox;
  return {
    s, replies, modes,
    openId() {
      const w = s.document.getElementById('tool-approval-widget')
        || s.document.getElementById('hil-question-widget')
        || s.document.getElementById('plan-approval-widget');
      return w ? (w.getAttribute('data-request-id') || w.getAttribute('data-question-id')
        || w.getAttribute('data-plan-id')) : null;
    },
    approval(id) {
      s.showToolApproval(id, 'run_command', { command: 'ls' }, '', 'chat-1', 'turn-1', '', '', false, false, null);
    },
  };
}

function streamStartCase() {
  return slice(JAVA, 'case ChatResponse.Type.STREAM_START:', 'case ChatResponse.Type.THINKING_CHUNK:');
}

test('same-chat slash command stream leaves the open HIL card alone', () => {
  // Runtime 은 슬래시 커맨드(/compact 등)를 확인 대기 게이트보다 앞에서 처리해 같은 대화에 스트림을 연다.
  assert.doesNotMatch(streamStartCase(), /davisDismiss|clearActiveInterrupts|expireInterrupts/,
    'stream_start must not close or forget pending HIL requests');
  const h = harness();
  h.approval('req-1');
  // 슬래시 커맨드 스트림의 웹뷰 신호: 요청 → 종단 종료(idle 은 카드 때문에 보류)
  h.s.davisSetMode('requesting');
  h.s.davisSetMode('idle');
  assert.equal(h.openId(), 'req-1');
  assert.notEqual(h.modes.at(-1), 'idle', 'idle held while card open');
  assert.deepEqual(h.replies, []);
});

test('interrupt_expired for one of parallel requests closes only that card', () => {
  const h = harness();
  h.approval('req-1');
  h.approval('req-2');
  h.s.showPlanApproval('plan-1', '<p>계획</p>', 'chat-1', 'turn-1');
  assert.equal(h.openId(), 'req-1');

  h.s.davisDismissExpiredHil(['plan-1'], 'chat-1');
  assert.equal(h.openId(), 'req-1', 'open card untouched when a queued item expires');
  assert.equal(h.s._planApprovalQueue.length, 0);
  assert.equal(h.s._toolApprovalQueue.length, 1);

  h.s.davisDismissExpiredHil(['req-1'], 'chat-1');
  assert.equal(h.openId(), 'req-2', 'next queued card shown after the expired one closes');
  assert.equal(h.s.__davisHilActive, true);
  assert.deepEqual(h.replies, [], 'runtime already ended the request — no deny/cancel sent');
});

test('interrupt_expired with unknown id or other chat closes nothing', () => {
  const h = harness();
  h.approval('req-1');
  h.approval('req-2');
  h.s.davisDismissExpiredHil(['req-9'], 'chat-1');
  h.s.davisDismissExpiredHil(['req-1', 'req-2'], 'chat-2');
  assert.equal(h.openId(), 'req-1');
  assert.equal(h.s._toolApprovalQueue.length, 1);
  assert.deepEqual(h.replies, []);
});

test('last expired card releases the HIL wait so progress can finish', () => {
  const h = harness();
  h.s.showUserQuestion('q-1', '계속할까요?', null, 'chat-1', 'turn-1');
  h.s.davisSetMode('idle');
  assert.equal(h.modes.at(-1), 'tool-use', 'idle held while card open (precondition)');
  h.s.davisDismissExpiredHil(['q-1'], '');
  assert.equal(h.s.isHilUiOpen(), false);
  assert.equal(h.s.__davisHilActive, false);
  h.s.davisSetMode('idle');
  assert.equal(h.modes.at(-1), 'idle');
  assert.deepEqual(h.replies, []);
});

test('answer just after timeout: late expiry notice is a no-op and the resumed turn still ends idle', () => {
  // 순서: 사용자가 카드에 답함 → interrupt_expired(같은 id) → INTERRUPT_NOT_PENDING(턴 유지, Java)
  //      → 안내 stream_start·비종단 end → 재개 stream_start·종단 end
  const h = harness();
  h.approval('req-1');
  h.s.submitToolApproval('req-1', true);
  assert.equal(h.replies.length, 1, 'user answer sent once');
  h.s.davisDismissExpiredHil(['req-1'], 'chat-1');
  assert.equal(h.replies.length, 1, 'expiry notice sends nothing more');
  assert.equal(h.s.__davisHilActive, false);
  h.s.davisSetMode('requesting');   // 안내 stream_start
  h.s.davisSetMode('requesting');   // 재개 stream_start (비종단 end 는 idle 을 보내지 않는다)
  h.s.davisSetMode('idle');         // 재개 스트림의 종단 end
  assert.equal(h.modes.at(-1), 'idle', 'progress finishes with the resumed turn');
});

test('Java keeps the turn for an error on a request the runtime already reported expired', () => {
  const handler = slice(JAVA, 'private void handleInterruptExpired(', '\n\t}\n');
  assert.match(handler, /runtimeExpiredInterruptIds\.addAll\(ids\)/);
  const errorCase = slice(JAVA, 'case ChatResponse.Type.ERROR: {', 'case ChatResponse.Type.TOOL_CALL:');
  assert.match(errorCase, /runtimeExpiredInterruptIds\.remove\(notPendingId\)/);
  assert.match(errorCase, /ExpiredInterruptPolicy\.errorEndsTurn\([^;]*expiredByRuntime\)/s);
});

test('Java routes interrupt_expired to the id-matched dismissal', () => {
  const handler = slice(JAVA, 'private void handleInterruptExpired(', '\n\t}\n');
  assert.match(handler, /ExpiredInterruptPolicy\.applies\(isHistoryLoading/);
  assert.match(handler, /dismissExpiredInterrupts\(/);
  const dismiss = slice(JAVA, 'private void dismissExpiredInterrupts(', '\n\t}\n');
  assert.match(dismiss, /expireInterrupts\(/);
  assert.match(dismiss, /davisDismissExpiredHil\(/);
  assert.match(JAVA, /case ChatResponse\.Type\.INTERRUPT_EXPIRED:/);
});
