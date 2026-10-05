// 변경 사항 패널의 검증 사유 문구를 Runtime 골든 사례로 시험한다.
//
// 사례 파일(checkpoint.verification_reasons.cases.json)은 Runtime 이 자기 사유 생성 코드에서 만든 정본의 사본이다.
// Runtime 문구가 바뀌면 동기화 PR 에서 이 시험이 깨진다 — 사례 파일을 고치지 말고 turnReviewVerificationNote 를 맞춘다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8');
const start = source.indexOf('function turnReviewVerificationNote(');
assert.ok(start >= 0, 'turnReviewVerificationNote');
const sandbox = {};
vm.createContext(sandbox);
vm.runInContext(source.slice(start, source.indexOf('\n}', start) + 2), sandbox);

const {cases} = JSON.parse(fs.readFileSync(path.join(__dirname,
  '../davis-code-ide-plugin/src/test/resources/protocol_fixtures/checkpoint.verification_reasons.cases.json'), 'utf8'));

test('사례가 비어 있지 않다', () => {
  assert.ok(cases.length > 0);
});

for (const c of cases) {
  test(c.name, () => {
    // expectedNote 가 null 이면 붙이지 않는다 — 이 함수는 빈 문자열로 답한다.
    assert.equal(sandbox.turnReviewVerificationNote(c.verification), c.expectedNote ?? '');
  });
}
