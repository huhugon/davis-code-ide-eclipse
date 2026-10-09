// 도구 승인 카드의 "작업 대상" 상자는 명령 일부만 보이고 숨긴 채로 두지 않는다.
//
// 상자가 높이 120px 에서 잘리고 스크롤바가 macOS 오버레이라 굴리기 전에는 보이지 않아, 승인하는 사람이 명령 뒷부분을
// 못 본 채 승인할 수 있었다. 앞 8줄만 보이고 넘치면 "… 외 N줄 · 펼치기" 로 나머지가 있음을 알리며, 펼치면 전체를 보인다.
// 긴 줄은 상자 폭 안에서 줄바꿈해 가로로 숨지 않게 한다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web/');
const render = fs.readFileSync(web + 'js/chatview.render.js', 'utf8');
const main = fs.readFileSync(web + 'js/chatview.js', 'utf8');
const baseCss = fs.readFileSync(web + 'css/chatview.base.css', 'utf8');
function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

function element() {
  return {
    children: [], style: {}, textContent: '', className: '',
    appendChild(child) { this.children.push(child); return child; },
    setAttribute() {}, querySelector() { return null; },
  };
}
function find(node, className) {
  if (node.className === className) return node;
  for (const child of node.children || []) {
    const hit = find(child, className);
    if (hit) return hit;
  }
  return null;
}

function renderCard(primaryText) {
  const content = element();
  const sandbox = {
    window: {},
    document: { createElement: element, getElementById: (id) => (id === 'content' ? content : null) },
  };
  vm.createContext(sandbox);
  vm.runInContext(extract(render, 'formatToolName'), sandbox);
  for (const name of ['_renderToolApproval', '_makeApprovalRow', 'approvalPrimaryPreview']) {
    vm.runInContext(extract(main, name), sandbox);
  }
  sandbox._renderToolApproval('req-1', 'run_command', { command: primaryText }, '사유', 'chat-1', 'turn-1', null, primaryText);
  return {
    box: find(content, 'tool-approval-args tool-approval-primary'),
    expand: find(content, 'tool-approval-expand'),
  };
}

const nineLines = Array.from({ length: 9 }, (_, i) => 'line ' + (i + 1)).join('\n');

test('작업 대상이 8줄을 넘으면 앞 8줄과 "… 외 N줄 · 펼치기" 를 보이고, 펼치면 전체를 보인다', () => {
  const { box, expand } = renderCard(nineLines);

  assert.equal(box.textContent, nineLines.split('\n').slice(0, 8).join('\n'));
  assert.ok(expand, '넘치면 펼치기 표식이 있어야 한다');
  assert.equal(expand.textContent, '… 외 1줄 · 펼치기');

  expand.onclick();
  assert.equal(box.textContent, nineLines);
  assert.equal(expand.textContent, '접기');

  expand.onclick();
  assert.equal(box.textContent, nineLines.split('\n').slice(0, 8).join('\n'));
  assert.equal(expand.textContent, '… 외 1줄 · 펼치기');
});

test('작업 대상이 8줄 이하면 전체를 보이고 펼치기 표식이 없다', () => {
  const eight = nineLines.split('\n').slice(0, 8).join('\n');
  const { box, expand } = renderCard(eight);

  assert.equal(box.textContent, eight);
  assert.equal(expand, null);
});

test('작업 대상 상자는 높이로 자르지 않고 긴 줄을 상자 폭 안에서 줄바꿈한다', () => {
  const rule = baseCss.match(/\.tool-approval-args\.tool-approval-primary\s*\{([^}]*)\}/);
  assert.ok(rule, 'chatview.base.css 에 .tool-approval-args.tool-approval-primary 규칙이 있어야 한다(테마 파일의 높이 제한을 덮는다)');
  assert.match(rule[1], /max-height:\s*none/);
  assert.match(rule[1], /white-space:\s*pre-wrap/);
  assert.match(rule[1], /overflow-wrap:\s*anywhere/);
});

test('줄바꿈 없는 아주 긴 한 줄은 800자에서 자르고 "… 외 N자 · 펼치기" 를 보인다', () => {
  const longLine = 'python3 -c "' + 'x=1;'.repeat(500) + '"';
  const { box, expand } = renderCard(longLine);

  assert.equal(box.textContent, longLine.slice(0, 800));
  assert.ok(expand, '글자 수로 잘렸으면 펼치기 표식이 있어야 한다');
  assert.equal(expand.textContent, '… 외 ' + (longLine.length - 800) + '자 · 펼치기');

  expand.onclick();
  assert.equal(box.textContent, longLine);
  assert.equal(expand.textContent, '접기');
});
