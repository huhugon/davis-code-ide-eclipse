// 응답 중 입력창 안내와 대기열 칩 안내는 실제 동작과 같은 말을 쓴다 — Enter 로 보내야 하고,
// 런타임이 턴 도중 입력을 받으면 진행 중인 응답에 반영되며, 아니면 응답이 끝난 뒤 보낸다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync(require('node:path').join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8')
  .replace(/\r\n/g, '\n');
function extract(name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  const rest = source.slice(start);
  const next = rest.search(/\n\}\n/);
  return rest.slice(0, next + 2);
}

function makeInput(placeholder) {
  const attrs = {placeholder};
  return {
    getAttribute: (k) => (k in attrs ? attrs[k] : null),
    setAttribute: (k, v) => { attrs[k] = String(v); },
  };
}

function loadSetProcessing(input) {
  const sb = {document: {getElementById: (id) => (id === 'chat-input' ? input : null)}};
  vm.createContext(sb);
  vm.runInContext('var __davisProcessing = false;\n' + extract('davisSetProcessing'), sb);
  return sb;
}

test('davisSetProcessing: 턴 도중 입력을 받으면 진행 중인 응답에 반영된다고 안내한다', () => {
  const input = makeInput('메시지를 입력하세요');
  loadSetProcessing(input).davisSetProcessing(true, true);
  assert.equal(input.getAttribute('placeholder'), 'Enter 로 보내면 진행 중인 응답에 반영됩니다 · ESC: 중단');
});

test('davisSetProcessing: 턴 도중 입력을 받지 않으면 응답이 끝난 뒤 보낸다고 안내한다', () => {
  const input = makeInput('메시지를 입력하세요');
  loadSetProcessing(input).davisSetProcessing(true, false);
  assert.equal(input.getAttribute('placeholder'), 'Enter 로 보내면 응답이 끝난 뒤 보냅니다 · ESC: 중단');
});

test('davisSetProcessing: 처리가 끝나면 원래 안내로 돌아간다', () => {
  const input = makeInput('메시지를 입력하세요');
  const sb = loadSetProcessing(input);
  sb.davisSetProcessing(true, true);
  sb.davisSetProcessing(false);
  assert.equal(input.getAttribute('placeholder'), '메시지를 입력하세요');
});

function renderChips(items) {
  const area = {innerHTML: '', style: {}};
  const sb = {
    document: {getElementById: (id) => (id === 'queued-msg-area' ? area : null)},
    escapeHtml: String,
  };
  vm.createContext(sb);
  vm.runInContext(extract('renderQueuedChips'), sb);
  sb.renderQueuedChips(items);
  return area.innerHTML;
}

test('renderQueuedChips: 턴 종료를 기다리는 항목이 있으면 응답 완료 후 자동 전송이라고 안내한다', () => {
  const html = renderChips([
    {id: 1, text: 'sent', delivered: true, sent: true},
    {id: 2, text: '/compact', delivered: false, sent: false},
  ]);
  assert.match(html, /<div class="queued-msg-hint">응답 완료 후 자동 전송<\/div>/);
});

test('renderQueuedChips: 모두 진행 중인 턴에 보냈으면 진행 중인 응답에 반영된다고 안내한다', () => {
  const html = renderChips([{id: 1, text: 'sent', delivered: false, sent: true}]);
  assert.match(html, /<div class="queued-msg-hint">진행 중인 응답에 반영<\/div>/);
  assert.doesNotMatch(html, /응답 완료 후 자동 전송/);
});
