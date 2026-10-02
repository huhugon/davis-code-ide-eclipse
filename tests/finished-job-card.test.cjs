// 최근 끝난 잡 카드 (DC-2520) — 종결한 잡을 60초 동안 접힌 카드로 남기고(종결 결과·요구
// 시간·출력 크기), 배지·제목 클릭으로 outputTail 접힘/펼침, [닫기] 로 TTL 전에 꺼낸다.
// 판정(TTL 60초·최신 3개)은 공통 모듈 recentFinishedTasks 가 한다 — 여기서는 패널 합성
// (활성 카드 아래 배치·패널 가시성·클릭 처리)만 시험한다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const main = fs.readFileSync(path.join(web, 'js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');
const jobsIife = fs.readFileSync(path.join(web, 'js/axgentic-jobs.iife.js'), 'utf8');

function extract(name) {
  const start = main.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name + ' 함수가 있어야 한다');
  const rest = main.slice(start);
  const next = rest.search(/\nfunction |\n\/\*\*|\n\/\/ =====/);
  return next < 0 ? rest : rest.slice(0, next);
}

// renderLoopPanel 이 innerHTML 로 그린 카드의 data 속성을 가짜 DOM 요소로 둔다 —
// innerHTML 교체 시점에 요소를 다시 만들고, 그 후의 querySelectorAll 은 같은 객체를
// 돌려줘야 리스너(클릭)가 살아남는다 (실 DOM 과 같은 생애 주기 흉내).
// eclipse 는 1초 리렌더가 addEventListener 바인딩을 유실하므로 inline onclick 패턴을
// 쓴다 — 그래서 이벤트는 innerHTML 속 `onclick="davisJobFinished*(jobId)"` 에서
// jobId 를 뽑아 샌드박스 함수를 직접 부르는 것으로 흉내 낸다.
function makeArea() {
  function snapshot(html) {
    return {
      toggles: [...html.matchAll(/onclick="davisJobFinishedToggle\('([^']*)'\)"/g)].map((m) => m[1]),
      dismiss: [...html.matchAll(/onclick="davisJobFinishedDismiss\('([^']*)'\)"/g)].map((m) => m[1]),
    };
  }
  const area = {
    _html: '',
    _els: snapshot(''),
    style: {display: 'none'},
    get innerHTML() {
      return this._html;
    },
    set innerHTML(v) {
      this._html = v;
      this._els = snapshot(v);
    },
    toggle(jobId) {
      this._toggle(jobId);
    },
    dismiss(jobId) {
      this._dismiss(jobId);
    },
  };
  return area;
}

