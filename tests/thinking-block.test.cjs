// 추론 블록 — 생각 중 'Thinking… Ns' + 마지막 완성 문장 미리보기, 끝나면 'Thought · Ns', 클릭으로 펼침.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const render = fs.readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.render.js'), 'utf8')
  .replace(/\r\n/g, '\n');
function extract(name) {
  const start = render.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  // 최상위 함수는 0열의 `}` 로 끝난다.
  return render.slice(start, render.indexOf('\n}', start) + 2);
}

const sandbox = {refreshAssistantRailAfterTransition() {}};
vm.createContext(sandbox);
vm.runInContext("var THINKING_LABEL = 'Thinking\\u2026'; var THINKING_DONE_LABEL = 'Thought';", sandbox);
for (const name of ['formatThinkingDuration', 'thinkingPreviewLine', 'renderThinkingLabel',
  'renderThinkingPreview', 'toggleThinkingBlock']) {
  vm.runInContext(extract(name), sandbox);
}

test('라벨 상수는 VS Code 와 같은 Thinking… / Thought 다', () => {
  assert.match(render, /var THINKING_LABEL = 'Thinking(…|\\u2026)';/);
  assert.match(render, /var THINKING_DONE_LABEL = 'Thought';/);
});

function fakeBlock(attrs, thinking) {
  const content = {textContent: '', style: {display: 'none'}, closest: () => null};
  const nodes = {
    '.thinking-label': {textContent: ''},
    '.thinking-preview': {textContent: ''},
    '.thinking-content': content,
  };
  const a = Object.assign({}, attrs);
  return {
    nodes,
    classList: {contains: c => c === 'is-thinking' && thinking},
    getAttribute: k => (k in a ? a[k] : null),
    querySelector: sel => nodes[sel] || null,
  };
}

test('경과 시간은 60초 미만 Ns, 이상 Nm Ns', () => {
  assert.equal(sandbox.formatThinkingDuration(0), '0s');
  assert.equal(sandbox.formatThinkingDuration(12_900), '12s');
  assert.equal(sandbox.formatThinkingDuration(72_000), '1m 12s');
});

test('미리보기는 마지막 완성 문장이고 쓰는 중인 문장은 고르지 않는다', () => {
  assert.equal(sandbox.thinkingPreviewLine('First idea. Second idea! Still wri'), 'Second idea!');
  assert.equal(sandbox.thinkingPreviewLine('파일을 읽는다. 그다음\n  테스트를 확인한다.  '), '테스트를 확인한다.');
  assert.equal(sandbox.thinkingPreviewLine('line one\nline two\n\n'), 'line two');
  assert.equal(sandbox.thinkingPreviewLine(''), '');
});

test('생각 중 라벨은 Thinking… 과 경과 초, 미리보기는 새 문장이 오면 바뀐다', () => {
  const b = fakeBlock({'data-thinking-start': '1000'}, true);
  sandbox.renderThinkingLabel(b, 13_500);
  assert.equal(b.nodes['.thinking-label'].textContent, 'Thinking… 12s');

  b.nodes['.thinking-content'].textContent = 'Read the file. Then che';
  sandbox.renderThinkingPreview(b);
  assert.equal(b.nodes['.thinking-preview'].textContent, 'Read the file.');
  b.nodes['.thinking-content'].textContent += 'ck the tests. Next';
  sandbox.renderThinkingPreview(b);
  assert.equal(b.nodes['.thinking-preview'].textContent, 'Then check the tests.');
});

test('끝나면 첫~마지막 델타 간격으로 Thought · Ns, 1초 미만이면 Thought 만', () => {
  const b = fakeBlock({'data-thinking-start': '1000', 'data-thinking-last': '13000'}, false);
  sandbox.renderThinkingLabel(b, 999_999);
  assert.equal(b.nodes['.thinking-label'].textContent, 'Thought · 12s');
  const quick = fakeBlock({'data-thinking-start': '1000', 'data-thinking-last': '1300'}, false);
  sandbox.renderThinkingLabel(quick, 999_999);
  assert.equal(quick.nodes['.thinking-label'].textContent, 'Thought');
});

test('헤더 클릭으로 전문을 펼치고 다시 접는다 — 미리보기 노드가 사이에 있어도', () => {
  const b = fakeBlock({}, false);
  const attrs = {};
  const header = {parentElement: b, setAttribute: (k, v) => { attrs[k] = v; }};
  const content = b.nodes['.thinking-content'];
  sandbox.toggleThinkingBlock(header);
  assert.equal(content.style.display, '');
  assert.equal(attrs['aria-expanded'], 'true');
  sandbox.toggleThinkingBlock(header);
  assert.equal(content.style.display, 'none');
  assert.equal(attrs['aria-expanded'], 'false');
});
