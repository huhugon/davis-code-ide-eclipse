// 입력창 툴바에는 "지금 열린 에디터" 칩이 없다 — 열린 파일이 자동으로 대화에 들어가지 않으므로
// 그걸 보여 주거나 켜고 끄는 화면·브리지도 없다. 사용자가 직접 붙이는 첨부(+ 버튼)는 칩 없이도 동작한다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const root = path.join(__dirname, '..', 'davis-code-ide-plugin');
const read = rel => fs.readFileSync(path.join(root, rel), 'utf8').replace(/\r\n/g, '\n');

const html = read('web/html/chatview.html');
const js = read('web/js/chatview.js');
const darkCss = read('web/css/chatview.css');
const lightCss = read('web/css/chatview.light.css');

function extract(name) {
  const start = js.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return js.slice(start, js.indexOf('\n}', start) + 2);
}

test('입력창에 열린 파일 칩 요소·스타일·함수가 없다', () => {
  const sources = {'chatview.html': html, 'chatview.js': js, 'chatview.css': darkCss, 'chatview.light.css': lightCss};
  for (const token of ['selected-resource', 'updateSelectedResource', 'clearSelectedResource',
    'toggleActiveEditor', 'addSelectedResourceToList', 'activeEditorEnabled', 'currentEditorInfo']) {
    for (const [name, text] of Object.entries(sources)) {
      assert.equal(text.includes(token), false, name + ': ' + token);
    }
  }
});

test('툴바 왼쪽은 첨부 버튼·이미지 버튼·게이지·런타임 상태 순서를 유지한다', () => {
  const start = html.indexOf('<div id="input-toolbar-left">');
  assert.ok(start >= 0);
  const block = html.slice(start, html.indexOf('<div id="input-toolbar-right">', start));
  const ids = [...block.matchAll(/id="([^"]+)"/g)].map(m => m[1]);
  assert.deepEqual(ids.slice(0, 5), [
    'input-toolbar-left', 'file-btn', 'image-btn', 'context-usage-gauge-area', 'runtime-status',
  ]);
});

test('Java 쪽에도 칩 브리지와 토글 상태 읽기가 없다', () => {
  const view = read('src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java');
  const registry = read('src/main/java/com/skax/davis/ui/chat/view/function/BrowserFunctionRegistry.java');
  for (const token of ['updateSelectedResource', 'clearSelectedResource', 'isActiveEditorEnabled',
    'updateActiveEditorDisplay', 'clearActiveEditorDisplay', 'activeEditorEnabled']) {
    assert.equal(view.includes(token), false, 'ChatContentView: ' + token);
  }
  assert.equal(registry.includes('addResourceByPath'), false, 'BrowserFunctionRegistry: addResourceByPath');
  assert.equal(fs.existsSync(path.join(root,
    'src/main/java/com/skax/davis/ui/chat/view/function/AddResourceByPathFunction.java')), false);
});

test('칩이 없어도 첨부 표시(+ 버튼)는 첨부 목록을 따라간다', () => {
  const classes = new Set();
  const fileBtn = {
    disabled: true,
    classList: {
      add: c => classes.add(c),
      remove: c => classes.delete(c),
      contains: c => classes.has(c),
    },
  };
  // 칩 요소(#selected-resource)는 문서에 없다 — 있는 것은 + 버튼뿐이다.
  const sandbox = {document: {getElementById: id => (id === 'file-btn' ? fileBtn : null)}};
  vm.createContext(sandbox);
  vm.runInContext('var currentResources = [];', sandbox);
  vm.runInContext(extract('updateFileButtonState'), sandbox);

  vm.runInContext("currentResources = [{name: 'A.java', path: '/w/A.java'}];", sandbox);
  sandbox.updateFileButtonState();
  assert.equal(fileBtn.classList.contains('has-resources'), true);
  assert.equal(fileBtn.disabled, false);

  vm.runInContext('currentResources = [];', sandbox);
  sandbox.updateFileButtonState();
  assert.equal(fileBtn.classList.contains('has-resources'), false);
  assert.equal(fileBtn.disabled, false);
});
