const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync(require('node:path').join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');
function extract(name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  const rest = source.slice(start);
  const next = rest.search(/\n\s*function /);
  return next < 0 ? rest : rest.slice(0, next);
}
const sandbox = {
  escapeHtml: String, escapeTurnReviewHtml: String,
  turnReviewStatusLabel: () => '', turnReviewBadgeText: () => '', turnReviewVerificationNote: () => '',
  turnReviewStatusClass: () => 'changed',
  buildTurnReviewFileSection: () => '<div>file diff</div>',
};
vm.createContext(sandbox);
vm.runInContext(extract('buildTurnReviewHtml'), sandbox);
vm.runInContext(extract('buildTurnReviewFooterInner'), sandbox);
for (const status of ['ACCEPTED', 'PENDING_DECISION', 'FAILED']) {
  test(status + ': changes stay visible without a second approval', () => {
    const html = sandbox.buildTurnReviewHtml({turnId:'t', status, isFinalized:status==='ACCEPTED', files:[{path:'a'}], actions:['accept','reject']});
    assert.match(html, /전체 변경 되돌리기/);
    assert.doesNotMatch(html, />적용[ <]|>거부[ <]|적용 전에|결정 대기/);
    assert.match(html, /file diff/);
  });
}
test('backup failure explains retained changes without an approval button', () => {
  const html = sandbox.buildTurnReviewHtml({turnId:'t', status:'ACCEPTED', isFinalized:true, backupError:true, files:[]});
  assert.match(html, /변경은 유지됐지만 복구 백업/);
  assert.doesNotMatch(html, />적용</);
});
test('replayed history has no executable restore footer', () => {
  const html = sandbox.buildTurnReviewHtml({turnId:'t', status:'ACCEPTED', isFinalized:true, isReplay:true, files:[]});
  assert.doesNotMatch(html, /전체 변경 되돌리기/);
});
