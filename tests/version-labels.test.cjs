// 버전·업데이트 표시의 이름 규칙.
//
// 사용자에게 런타임은 곧 "AXGentic Code" 다(CLI 와 같은 버전). 플러그인은 따로 버전을 가지므로
// "Eclipse 플러그인" 으로 부른다. 버전을 보여 주는 곳에 "Runtime"/"런타임" 표기가 다시 들어오면
// 사용자는 제품과 다른 무언가의 버전으로 해석한다.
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
    cachedVersionInfo: null,
    _externalMode: false,
    document: {getElementById: (id) => (elements[id] = elements[id] || {innerHTML: ''})},
  }, globals);
  vm.createContext(sandbox);
  for (const name of names) {
    vm.runInContext(extract(main, name), sandbox);
  }
  return {sandbox, elements};
}

const POPUP_HELPERS = ['escapeHtml', 'getExternalSuffix', 'getRuntimeStatusLabel', 'parseBuildDateFromVersion'];

test('정보 팝업의 버전 섹션 제목은 AXGentic Code 버전이다', () => {
  const {sandbox, elements} = load([...POPUP_HELPERS, 'renderVersionInfo'],
    {currentRuntimeInfo: {status: 'RUNNING'}});
  sandbox.renderVersionInfo({version: '3.5.2'});
  assert.match(elements.versionContent.innerHTML, />AXGentic Code 버전</);
  assert.doesNotMatch(elements.versionContent.innerHTML, /Runtime 버전/);
});

test('런타임이 멈춰 있어도 버전 섹션 제목은 AXGentic Code 버전이다', () => {
  const {sandbox, elements} = load([...POPUP_HELPERS, 'renderVersionInfoWithoutApi'],
    {currentRuntimeInfo: {status: 'STOPPED'}});
  sandbox.renderVersionInfoWithoutApi();
  assert.match(elements.versionContent.innerHTML, />AXGentic Code 버전</);
  assert.doesNotMatch(elements.versionContent.innerHTML, /Runtime 버전/);
});

test('수동 설치 안내는 AXGentic Code 버전이라고 부른다', () => {
  const {sandbox, elements} = load(['showManualInstallGuide']);
  sandbox.showManualInstallGuide();
  assert.match(elements.updateSection.innerHTML, /현재 AXGentic Code 버전에서는 자동 설치를 지원하지 않습니다/);
});

test('피드백 환경 정보는 Eclipse 플러그인과 AXGentic Code 버전을 따로 적는다', () => {
  const {sandbox} = load(['formatFeedbackEnvInfo']);
  assert.equal(
    sandbox.formatFeedbackEnvInfo({ideVersion: 'Eclipse 4.30', pluginVersion: '3.5.1', runtimeVersion: '3.5.2', os: 'macOS'}),
    'Eclipse 4.30 / Eclipse 플러그인 3.5.1 / AXGentic Code 3.5.2 / macOS');
});

test('피드백 환경 정보는 없는 값을 건너뛴다', () => {
  const {sandbox} = load(['formatFeedbackEnvInfo']);
  assert.equal(sandbox.formatFeedbackEnvInfo({pluginVersion: '3.5.1'}), 'Eclipse 플러그인 3.5.1');
});

test('호환되지 않음 상태 설명은 AXGentic Code 버전이라고 부른다', () => {
  assert.match(main, /'INCOMPATIBLE': '[^']*AXGentic Code 버전이 호환되지 않습니다/);
});
