// 런타임에 다시 붙으면(버전 변경·재시작·다른 IDE 의 교체) 이전 런타임 기준의 버전 안내를 지우고 지금 런타임으로 다시 확인한다.
//
// 배너 상태(pendingUpdate)는 시작 때 받은 /updates/check 응답 하나였다. 버전을 바꾼 뒤에도 그대로 남아 배너가 사라지지 않았고,
// "현재" 가 옛 버전을 가리켜 다시 누르면 같은 버전으로 또 바꾸려 했다. pendingUpdate 가 있으면 다시 확인도 건너뛰었다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const main = fs.readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');
const view = fs.readFileSync(path.join(__dirname,
  '../davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java'), 'utf8').replace(/\r\n/g, '\n');

function extract(name) {
  const start = main.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return main.slice(start, main.indexOf('\n}', start) + 2);
}

function load() {
  const banner = {style: {display: 'block'}};
  const calls = [];
  const sb = {
    document: {getElementById: (id) => (id === 'updateBanner' ? banner : null)},
    removeVersionNotificationBadge: () => calls.push('removeBadge'),
    scheduleUpdateCheck: (delay, retry) => calls.push(['schedule', delay, retry]),
  };
  vm.createContext(sb);
  vm.runInContext('var pendingUpdate = {update_available: true, current: {version: "0429"}, latest: {version: "0508"}};'
    + 'var cachedVersionInfo = {};\n' + extract('davisOnRuntimeReady'), sb);
  return {sb, banner, calls};
}

test('런타임에 다시 붙으면 옛 버전 안내를 지우고 지금 런타임으로 바로 다시 확인한다', () => {
  const {sb, banner, calls} = load();

  sb.davisOnRuntimeReady();

  assert.equal(banner.style.display, 'none');
  assert.equal(vm.runInContext('pendingUpdate', sb), null);
  assert.equal(vm.runInContext('cachedVersionInfo', sb), null);
  assert.deepEqual(calls, ['removeBadge', ['schedule', 0, 0]]);
});

test('인증이 끝난 연결마다 웹뷰에 런타임 준비를 알린다(proceedAfterAuth)', () => {
  const start = view.indexOf('private void proceedAfterAuth()');
  assert.ok(start >= 0, 'proceedAfterAuth');
  const body = view.slice(start, view.indexOf('\n\t}\n', start));
  assert.match(body, /davisOnRuntimeReady\(\)/);
});
