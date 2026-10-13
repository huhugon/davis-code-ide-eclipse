// DC-2388: 대기열 자동 전송은 항목 id 를 전송에 그대로 넘겨, Java 가 그 항목의 이미지만 싣게 한다.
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

function makeSandbox({renameConsumes = false} = {}) {
  const calls = [];
  const sb = {
    calls,
    currentSelectedModel: 'm1',
    getCurrentMode: () => ({id: 'agent'}),
    handleRenameSlashCommand: () => renameConsumes,
    tryHandleModelSlashSubmit: () => false,
    davisHtmlSendMessage: (...args) => calls.push(['send', ...args]),
    davisFlushQueuedNext: () => calls.push(['next']),
  };
  vm.createContext(sb);
  vm.runInContext(extract('davisDispatchQueuedWire'), sb);
  return sb;
}

test('자동 전송은 항목 id 를 전송 인자로 넘긴다', () => {
  const sb = makeSandbox();
  sb.davisDispatchQueuedWire('hello', 7);
  assert.deepEqual(sb.calls, [['send', 'hello', 'agent', 'm1', 7]]);
});

test('로컬에서 처리한 슬래시 명령은 전송하지 않고 다음 항목으로 넘어간다', () => {
  const sb = makeSandbox({renameConsumes: true});
  sb.davisDispatchQueuedWire('/rename x', 3);
  assert.deepEqual(sb.calls, [['next']]);
});
