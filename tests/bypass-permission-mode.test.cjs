// bypass 권한 모드 — 선택지 노출·순환·처음 켤 때 확인.
//
// 핀하는 계약:
//  - bypass 는 Runtime 이 허용했다고 알릴 때만 선택지에 보인다
//  - 순환도 같은 목록을 따르고, 목록에 없는 모드에서 돌면 맨 앞으로 간다
//  - 처음 켤 때 확인을 받고, 확인해야 전환된다 — 취소하면 모드가 그대로다
//  - 허용이 꺼지면 선택지를 감추고 표시를 기본 모드로 되돌린다
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const web = path.join(__dirname, '../davis-code-ide-plugin/web');
const main = fs.readFileSync(path.join(web, 'js/chatview.js'), 'utf8').replace(/\r\n/g, '\n');

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  return source.slice(start, source.indexOf('\n}', start) + 2);
}

/** 모드 함수가 쓰는 만큼만 흉내 낸 요소. */
function fakeElement(id) {
  return {
    id: id || '',
    className: '',
    style: {},
    textContent: '',
    attrs: {},
    classes: new Set(),
    classList: {
      add(...names) { names.forEach((n) => this._owner.classes.add(n)); },
      remove(...names) { names.forEach((n) => this._owner.classes.delete(n)); },
      toggle(name, on) { if (on) this._owner.classes.add(name); else this._owner.classes.delete(name); },
    },
    setAttribute(k, v) { this.attrs[k] = v; },
    getAttribute(k) { return this.attrs[k]; },
    focused: false,
    focus() { this.focused = true; },
    // 선택자를 구분한다 — 확인·취소 버튼을 같은 요소로 돌려주면 초점 시험이 늘 통과한다.
    querySelector(selector) {
      this._children = this._children || {};
      return this._children[selector] || (this._children[selector] = fakeElement(selector));
    },
    insertBefore(child) { this.children.push(child); return child; },
    removeChild(child) { this.children = this.children.filter((c) => c !== child); },
    children: [],
    firstChild: null,
  };
}

function makeContext() {
  const els = {
    'input-container': fakeElement('input-container'),
    'permission-mode-icon': fakeElement(),
    'permission-mode-label': fakeElement(),
    'permission-mode-btn': fakeElement(),
    'permissionModePopup': fakeElement(),
    'permission-mode-option-bypass': fakeElement(),
    'bypass-confirm': fakeElement(),
  };
  Object.values(els).forEach((el) => { el.classList._owner = el; });
  // 띠·안내는 입력창 밖(바로 위)에 붙는다 — 실물처럼 부모를 두고, 붙은 요소를 id 로 찾게 한다.
  const inputParent = {
    insertBefore(el) {
      el.parentNode = inputParent;
      els[el.id] = el;
      return el;
    },
    removeChild(el) {
      delete els[el.id];
      el.parentNode = null;
      return el;
    },
  };
  els['input-container'].parentNode = inputParent;
  // 실제 마크업의 초기 상태 — 팝업·확인 창은 닫혀 있고 bypass 선택지는 숨겨져 있다.
  els['permissionModePopup'].style.display = 'none';
  els['bypass-confirm'].style.display = 'none';
  els['permission-mode-option-bypass'].style.display = 'none';

  const sent = [];
  const sandbox = {
    window: {},
    document: {
      getElementById: (id) => els[id] || null,
      querySelectorAll: () => [],
      createElement: (tag) => fakeElement(tag),
    },
    davisSetPermissionMode: (mode) => sent.push(mode),
    updateCodeActionButtonState: () => {},
    console,
  };
  sandbox.globalThis = sandbox;
  vm.createContext(sandbox);

  // davisOnPermissionModeChanged 는 함수 선언이 아니라 window 대입이라 이름으로 못 뽑는다 —
  // 그 블록까지 범위로 들인다.
  const changedStart = main.indexOf('window.davisOnPermissionModeChanged = function(mode');
  assert.ok(changedStart >= 0, 'davisOnPermissionModeChanged');
  const changedEnd = main.indexOf('\n};', changedStart) + 3;
  vm.runInContext('var bypassConfirmFromCycle = false;', sandbox);
  const src = [
    extract(main, 'insertAboveInputContainer'),
    main.slice(main.indexOf('var PERMISSION_MODE_META'), main.indexOf('function togglePermissionModePopup')),
    extract(main, 'selectPermissionModeFromMenu'),
    extract(main, 'selectPermissionMode'),
    extract(main, 'cyclePermissionMode'),
    extract(main, 'dismissPermissionModePopup'),
    extract(main, 'togglePermissionModePopup'),
    main.slice(changedStart, changedEnd),
  ].join('\n');
  vm.runInContext(src, sandbox);
  return {sandbox, els, sent};
}

