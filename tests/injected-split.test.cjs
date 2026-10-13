// 턴 도중 입력 반영(ADR-071): [답변1][사용자][답변2] 순서로 버블이 나뉘고 이후 청크가 새 버블로 가는지.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync(require('node:path').join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');
function extract(name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  const rest = source.slice(start);
  const next = rest.search(/\n\}\n/);
  return rest.slice(0, next + 2);
}

// 최소 DOM 모형: 순서 있는 버블 목록 + 별칭 해석. appendMessage 는 실제 함수의 관련 동작만 흉내낸다.
function makeSandbox() {
  const bubbles = [];
  const calls = [];
  const sb = {
    bubbles, calls,
    _turnBubbleAlias: {}, _activeTurnAssistantBubbleId: null, _currentStreamingMessageId: null,
    resolveBubbleMessageId: (id) => sb._turnBubbleAlias[id] || id,
    document: { getElementById: (id) => bubbles.find((b) => 'message-' + b.id === id) || null },
    removeDavisingIndicator: (el) => calls.push('removeIndicator:' + el.id),
    stopTurnTicker: (el) => calls.push('stopTicker:' + el.id),
    onTurnStart: (id, turnId, startedAt) => calls.push('turnStart:' + id + ':' + turnId + ':' + startedAt),
    appendMessage: (id, role, streamId) => {
      if (role === 'user') sb._activeTurnAssistantBubbleId = null;
      const attrs = {};
      if (streamId) attrs['data-stream-id'] = streamId;
      bubbles.push({ id, role, attrs, getAttribute: (k) => (k in attrs ? attrs[k] : null) });
      if (role === 'assistant') { sb._activeTurnAssistantBubbleId = id; sb._currentStreamingMessageId = id; }
    },
    // Java 가 청크를 쓰는 방식: 항상 같은 messageId, JS 가 별칭으로 실제 버블을 해석한다.
    writeChunk: (id, text) => {
      const el = sb.document.getElementById('message-' + sb.resolveBubbleMessageId(id));
      el.text = (el.text || '') + text;
    },
  };
  vm.createContext(sb);
  vm.runInContext(extract('davisInsertInjectedUserMessage'), sb);
  return sb;
}

test('답변1 → injected → 답변2 는 [답변1][사용자][답변2] 로 나뉘고 답변2 는 새 버블에 쌓인다', () => {
  const sb = makeSandbox();
  sb.appendMessage('r1_ai', 'assistant', 'stream-1');
  sb.bubbles[0].attrs['data-turn-id'] = 'turn-1';
  sb.bubbles[0].attrs['data-turn-started-at'] = '1000';
  sb.writeChunk('r1_ai', '답변1');

  sb.davisInsertInjectedUserMessage('inj-1', 'r1_ai');
  sb.writeChunk('r1_ai', '답변2');

  assert.deepEqual(sb.bubbles.map((b) => b.role), ['assistant', 'user', 'assistant']);
  assert.equal(sb.bubbles[0].text, '답변1');
  assert.equal(sb.bubbles[2].text, '답변2');
  assert.equal(sb.bubbles[2].attrs['data-stream-id'], 'stream-1');
  assert.equal(sb._currentStreamingMessageId, sb.bubbles[2].id);
  assert.ok(sb.calls.includes('stopTicker:r1_ai'));
  assert.ok(sb.calls.includes('turnStart:' + sb.bubbles[2].id + ':turn-1:1000'), '턴 메타는 새 버블로 이어진다');
});

test('같은 턴의 별칭 messageId 도 새 버블로 옮겨진다', () => {
  const sb = makeSandbox();
  sb.appendMessage('r1_ai', 'assistant');
  sb._turnBubbleAlias['r1_ai_sub'] = 'r1_ai';

  sb.davisInsertInjectedUserMessage('inj-1', 'r1_ai');
  sb.writeChunk('r1_ai_sub', 'x');

  assert.equal(sb.bubbles[2].text, 'x');
});

test('연속 반영은 매번 새 버블로 이어진다', () => {
  const sb = makeSandbox();
  sb.appendMessage('r1_ai', 'assistant');
  sb.writeChunk('r1_ai', 'a');
  sb.davisInsertInjectedUserMessage('inj-1', 'r1_ai');
  sb.writeChunk('r1_ai', 'b');
  sb.davisInsertInjectedUserMessage('inj-2', 'r1_ai');
  sb.writeChunk('r1_ai', 'c');

  assert.deepEqual(sb.bubbles.map((b) => b.role), ['assistant', 'user', 'assistant', 'user', 'assistant']);
  assert.deepEqual([0, 2, 4].map((i) => sb.bubbles[i].text), ['a', 'b', 'c']);
});

test('진행 중 답변 버블이 없으면 사용자 버블만 붙이고 턴 매핑을 보존한다', () => {
  const sb = makeSandbox();
  sb._activeTurnAssistantBubbleId = 'keep';
  sb._currentStreamingMessageId = 'keep-stream';

  sb.davisInsertInjectedUserMessage('inj-1', '');

  assert.deepEqual(sb.bubbles.map((b) => b.role), ['user']);
  assert.equal(sb._activeTurnAssistantBubbleId, 'keep');
  assert.equal(sb._currentStreamingMessageId, 'keep-stream');
});

// ✕ 숨김: 즉시 전송한 항목(sent)은 서버 큐에서 뺄 수 없으므로 제거 버튼이 없다.
test('renderQueuedChips: sent 항목은 ✕ 를 숨기고 미전송 항목은 유지한다', () => {
  const area = { innerHTML: '', style: {} };
  const sb = {
    document: { getElementById: (id) => (id === 'queued-msg-area' ? area : null) },
    escapeHtml: String,
  };
  vm.createContext(sb);
  vm.runInContext(extract('renderQueuedChips'), sb);

  sb.renderQueuedChips([
    { id: 1, text: 'sent', delivered: true, sent: true },
    { id: 2, text: 'local', delivered: false, sent: false },
  ]);

  assert.equal((area.innerHTML.match(/queued-msg-chip-remove/g) || []).length, 1);
  assert.match(area.innerHTML, /davisRemoveQueuedMessage\(2\)/);
  assert.doesNotMatch(area.innerHTML, /davisRemoveQueuedMessage\(1\)/);
  assert.match(area.innerHTML, /전달됨\(반영 대기\)/);
});
