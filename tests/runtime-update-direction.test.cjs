// 런타임 버전 안내는 방향 없는 문구로 쓴다.
//
// 서버가 정한 목표 버전은 현재보다 높을 수도 낮을 수도 있다(관리자 되돌리기 등). 그래서 웹뷰의 배너·버전 정보 팝업은
// "새 버전·최신 버전·업데이트 가능" 대신 "현재 A → B 로 변경" 으로 쓴다. 시작 시 배너는 방향과 관계없이 지금처럼 띄운다.
// 응답의 change_kind 는 읽지 않으므로 키가 있든 없든 같은 문구·같은 배너다.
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

function load(names, globals) {
  const elements = {};
  const sandbox = Object.assign({
    SVG: {info: '', warn: ''},
    formatDateStr: String,
    addVersionNotificationBadge: () => {},
    document: {getElementById: (id) => (elements[id] = elements[id] || {innerHTML: '', style: {}})},
  }, globals);
  vm.createContext(sandbox);
  for (const name of names) {
    vm.runInContext(extract(main, name), sandbox);
  }
  return {sandbox, elements};
}

const SECTION = ['escapeHtml', 'formatRuntimeVersionChange', 'renderUpdateSection'];
const BANNER = ['formatRuntimeVersionChange', 'showUpdateBanner'];
const BANNED = /업데이트|최신|새 버전|↑/;

// 같은 목표를 change_kind 키 없음(옛 서버)·upgrade·downgrade·switch 로 받는다.
const KINDS = [undefined, null, 'upgrade', 'downgrade', 'switch'];
function response(kind, current, target) {
  const data = {update_available: true, current: {version: current}, latest: {version: target}};
  if (kind !== undefined) data.change_kind = kind;
  return data;
}
const text = (html) => html.replace(/<[^>]+>/g, '');

test('버전 정보 팝업: change_kind 키 유무와 관계없이 같은 방향 없는 문구 "현재 A → B 로 변경"', () => {
  const rendered = KINDS.map((kind) => {
    const {sandbox, elements} = load(SECTION);
    sandbox.renderUpdateSection(response(kind, '3.6.0', '3.5.2'));
    return elements.updateSection.innerHTML;
  });
  for (const html of rendered) {
    assert.equal(html, rendered[0]);
  }
  assert.match(text(rendered[0]), /버전 변경/);
  assert.match(text(rendered[0]), /현재 3\.6\.0 → 3\.5\.2 로 변경/);
  assert.match(rendered[0], />변경</);
  assert.doesNotMatch(text(rendered[0]), BANNED);
});

test('버전 정보 팝업: 목표가 높아도 방향 없는 문구다', () => {
  const {sandbox, elements} = load(SECTION);
  sandbox.renderUpdateSection(response(undefined, '3.5.1', '3.5.2'));
  assert.match(text(elements.updateSection.innerHTML), /현재 3\.5\.1 → 3\.5\.2 로 변경/);
  assert.doesNotMatch(text(elements.updateSection.innerHTML), BANNED);
});

test('버전 정보 팝업: 중요 표시·현재 버전을 모를 때도 방향 없는 문구다', () => {
  const {sandbox, elements} = load(SECTION);
  sandbox.renderUpdateSection({update_available: true, latest: {version: '3.5.2', is_critical: true}});
  const shown = text(elements.updateSection.innerHTML);
  assert.match(shown, /중요 버전 변경/);
  assert.match(shown, /3\.5\.2 로 변경/);
  assert.doesNotMatch(shown, BANNED);
});

test('버전 정보 팝업: 바꿀 버전이 없을 때도 "최신 버전" 이라고 하지 않는다', () => {
  const {sandbox, elements} = load(SECTION);
  sandbox.renderUpdateSection({update_available: false});
  const shown = text(elements.updateSection.innerHTML);
  assert.match(shown, /변경할 버전 없음/);
  assert.doesNotMatch(shown, BANNED);
});

test('시작 시 배너: change_kind 키 유무와 관계없이(downgrade 포함) 같은 방향 없는 문구로 띄운다', () => {
  const shown = KINDS.map((kind) => {
    const textEl = {style: {}};
    const banner = {style: {}, querySelector: () => textEl};
    const {sandbox} = load(BANNER, {document: {getElementById: () => banner}});
    sandbox.showUpdateBanner(response(kind, '3.6.0', '3.5.2'));
    assert.equal(banner.style.display, 'block', String(kind));
    return textEl.textContent;
  });
  for (const t of shown) {
    assert.equal(t, shown[0]);
  }
  assert.match(shown[0], /현재 3\.6\.0 → 3\.5\.2 로 변경/);
  assert.doesNotMatch(shown[0], BANNED);
});

test('시작 시 배너 조건은 change_kind 를 보지 않는다', () => {
  assert.doesNotMatch(main, /change_kind/);
});
