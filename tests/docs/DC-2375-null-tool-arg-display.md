# DC-2375 도구 카드 인자가 null이면 리터럴 "null" 대신 빈 값으로 처리

| 항목 | 내용 |
|---|---|
| Jira | [DC-2375](https://sk-ai-act.atlassian.net/browse/DC-2375) |
| 작성자 | skaxp-2500144 |
| 관련 PR | (push 후 생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

도구 호출 카드에서 `file_path`/`command` 값이 JSON `null`로 온 경우, 실제 경로/명령어 자리에
리터럴 문자열 `"null"`이 표시되는 문제를 고친다. `chatview.render.js`의 `extractToolArg`가
"필드 자체가 없음"(정규식 폴백 필요)과 "필드는 있지만 문자열이 아님"(폴백하면 안 됨)을 구분하지
못한 게 원인이었다 — VSCode `buildToolDesc.ts`의 동일 함수와 같은 결함, 같은 수정 패턴.

## 2. 사전 조건

- 별도 실행 환경 없이 순수 함수 단위 테스트로 검증 (`node --test tests/tool-args-command.test.cjs`).
  `chatview.render.js`를 `vm` 샌드박스에 로드해 DOM 의존 없이 함수만 검증한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | file_path가 null이면 빈 값 | `extractToolArg(JSON.stringify({file_path:null}), 'file_path')`, `buildToolDesc('read_file', ...)` | `''` (경로 없음, "null" 미표시) | 회귀 | High |
| TC-02 | command가 null이면 빈 값 | `extractRunCommand(JSON.stringify({command:null}))`, `buildToolDesc`/`buildToolInBlock('run_command', ...)` | `''` | 회귀 | High |
| TC-03 | 필드가 실제로 없으면 기존처럼 정규식 폴백 유지 | 기존 `tool-args-command.test.cjs`의 `file_path`/`pattern` 값 있는 케이스 | 기존 결과 그대로(따옴표·쉼표에서 안 잘림) | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- 필드가 명시적으로 `null`인 경우와 필드 자체가 없는 경우를 구분해야 한다 — 후자는 여전히
  정규식 폴백이 필요하므로 그대로 유지했다(TC-03으로 커버).
- 이번 수정 범위는 `chatview.render.js`(도구 인자 표시)로 한정한다. 같은 작업 중 발견한
  `ChatContentView.java`의 대기열 동시성 문제(DC-2376)는 별도 티켓/별도 커밋으로 분리했다 —
  이 문서·이 브랜치에는 포함하지 않는다.
- VSCode에도 같은 원인·같은 수정 패턴이 적용됨 — 해당 레포 관점 문서는
  `davis-code-ide-vscode/tests/docs/DC-2375-null-tool-arg-display.md`.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `tests/tool-args-command.test.cjs` — `file_path 가 null 이면 경로 자리에 "null" 이 아니라 빈 문자열` |
| TC-02 | 같은 파일 — `command 가 null 이면 IN 블록·헤더에 "null" 이 아니라 빈 문자열` |
| TC-03 | 같은 파일 — 기존 `grep_search·glob_search 패턴이 헤더에 온전히 보인다` 등 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~03 | ✅ Pass | `tool-args-command.test.cjs` 7/7. 무관한 기존 실패(`injected-split.test.cjs` 5건, 이 수정 이전부터 존재)와는 stash로 분리 확인 |