test('허용되지 않으면 bypass 는 순환에 없다', () => {
  const {sandbox} = makeContext();
  assert.deepEqual(Array.from(sandbox.permissionModeOrder()), ['default', 'plan', 'acceptEdits']);
});

test('허용되면 순환 맨 뒤에 붙는다', () => {
  const {sandbox} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  assert.deepEqual(Array.from(sandbox.permissionModeOrder()),
    ['default', 'plan', 'acceptEdits', 'bypassPermissions']);
});

test('허용되면 선택지가 보이고, 꺼지면 감춘다', () => {
  const {sandbox, els} = makeContext();

  sandbox.window.davisOnBypassAllowedChanged(true);
  assert.equal(els['permission-mode-option-bypass'].style.display, '');

  sandbox.window.davisOnBypassAllowedChanged(false);
  assert.equal(els['permission-mode-option-bypass'].style.display, 'none');
});

test('허용이 꺼지면 표시만 바꾸지 않고 전환을 실제로 보낸다', () => {
  // 표시만 바꾸면 Runtime 은 아직 bypass 인데 화면은 기본 모드로 보인다 — 승인 없이
  // 실행되는 쪽으로 어긋난다.
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('bypassPermissions');
  sent.length = 0;

  sandbox.window.davisOnBypassAllowedChanged(false);

  assert.deepEqual(Array.from(sent), ['default']);
  // Runtime 이 확정하기 전까지 표시는 그대로다.
  assert.equal(sandbox.currentPermissionMode, 'bypassPermissions');

  sandbox.window.davisOnPermissionModeChanged('default');
  assert.equal(sandbox.currentPermissionMode, 'default');
});

test('bypass 가 아니었으면 전환을 보내지 않는다', () => {
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('plan');
  sent.length = 0;

  sandbox.window.davisOnBypassAllowedChanged(false);

  assert.deepEqual(Array.from(sent), []);
  assert.equal(sandbox.currentPermissionMode, 'plan');
});

test('처음 켤 때 확인을 받고, 확인 전에는 전환하지 않는다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);

  sandbox.selectPermissionMode('bypassPermissions');

  assert.equal(els['bypass-confirm'].style.display, '');
  assert.equal(sandbox.currentPermissionMode, 'default');
  assert.deepEqual(sent, []);
});

test('확인하면 전환하고 Runtime 에 보낸다', () => {
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.selectPermissionMode('bypassPermissions');

  sandbox.acceptBypassConfirm();

  assert.equal(sandbox.currentPermissionMode, 'bypassPermissions');
  assert.deepEqual(sent, ['bypassPermissions']);
});

test('메뉴에서 거절하면 모드가 그대로다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.selectPermissionMode('bypassPermissions');

  sandbox.cancelBypassConfirm();

  assert.equal(els['bypass-confirm'].style.display, 'none');
  assert.equal(sandbox.currentPermissionMode, 'default');
  assert.deepEqual(Array.from(sent), []);
});

test('순환에서 거절하면 bypass 자리를 건너뛰어 다음 모드로 넘긴다', () => {
  // 제자리에 두면 자동수락에서 Shift+Tab 을 눌러도 확인 창만 다시 떠, bypass 를
  // 받아들이지 않는 한 기본·계획으로 갈 수 없다.
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();
  sent.length = 0;

  sandbox.cancelBypassConfirm();

  assert.deepEqual(Array.from(sent), ['default']);
  assert.equal(sandbox.currentPermissionMode, 'default');
});

test('거절은 확인 기록을 남기지 않는다 — 다음 바퀴에서 다시 묻는다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();
  sandbox.cancelBypassConfirm();
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sent.length = 0;

  sandbox.cyclePermissionMode();

  assert.deepEqual(Array.from(sent), []);
  assert.equal(els['bypass-confirm'].style.display, '');
});

