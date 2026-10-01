// DC-2502: 정상 종료(취소 아님)에서도 서브에이전트 하위 작업의 종료 신호 누락으로 "진행 중" 카드가
// 영구히 남을 수 있어, ChatContentView.java 의 정상 종료 분기에 cancelRunningTools 호출을 추가했다.
// 여기서는 그 JS 쪽 핵심 로직 — cancelRunningTools 가 agent-task-running 카드를 실제로
// agent-task-cancelled 로 바꾸고, isAgentTaskInProgress 가 그 뒤 false 를 돌려주는지 — 를 검증한다.
//
// chatview.js 전체는 DOM 전체에 기대 vm 샌드박스에서 실행되지 않으므로(injected-split.test.cjs 와
// 같은 이유), 필요한 함수만 꺼내 싣고 최소한의 손수 DOM 모형으로 돌린다. 모형은 범용 셀렉터 엔진이
// 아니라 cancelRunningTools 가 실제로 쓰는 세 셀렉터 문자열만 정확히 매칭한다 — 이 함수의 동작을
// 검증하는 데 그 이상은 필요 없다.

const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');

function extract(name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name + ' not found in chatview.js');
  const rest = source.slice(start);
  // chatview.js 는 이 머신(Windows, core.autocrlf)에서 CRLF 로 체크아웃된다 — LF 전용 패턴은
  // 안 맞는다(이 리포의 다른 기존 .test.cjs 도 같은 문제가 있음, 이 테스트 파일 범위 밖).
  const match = rest.match(/\r?\n\}\r?\n/);
  assert.ok(match, name + ' 의 닫는 괄호를 못 찾음');
  return rest.slice(0, match.index + match[0].length - 1);
}

/**
 * className 문자열과 classList 가 같은 상태의 두 얼굴이 되도록 만든다 — 실제 DOM 은 둘이
 * 연동되는데(classList 는 class 속성의 라이브 뷰), cancelRunningTools 가 statusEl 에는
 * `el.className = '...'` 문자열 대입을 쓰고 container 에는 `classList.add/remove` 를 쓴다.
 * 독립된 Set 으로 모형화하면 className 대입이 classList 에 반영되지 않아 거짓 실패가 난다.
 */
function makeClassedElement(initialClasses, extra) {
  const el = Object.assign({}, extra);
  el.className = initialClasses.join(' ');
  el.classList = {
    contains: (c) => el.className.split(/\s+/).filter(Boolean).includes(c),
    add: (c) => {
      if (!el.classList.contains(c)) el.className = (el.className + ' ' + c).trim();
    },
    remove: (c) => {
      el.className = el.className.split(/\s+/).filter((x) => x && x !== c).join(' ');
    },
  };
  return el;
}

/** agent-task-running 카드 하나(상태 span 포함)를 담은 최소 messageElement 모형. */
function makeRunningAgentTaskMessage() {
  const statusEl = makeClassedElement(['task-status', 'running'], {
    textContent: '',
    closest: (sel) => (sel === '.agent-task-container' ? container : null),
  });
  const container = makeClassedElement(['agent-task-container', 'agent-task-running'], {
    querySelector: (sel) => (sel === '.task-status' ? statusEl : sel === '.task-message-start' ? null : null),
  });
  const messageElement = {
    id: 'r1_ai',
    querySelectorAll: (sel) => {
      if (sel === '.taz-item.taz-running') return [];
      if (sel === '.task-status.running') return [statusEl];
      if (sel === '.agent-task-container .timeline-entry.timeline-tool.is-running') return [];
      throw new Error('unexpected selector in test mock: ' + sel);
    },
  };
  return { messageElement, container, statusEl };
}

function makeSandbox() {
  const calls = [];
  const sb = {
    calls,
    document: { getElementById: (id) => (id === 'message-r1_ai' ? fixture.messageElement : null) },
    resolveBubbleMessageId: (id) => id,
    moveCurrentToolToExpanded: () => calls.push('moveCurrentToolToExpanded'),
    setToolMarkerStatus: (_el, status) => calls.push('setToolMarkerStatus:' + status),
    getAgentTaskTimeline: () => calls.push('getAgentTaskTimeline') || [],
    finalizeAgentTaskTextStream: () => calls.push('finalizeAgentTaskTextStream'),
    setAgentTaskExpanded: (_el, expanded) => calls.push('setAgentTaskExpanded:' + expanded),
    renderLoopPanel: () => calls.push('renderLoopPanel'),
  };
  vm.createContext(sb);
  vm.runInContext(extract('isAgentTaskInProgress'), sb);
  vm.runInContext(extract('cancelRunningTools'), sb);
  return sb;
}

let fixture;

test('DC-2502: cancelRunningTools 는 agent-task-running 카드를 agent-task-cancelled 로 바꾼다', () => {
  fixture = makeRunningAgentTaskMessage();
  const sb = makeSandbox();

  assert.equal(sb.isAgentTaskInProgress(fixture.container), true, '사전 조건: 처음엔 진행 중');

  sb.cancelRunningTools('r1_ai');

  assert.equal(fixture.container.classList.contains('agent-task-running'), false);
  assert.equal(fixture.container.classList.contains('agent-task-cancelled'), true);
  assert.equal(fixture.statusEl.textContent, '취소됨');
  assert.equal(fixture.statusEl.classList.contains('running'), false);
  assert.equal(fixture.statusEl.classList.contains('cancelled'), true);
});

test('DC-2502: cancelRunningTools 적용 후 isAgentTaskInProgress 는 false — 패널 카운트에서 빠진다', () => {
  fixture = makeRunningAgentTaskMessage();
  const sb = makeSandbox();

  sb.cancelRunningTools('r1_ai');

  assert.equal(sb.isAgentTaskInProgress(fixture.container), false);
  assert.ok(sb.calls.includes('renderLoopPanel'), 'cancelRunningTools 는 끝에 패널을 다시 그려야 한다');
});

test('DC-2502: 진행 중인 카드가 없으면 cancelRunningTools 는 아무 것도 건드리지 않는다(정상 종료 경로의 흔한 경우)', () => {
  const messageElement = {
    id: 'r1_ai',
    querySelectorAll: (sel) => {
      if (sel === '.taz-item.taz-running') return [];
      if (sel === '.task-status.running') return [];
      if (sel === '.agent-task-container .timeline-entry.timeline-tool.is-running') return [];
      throw new Error('unexpected selector in test mock: ' + sel);
    },
  };
  fixture = { messageElement };
  const sb = makeSandbox();

  assert.doesNotThrow(() => sb.cancelRunningTools('r1_ai'));
  assert.ok(sb.calls.includes('renderLoopPanel'));
});
