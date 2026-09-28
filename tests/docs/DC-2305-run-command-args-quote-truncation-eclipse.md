# DC-2305 도구 카드의 run_command 명령 잘림 수정 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2305](https://sk-ai-act.atlassian.net/browse/DC-2305) |
| 작성자 | skcc-20073960 |
| 관련 PR | [eclipse #481](https://github.com/skccmygit/davis-code-ide-eclipse/pull/481) (feature/DC-2305-tool-args-quote-truncation → dev) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`run_command` 로 `python -c "print(1)"` 를 실행하면 도구 카드 헤더가 `"python -c \"` 로, 펼친 IN 블록이 `python -c \` 로 잘려 보였다. 명령 안에 `}` 가 있어도(`awk '{print $1}'`) 같은 위치에서 잘렸다. VSCode 는 정상이다.

원인은 명령 추출 방식이다. Java 가 `toolArgs` 를 JSON 문자열로 넘기고, 웹뷰가 그 문자열에서 정규식 `command["\s:]*"?([^"}\n]+)` 로 명령을 뽑는다. 정규식이 값 안의 첫 `"`·`}` 에서 멈춘다. JSON 을 파싱해 `command` 필드를 읽고, 파싱이 안 되거나 `command` 가 문자열이 아닐 때만 기존 정규식으로 폴백하도록 바꿨다. VSCode `buildToolInContent` 와 같은 구조다. 헤더와 IN 블록은 같은 추출 함수(`extractRunCommand`)를 쓴다.

변경 파일: `davis-code-ide-plugin/web/js/chatview.render.js` (`extractRunCommand` 추가, `buildToolDesc`·`buildToolInBlock` 의 `run_command` 분기).

`file_path`·`pattern` 도 같은 방식으로 잘리지만 기준 구현인 VSCode 에도 있는 결함이라 DC-2310 에서 IDE 3종을 함께 수정한다. 이 문서의 범위가 아니다.

## 2. 사전 조건

- Eclipse에 본 플러그인 설치, 라이선스 키 등록, Runtime 연결 완료
- 에이전트가 `run_command` 를 실행할 수 있는 권한 모드

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 쌍따옴표가 든 명령 (결함 재현) | `python -c "print(1)"` 을 실행하라고 요청 | 헤더 `"python -c "print(1)""`, IN 블록 `python -c "print(1)"` | 회귀 | High |
| TC-02 | 쉼표·`}` 가 든 명령 | `awk -F, '{print $1}' a.csv` 를 실행하라고 요청 | 헤더·IN 블록에 명령 전체 표시 | 회귀 | High |
| TC-03 | 따옴표 없는 일반 명령 | `ls -la` 실행 요청 | 헤더 `"ls -la"`, IN 블록 `ls -la` (기존과 동일) | 정상 | High |
| TC-04 | 긴 명령 헤더 말줄임 | 50자를 넘는 명령 실행 요청 | 헤더는 50자에서 `...` 로 줄고 IN 블록은 전체 표시 (기존과 동일) | 경계 | Mid |
| TC-05 | 서브에이전트 타임라인 | 서브에이전트가 TC-01 명령을 실행하도록 요청 | 서브 타임라인의 도구 항목에도 명령 전체 표시 | 회귀 | Mid |
| TC-06 | JSON 이 아닌 인자 | `toolArgs` 가 문자열 `ls -la` 로 올 때 | IN 블록에 원문 `ls -la` 표시 (기존 폴백 유지) | 예외 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- 헤더(`buildToolDesc`)와 IN 블록(`buildToolInBlock`)은 같은 추출 함수를 쓴다. 한쪽만 고치면 두 표시가 달라진다.
- 메인 도구 그룹(`addInlineToolStart`)과 서브에이전트 타임라인(`appendAgentTaskToolStart`)이 모두 이 두 함수를 거친다 (TC-05).
- JSON 파싱 결과가 객체가 아니거나 `command` 가 비어 있으면 기존 정규식으로 폴백한다. 정규식으로도 못 찾으면 헤더는 비우고 IN 블록은 인자 원문을 보여 주는 기존 동작을 유지한다 (TC-06).
- 실행 도구 판정은 `getToolKind` 의 `run` 분류(`run_command`)를 따른다. 이번 변경은 판정에 손대지 않았다.

## 5. 자동화 테스트 매핑

| 테스트 | 대응 TC |
|---|---|
| `tests/tool-args-command.test.cjs` — `run_command 헤더·IN 블록에 명령 전체가 보인다: python -c "print(1)"` | TC-01 |
| `tests/tool-args-command.test.cjs` — `run_command 헤더·IN 블록에 명령 전체가 보인다: awk -F, '{print $1}' a.csv` | TC-02 |
| `tests/tool-args-command.test.cjs` — `JSON 이 아닌 문자열 인자는 IN 블록에 원문 그대로 보인다` | TC-06 |

실행: `node --test tests/tool-args-command.test.cjs`. CI `build` job 의 `node --test tests/*.test.cjs` 에 포함된다.

`tests/tool-kind.test.cjs` 는 `chatview.render.js` 에서 함수를 이름으로 꺼내 싣는다. `buildToolDesc`·`buildToolInBlock` 이 `extractRunCommand` 를 호출하므로 꺼낼 목록에 함께 넣었다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 자동화 + 브라우저. 수정 전 헤더 `"python -c \"`, IN 블록 `python -c \` 재현 확인 |
| TC-02 | ✅ Pass | 자동화 + 브라우저. 수정 전 `awk -F, '{print $1` 에서 잘림 확인 |
| TC-03 | ✅ Pass | 브라우저 |
| TC-04 | ✅ Pass | 브라우저. 헤더 50자 말줄임, IN 블록 전체 |
| TC-05 | ✅ Pass | 브라우저. `appendAgentTaskToolStart` 로 서브 타임라인 항목 확인 |
| TC-06 | ✅ Pass | 자동화 |

브라우저 검증: `chatview.html` 에 CSS·JS 를 플러그인(`ChatViewHtmlLoader`)과 같은 순서로 주입해 띄우고, `appendMessage` → `appendToolStartIncremental` 로 Java 와 같은 JSON 문자열 인자를 넣어 수정 전·후 렌더 결과를 비교했다.

`node --test tests/*.test.cjs` 전체 46건 통과 (회귀 없음).

### IDE 실측

수정본으로 Eclipse 를 띄우고 로컬 Runtime 연결 상태에서 "run_command 로 python -c "print(1)" 실행해줘" 를 요청했다.

| 범위 | 결과 |
|---|---|
| TC-01 헤더·IN 블록에 `python -c "print(1)"` 전체 표시 | ✅ Pass |
