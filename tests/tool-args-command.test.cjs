const RENDER = '../davis-code-ide-plugin/web/js/chatview.render.js';
const CHATVIEW = '../davis-code-ide-plugin/web/js/chatview.js';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

// chatview.render.js 는 chatview.js 의 전역 헬퍼에 기대므로 필요한 두 함수만 원본에서 꺼내 함께 싣는다.
// chatview.js 전체는 로드 시 DOM 에 접근해 vm 샌드박스에서 실행할 수 없다.
function helperSource(name) {
  const src = fs.readFileSync(path.join(__dirname, CHATVIEW), 'utf8');
  const m = src.match(new RegExp('^function ' + name + '\\([\\s\\S]*?^}', 'm'));
  assert.ok(m, name + ' not found in chatview.js');
  return m[0];
}

function mount() {
  const sandbox = {};
  vm.createContext(sandbox);
  vm.runInContext(
    helperSource('truncateUtf16Safe') + '\n' + helperSource('truncText') + '\n' + helperSource('filePathBasename'),
    sandbox
  );
  vm.runInContext(fs.readFileSync(path.join(__dirname, RENDER), 'utf8'), sandbox);
  return sandbox;
}

// Java 는 toolArgs 를 Jackson 으로 직렬화해 넘긴다 — JSON.stringify 와 같은 모양.
const argsOf = command => JSON.stringify({ command });

for (const command of [
  'python -c "print(1)"',
  "awk -F, '{print $1}' a.csv",
]) {
  test('run_command 헤더·IN 블록에 명령 전체가 보인다: ' + command, () => {
    const w = mount();
    assert.equal(w.buildToolDesc('run_command', argsOf(command)), '"' + command + '"');
    assert.equal(w.buildToolInBlock('run_command', argsOf(command)), command);
  });
}

test('JSON 이 아닌 문자열 인자는 IN 블록에 원문 그대로 보인다', () => {
  const w = mount();
  assert.equal(w.buildToolInBlock('run_command', 'ls -la'), 'ls -la');
});

// file_path·pattern 도 값 안의 `"`·`,`·`}` 에서 잘리지 않는다.
const J = o => JSON.stringify(o);

test('grep_search·glob_search 패턴이 헤더에 온전히 보인다', () => {
  const w = mount();
  assert.equal(w.buildToolDesc('grep_search', J({ pattern: 'a{1,3}' })), 'pattern: "a{1,3}"');
  assert.equal(w.buildToolDesc('grep_search', J({ pattern: '"version":' })), 'pattern: ""version":"');
  assert.equal(w.buildToolDesc('glob_search', J({ pattern: '**/*.{ts,tsx}' })), 'pattern: "**/*.{ts,tsx}"');
});

test('쉼표·중괄호가 든 파일 경로가 헤더에 온전히 보인다 (서브 타임라인 파일명만 표시 포함)', () => {
  const w = mount();
  assert.equal(w.buildToolDesc('read_file', J({ file_path: 'tmp/a,b.txt' })), 'tmp/a,b.txt');
  assert.equal(w.buildToolDesc('read_file', J({ file_path: 'tmp/a,b.txt' }), true), 'a,b.txt');
  assert.equal(w.buildToolDesc('create_file', J({ file_path: 'tmp/{a}.txt' })), 'tmp/{a}.txt');
});

// DC-2375: 필드가 JSON null(옵셔널 인자 미지정)이면 리터럴 "null" 이 표시되지 않는다.
test('file_path 가 null 이면 경로 자리에 "null" 이 아니라 빈 문자열', () => {
  const w = mount();
  assert.equal(w.extractToolArg(J({ file_path: null }), 'file_path'), '');
  assert.equal(w.buildToolDesc('read_file', J({ file_path: null })), '');
});

test('command 가 null 이면 IN 블록·헤더에 "null" 이 아니라 빈 문자열', () => {
  const w = mount();
  assert.equal(w.extractRunCommand(J({ command: null })), '');
  assert.equal(w.buildToolDesc('run_command', J({ command: null })), '');
  assert.equal(w.buildToolInBlock('run_command', J({ command: null })), '');
});

// DC-2485: 말줄임 처리가 UTF-16 surrogate pair(이모지 등)를 반으로 쪼개면 짝 없는 surrogate 가
// 남아 렌더링 시 깨짐 문자(U+FFFD, �)가 된다. 자르는 지점이 pair 중간이면 한 글자 앞으로 당긴다.
function hasLoneSurrogate(str) {
  for (let i = 0; i < str.length; i++) {
    const code = str.charCodeAt(i);
    const isHigh = code >= 0xD800 && code <= 0xDBFF;
    const isLow = code >= 0xDC00 && code <= 0xDFFF;
    if (isHigh && !(i + 1 < str.length && str.charCodeAt(i + 1) >= 0xDC00 && str.charCodeAt(i + 1) <= 0xDFFF)) {
      return true;
    }
    if (isLow && !(i > 0 && str.charCodeAt(i - 1) >= 0xD800 && str.charCodeAt(i - 1) <= 0xDBFF)) {
      return true;
    }
  }
  return false;
}

test('truncateUtf16Safe — 자르는 지점이 surrogate pair 중간이면 한 글자 앞으로 당긴다', () => {
  const w = mount();
  const str = 'x'.repeat(46) + '😀' + 'tail'; // 😀 는 인덱스 46/47에 걸친다
  const cut = w.truncateUtf16Safe(str, 47);
  assert.equal(hasLoneSurrogate(cut), false);
  assert.equal(cut, 'x'.repeat(46));
});

test('truncText — 쿼리 미리보기도 이모지 경계에서 깨짐 문자가 안 남는다', () => {
  const w = mount();
  const query = 'x'.repeat(76) + '😀' + 'tail'; // max=80 → 자르는 지점(77) 바로 앞(76/77)에 걸친다
  const result = w.truncText(query, 80);
  assert.equal(hasLoneSurrogate(result), false);
});
