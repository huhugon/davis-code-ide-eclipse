// 시작 시 런타임 버전 안내 배너에 문구가 보여야 한다.
//
// showUpdateBanner 는 배너(#updateBanner) 안의 .update-text 요소를 찾아 문구를 넣고, 요소가 없으면 문구 없이 배너만
// 띄운다. 그래서 chatview.html 의 배너 마크업에 .update-text 요소가 없으면 사용자는 문구 없는 색 띠만 본다.
// 아래 DOM 대역은 실제 chatview.html 의 배너 마크업에 그 클래스가 있을 때만 요소를 돌려준다.
//
// 문구가 들어가면 배너 높이가 생긴다. 헤더 아래 고정(fixed) 배치로 두면 바로 아래의 공지·컨텍스트 경고·턴 한도 안내
// 영역과 닫기 버튼을 덮으므로, 배너는 헤더 바로 아래 문서 흐름에 둔다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const main = fs.readFileSync(path.join(web, 'js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');
const html = fs.readFileSync(path.join(web, 'html/chatview.html'), 'utf8').replace(/\r\n/g, '\n');
const darkCss = fs.readFileSync(path.join(web, 'css/chatview.css'), 'utf8').replace(/\r\n/g, '\n');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

/** chatview.html 에서 #updateBanner div 의 마크업(여는 태그부터 짝이 맞는 닫는 태그까지). */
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

/** 배너 자식 요소 중 class 토큰이 정확히 cls 인 것이 있는지. update-text-alt 같은 다른 클래스는 맞지 않는다. */
const hasClass = (markup, cls) =>
  [...markup.slice(markup.indexOf('>') + 1).matchAll(/class="([^"]*)"/g)]
    .some((m) => m[1].split(/\s+/).includes(cls));

test('chatview.html 의 배너 안에 문구 요소 .update-text 가 있다', () => {
  assert.ok(hasClass(bannerMarkup(), 'update-text'), bannerMarkup());
});

test('showUpdateBanner 가 넣은 문구가 배너 안 .update-text 요소에 들어간다', () => {
  const markup = bannerMarkup();
  const textEl = {style: {}, textContent: ''};
  const banner = {
    style: {},
    querySelector: (sel) => (sel === '.update-text' && hasClass(markup, 'update-text') ? textEl : null),
  };
  const sandbox = {
    addVersionNotificationBadge: () => {},
    document: {getElementById: (id) => (id === 'updateBanner' ? banner : null)},
  };
  vm.createContext(sandbox);
  for (const name of ['formatRuntimeVersionChange', 'showUpdateBanner']) {
    vm.runInContext(extract(main, name), sandbox);
  }

  sandbox.showUpdateBanner({update_available: true, current: {version: '3.5.1'}, latest: {version: '3.5.2'}});

  assert.equal(banner.style.display, 'block');
  assert.equal(textEl.textContent, 'AXGentic Code 버전 변경 안내: 현재 3.5.1 → 3.5.2 로 변경');
});

test('문구 요소 판정은 class 토큰 단위다(update-text-alt 는 아니다)', () => {
  assert.equal(hasClass('<div id="x"><span class="update-text-alt"></span></div>', 'update-text'), false);
  assert.equal(hasClass('<div id="x"><span class="a update-text"></span></div>', 'update-text'), true);
});

test('배너는 헤더 바로 아래 문서 흐름에 있어 다른 알림 영역을 덮지 않는다', () => {
  const header = html.indexOf('<div id="header">');
  const banner = html.indexOf('<div id="updateBanner"');
  const push = html.indexOf('<div id="push-banner-area">');
  assert.ok(header >= 0 && push >= 0);
  assert.ok(header < banner && banner < push, '배너는 #header 와 #push-banner-area 사이에 둔다');

  const show = extract(main, 'showUpdateBanner');
  assert.doesNotMatch(show, /style\.position\s*=/);
  assert.doesNotMatch(show, /style\.zIndex\s*=/);
  const rule = darkCss.slice(darkCss.indexOf('\n.update-banner {'), darkCss.indexOf('}', darkCss.indexOf('\n.update-banner {')));
  assert.ok(rule.length > 0);
  assert.doesNotMatch(rule, /position:\s*fixed/);
});

test('배너 안 닫기 버튼이 기존 dismissUpdateBanner 로 배너를 닫는다', () => {
  const button = bannerMarkup().match(/<button\b[^>]*>/g) || [];
  const dismiss = button.find((tag) => /class="[^"]*\bupdate-dismiss-btn\b/.test(tag));
  assert.ok(dismiss, '배너에 .update-dismiss-btn 이 없다');
  assert.match(dismiss, /onclick="dismissUpdateBanner\(\)"/);
  assert.match(dismiss, /aria-label="[^"]+"/);

  const banner = {style: {display: 'block'}};
  const sandbox = {
    removeVersionNotificationBadge: () => {},
    closeVersionPopup: () => assert.fail('배너 닫기는 팝업을 닫지 않는다'),
    document: {getElementById: (id) => (id === 'updateBanner' ? banner : null)},
  };
  vm.createContext(sandbox);
  vm.runInContext('var updateBannerDismissed = false;\n' + extract(main, 'dismissUpdateBanner'), sandbox);
  vm.runInContext(dismiss.match(/onclick="([^"]+)"/)[1], sandbox);
  assert.equal(banner.style.display, 'none');
  assert.equal(vm.runInContext('updateBannerDismissed', sandbox), true);
});
