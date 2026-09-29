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
const sandbox = {};
vm.createContext(sandbox);
vm.runInContext(render.slice(render.indexOf('var TOOL_KINDS'), render.indexOf('};', render.indexOf('var TOOL_KINDS')) + 2), sandbox);
for (const name of ['getToolKind', 'formatToolName', 'extractToolArg', 'extractRunCommand','buildToolDesc', 'buildToolInBlock']) {
  vm.runInContext(extract(render, name), sandbox);
}
for (const name of ['truncText', 'filePathBasename']) vm.runInContext(extract(main, name), sandbox);

const expected = {
  read_file: 'read', outline: 'read', read_symbol: 'read', git_diff: 'read',
  edit_file: 'edit', create_file: 'edit', delete_file: 'edit',
  glob_search: 'search', grep_search: 'search', jira_search: 'search', web_search: 'search',
  run_command: 'run',
};
for (const [name, kind] of Object.entries(expected)) {
  test(name + ' is ' + kind, () => assert.equal(sandbox.getToolKind(name), kind));
}
for (const name of ['tool_search', 'read', 'edit', 'write', 'grep', 'glob', 'bash', 'web_fetch', 'github__code_search', 'constructor']) {
  test(name + ' gets the generic dot', () => assert.equal(sandbox.getToolKind(name), null));
}
test('delete_file, outline, read_symbol and git_diff show file_path', () => {
  for (const name of ['delete_file', 'outline', 'read_symbol', 'git_diff']) {
    assert.equal(sandbox.buildToolDesc(name, '{"file_path": "src/a.py"}'), 'src/a.py');
  }
});
test('sub-agent timeline shortens read paths only', () => {
  assert.equal(sandbox.buildToolDesc('outline', '{"file_path": "src/a.py"}', true), 'a.py');
  assert.equal(sandbox.buildToolDesc('delete_file', '{"file_path": "src/a.py"}', true), 'src/a.py');
});
test('only run_command gets an IN block', () => {
  assert.equal(sandbox.buildToolInBlock('run_command', '{"command": "npm test"}'), 'npm test');
  assert.equal(sandbox.buildToolInBlock('explore_agent', '{"task": "x"}'), null);
});
test('MCP tool names read as server › tool', () => {
  assert.equal(sandbox.formatToolName('github__create_issue'), 'github › create_issue');
  assert.equal(sandbox.formatToolName('read_file'), 'read_file');
});
