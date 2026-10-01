// 입력창 위 잡 패널의 「서브에이전트 N개 실행 중」 줄과 서브에이전트 카드 상태 문구.
//
// N 은 현재 채팅 화면에서 종료 신호도 취소 표시도 없는 서브에이전트 카드 수다. 잡·루프가 없어도
// N>0 이면 패널이 보이고, 모두 끝나면 줄이 사라진다(잡도 없으면 패널도 사라진다).
// 줄 순서는 현재 대화 잡·루프 카드 → 서브에이전트 줄 → 다른 대화 줄이다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const main = fs.readFileSync(path.join(web, 'js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');
const render = fs.readFileSync(path.join(web, 'js/chatview.render.js'), 'utf8').replace(/\r\n/g, '\n');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

/** 서브에이전트 카드 — isAgentTaskInProgress 가 보는 클래스만 흉내 낸다. */
function card(classes, statusClasses) {
  const has = (set) => ({contains: (c) => set.includes(c)});
  const status = {classList: has(statusClasses || [])};
  return {classList: has(classes), querySelector: (sel) => (sel === '.task-status' ? status : null)};
}

function load(cards) {
  const panel = {innerHTML: '', style: {display: 'none'}};
  const sandbox = {
    console,
    window: {setInterval: () => 1, clearInterval: () => {}},
    document: {
      getElementById: (id) => (id === 'loop-panel' ? panel : null),
      querySelectorAll: (sel) => (sel === '#content .agent-task-container' ? cards : []),
    },
  };
  vm.createContext(sandbox);
  vm.runInContext(
    "var loopPanelState = { chatId: 'c1', loops: [] };" +
      'var loopPanelTimer = null;' +
      'var jobPanelStore = { jobs: [] };' +
      'var LOOP_ENDED_STATES = { completed: true, cancelled: true, stopped: true };' +
      "var LOOP_STATE_LABEL = { running: '실행 중', waiting: '대기 중' };",
    sandbox);
  for (const name of ['escapeHtml', 'isLoopActive', 'loopToBackgroundTask', 'formatLoopRemaining',
    'buildLoopTaskCardHtml', 'isAgentTaskInProgress', 'countRunningSubAgents', 'renderLoopPanel']) {
    vm.runInContext(extract(main, name), sandbox);
  }
  return {sandbox, panel};
}

const RUNNING = ['agent-task-container', 'agent-task-running'];

test('실행 중 서브에이전트만 센다 — 완료·실패·취소 카드는 빼고 잡이 없어도 패널을 보인다', () => {
  const {sandbox, panel} = load([
    card(RUNNING),
    card(RUNNING),
    card(['agent-task-container', 'agent-task-done']),
    card(['agent-task-container', 'agent-task-error']),
    card(['agent-task-container', 'agent-task-cancelled']),
    card(RUNNING, ['task-status', 'cancelled']),
  ]);
  sandbox.renderLoopPanel();
  assert.equal(panel.style.display, 'flex');
  assert.match(panel.innerHTML, /서브에이전트 2개 실행 중/);
});

test('실행 중 서브에이전트가 없고 잡도 없으면 패널을 숨긴다', () => {
  const {sandbox, panel} = load([card(['agent-task-container', 'agent-task-done'])]);
  sandbox.renderLoopPanel();
  assert.equal(panel.style.display, 'none');
  assert.doesNotMatch(panel.innerHTML, /서브에이전트/);
});

test('잡은 있고 서브에이전트가 끝나면 줄만 사라진다', () => {
  const {sandbox, panel} = load([]);
  vm.runInContext("loopPanelState.loops = [{loopId: 'l2', chatId: 'c2', state: 'running'}];", sandbox);
  sandbox.renderLoopPanel();
  assert.equal(panel.style.display, 'flex');
  assert.doesNotMatch(panel.innerHTML, /서브에이전트/);
  assert.match(panel.innerHTML, /다른 대화에서 작업 1개 실행 중/);
});

test('순서는 현재 대화 카드 → 서브에이전트 줄 → 다른 대화 줄이고 줄 모양은 다른 대화 줄과 같다', () => {
  const {sandbox, panel} = load([card(RUNNING)]);
  vm.runInContext(
    "loopPanelState.loops = [{loopId: 'l1', chatId: 'c1', state: 'running', prompt: 'p'}," +
      " {loopId: 'l2', chatId: 'c2', state: 'running'}];",
    sandbox);
  sandbox.renderLoopPanel();
  const html = panel.innerHTML;
  const cardAt = html.indexOf('loop-panel-card');
  const subAt = html.indexOf('서브에이전트 1개 실행 중');
  const othersAt = html.indexOf('다른 대화에서 작업 1개 실행 중');
  assert.ok(cardAt >= 0 && cardAt < subAt && subAt < othersAt, html);
  assert.match(html, /<div class="loop-panel-others">서브에이전트 1개 실행 중<\/div>/);
});

test('카드 상태가 바뀌는 지점마다 패널을 다시 그린다', () => {
  // 카드 생성(시작 신호·시작 전 청크), 종료 신호, 취소 정리(사용자 취소·턴 종료·연결 끊김), 대화 비우기
  assert.match(extract(render, 'ensureAgentTaskContainer'), /renderLoopPanel\(\)/);
  assert.match(extract(render, 'updateInlineAgentTask'), /renderLoopPanel\(\)/);
  assert.match(extract(main, 'cancelRunningTools'), /renderLoopPanel\(\)/);
  assert.match(extract(main, 'clearChat'), /renderLoopPanel\(\)/);
});

test('카드 상태 문구 — 실행 중은 「진행 중」, 취소는 「취소됨」', () => {
  assert.match(extract(render, 'ensureAgentTaskContainer'), /<span class="task-status running">진행 중<\/span>/);
  assert.match(extract(main, 'cancelRunningTools'), /statusEl\.textContent = '취소됨'/);
});