test('허용되지 않으면 직접 불러도 전환하지 않는다', () => {
  const {sandbox, sent} = makeContext();

  sandbox.selectPermissionMode('bypassPermissions');

  assert.equal(sandbox.currentPermissionMode, 'default');
  assert.deepEqual(sent, []);
});

test('목록에 없는 모드에서 순환하면 맨 앞으로 간다', () => {
  const {sandbox} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.selectPermissionMode('bypassPermissions');
  sandbox.acceptBypassConfirm();

  // 관리자가 허용을 껐고 Runtime 이 기본 모드로 확정했다 — 그 뒤 순환은 맨 앞부터다.
  sandbox.window.davisOnBypassAllowedChanged(false);
  sandbox.window.davisOnPermissionModeChanged('default');

  assert.equal(sandbox.currentPermissionMode, 'default');
  assert.deepEqual(Array.from(sandbox.permissionModeOrder()), ['default', 'plan', 'acceptEdits']);
});

test('Shift+Tab 순환으로 bypass 에 닿아도 확인을 받고, 확인 창이 보이게 팝업을 연다', () => {
  // 확인 창은 모드 팝업 안에 있다 — 팝업을 열지 않으면 확인 창이 보이지 않고 전환도 되지
  // 않아 아무 일도 없는 것처럼 보인다.
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');

  sandbox.cyclePermissionMode();

  assert.equal(els['bypass-confirm'].style.display, '');
  assert.equal(els['permissionModePopup'].style.display, '');
  assert.equal(sandbox.currentPermissionMode, 'acceptEdits');
  assert.deepEqual(sent, []);
});

test('확인 창이 열리면 거절 쪽에 초점이 간다', () => {
  const {sandbox, els} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);

  sandbox.selectPermissionMode('bypassPermissions');

  assert.equal(els['bypass-confirm'].querySelector('.bypass-confirm-cancel').focused, true);
  // 켜기 버튼에는 초점이 가지 않는다 — Enter 가 바로 켜면 안 된다.
  assert.equal(els['bypass-confirm'].querySelector('.bypass-confirm-ok').focused, false);
});

test('bypass 에서 벗어나면 확인 기록을 지워 다시 묻는다', () => {
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.selectPermissionMode('bypassPermissions');
  sandbox.acceptBypassConfirm();
  sandbox.window.davisOnPermissionModeChanged('bypassPermissions');

  sandbox.window.davisOnPermissionModeChanged('plan');
  sent.length = 0;
  sandbox.selectPermissionMode('bypassPermissions');

  assert.deepEqual(sent, []);
  assert.equal(sandbox.currentPermissionMode, 'plan');
});

test('거부는 Runtime 이 확정한 모드로 되돌린다', () => {
  const {sandbox} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('plan');

  sandbox.window.davisOnPermissionModeRejected('bypass_not_allowed', '쓸 수 없습니다');

  assert.equal(sandbox.currentPermissionMode, 'plan');
});

test('Esc·바깥 클릭도 거절이다 — 순환으로 들어왔으면 다음 모드로 넘긴다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();
  sent.length = 0;

  sandbox.dismissPermissionModePopup();

  assert.deepEqual(Array.from(sent), ['default']);
  assert.equal(sandbox.currentPermissionMode, 'default');
  assert.equal(els['bypass-confirm'].style.display, 'none');
});

test('확인 창이 없으면 팝업만 닫는다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  els['permissionModePopup'].style.display = '';
  sent.length = 0;

  sandbox.dismissPermissionModePopup();

  assert.deepEqual(Array.from(sent), []);
  assert.equal(sandbox.currentPermissionMode, 'acceptEdits');
  assert.equal(els['permissionModePopup'].style.display, 'none');
});

test('허용이 켜져도 모드는 그대로다 — 선택지만 열린다', () => {
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnPermissionModeChanged('plan');
  sent.length = 0;

  sandbox.window.davisOnBypassAllowedChanged(true);

  assert.equal(sandbox.currentPermissionMode, 'plan');
  assert.deepEqual(Array.from(sent), []);
});

