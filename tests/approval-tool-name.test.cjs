const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const webJs = path.join(__dirname, '../davis-code-ide-plugin/web/js/');
const render = fs.readFileSync(webJs + 'chatview.render.js', 'utf8');
const main = fs.readFileSync(webJs + 'chatview.js', 'utf8');
function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  // 최상위 함수는 0열의 `}` 로 끝난다.
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

// 승인 카드가 쓰는 만큼만 흉내 낸 DOM.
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

test('MCP 도구 승인 카드는 displayName 이 없으면 server › tool 로 보여준다', () => {
  const content = element();
  const sandbox = {
    window: {},
    document: { createElement: element, getElementById: (id) => (id === 'content' ? content : null) },
  };
  vm.createContext(sandbox);
  vm.runInContext(extract(render, 'formatToolName'), sandbox);
  for (const name of ['_renderToolApproval', '_makeApprovalRow']) vm.runInContext(extract(main, name), sandbox);

  sandbox._renderToolApproval('req-1', 'jira__search_issues', { jql: 'x' }, null, 'chat-1', 'turn-1', null, null);

  const value = find(content, 'tool-approval-value tool-approval-toolname');
  assert.equal(value.textContent, 'jira › search_issues');
});
