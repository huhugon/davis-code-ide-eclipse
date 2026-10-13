# DC-1689 개인 MCP 설정 항목이 로그인 후 사라져 보이는 문제 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1689](https://sk-ai-act.atlassian.net/browse/DC-1689) |
| 작성자 | yoomisun |
| 관련 PR | [#380](https://github.com/skccmygit/davis-code-ide-eclipse/pull/380) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

MCP OAuth 로그인 후 설정 화면을 열면 개인 MCP 자격 항목들이 잠깐 보였다가 사라진다.

원인은 `PersonalMcpSection`의 재구성 레이아웃 누락이다. 설정 화면을 열면 `mcp_config_status`
조회와 함께, 저장된 OAuth 토큰이 있을 때만 `mcp_oauth_restore`가 나간다. restore의
`mcp_oauth_complete` 응답이 `requestStatus()`를 다시 호출해 **내용이 동일한 두 번째 status**가
도착하고, `rebuildBody()`가 기존 위젯을 dispose 후 재생성한다. 이때 전체 크기가 변하지 않으면
`sectionRoot.requestLayout()`은 조상 레이아웃만 갱신할 뿐 리사이즈가 연쇄되지 않아, 새로 만든
서버 행 위젯들이 배치되지 못하고 0×0 크기로 남는다 → 섹션이 비어 보인다. 로그인 전에는 restore가
나가지 않아 status가 한 번만 오므로 증상이 없다 — "로그인 후"에만 재현되는 이유.

수정: `updateScrolledCompositeMinSize()`에서 `setMinSize` 전에 스크롤 content에
`layout(true, true)`(강제 재귀 레이아웃)를 호출 — `PersonalLlmSection`에 이미 적용돼 있던
동일 패턴을 MCP 섹션에도 적용.

## 2. 사전 조건

- SWT 위젯 레이아웃 동작이라 headless 단위 테스트 불가 — **수동 UI 검증**으로 판정
- Runtime 연결 + `mcp_personal_credentials_enabled=true` 프로젝트 + personal-eligible MCP 서버
  (OAuth 원격 서버 1개 포함) 구성
- 로그 교차 확인: IDE 로그의 `MCP config status: servers=N, policy_enabled=...` INFO 라인 도착 횟수

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 로그인 후 설정 화면 재진입 (버그 재현 경로) | OAuth 로그인 완료 상태에서 설정 화면 열기 → status 2회 도착까지 대기(~수 초) | 두 번째 status 후에도 항목 계속 표시 (수정 전: 빈 화면) | 정상 | High |
| TC-02 | 로그인 전 화면 표시 | 저장 토큰 없는 상태에서 설정 화면 열기 (status 1회) | 항목 정상 표시 — 기존 동작 유지 | 회귀 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **`layout(true, true)`는 ScrolledComposite content 전체에 걸린다** — 같은 페이지의 필드 에디터·
  개인 LLM 섹션도 재배치되지만, 강제 레이아웃은 멱등이라 시각적 부작용 없음 (LLM 섹션이 같은
  호출을 이미 하고 있어 선례 있음).
- **restore 실패 경로**: refresh 토큰이 무효면 `mcp_oauth_complete(success=false)` 후에도
  `requestStatus()`가 호출된다 — TC-01과 동일하게 두 번째 status rebuild를 타므로 함께 커버됨.
- ScrolledComposite가 조상에 없으면(방어적 탐색 실패 시) 수정 코드가 실행되지 않는다 — Eclipse
  preference dialog는 항상 ScrolledComposite로 페이지를 감싸므로 실사용 경로에선 항상 실행됨.

## 5. E2E 절차 (수동)

전제: Runtime 연결 + OAuth MCP 서버 1개 로그인 완료(저장 토큰 존재 → 재진입 시
restore→재조회 발생이 재현 조건의 전부). 판정은 육안이 아니라 **IDE 로그의
`MCP config status` INFO 라인 도착 횟수** 기준 — restore 왕복이 빠르면 깜빡임이 1초 미만.

설정 화면 열기 → status 2회 도착 대기 → 항목 유지되면 PASS, 빈 화면이면 FAIL
(수정 전 빌드는 FAIL — 재현 확인). 회귀는 TC-02 한 건으로 충분.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 (RED) | ✅ 재현 | 수정 전 빌드에서 두 번째 status 직후 섹션 빈 화면 확인 |
| TC-01~TC-02 (GREEN) | ✅ Pass | 수정 후 status 2회 도착에도 항목 유지, 로그인 전 화면 정상 (2026-08-26) |
