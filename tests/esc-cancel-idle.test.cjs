// 끝난 턴(응답 상태 idle, HIL 카드 대기 없음)에서 입력창 ESC 를 누르면 davisCancelStream 을
// 부르지 않아야 한다 — 그러면 이미 끝난 마지막 답에 중단 표시가 그려진다.
// chatview.js 는 DOM 에 기대 통째로 샌드박스에서 돌지 않으므로 함수를 이름으로 골라
// vm 샌드박스에 싣는다 (tool-kind.test.cjs 의 추출 방식).
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
  path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  // 최상위 함수는 0열의 `}` 로 끝난다.
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

const sandbox = {};
vm.createContext(sandbox);
vm.runInContext(extract(SOURCE, 'shouldEscCancelStream'), sandbox);

test('finished turn: idle without HIL wait does not cancel the stream', () => {
  assert.equal(sandbox.shouldEscCancelStream('idle', false), false);
});
test('requesting cancels the stream', () => {
  assert.equal(sandbox.shouldEscCancelStream('requesting', false), true);
});
test('responding cancels the stream', () => {
  assert.equal(sandbox.shouldEscCancelStream('responding', false), true);
});
test('tool-use cancels the stream', () => {
  assert.equal(sandbox.shouldEscCancelStream('tool-use', false), true);
});
test('idle while a HIL card is waiting still cancels (card cancel/reject)', () => {
  assert.equal(sandbox.shouldEscCancelStream('idle', true), true);
});
test('unknown mode (undefined/null) keeps the current behavior and cancels', () => {
  assert.equal(sandbox.shouldEscCancelStream(undefined, false), true);
  assert.equal(sandbox.shouldEscCancelStream(null, false), true);
});
test('input keydown ESC branch checks shouldEscCancelStream before calling davisCancelStream', () => {
  const branchStart = SOURCE.indexOf("if (e.key === 'Escape' && !isAutocompleteVisible()) {");
  assert.ok(branchStart >= 0, 'input keydown ESC branch');
  const branchEnd = SOURCE.indexOf('// Ctrl+/ = shortcut help', branchStart);
  assert.ok(branchEnd > branchStart, 'boundary of the ESC branch');
  const branch = SOURCE.slice(branchStart, branchEnd);
  const guard = branch.indexOf('shouldEscCancelStream(__davisStreamingMode, window.__davisHilActive)');
  const call = branch.indexOf('davisCancelStream()');
  assert.ok(guard >= 0, 'shouldEscCancelStream check in the ESC branch');
  assert.ok(call > guard, 'davisCancelStream() after the check');
});
