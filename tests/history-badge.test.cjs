// 대화 목록 배지 — 출처·턴 수·상태를 " · " 로 잇는 규칙.
//
// 예약 작업이 스스로 연 대화는 목록에서 구분돼야 한다. 반대로 사용자가 연 대화(출처 없음)와
// 런타임이 나중에 보낼 수도 있는 모르는 출처에는 아무 표식도 붙으면 안 된다 — 목록에 정체
// 모를 문자열이 뜨거나 "null · 3턴" 같은 것이 나오면 안 된다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const main = fs.readFileSync(
  path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

const sandbox = {};
vm.createContext(sandbox);
// escapeHtml 은 배지 본문을 감싸는 데 쓰인다 — 원본을 그대로 실어 표식이 이스케이프되는지도 본다.
for (const name of ['escapeHtml', 'statusLabel', 'statusClass', 'originLabel', 'renderHistoryBadge']) {
  vm.runInContext(extract(main, name), sandbox);
}

/** 배지 HTML 에서 사람이 읽는 본문만 꺼낸다. */
function text(html) {
  const m = /<div class="history-badge[^"]*">([\s\S]*)<\/div>/.exec(html);
  return m ? m[1] : html;
}

test('예약 대화는 출처가 맨 앞에 붙는다', () => {
  assert.equal(text(sandbox.renderHistoryBadge(1, 'completed', 'schedule')), '예약 작업 · 1턴 · 완료');
});

test('사용자가 연 대화에는 표식이 없다', () => {
  assert.equal(text(sandbox.renderHistoryBadge(1, 'completed', undefined)), '1턴 · 완료');
  assert.equal(text(sandbox.renderHistoryBadge(1, 'completed', null)), '1턴 · 완료');
  assert.equal(text(sandbox.renderHistoryBadge(1, 'completed', '')), '1턴 · 완료');
});

test('모르는 출처는 표식을 붙이지 않는다 — 런타임이 새 값을 보내도 목록이 깨지면 안 된다', () => {
  assert.equal(text(sandbox.renderHistoryBadge(1, 'completed', 'webhook')), '1턴 · 완료');
});

test('출처만 있어도 배지가 나온다', () => {
  assert.equal(text(sandbox.renderHistoryBadge(null, null, 'schedule')), '예약 작업');
});

test('보여 줄 것이 하나도 없으면 배지를 그리지 않는다', () => {
  assert.equal(sandbox.renderHistoryBadge(null, null, null), '');
  assert.equal(sandbox.renderHistoryBadge(undefined, 'unknown-status', undefined), '');
});

test('0턴도 생략하지 않는다 — 실행 전 예약 대화가 그렇다', () => {
  assert.equal(text(sandbox.renderHistoryBadge(0, null, 'schedule')), '예약 작업 · 0턴');
});
