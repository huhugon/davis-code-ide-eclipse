'use strict';
/* bypass 권한 모드 — 웹뷰 쪽 계약:
 * - Runtime 이 허용한다고 알릴 때만 선택지·순환에 들어가고, 선택은 Java·Runtime 으로 전달
 * - 웹뷰에 확인 패널은 없다: 진입 확인(책임 확인)은 Java 쪽 네이티브 다이얼로그가
 *   프로세스(IDE 세션)당 한 번 받는다 — 웹뷰는 거부(davisOnPermissionModeRejected)를
 *   받아 화면을 되돌리는 역할만 한다.
 * - 순환(Shift+Tab)에서 보낸 bypass 전환의 확인이 거절되면 bypass 자리를 건너뜀
 * - 런타임 거부(reason)가 오면 Runtime 이 확정한 모드로 표시를 되돌리고 사유 안내 유지
 */

const fs = require('fs');
const path = require('path');
const vm = require('vm');
const assert = require('node:assert/strict');
const { test, beforeEach } = require('node:test');

const main = fs.readFileSync(
    path.join(__dirname, '..', 'davis-code-ide-plugin', 'web', 'js', 'chatview.js'), 'utf8');
const html = fs.readFileSync(
    path.join(__dirname, '..', 'davis-code-ide-plugin', 'web', 'html', 'chatview.html'), 'utf8');

// ── chatview.js 에서 권한 모드 영역만 추출 (의존성 격리) ─────────────────────────────

function extract(src, start, end) {
    const i = src.indexOf(start);
    if (i < 0) throw new Error('start not found: ' + start);
    const j = end === undefined ? src.length : src.indexOf(end, i);
    if (end !== undefined && j < 0) throw new Error('end not found: ' + end);
    return src.slice(i, j).replace(/\s+$/, '');
}

const permSlice = extract(main, 'var PERMISSION_MODE_META', 'function togglePermissionModePopup');
const toggleFn = extract(main, 'function togglePermissionModePopup', 'function selectPermissionModeFromMenu');
const selectFromMenuFn = extract(main, 'function selectPermissionModeFromMenu', 'function selectPermissionMode(');
const selectFn = extract(main, 'function selectPermissionMode(', 'function cyclePermissionMode');
const cycleFn = extract(main, 'function cyclePermissionMode', 'window.davisOnPermissionModeChanged = function');
const changedFn = extract(main, 'window.davisOnPermissionModeChanged = function', 'function dismissPermissionModePopup');
const dismissFn = extract(main, 'function dismissPermissionModePopup');

// ── 가벼운 DOM stub ───────────────────────────────────────────────────────────────

const MODES = ['default', 'plan', 'acceptEdits', 'bypassPermissions'];
const els = {};
for (const id of [
    'permissionModePopup', 'permission-mode-btn', 'permission-mode-icon',
    'permission-mode-label', 'permission-mode-option-bypass', 'input-container',
    // setModeNotice·setBypassBanner 가 만든 뒤 다시 찾는 요소 — 미리 두면
    // parentNode 없는 stub 에서도 텍스트 상태가 검증된다
    'mode-notice', 'bypass-banner',
]) {
    els[id] = mkEl(id);
}
for (const m of MODES) {
    const opt = mkEl('opt-' + m);
    opt.attrs = { 'data-mode': m };
    opt.setAttribute = (k, v) => { opt.attrs[k] = v; };
    opt.getAttribute = (k) => opt.attrs[k];
    opt.check = mkEl('check-' + m);
    opt.querySelector = (sel) => sel === '.permission-mode-check' ? opt.check : null;
    els['opt-' + m] = opt;
}

function mkEl(id) {
    const set = new Set();
    return {
        id,
        attrs: {},
        textContent: '',
        className: '',
        style: { display: '', visibility: '' },
        children: [],
        parentNode: null,
        classList: {
            add: (...c) => c.forEach((x) => set.add(x)),
            remove: (...c) => c.forEach((x) => set.delete(x)),
            contains: (c) => set.has(c),
            clear: () => set.clear(),
        },
    };
}

function makeDom() {
    const document = {
        getElementById: (id) => els[id] || null,
        querySelectorAll: (sel) => sel === '#permissionModePopup .permission-mode-option'
            ? MODES.map((m) => els['opt-' + m])
            : [],
        createElement: (tag) => mkEl('dynamic-' + tag),
        addEventListener: () => {},
    };
    return { document };
}

// ── 샌드박스 ─────────────────────────────────────────────────────────────────────

let sandbox, sent;

