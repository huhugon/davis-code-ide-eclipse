// 잡 카드 출력 보기 — outputTail 이 있으면 [출력] 으로 마지막 줄을 펼치고(기본 접힘, 고정폭),
// outputPath 가 있으면 [출력 열기] 를 그린다. 값이 없으면 그리지 않는다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const main = fs.readFileSync(path.join(web, 'js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');
const jobsIife = fs.readFileSync(path.join(web, 'js/axgentic-jobs.iife.js'), 'utf8');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

function load() {
  const sandbox = {console: {error() {}}};
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(jobsIife, sandbox);
  for (const name of ['escapeHtml', 'buildJobTaskCardHtml', 'davisJobOutputToggleClick', 'davisJobOutputOpenClick']) {
    vm.runInContext(extract(main, name), sandbox);
  }
  return sandbox;
}

const NOW = Date.parse('2026-01-01T00:00:12Z');
const OUT = '/home/u/.davis-code/runtime/workspaces/ws/jobs/job-0123456789ab.out';
function job(patch) {
  return Object.assign({
    jobId: 'job-0123456789ab', chatId: 'chat-1', title: 'npm test', command: 'npm test', cwd: '/w',
    state: 'running', exitCode: null, reason: null, startedAt: '2026-01-01T00:00:00Z', endedAt: null,
    timeoutSec: 1800, outputBytes: 4096, outputTruncated: false, outputPath: OUT, outputTail: null,
    changedFiles: null, changedFilesSummary: null,
  }, patch);
}
const btn = id => ({getAttribute: () => id});

test('outputTail 이 있으면 [출력] 토글만 있고 기본은 접혀 있다', () => {
  const html = load().buildJobTaskCardHtml(job({outputTail: 'a\nb\n'}), NOW);
  assert.match(html, /class="loop-panel-action job-output-toggle" aria-expanded="false"/);
  assert.match(html, /onclick="davisJobOutputToggleClick\(this\)"/);
  assert.equal(html.includes('job-output-tail'), false);
});

test('펼치면 마지막 15줄을 이스케이프해 고정폭 블록으로 보인다', () => {
  const tail = Array.from({length: 30}, (_, i) => 'line ' + (i + 1)).join('\n') + '\n<done>\n';
  const html = load().buildJobTaskCardHtml(job({outputTail: tail}), NOW, true);
  const pre = html.match(/<pre class="job-output-tail">([\s\S]*)<\/pre>/);
  assert.ok(pre, html);
  const lines = pre[1].split('\n');
  assert.equal(lines.length, 15);
  assert.equal(lines[0], 'line 17');
  assert.equal(lines[14], '&lt;done&gt;');
});

test('outputTail·outputPath 가 없는 구버전 런타임 잡은 두 버튼을 그리지 않는다', () => {
  const html = load().buildJobTaskCardHtml(job({outputTail: null, outputPath: ''}), NOW, true);
  assert.equal(html.includes('job-output-toggle'), false);
  assert.equal(html.includes('job-output-open'), false);
  assert.equal(html.includes('job-output-tail'), false);
});

test('[출력] 클릭은 잡별 펼침 상태를 뒤집고 다시 그린다', () => {
  const sb = load();
  let renders = 0;
  sb.jobOutputExpanded = {};
  sb.renderLoopPanel = () => { renders++; };
  sb.davisJobOutputToggleClick(btn('job-0123456789ab'));
  assert.equal(sb.jobOutputExpanded['job-0123456789ab'], true);
  sb.davisJobOutputToggleClick(btn('job-0123456789ab'));
  assert.equal(sb.jobOutputExpanded['job-0123456789ab'], false);
  assert.equal(renders, 2);
});

test('[출력 열기] 는 store 의 런타임 경로만 BrowserFunction 에 넘긴다', () => {
  const sb = load();
  const html = sb.buildJobTaskCardHtml(job({}), NOW);
  assert.match(html, /onclick="davisJobOutputOpenClick\(this\)">출력 열기</);
  const calls = [];
  sb.davisJobOpenOutput = p => calls.push(p);
  sb.jobPanelStore = {jobs: [job({})]};
  sb.davisJobOutputOpenClick(btn('job-0123456789ab'));
  sb.davisJobOutputOpenClick(btn('job-unknown'));
  assert.deepEqual(calls, [OUT]);
});