function mount(jobs, {chatId = 'chat-1'} = {}) {
  const area = makeArea();
  const sandbox = {
    setInterval: () => 1,
    clearInterval: () => {},
    document: {
      getElementById: (id) => (id === 'loop-panel' ? area : null),
      querySelectorAll: () => [],
    },
    loopPanelState: {chatId, loops: []},
    loopPanelTimer: null,
    jobPanelStore: {jobs},
    jobOutputExpanded: {},
    jobPanelFinishedExpanded: {},
    jobPanelDismissedJobs: {},
    loopToBackgroundTask: (loop) => ({type: 'loop', id: loop.loopId, chatId: loop.chatId, active: true, loop}),
    buildLoopTaskCardHtml: () => '<div class="loop-panel-card">loop</div>',
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(jobsIife, sandbox);
  for (const name of ['escapeHtml', 'isAgentTaskInProgress', 'countRunningSubAgents',
    'buildJobTaskCardHtml', 'buildFinishedJobCardHtml', 'davisJobFinishedToggle',
    'davisJobFinishedDismiss', 'renderLoopPanel']) {
    vm.runInContext(extract(name), sandbox);
  }
  // inline onclick → 샌드박스 핸들러 호출로 흉내 (innerHTML 교체 후 최신 핸들러가 쓴다)
  area._toggle = (jobId) => sandbox.davisJobFinishedToggle(jobId);
  area._dismiss = (jobId) => sandbox.davisJobFinishedDismiss(jobId);
  sandbox.renderLoopPanel();
  return area;
}

function iso(offsetMs) {
  return new Date(Date.now() + offsetMs).toISOString();
}

/** 10초 전 종료된 실패 잡 — TTL(60초) 안쪽에 있다 */
function failedJob(patch) {
  return Object.assign({
    jobId: 'job-abc', chatId: 'chat-1', title: 'npm run dev', command: 'npm run dev', cwd: '/w',
    state: 'failed', exitCode: 1, reason: null,
    startedAt: iso(-12000), endedAt: iso(-2000),
    timeoutSec: 1800, outputBytes: 4096, outputTruncated: false, outputPath: '/w/out.log',
    outputTail: 'boom\nsecond line', changedFiles: null, changedFilesSummary: null,
  }, patch);
}

function runningJob(patch) {
  return Object.assign({
    jobId: 'job-run', chatId: 'chat-1', title: 'npm run dev', command: 'npm run dev', cwd: '/w',
    state: 'running', exitCode: null, reason: null,
    startedAt: iso(-5000), endedAt: null,
    timeoutSec: 1800, outputBytes: 1024, outputTruncated: false, outputPath: '/w/out.log',
    outputTail: null, changedFiles: null, changedFilesSummary: null,
  }, patch);
}

test('종결한 잡은 활성 카드 아래에 접힌 카드로 보인다 — 종결 결과·요구 시간·출력 크기를 싣는다', () => {
  const area = mount([runningJob(), failedJob()]);
  assert.equal(area.style.display, 'flex');
  const activeIdx = area.innerHTML.indexOf('loop-panel-card-job');
  const finishedIdx = area.innerHTML.indexOf('loop-panel-card-finished');
  assert.ok(activeIdx >= 0 && finishedIdx > activeIdx, area.innerHTML);
  // 10초 소요(12초 전 시작 → 2초 전 종료) · 4.0 KB · 실패 결과
  assert.ok(area.innerHTML.includes('10초 · 4.0 KB · 종료 코드 1 ·'), area.innerHTML);
  assert.ok(area.innerHTML.includes('실패'), area.innerHTML);
  // 접힌 상태라 outputTail 은 없다
  assert.ok(!area.innerHTML.includes('loop-panel-jobtail'));
  // eclipse 는 1초 리렌더로 리스너가 유실돼서 [닫기] 도 inline onclick 패턴
  assert.ok(area.innerHTML.includes("onclick=\"davisJobFinishedDismiss('job-abc')\""), area.innerHTML);
});

test('60초가 지난 종결 잡은 카드가 되지 않고, 그런 잡만 있으면 패널이 숨겨진다', () => {
  const shown = mount([failedJob({endedAt: iso(-59000)})]);
  assert.ok(shown.innerHTML.includes('loop-panel-card-finished'), shown.innerHTML);
  const hidden = mount([failedJob({endedAt: iso(-61000)})]);
  assert.equal(hidden.style.display, 'none');
  assert.equal(hidden.innerHTML, '');
});

test('다른 대화의 잡은 현재 대화의 최근 끝난 카드에 섞이지 않는다', () => {
  const area = mount([failedJob({jobId: 'other', chatId: 'chat-2'})]);
  assert.equal(area.style.display, 'none');
  assert.equal(area.innerHTML, '');
});

test('표시는 최근 3개로 제한한다', () => {
  const area = mount([
    failedJob({jobId: 'j1', endedAt: iso(-1000)}),
    failedJob({jobId: 'j2', endedAt: iso(-2000)}),
    failedJob({jobId: 'j3', endedAt: iso(-3000)}),
    failedJob({jobId: 'j4', endedAt: iso(-4000)}),
  ]);
  assert.match(area.innerHTML, /davisJobFinishedToggle\('j1'\)/);
  assert.match(area.innerHTML, /davisJobFinishedToggle\('j3'\)/);
  assert.ok(!area.innerHTML.includes("'j4'"), area.innerHTML);
});

test('배지·제목 클릭으로 outputTail 이 펼쳐지고, 다시 클릭하면 접힌다', () => {
  const area = mount([failedJob({outputTail: 'boom\n<b>'})]);
  assert.equal(area._els.toggles.length, 2);
  area.toggle('job-abc');
  assert.ok(area.innerHTML.includes('<pre class="loop-panel-jobtail">boom\n&lt;b&gt;</pre>'), area.innerHTML);
  area.toggle('job-abc');
  assert.ok(!area.innerHTML.includes('loop-panel-jobtail'));
});

test('[닫기] 는 TTL 만료 전에 카드를 즉시 없앤다 — store 의 sticky 종결은 그대로 둔 채 id 로 거른다', () => {
  const area = mount([failedJob()]);
  assert.ok(area.innerHTML.includes('loop-panel-card-finished'));
  area.dismiss('job-abc');
  assert.equal(area.style.display, 'none');
  assert.equal(area.innerHTML, '');
});