function makeSandbox() {
    sent = [];
    for (const id of Object.keys(els)) {
        // 마크업에서 bypass 옵션은 display:none 으로 시작한다
        els[id].style.display = id === 'permission-mode-option-bypass' ? 'none' : '';
        els[id].style.visibility = '';
        els[id].classList.clear();
        els[id].textContent = '';
        els[id].className = '';
    }
    const sb = {
        console,
        setTimeout: () => 0,
        davisSetPermissionMode: (m) => { sent.push(m); },
    };
    sb.window = sb;
    sb.document = makeDom().document;
    vm.createContext(sb);
    vm.runInContext('function updateCodeActionButtonState() { /* stub */ }', sb);
    vm.runInContext([permSlice, toggleFn, selectFromMenuFn, selectFn, cycleFn, changedFn, dismissFn].join('\n'), sb);
    return sb;
}

beforeEach(() => {
    sandbox = makeSandbox();
});

// ── 순환·선택 ─────────────────────────────────────────────────────────────────────

test('허용 안 되면 순환에 bypass 가 없다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(false);
        var o1 = permissionModeOrder();
        window.davisOnBypassAllowedChanged(true);
        var o2 = permissionModeOrder();
        window.__o1 = o1; window.__o2 = o2;
    `, sandbox);
    // vm 컨텍스트 배열은 프로토 타입이 달라 호스트에서 Array.from 으로 바꾼다
    assert.deepEqual(Array.from(sandbox.__o1), ['default', 'plan', 'acceptEdits']);
    assert.deepEqual(Array.from(sandbox.__o2), ['default', 'plan', 'acceptEdits', 'bypassPermissions']);
});

test('허용 안되면 옵션이 숨겨지고, 허용되면 보인다', () => {
    assert.equal(els['permission-mode-option-bypass'].style.display, 'none', '기본(알 수 없음)은 숨김');
    vm.runInContext('window.davisOnBypassAllowedChanged(true);', sandbox);
    assert.equal(els['permission-mode-option-bypass'].style.display, '');
    vm.runInContext('window.davisOnBypassAllowedChanged(false);', sandbox);
    assert.equal(els['permission-mode-option-bypass'].style.display, 'none');
});

test('허용 안 된 채 직접 선택을 불러도 전환이 안 된다', () => {
    vm.runInContext("selectPermissionMode('bypassPermissions');", sandbox);
    assert.equal(sent.length, 0);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'default');
});

test('허용되면 bypass 선택은 바로 Runtime 으로 전환을 보낸다', () => {
    // 진입 확인은 Java 쪽(SetPermissionModeFunction) 네이티브 다이얼로그가 담당한다 —
    // 웹뷰는 선택을 막지 않고 전달만 한다.
    vm.runInContext("window.davisOnBypassAllowedChanged(true);\nselectPermissionMode('bypassPermissions');", sandbox);
    assert.deepEqual(sent, ['bypassPermissions']);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'bypassPermissions');
});

test('허용이 꺼지면 표시만 바꾸지 않고 전환을 실제로 보낸다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('bypassPermissions');
        window.davisOnBypassAllowedChanged(false);
    `, sandbox);
    assert.deepEqual(sent, ['default']);
});

test('bypass가 아니면 전환을 보내지 않는다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('bypassPermissions');
        selectPermissionModeFromMenu('plan');
    `, sandbox);
    assert.deepEqual(sent, ['plan']);
});

// ── 거부 처리 ─────────────────────────────────────────────────────────────────────

test('거절 시 Runtime 이 확정한 모드로 되돌린다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('plan');
        selectPermissionModeFromMenu('bypassPermissions');
        window.davisOnPermissionModeRejected('runtime_error', '모드 변경 실패');
    `, sandbox);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'plan');
});

test('거절 이유는 되돌린 뒤에도 그대로 남는다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('plan');
        selectPermissionModeFromMenu('bypassPermissions');
        window.davisOnPermissionModeRejected('runtime_error', '관리자가 거부했습니다: push 금지');
    `, sandbox);
    assert.equal(els['mode-notice'].textContent, '관리자가 거부했습니다: push 금지');
});

test('bypass_not_allowed 거절이면 선택지를 숨긴다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('default');
        window.davisOnPermissionModeRejected('bypass_not_allowed', '허용되지 않은 프로젝트');
    `, sandbox);
    assert.equal(els['permission-mode-option-bypass'].style.display, 'none');
    assert.equal(vm.runInContext('bypassAllowed', sandbox), false);
});

test('진입 확인 거절(bypass_confirm_declined)이면 확정 모드로 되돌린다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('plan');
        selectPermissionModeFromMenu('bypassPermissions');
        window.davisOnPermissionModeRejected('bypass_confirm_declined', 'bypass 사용을 확인하지 않았습니다.');
    `, sandbox);
    assert.deepEqual(sent, ['bypassPermissions']);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'plan');
});

test('순환에서 보낸 bypass 의 확인 거절은 bypass 자리를 건너뛰고 다음 모드로 간다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('acceptEdits');
        cyclePermissionMode();
        window.davisOnPermissionModeRejected('bypass_confirm_declined', 'bypass 사용을 확인하지 않았습니다.');
    `, sandbox);
    // acceptEdits →(순환)bypass →(거절)다음 자리 default
    assert.deepEqual(sent, ['bypassPermissions', 'default']);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'default');
});

