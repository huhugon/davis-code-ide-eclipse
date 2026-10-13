// 런타임 버전 변경 안내 배너에서 바로 버전을 바꿀 수 있어야 한다.
//
// 배너에는 문구와 닫기만 있었다. 같은 동작의 "변경" 버튼은 버전 팝업 안에만 있었는데, 그 팝업을 여는 버튼이 화면에
// 없어 사용자는 안내받은 버전으로 바꿀 방법이 없었다. 재시작해도 시작 시 확인은 안내만 하고 바꾸지 않는다.
// 배너의 [변경] 은 팝업의 [변경] 과 같이 startDownload → davisStartUpdate(확인 대화상자 뒤 변경) 로 간다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const read = (p) => fs.readFileSync(path.join(web, p), 'utf8').replace(/\r\n/g, '\n');
const main = read('js/chatview.js');
const html = read('html/chatview.html');
const baseCss = read('css/chatview.base.css');
const darkCss = read('css/chatview.css');
const lightCss = read('css/chatview.light.css');

function bannerMarkup() {
  const start = html.indexOf('<div id="updateBanner"');
  assert.ok(start >= 0, 'chatview.html 에 #updateBanner 가 없다');
  const tag = /<\/?div\b[^>]*>/g;
  tag.lastIndex = start;
  let depth = 0;
  for (let m = tag.exec(html); m; m = tag.exec(html)) {
    depth += m[0].startsWith('</') ? -1 : 1;
    if (depth === 0) return html.slice(start, tag.lastIndex);
  }
  assert.fail('#updateBanner 의 닫는 태그가 없다');
}

function extract(name) {
  const start = main.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return main.slice(start, main.indexOf('\n}', start) + 2);
}

test('배너에 버전을 바꾸는 [변경] 버튼이 있고 팝업의 [변경] 과 같은 startDownload 를 부른다', () => {
  const button = bannerMarkup().match(/<button\b[^>]*class="update-apply-btn"[^>]*>([^<]*)<\/button>/);
  assert.ok(button, '#updateBanner 안에 .update-apply-btn 버튼이 있어야 한다');
  assert.match(button[0], /onclick="startDownload\(event\)"/);
  assert.equal(button[1].trim(), '변경');
});

test('startDownload 는 Java 의 버전 변경(davisStartUpdate)을 부른다', () => {
  const calls = [];
  const sb = {
    console: {info() {}, warn() {}},
    davisStartUpdate: () => calls.push('update'),
    closeVersionPopup: () => calls.push('closePopup'),
    openUpdatePage: () => calls.push('openPage'),
  };
  vm.createContext(sb);
  vm.runInContext(extract('startDownload'), sb);

  sb.startDownload({stopPropagation() {}});

  assert.deepEqual(calls, ['update', 'closePopup']);
});

test('[변경] 버튼의 구조는 base 에 한 번, 색은 두 테마 파일에 둔다', () => {
  assert.match(baseCss, /\.update-apply-btn\s*\{[^}]*cursor:\s*pointer/);
  for (const [name, css] of [['dark', darkCss], ['light', lightCss]]) {
    assert.match(css, /\.update-apply-btn\s*\{[^}]*color:/, name + ' 테마에 [변경] 버튼 색이 있어야 한다');
  }
});
