// 컨텍스트 사용량 위험 배너 — 채팅당 한 번 띄우고, 5초 뒤 스스로 닫히며, 새 채팅·이력 열기
// (clearChat)에서 다시 띄울 수 있게 되돌린다.
//
// 닫을 때 영역에 남긴 전환 스타일(opacity 0)이 다음 배너까지 이어지면 배너가 떠도 보이지 않는다.
// 표시 플래그만 되돌려서는 부족하고 영역 스타일까지 되돌려야 한다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const main = fs.readFileSync(path.join(web, 'js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

/** 배너 함수가 쓰는 만큼만 흉내 낸 DOM 요소. */
function fakeElement() {
  const el = {
    id: '', className: '', style: {}, attrs: {}, children: [], textContent: '',
    setAttribute(k, v) { this.attrs[k] = v; },
    appendChild(child) { this.children.push(child); },
    querySelector(sel) { return sel === '.danger-message' ? this.message : null; },
  };
  el.message = {textContent: ''};
  Object.defineProperty(el, 'innerHTML', {
    get() { return this._html || ''; },
    set(v) { this._html = v; if (v === '') this.children = []; },
  });
  return el;
}

function load(t) {
  t.mock.timers.enable({apis: ['setTimeout']});
  const area = fakeElement();
  const sandbox = {
    document: {
      getElementById: id => (id === 'context-danger-banner-area' ? area : null),
      createElement: () => fakeElement(),
    },
    requestAnimationFrame: fn => fn(),
    setTimeout: (fn, ms) => setTimeout(fn, ms),
    clearTimeout: id => clearTimeout(id),
  };
  vm.createContext(sandbox);
  const vars = main.match(/^var (?:_contextDangerBanner\w+|CONTEXT_DANGER_NOTICE_\w+) = .*$/gm);
  assert.equal(vars.length, 5, '배너 상태 변수 선언');
  vm.runInContext(vars.join('\n'), sandbox);
  for (const name of ['_clearContextDangerBannerTimers', 'showContextDangerBanner',
      'dismissContextDangerBanner', 'resetContextDangerBanner']) {
    vm.runInContext(extract(main, name), sandbox);
  }
  return {sandbox, area, shown: () => area.children.length === 1};
}

test('문구는 세 IDE 공통 문구이고 닫기 버튼이 있다', t => {
  const {sandbox, area} = load(t);
  sandbox.showContextDangerBanner();
  const banner = area.children[0];
  assert.equal(banner.message.textContent, '컨텍스트 사용량이 위험 수준입니다. 대화를 정리하거나 새 채팅을 시작해주세요.');
  assert.match(banner.innerHTML, /danger-dismiss-btn/);
});

test('5초 뒤 스스로 닫힌다', t => {
  const {sandbox, shown} = load(t);
  sandbox.showContextDangerBanner();
  t.mock.timers.tick(4999);
  assert.equal(shown(), true);
  t.mock.timers.tick(1);   // 닫힘 전환 시작
  t.mock.timers.tick(200); // 전환 뒤 DOM 정리
  assert.equal(shown(), false);
});

test('닫힌 뒤 같은 채팅에서는 다시 띄우지 않는다', t => {
  const {sandbox, shown} = load(t);
  sandbox.showContextDangerBanner();
  sandbox.dismissContextDangerBanner();
  t.mock.timers.tick(200);
  sandbox.showContextDangerBanner();
  assert.equal(shown(), false);
});

test('새 채팅에서는 다시 띄우고, 앞서 닫을 때 남긴 영역 스타일이 이어지지 않는다', t => {
  const {sandbox, area, shown} = load(t);
  sandbox.showContextDangerBanner();
  sandbox.dismissContextDangerBanner();
  assert.equal(area.style.opacity, '0');

  sandbox.resetContextDangerBanner();
  sandbox.showContextDangerBanner();
  assert.equal(shown(), true);
  assert.equal(area.style.opacity, '');
  assert.equal(area.style.transform, '');

  // 앞선 닫기의 정리 타이머가 새 배너를 지우지 않는다
  t.mock.timers.tick(200);
  assert.equal(shown(), true);
});

test('clearChat 이 배너를 되돌린다 — 새 채팅·이력 열기가 모두 이 경로다', () => {
  assert.match(extract(main, 'clearChat'), /resetContextDangerBanner\(\)/);
});

test('배너 구조 규칙은 테마 공유 파일에 있다 — 라이트 테마는 chatview.css 를 싣지 않는다', () => {
  const base = fs.readFileSync(path.join(web, 'css/chatview.base.css'), 'utf8');
  const block = /\.context-danger-banner-content\s*\{([^}]*)\}/.exec(base);
  assert.ok(block, 'chatview.base.css 에 .context-danger-banner-content 규칙 없음');
  assert.match(block[1], /display:\s*flex/);
});
