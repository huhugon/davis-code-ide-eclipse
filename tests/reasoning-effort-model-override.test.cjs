// 생각 강도 버튼 — 대화에서 모델을 따로 고르면 Java 가 push 한 hidden 판정으로 숨기고,
// 해제하면 다시 보인다. 모델 선택(selectModel)은 그 사실을 Java 에 알린다.
// 판정은 Java 에 있고 웹뷰는 push 된 값만 렌더한다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const main = fs.readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8')
  .replace(/\r\n/g, '\n');

function extract(name) {
  const start = main.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return main.slice(start, main.indexOf('\n}', start) + 2);
}

function fakeElement(display) {
  const classes = new Set();
  return {
    style: {display},
    title: '',
    textContent: '',
    classList: {add: c => classes.add(c), remove: c => classes.delete(c), contains: c => classes.has(c)},
  };
}

function load() {
  const btn = fakeElement('none');
  const label = fakeElement('');
  const popup = fakeElement('');
  const notified = [];
  const sandbox = {
    document: {
      getElementById: id => ({
        'reasoning-effort-btn': btn,
        'reasoning-effort-label': label,
        'reasoningEffortPopup': popup,
      })[id] || null,
    },
    window: {},
    JSON,
    davisSelectModelOverride: model => notified.push(model),
  };
  vm.createContext(sandbox);
  vm.runInContext(`
    var reasoningEffortOptions = [];
    var reasoningEffortSelected = null;
    var reasoningEffortHidden = false;
    var currentSelectedModel = null;
    function renderReasoningEffortPopup() {}
    function updateModelSelectorButtonLabel() {}
    function renderModelSelectorPopup() {}
    function refreshImageAttachState() {}
  `, sandbox);
  vm.runInContext(extract('updateReasoningEffortButton'), sandbox);
  vm.runInContext(extract('selectModel'), sandbox);
  const setStart = main.indexOf('window.davisOnReasoningEffortState = function');
  vm.runInContext(main.slice(setStart, main.indexOf('\n};', setStart) + 3), sandbox);
  const push = state => sandbox.window.davisOnReasoningEffortState(JSON.stringify(state));
  return {sandbox, btn, popup, notified, push};
}

const EFFORTS = ['low', 'medium', 'xhigh'];

test('오버라이드가 없으면 기존과 같다 — 목록이 있으면 보이고 없으면 숨긴다', () => {
  const {btn, push} = load();
  push({efforts: EFFORTS, default: 'xhigh', selected: null, hidden: false});
  assert.equal(btn.style.display, '');
  push({efforts: [], default: null, selected: null, hidden: false});
  assert.equal(btn.style.display, 'none');
});

test('hidden 이 오면 목록이 있어도 버튼을 숨기고 열려 있던 팝업도 닫는다', () => {
  const {btn, popup, push} = load();
  push({efforts: EFFORTS, default: 'xhigh', selected: 'low', hidden: false});
  popup.style.display = '';
  push({efforts: EFFORTS, default: 'xhigh', selected: 'low', hidden: true});
  assert.equal(btn.style.display, 'none');
  assert.equal(popup.style.display, 'none');
});

test('해제하면 다시 보이고 앞서 고른 값이 표시된다', () => {
  const {btn, push} = load();
  push({efforts: EFFORTS, default: 'xhigh', selected: 'low', hidden: true});
  push({efforts: EFFORTS, default: 'xhigh', selected: 'low', hidden: false});
  assert.equal(btn.style.display, '');
  assert.equal(btn.classList.contains('reasoning-effort-active'), true);
});

test('hidden 필드가 없는 push 는 숨기지 않는다', () => {
  const {btn, push} = load();
  push({efforts: EFFORTS, default: 'xhigh', selected: null});
  assert.equal(btn.style.display, '');
});

test('모델을 고르면 Java 에 알리고, 해제하면 null 로 알린다', () => {
  const {sandbox, notified} = load();
  sandbox.selectModel('other-model');
  sandbox.selectModel(null);
  assert.deepEqual(notified, ['other-model', null]);
});
