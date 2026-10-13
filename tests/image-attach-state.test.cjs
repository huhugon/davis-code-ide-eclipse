// 이미지 미지원 모델 학습 — Java 가 내려 준 "지금 LLM 의 이미지 미지원 모델 → 만료 시각"으로
// 선택 모델(오버라이드 또는 설정 모델)의 첨부를 막고, 사유를 툴팁으로 보인다.
//
// 모델 선택은 웹뷰 상태라 판정도 웹뷰가 한다 — 모델을 바꾸면 즉시 다시 계산한다.
// disabled 속성 대신 aria-disabled 를 쓴다 — disabled 버튼은 hover 툴팁이 뜨지 않는 환경이 있다.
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

function fakeButton() {
  const classes = new Set();
  const attrs = {};
  return {
    title: '이미지 첨부',
    attrs,
    classList: {add: c => classes.add(c), remove: c => classes.delete(c), contains: c => classes.has(c)},
    setAttribute: (k, v) => { attrs[k] = v; },
    removeAttribute: k => { delete attrs[k]; },
  };
}

function load(t) {
  t.mock.timers.enable({apis: ['setTimeout', 'Date'], now: 1_000_000});
  const btn = fakeButton();
  const sandbox = {
    document: {getElementById: id => (id === 'image-btn' ? btn : null)},
    setTimeout: (fn, ms) => setTimeout(fn, ms),
    clearTimeout: id => clearTimeout(id),
    Date,
    window: {},
  };
  vm.createContext(sandbox);
  vm.runInContext(`
    var currentSelectedModel = null;
    var llmCurrentModelForSwitcher = 'text-only';
    var llmModelOptions = ['text-only', 'vision'];
    var imageUnsupportedModels = {};
    var _imageAttachBlockedReason = '';
    var _imageAttachExpiryTimer = null;
    var IMAGE_ATTACH_DEFAULT_TITLE = '이미지 첨부';
  `, sandbox);
  for (const name of ['effectiveModelForImage', 'imageUnsupportedReasonFor', 'refreshImageAttachState']) {
    vm.runInContext(extract(name), sandbox);
  }
  const setStart = main.indexOf('window.davisSetImageUnsupportedModels = function');
  vm.runInContext(main.slice(setStart, main.indexOf('\n};', setStart) + 3), sandbox);
  const blocked = () => vm.runInContext('_imageAttachBlockedReason', sandbox);
  const select = model => {
    vm.runInContext('currentSelectedModel = ' + JSON.stringify(model) + '; refreshImageAttachState();', sandbox);
  };
  return {sandbox, btn, blocked, select};
}

test('학습된 모델이 선택돼 있으면 첨부를 막고 사유를 툴팁으로 보인다', t => {
  const {sandbox, btn, blocked} = load(t);
  sandbox.window.davisSetImageUnsupportedModels({'text-only': Date.now() + 60_000});
  assert.match(blocked(), /text-only/);
  assert.equal(btn.classList.contains('image-btn-disabled'), true);
  assert.equal(btn.attrs['aria-disabled'], 'true');
  assert.equal(btn.title, blocked());
});

test('모델 스위처로 다른 모델을 고르면 즉시 풀리고, 되돌리면 다시 막힌다', t => {
  const {sandbox, btn, blocked, select} = load(t);
  sandbox.window.davisSetImageUnsupportedModels({'text-only': Date.now() + 60_000});
  select('vision');
  assert.equal(blocked(), '');
  assert.equal(btn.classList.contains('image-btn-disabled'), false);
  assert.equal(btn.title, '이미지 첨부');
  select(null);
  assert.match(blocked(), /text-only/);
});

test('학습이 비면(라이선스·프로젝트 변경) 첨부가 다시 가능하다', t => {
  const {sandbox, blocked} = load(t);
  sandbox.window.davisSetImageUnsupportedModels({'text-only': Date.now() + 60_000});
  sandbox.window.davisSetImageUnsupportedModels({});
  assert.equal(blocked(), '');
});

test('TTL 이 지나면 다시 첨부가 가능하다', t => {
  const {sandbox, blocked} = load(t);
  sandbox.window.davisSetImageUnsupportedModels({'text-only': Date.now() + 1000});
  assert.notEqual(blocked(), '');
  t.mock.timers.tick(1100);
  assert.equal(blocked(), '');
});

test('클릭·붙여넣기 핸들러가 가드를 보고, 모델 전환 경로가 다시 계산한다', () => {
  assert.match(main, /imageBtn\.onclick = function\(\) \{\n\s+\/\/[^\n]*\n\s+if \(_imageAttachBlockedReason\) return;/);
  assert.match(main, /addEventListener\('paste', function\(e\) \{\n\s+\/\/[^\n]*\n\s+if \(_imageAttachBlockedReason\) return;/);
  const selectModel = extract('selectModel');
  assert.match(selectModel, /refreshImageAttachState\(\);/);
});