test('허용이 꺼지면 확인 기록을 지운다 — 다시 켤 때 또 묻는다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.selectPermissionMode('bypassPermissions');
  sandbox.acceptBypassConfirm();          // 여기서 확인 기록이 남는다
  sandbox.window.davisOnPermissionModeChanged('bypassPermissions');

  sandbox.window.davisOnBypassAllowedChanged(false);
  sandbox.window.davisOnPermissionModeChanged('default');
  sandbox.window.davisOnBypassAllowedChanged(true);
  sent.length = 0;

  sandbox.selectPermissionMode('bypassPermissions');

  assert.deepEqual(Array.from(sent), []);                       // 바로 켜지지 않는다
  assert.equal(els['bypass-confirm'].style.display, '');        // 다시 묻는다
});

test('거부 사유는 되돌린 뒤에도 남는다', () => {
  // 되돌리기가 안내를 지우면 사용자가 사유를 읽기 전에 사라진다.
  const {sandbox, els} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('plan');

  sandbox.window.davisOnPermissionModeRejected('bypass_not_allowed', '이 프로젝트에서는 쓸 수 없습니다');

  assert.equal(sandbox.currentPermissionMode, 'plan');
  assert.equal(els['mode-notice'].textContent, '이 프로젝트에서는 쓸 수 없습니다');
});

test('띠와 안내는 입력창 밖에 붙는다 — 2겹 입력 구조를 건드리지 않는다', () => {
  const {sandbox, els} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);

  sandbox.window.davisOnPermissionModeChanged('bypassPermissions');
  sandbox.setModeNotice('안내');

  assert.equal(els['input-container'].children.length, 0);
  assert.ok(els['bypass-banner']);
  assert.ok(els['mode-notice']);
});

test('확인 창이 떠 있을 때 다른 모드를 고르면 그 모드가 남는다', () => {
  // 확인 창을 남겨 두면 나중에 그것을 닫을 때 순환 거절로 읽혀 방금 고른 모드가 사라진다.
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();                 // 확인 창이 뜬다
  sent.length = 0;

  sandbox.selectPermissionMode('plan');

  assert.deepEqual(Array.from(sent), ['plan']);
  assert.equal(els['bypass-confirm'].style.display, 'none');

  // 그 뒤 팝업을 닫아도 plan 이 그대로다.
  sandbox.dismissPermissionModePopup();
  assert.deepEqual(Array.from(sent), ['plan']);
  assert.equal(sandbox.currentPermissionMode, 'plan');
});

test('허용이 켜져도 bypass 표시와 확인 기록은 그대로다', () => {
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.selectPermissionMode('bypassPermissions');
  sandbox.acceptBypassConfirm();
  sandbox.window.davisOnPermissionModeChanged('bypassPermissions');
  sent.length = 0;

  sandbox.window.davisOnBypassAllowedChanged(true);

  assert.equal(sandbox.currentPermissionMode, 'bypassPermissions');
  assert.deepEqual(Array.from(sent), []);
  // 확인 기록이 남아 있어 다시 고를 때 묻지 않는다.
  sandbox.window.davisOnPermissionModeChanged('plan');
  sandbox.window.davisOnPermissionModeChanged('bypassPermissions');
});

test('확인 중 허용이 꺼지면 창만 접고 모드는 그대로다', () => {
  // 사용자가 고른 것이 아니라 관리자가 끈 것이다 — 확정된 모드를 조용히 바꾸지 않는다.
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();
  sent.length = 0;

  sandbox.window.davisOnBypassAllowedChanged(false);

  assert.deepEqual(Array.from(sent), []);
  assert.equal(sandbox.currentPermissionMode, 'acceptEdits');
  assert.equal(els['bypass-confirm'].style.display, 'none');

  sandbox.cancelBypassConfirm();
  assert.deepEqual(Array.from(sent), []);
});

test('팝업을 토글로 닫으면 확인 창과 순환 표시를 함께 지운다', () => {
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();
  sent.length = 0;

  sandbox.togglePermissionModePopup();            // 모드 버튼으로 닫는다

  assert.equal(els['bypass-confirm'].style.display, 'none');
  sandbox.selectPermissionMode('bypassPermissions');
  sandbox.cancelBypassConfirm();
  assert.deepEqual(Array.from(sent), []);
  assert.equal(sandbox.currentPermissionMode, 'acceptEdits');
});