test('메뉴에서 보낸 거절이면 모드를 움직이지 않는다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('acceptEdits');
        selectPermissionModeFromMenu('bypassPermissions');
        window.davisOnPermissionModeRejected('bypass_confirm_declined', '확인하지 않음');
    `, sandbox);
    assert.deepEqual(sent, ['bypassPermissions']);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'acceptEdits');
});

test('다른 모드를 고르면 순환 기록이 사라진다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('acceptEdits');
        cyclePermissionMode();
        selectPermissionModeFromMenu('plan');
        window.davisOnPermissionModeRejected('bypass_confirm_declined', '늦게 도착한 거절');
    `, sandbox);
    // 순환 기록 지워졌으므로 '순환 거절' 처리가 아니라 확정 모드로 되돌린다
    assert.deepEqual(sent, ['bypassPermissions', 'plan']);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'acceptEdits');
});

test('허용이 꺼져도 확인 중인 전환이면 선택지만 숨기고 모드는 유지한다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('plan');
        window.davisOnBypassAllowedChanged(false);
    `, sandbox);
    assert.equal(els['permission-mode-option-bypass'].style.display, 'none');
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'plan');
    assert.equal(sent.length, 0);
});

// ── 팝업 ──────────────────────────────────────────────────────────────────────────

test('Esc·바깥 클릭은 팝업만 닫는다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('acceptEdits');
        togglePermissionModePopup();
        dismissPermissionModePopup();
    `, sandbox);
    assert.equal(els['permissionModePopup'].style.display, 'none');
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'acceptEdits');
});

test('허용되면 켜져 있다가도 모드는 그대로 — 선택지만 열린다', () => {
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        window.davisOnPermissionModeChanged('bypassPermissions');
        window.davisOnBypassAllowedChanged(true);
    `, sandbox);
    assert.equal(vm.runInContext('currentPermissionMode', sandbox), 'bypassPermissions');
    assert.equal(els['permission-mode-option-bypass'].style.display, '');
});

test('띠(banner)·안내(notice)는 입력창 안에 들어가지 않는다', () => {
    const before = els['input-container'].children.length;
    vm.runInContext(`
        window.davisOnBypassAllowedChanged(true);
        selectPermissionMode('bypassPermissions');
    `, sandbox);
    // 스택에 parentNode 가 없는 stub 이라 끼우기가 실패(=안 함) — 어쨌든 input-container 안에는 못 들어간다
    assert.equal(els['input-container'].children.length, before);
});

// ── 마크업·스타일 ─────────────────────────────────────────────────────────────────

test('확인 패널 마크업은 제거됐다 — 진입 확인은 Java 쪽 네이티브 다이얼로그가 맡는다', () => {
    assert.ok(!html.includes('id="bypass-confirm"'), 'bypass-confirm 패널이 남아 있다');
    assert.ok(!html.includes('acceptBypassConfirm'), 'acceptBypassConfirm 참조가 남아 있다');
    assert.ok(!main.includes('bypassAcknowledged'), '웹뷰 확인 기록이 남아 있다');
});

test('메뉴 항목은 전용 진입점을 호출한다', () => {
    for (const m of MODES) {
        assert.ok(html.includes(`onclick="selectPermissionModeFromMenu('${m}')"`), `${m} 메뉴 항목 없음`);
    }
    assert.ok(!/onclick="selectPermissionMode\(/.test(html), '메뉴가 전용 진입점을 안 쓴다');
});

test('띠와 안내의 좌우 여백은 입력창과 같다', () => {
    // 입력창 밖 형제로 붙으므로 좌우 여백을 맞추지 않으면 가장자리가 어긋난다.
    const cssDir = path.join(__dirname, '..', 'davis-code-ide-plugin', 'web', 'css');
    const base = fs.readFileSync(path.join(cssDir, 'chatview.base.css'), 'utf8');
    for (const selector of ['.bypass-banner', '.mode-notice']) {
        const start = base.indexOf(selector + ' {');
        assert.ok(start >= 0, selector);
        const block = base.slice(start, base.indexOf('}', start));
        assert.ok(block.includes('margin: 8px 12px 0;'), selector);
    }
    const dark = fs.readFileSync(path.join(cssDir, 'chatview.css'), 'utf8');
    const light = fs.readFileSync(path.join(cssDir, 'chatview.light.css'), 'utf8');
    // 구조는 base 한 곳에만 둔다 — 테마 파일에 두면 반대 테마에서 조용히 빠진다.
    for (const theme of [dark, light]) {
        for (const selector of ['.bypass-banner', '.mode-notice']) {
            const start = theme.indexOf(selector + ' {');
            assert.ok(start >= 0, selector);
            assert.ok(!theme.slice(start, theme.indexOf('}', start)).includes('margin'), selector);
        }
    }
});
