// 변경 사항 패널 머리 표시 규칙.
//
// 변경이 적용된 정상 상태(PENDING_DECISION·PENDING_USER_ACK·ACCEPTED·USER_ACKED)에는 상태 배지를 그리지 않는다.
// "검증됨"·"미검증" 배지는 없다. 검증이 unverified 이고 사유가 실제로 있을 때만 요약 뒤에 " · <사유 문구>" 를 붙인다.
// 다시 불러온 과거 턴(isReplay)도 같은 규칙이다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync(require('node:path').join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');
function extract(name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name);
  // 최상위 함수는 첫 칸의 '}' 로 끝난다 — 뒤에 즉시 실행 함수가 이어져도 잘리지 않게 닫는 괄호로 자른다.
  return source.slice(start, source.indexOf('\n}', start) + 2);
}
const sandbox = {
  escapeHtml: (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/"/g, '&quot;'),
  buildTurnReviewFileSection: () => '',
};
vm.createContext(sandbox);
for (const name of ['turnReviewStatusLabel', 'turnReviewBadgeText', 'turnReviewStatusClass', 'turnReviewVerificationNote', 'buildTurnReviewHtml', 'buildTurnReviewFooterInner']) {
  vm.runInContext(extract(name), sandbox);
}

function render(review) {
  return sandbox.buildTurnReviewHtml(Object.assign(
    {turnId: 't', status: 'ACCEPTED', isFinalized: true, files: [{path: 'a'}], summary: {files: 3, additions: 64, deletions: 4}},
    review));
}
/** 머리에서 보이는 글자만 꺼낸다 — display:none 인 상태 배지는 빼고 읽는다. */
function header(review) {
  const html = render(review);
  const head = html.slice(0, html.indexOf('</div>'));
  return head.replace(/<span[^>]*display:none[^>]*>[^<]*<\/span>/g, '').replace(/<[^>]+>/g, '');
}
const unverified = (reason) => ({status: 'unverified', reason, commands: [], basis: null});

for (const status of ['PENDING_DECISION', 'PENDING_USER_ACK', 'ACCEPTED', 'USER_ACKED']) {
  test(status + ': 정상 상태에는 배지가 없다', () => {
    assert.equal(header({status}), '변경 사항3개 파일, +64 -4');
  });
}

for (const [status, label] of [['IN_PROGRESS', '진행 중'], ['ACCEPTING', '적용 중...'], ['REJECTING', '되돌리는 중...'], ['REJECTED', '되돌림'], ['FAILED', '실패']]) {
  test(status + ': 알려야 하는 상태는 배지로 남는다', () => {
    assert.equal(header({status}), '변경 사항' + label + '3개 파일, +64 -4');
  });
}

test('사유 있는 검증 실패는 요약 뒤에 붙고 원문은 툴팁에 남는다', () => {
  const reason = '검증 커맨드 실패(1회, 재시도 임계 미만): npm test';
  assert.equal(header({verification: unverified(reason)}), '변경 사항3개 파일, +64 -4 · 검증 실패');
  assert.match(render({verification: unverified(reason)}), /title="검증 커맨드 실패\(1회/);
});

for (const [reason, note] of [
  ['동일 검증 커맨드 반복 실패: npm test', '검증 반복 실패'],
  ['턴 시간 상한 도달로 강제 종료돼 검증 기회가 없었습니다', '검증 전 중단'],
  ['테스트 환경이 없어 실행할 수 없음', '검증 생략'],
]) {
  test('사유 "' + reason + '" 는 "' + note + '" 로 붙는다', () => {
    assert.equal(header({verification: unverified(reason)}), '변경 사항3개 파일, +64 -4 · ' + note);
  });
}

for (const reason of [null, '  ', '사유 미상', '판정 미완료 — 검증 확정 전에 변경사항이 발행됨 (승인 대기 등)']) {
  test('사유 없는 미검증(' + reason + ')은 아무것도 붙이지 않는다', () => {
    assert.equal(header({verification: unverified(reason)}), '변경 사항3개 파일, +64 -4');
  });
}

for (const verification of [{status: 'verified', commands: ['pytest -q']}, {status: 'not_required'}, null, undefined]) {
  test('검증 ' + JSON.stringify(verification) + ' 이면 검증 배지도 덧붙임도 없다', () => {
    const html = render({verification});
    assert.equal(header({verification}), '변경 사항3개 파일, +64 -4');
    assert.doesNotMatch(html, /검증됨|미검증/);
  });
}

test('다시 불러온 과거 턴은 배지 없이 같은 규칙을 따르고 footer 는 과거 기록 문구다', () => {
  const review = {status: 'PENDING_DECISION', isReplay: true, verification: unverified('동일 검증 커맨드 반복 실패: make')};
  assert.equal(header(review), '변경 사항3개 파일, +64 -4 · 검증 반복 실패');
  const footer = sandbox.buildTurnReviewFooterInner(Object.assign({turnId: 't', files: [{path: 'a'}]}, review));
  assert.match(footer, /과거 턴 기록 \(읽기 전용\)/);
  assert.doesNotMatch(footer, /변경됨/);
});

test('파일이 빈 정상 상태 footer 에 "변경됨" 이 남지 않는다', () => {
  assert.doesNotMatch(sandbox.buildTurnReviewFooterInner({turnId: 't', status: 'ACCEPTED', files: []}), /변경됨/);
});

for (const status of ['IN_PROGRESS', 'ACCEPTING', 'REJECTING']) {
  test('과거 턴의 진행형 상태 ' + status + ' 는 배지를 그리지 않는다', () => {
    assert.equal(header({status, isReplay: true}), '변경 사항3개 파일, +64 -4');
  });
}

for (const [status, label] of [['REJECTED', '되돌림'], ['FAILED', '실패']]) {
  test('과거 턴의 ' + status + ' 는 배지가 남는다', () => {
    assert.equal(header({status, isReplay: true}), '변경 사항' + label + '3개 파일, +64 -4');
  });
}

test('모르는 상태 값은 이스케이프해 그린다', () => {
  assert.match(render({status: '<img>'}), /&lt;img>/);
  assert.doesNotMatch(render({status: '<img>'}), /<img>/);
});
