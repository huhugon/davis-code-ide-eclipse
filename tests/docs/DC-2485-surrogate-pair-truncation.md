# DC-2485 도구 명령/결과 미리보기 말줄임 처리가 UTF-16 surrogate pair를 반으로 쪼개는 문제 수정

| 항목 | 내용 |
|---|---|
| Jira | [DC-2485](https://sk-ai-act.atlassian.net/browse/DC-2485) |
| 작성자 | skaxp-2500144 |
| 관련 PR | (push 후 생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`chatview.js`의 `truncText()`(도구 쿼리 미리보기 전반에서 공용으로 쓰이는 헬퍼)와
`chatview.render.js`의 도구 실행 결과(OUT/ERR) 미리보기 두 곳이 모두 `str.substring(0, N)`으로
"문자" 단위가 아니라 UTF-16 code unit 단위로 자른다. 이모지(😀 U+1F600)처럼 BMP 밖 문자는 2개의
code unit(surrogate pair)으로 저장되는데, 자르는 지점이 하필 그 중간이면 high surrogate만 남은
짝 없는(orphaned) surrogate가 생긴다. 브라우저가 이를 렌더링할 때 유효한 UTF-8로 표현할 수 없어
깨짐 문자(U+FFFD, �)로 치환된다. 세 곳 모두 자르는 지점(`N-1`)의 code unit이 high surrogate
(0xD800–0xDBFF)면 한 글자 앞으로 당기는 `truncateUtf16Safe` 헬퍼로 교체한다.

## 2. 사전 조건

- `chatview.js`/`chatview.render.js` 전체는 로드 시 DOM에 접근해 Node `vm` 샌드박스에서 전체
  실행이 안 되므로, `tests/tool-args-command.test.cjs`가 DOM 없이 도는 순수 함수(`truncateUtf16Safe`,
  `truncText`, `filePathBasename`)만 원본에서 추출해 함께 싣고, DOM 없이도 도는
  `chatview.render.js`의 나머지 함수(`buildToolDesc` 등)는 전체를 로드한다.
- `node --test tests/tool-args-command.test.cjs`

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 자르는 지점이 surrogate pair 중간이면 한 글자 앞으로 당긴다 | `truncateUtf16Safe('x'.repeat(46) + '😀' + 'tail', 47)` | 짝 없는 surrogate 없음, `'x'.repeat(46)`과 동일 | 회귀 | High |
| TC-02 | truncText(쿼리 미리보기)도 경계에서 안전 | `truncText('x'.repeat(76) + '😀' + 'tail', 80)` | 짝 없는 surrogate 없음 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- `truncText`는 자르기 전에 개행을 공백으로 바꾸고 trim 한다 — 이 동작은 이번 수정 범위가
  아니므로 그대로 유지했다. `truncateUtf16Safe`는 그 뒤 "몇 글자까지 자를지"만 담당한다.
- `chatview.render.js`의 도구 실행 결과(OUT/ERR) 인라인 블록 두 곳(500자·800자 한도,
  `updateInlineToolResult` 류)도 같은 패턴이라 `truncateUtf16Safe`로 교체했지만, 둘 다
  `document.getElementById` 등 DOM 갱신 코드 안에 있어 이 레포의 현재 JS 테스트 인프라(DOM 없는
  Node `vm` 샌드박스)로는 직접 단위 테스트할 수 없다 — `truncateUtf16Safe` 자체의 정확성은
  TC-01~02로 보장되고, 두 호출부는 코드 리뷰로 확인했다(기존에도 같은 이유로 DOM 의존 경로는
  단위 테스트 대상에서 빠져 있었다 — `tool-args-command.test.cjs` 상단 주석 참고).
- VSCode(`buildToolDesc.ts`)·IntelliJ(`chatcontent.html`)에도 같은 원인·같은 수정 패턴이
  적용됨 — 해당 레포 관점 문서는 각 레포의 `tests/docs/DC-2485-surrogate-pair-truncation.md`.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `tests/tool-args-command.test.cjs` — `truncateUtf16Safe — 자르는 지점이 surrogate pair 중간이면 한 글자 앞으로 당긴다` |
| TC-02 | 같은 파일 — `truncText — 쿼리 미리보기도 이모지 경계에서 깨짐 문자가 안 남는다` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~02 | ✅ Pass | `tests/tool-args-command.test.cjs`(9 테스트) 재실행해 회귀 없음 확인 |
