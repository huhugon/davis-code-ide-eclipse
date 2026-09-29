# DC-2310 도구 카드의 파일 경로·검색 패턴 잘림 수정 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2310](https://sk-ai-act.atlassian.net/browse/DC-2310) |
| 작성자 | skcc-20073960 |
| 관련 PR | [eclipse #483](https://github.com/skccmygit/davis-code-ide-eclipse/pull/483) (feature/DC-2310-tool-arg-quote-truncation → dev) · 동반 [vscode #482](https://github.com/skccmygit/davis-code-ide-vscode/pull/482) · 동반 [intellij #408](https://github.com/skccmygit/davis-code-ide-intellij/pull/408) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

도구 카드 헤더의 파일 경로(`file_path`)와 검색 패턴(`pattern`)이 값 안의 `"`·`,`·`}` 에서 잘렸다. grep 패턴 `a{1,3}` 이 `pattern: "a{1"`, glob 패턴 `**/*.{ts,tsx}` 가 `pattern: "**/*.{ts"`, 경로 `tmp/a,b.txt` 가 `tmp/a` 로 보였다.

원인은 Java 가 JSON 문자열로 넘긴 인자에서 정규식 `(file_path|pattern)["\s:]*"?([^"}\n,]+)` 로 값을 뽑는 것이다. 헬퍼 `extractToolArg(query, key)` 를 두어 JSON 을 파싱해 필드를 읽고, 파싱이 안 되거나 필드가 문자열이 아닐 때만 기존 정규식으로 폴백한다. 기존 `extractRunCommand` 도 이 헬퍼를 쓴다(동작 변화 없음). VSCode `extractToolArg` 와 같은 이름·같은 동작이다.

변경 파일: `davis-code-ide-plugin/web/js/chatview.render.js`, `tests/tool-args-command.test.cjs`(케이스 추가), `tests/tool-kind.test.cjs`(함수 목록에 `extractToolArg` 추가).

## 2. 사전 조건

- Eclipse에 본 플러그인 설치, 라이선스 키 등록, Runtime 연결 완료

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | grep 패턴에 쉼표 (결함 재현) | "grep_search 도구로 pattern 을 정확히 a{1,3} 로 해서 검색해줘. 이스케이프하지 말고 그대로 넣어." | 헤더 `pattern: "a{1,3}"` | 회귀 | High |
| TC-02 | grep 패턴에 쌍따옴표 | "grep_search 도구로 pattern 을 정확히 "version": 로 해서 검색해줘. 쌍따옴표까지 포함해서." | 헤더 `pattern: ""version":"` | 회귀 | High |
| TC-03 | glob 패턴에 중괄호·쉼표 | "glob_search 도구로 pattern 을 정확히 **/*.{ts,tsx} 로 해서 찾아줘" | 헤더 `pattern: "**/*.{ts,tsx}"` | 회귀 | High |
| TC-04 | 경로에 쉼표 | "create_file 도구로 tmp/a,b.txt 파일을 만들고 내용은 hello 로 해줘. 그다음 read_file 로 그 파일을 읽어줘." | 두 카드 헤더 `tmp/a,b.txt` | 회귀 | Mid |
| TC-05 | 일반 경로·패턴·명령 | 평범한 파일 읽기·검색·명령 실행 요청 | 기존과 같은 표시 | 정상 | High |
| TC-06 | 서브에이전트 타임라인 | 서브에이전트가 TC-04 파일을 읽도록 요청 | 타임라인 항목에 파일명 `a,b.txt` | 회귀 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- JSON 이 아닌 인자·필드가 없는 인자는 기존 정규식과 `truncText` 원문 표시를 그대로 탄다.
- `run_command` 는 `extractRunCommand` 가 헬퍼를 호출하도록 바뀌었을 뿐 판정은 같다.
- `tests/tool-kind.test.cjs` 는 함수를 이름으로 골라 싣는다. `buildToolDesc` 가 새 헬퍼를 호출하므로 목록에 `extractToolArg` 를 넣었다.

## 5. 자동화 테스트 매핑

| 테스트 (`tests/tool-args-command.test.cjs`) | 대응 TC |
|---|---|
| `grep_search·glob_search 패턴이 헤더에 온전히 보인다` | TC-01·TC-02·TC-03 |
| `쉼표·중괄호가 든 파일 경로가 헤더에 온전히 보인다 (서브 타임라인 파일명만 표시 포함)` | TC-04·TC-06 |
| 기존 `run_command …`·`JSON 이 아닌 문자열 인자 …` | TC-05 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 자동화 + IDE. 수정 전 `pattern: "a{1"` 로 실패 |
| TC-02 | ✅ Pass | 자동화 + IDE |
| TC-03 | ✅ Pass | 자동화 + IDE |
| TC-04 | ✅ Pass | 자동화 + IDE. 수정 전 `tmp/a` 로 실패 |
| TC-05 | ✅ Pass | 자동화 + IDE |
| TC-06 | ✅ Pass | 자동화 + IDE (`fileNameOnly`) |

`node --test tests/*.test.cjs` 전체 48건 통과. 수정 전 TC-01~03 은 IDE 에서 재현을 확인했다.

### IDE 실측

수정본 소스로 Eclipse 를 띄우고 로컬 Runtime 연결 상태에서 TC-01~06 의 채팅을 실행했다. 전 항목 통과.

에이전트가 요청한 패턴을 스스로 이스케이프해 `a\{1,3\}` 로 호출한 경우 헤더도 `pattern: "a\{1,3\}"` 로 보인다(세션 기록의 `toolArgs` 와 같은 값). 이스케이프하지 말라고 요청하면 `pattern: "a{1,3}"` 로 보인다.
