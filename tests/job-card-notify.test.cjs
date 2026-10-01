// 잡 카드 메타 줄의 출력 알림 조건 — 조건이 있으면 "알림: <정규식 앞 40자> (N회)" 를 붙이고,
// 조건이 없거나 필드를 보내지 않는 구버전 런타임이면 붙이지 않는다. 정규식은 HTML 이스케이프된다.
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
  const sandbox = {};
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(jobsIife, sandbox);
  for (const name of ['escapeHtml', 'buildJobTaskCardHtml']) vm.runInContext(extract(main, name), sandbox);
  return sandbox;
}

const NOW = Date.parse('2026-01-01T00:00:12Z');
function job(patch) {
  return Object.assign({
    jobId: 'job-0123456789ab', chatId: 'chat-1', title: 'npm run dev', command: 'npm run dev', cwd: '/w',
    state: 'running', exitCode: null, reason: null, startedAt: '2026-01-01T00:00:00Z', endedAt: null,
    timeoutSec: 1800, outputBytes: 4096, outputTruncated: false, outputPath: '/w/out.log', outputTail: null,
    changedFiles: null, changedFilesSummary: null,
  }, patch);
}

test('알림 조건이 있으면 메타 줄에 조건과 알림 수를 붙이고 정규식은 이스케이프한다', () => {
  const html = load().buildJobTaskCardHtml(job({notifyPattern: '<ready>|Listening', notifyCount: 2}), NOW);
  assert.match(html, /12초 · 4\.0 KB · 알림: &lt;ready&gt;\|Listening \(2회\) ·/);
});

test('긴 정규식은 앞 40자만 보인다', () => {
  const long = 'ERROR|FAIL|' + 'x'.repeat(50);
  const html = load().buildJobTaskCardHtml(job({notifyPattern: long, notifyCount: 0}), NOW);
  assert.ok(html.includes('알림: ' + long.slice(0, 40) + '… (0회)'), html);
});

test('알림 조건이 없거나 필드가 없는 구버전 런타임 잡은 알림을 표시하지 않는다', () => {
  const s = load();
  assert.ok(!s.buildJobTaskCardHtml(job({notifyPattern: null, notifyCount: 0}), NOW).includes('알림'));
  assert.ok(!s.buildJobTaskCardHtml(job({}), NOW).includes('알림'));
});
