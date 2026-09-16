# DC-1986 백그라운드 잡 패널 IIFE 플러그인 패키징 누락 수정

| 항목 | 내용 |
|---|---|
| Jira | [DC-1986](https://sk-ai-act.atlassian.net/browse/DC-1986) (원 기능: [DC-1421](https://sk-ai-act.atlassian.net/browse/DC-1421)) |
| 작성자 | (davis-code 세션) |
| 관련 PR | [eclipse #435](https://github.com/skccmygit/davis-code-ide-eclipse/pull/435) (feature/DC-1986-job-iife-packaging → dev) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

staging 검증 중 설치본 Eclipse 에서 백그라운드 잡 카드가 표시되지 않던 문제. 잡 패널 공통 로직 IIFE
(`web/js/axgentic-jobs.iife.js`)가 `build.properties` 의 `bin.includes` 에 등록되지 않아 Tycho 로 패키징한
플러그인 jar 에 포함되지 않았다. PDE 개발 모드(프로젝트 디렉터리가 클래스패스)에서는 리소스가 읽혀 원 PR 의
수동 E2E 는 통과했고, 설치본에서만 드러났다.

증상 경로: `ChatViewHtmlLoader.loadResourceFile` 이 리소스 부재 시 error 로그(`Resource not found:
web/js/axgentic-jobs.iife.js`)만 남기고 빈 문자열을 이어붙임 → webview 전역 `AxgenticJobs` 미정의 →
`davisHandleJobMessage` 즉시 반환·`renderLoopPanel` 잡 합류 생략 → 오류 표시 없이 카드만 부재. Java 라우팅
(kind=job 선분기·JobEventBroker·JobCancelFunction)은 정상이다.

동일 함정 선례: 채팅 UI 리소스 패키징 누락(chatview.base.css·styles.css·davis-progress.iife.js).

## 2. 사전 조건

- Eclipse 플러그인을 **패키징한 jar(update site)로 설치**한 환경 — PDE 런타임 워크벤치에서는 재현되지 않음
- Runtime 연결 후 `run_command(background=true)` 도구 호출로 잡을 생성할 수 있는 상태

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | IIFE 가 bin.includes 에 등록됨 (버그 재현 케이스) | `ChatViewHtmlLoaderPackagingTest.axgenticJobsIifeIsPackaged` | `web/js/axgentic-jobs.iife.js` 가 `build.properties` `bin.includes` 항목에 존재 | 회귀 | High |
| TC-02 | 로더가 주입하는 모든 web/ 리소스가 패키징됨 (재발 방지 가드) | `ChatViewHtmlLoaderPackagingTest.everyResourceTheLoaderInjectsIsPackaged` — `ChatViewHtmlLoader` 소스의 `loadResourceFile("web/...")` 리터럴을 전부 추출해 `bin.includes`(파일 항목 또는 `/` 로 끝나는 디렉터리 항목)와 대조 | 누락 리소스 0건 | 회귀 | High |
| TC-03 | 패키징 jar 에 IIFE 포함 | `mvnw -pl davis-code-ide-plugin package` 후 `target/com.skax.davis.ui-*.jar` 의 `web/js/` 목록 확인 | `axgentic-jobs.iife.js` 가 jar 에 존재 | 수정 확인 | High |
| TC-04 | 설치본에서 잡 카드 표시 (실기) | jar 설치 후 채팅에서 백그라운드 명령 실행 | 기존 `#loop-panel` 에 잡 카드(실행 중·경과·[중지]) 표시, `.log` 에 `Resource not found: web/js/axgentic-jobs.iife.js` 없음 | 수정 확인 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **원인**: 공유 자산 동기화(메타 `tools/sync-davis-progress.sh`)가 IIFE 사본과 sha256 매니페스트만 갱신하고,
  `build.properties` 등록은 사람이 해야 한다. CI 매니페스트 가드(`shasum -c`)는 사본 내용의 정본 일치만 검사하고
  패키징 포함 여부는 검사하지 않아 통과했다.
- **수정**: `bin.includes` 에 `web/js/axgentic-jobs.iife.js` 1행 추가.
- **재발 방지**: TC-02 가드가 `ChatViewHtmlLoader` 에 새 `loadResourceFile("web/...")` 호출이 추가될 때
  `bin.includes` 등록을 강제한다. 앞으로 동기화 스크립트로 새 자산을 들여오면 이 테스트가 먼저 실패한다.
- **범위 밖**: 로더가 리소스 부재를 빈 문자열로 삼키는 동작 자체는 유지(다른 리소스 결손 시 뷰 전체가 죽지 않게
  하려는 기존 설계).

## 5. 자동화 테스트 매핑

| TC | 테스트 |
|---|---|
| TC-01 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/view/ChatViewHtmlLoaderPackagingTest.java` — `axgenticJobsIifeIsPackaged` |
| TC-02 | 같은 파일 — `everyResourceTheLoaderInjectsIsPackaged` |
| TC-03/04 | 수동 (§6 기록) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 / TC-02 (수정 전) | ❌ RED | 2건 실패, 누락 목록 `[web/js/axgentic-jobs.iife.js]` — 버그 재현 확인 |
| TC-01 / TC-02 (수정 후) | ✅ Pass | 2건 통과 |
| TC-03 | ✅ Pass | `mvnw -o -pl davis-code-ide-plugin package -DskipTests` → jar `web/js/` 에 `axgentic-jobs.iife.js`(8,915 bytes) 포함 확인. 수정 전 jar 에는 부재 |
| 전체 회귀(자동) | ✅ Pass | `mvnw -o -pl davis-code-ide-plugin clean test` — Tests run: 807, Failures: 0, Errors: 0 |
| TC-04 (실기) | ⏳ 미실시 | 설치본 환경에서 확인 필요 |