test('메뉴 항목은 전용 진입점을 부른다', () => {
  // 순환 표시를 지우는 자리라 markup 이 이 함수를 가리켜야 의미가 있다.
  const html = fs.readFileSync(path.join(web, 'html/chatview.html'), 'utf8');
  for (const mode of ['default', 'plan', 'acceptEdits', 'bypassPermissions']) {
    assert.ok(html.includes("onclick=\"selectPermissionModeFromMenu('" + mode + "')\""), mode);
  }
  assert.ok(!html.includes('onclick="selectPermissionMode(\''));
});

test('순환 확인 중 메뉴에서 bypass 를 다시 눌러도 순환 거절로 읽히지 않는다', () => {
  // 메뉴로 다시 고른 것이 마지막 조작이다 — Esc 로 닫았다고 모드가 넘어가면 안 된다.
  const {sandbox, els, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();                 // 순환으로 확인 창이 뜬다
  sent.length = 0;

  sandbox.selectPermissionModeFromMenu('bypassPermissions');   // 메뉴에서 다시 누른다
  assert.equal(els['bypass-confirm'].style.display, '');
  assert.deepEqual(Array.from(sent), []);

  sandbox.dismissPermissionModePopup();          // Esc·바깥 클릭

  assert.deepEqual(Array.from(sent), []);
  assert.equal(sandbox.currentPermissionMode, 'acceptEdits');
  assert.equal(els['bypass-confirm'].style.display, 'none');
});

test('메뉴 진입점을 거쳐도 순환 거절은 그대로 다음 모드로 넘긴다', () => {
  // 순환은 표시를 세운 직후 selectPermissionMode 를 부른다 — 그 경로가 지워지면 안 된다.
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('acceptEdits');
  sandbox.cyclePermissionMode();
  sent.length = 0;

  sandbox.cancelBypassConfirm();

  assert.deepEqual(Array.from(sent), ['default']);
});

test('허용 꺼짐 판정은 확정 모드로 한다', () => {
  // 보냈지만 아직 확정되지 않은 값으로 판정하면, 확정된 다른 모드를 기본으로 바꿔 버린다.
  const {sandbox, sent} = makeContext();
  sandbox.window.davisOnBypassAllowedChanged(true);
  sandbox.window.davisOnPermissionModeChanged('plan');   // 확정 모드 = plan
  sandbox.selectPermissionModeFromMenu('bypassPermissions');
  sandbox.acceptBypassConfirm();                         // 표시만 bypass — 확정은 아직 plan
  assert.deepEqual(Array.from(sent), ['bypassPermissions']);
  sent.length = 0;

  sandbox.window.davisOnBypassAllowedChanged(false);

  assert.deepEqual(Array.from(sent), []);
  assert.equal(sandbox.currentPermissionMode, 'bypassPermissions');
});

test('띠와 안내의 좌우 여백은 입력창과 같다', () => {
  // 입력창 밖 형제로 붙으므로 좌우 여백을 맞추지 않으면 가장자리가 어긋난다.
  const base = fs.readFileSync(path.join(web, 'css/chatview.base.css'), 'utf8');
  for (const selector of ['.bypass-banner', '.mode-notice']) {
    const start = base.indexOf(selector + ' {');
    assert.ok(start >= 0, selector);
    const block = base.slice(start, base.indexOf('}', start));
    assert.ok(block.includes('margin: 8px 12px 0;'), selector);
  }
  const dark = fs.readFileSync(path.join(web, 'css/chatview.css'), 'utf8');
  const light = fs.readFileSync(path.join(web, 'css/chatview.light.css'), 'utf8');
  // 구조는 base 한 곳에만 둔다 — 테마 파일에 두면 반대 테마에서 조용히 빠진다.
  for (const theme of [dark, light]) {
    for (const selector of ['.bypass-banner', '.mode-notice']) {
      const start = theme.indexOf(selector + ' {');
      assert.ok(start >= 0, selector);
      assert.ok(!theme.slice(start, theme.indexOf('}', start)).includes('margin'), selector);
    }
  }
});
