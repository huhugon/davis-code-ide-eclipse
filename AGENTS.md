# AI 코딩 에이전트 지침 (AGENTS.md)

이 문서는 Claude Code, Codex, Cursor 등 AI 코딩 도구가 이 프로젝트의 CI 게이트·컨벤션·함정을 사전 인지하도록 하는 **완전자기완결** 지침입니다. 다른 레포 또는 메타 레포 참조에 의존하지 않습니다.

## 프로젝트 개요

**DAVIS Code Eclipse RCP 플러그인** — Java 11 컴파일, Java 17 실행의 멀티모듈 Tycho/Eclipse 프로젝트. IDE↔Runtime 간 WebSocket 프로토콜로 AI 채팅 기능을 지원합니다.

## 빌드·테스트 커맨드

| 작업 | 커맨드 | 소재 |
|------|--------|------|
| 전체 빌드 | `mvn clean verify -B` | 루트 pom.xml (Tycho 4.0.4) |
| 플러그인만 테스트 | `mvn -pl davis-code-ide-plugin test` | davis-code-ide-plugin/pom.xml |
| 빌드 속도 저하 시 | `mvn clean verify -B -T 1C` | 병렬 빌드 비활성 (OSGi 레이아웃 충돌 회피) |

## CI 머지 게이트

PR이 dev로 머지되려면 다음이 모두 통과해야 합니다.

| 게이트 | 조건 | 로컬 재현 |
|--------|------|----------|
| **Build Eclipse Plugin** | mvn verify (Tycho 빌드 + JUnit 5 테스트 + JaCoCo 커버리지) | `mvn clean verify -B` — 러너 idle 상황에서도 20분 이상 가능하면 재실행 요청 |
| 변경 감지 (changes job) | 코드 파일 변경 감지 (docs-only PR은 skip→success) | 문서만 수정한 PR도 merge 가능 |

## Git 규칙

- **공유 브랜치** (main/dev/staging) **직접 push 금지**. 기능 브랜치 → PR → dev는 squash merge.
- **커밋 메시지** (스쿼시 시 최종 메시지): `DC-{번호} {type}({scope}): {한글 제목}`
  - type: `feat` | `fix` | `docs` | `style` | `refactor` | `test` | `chore` | `ci`
  - scope: `eclipse` (주로 사용) 또는 기타
  - 예: `DC-1171 docs(eclipse): AI 에이전트 지침(AGENTS.md) 신설`
- **AI 도구 표식 금지**: 커밋/PR에 `Co-Authored-By: Claude ...` 또는 `Generated with ...` 절대 금지.
- **staging 버그 수정**: dev가 아니라 staging 기반 `fix/*` 브랜치로 진행 — dev 미검증 기능 오염 방지.

## 작업 완료 댓글 (필수)

기능 개선·버그 수정 티켓은 변경이 dev 에 머지되면 그 Jira 티켓에 완료 댓글을 남긴다. 여러 레포에 걸치면 마지막 PR 이 머지된 뒤 한 번 남긴다. AI 에이전트가 작업했어도 같다.

- 넣는 것: 변경 요약, 확인 방법(신규 기능은 사용법), 증적(실행한 테스트와 결과, 화면이 바뀌면 캡처 이미지), 영향·주의, 관련 PR.
- 화면을 캡처할 수 없으면 사유를 적는다. 캡처가 없다고 댓글을 생략하지 않는다.
- 형식·이미지 첨부 방법: [메타 레포 jira-authoring.md "작업 완료 댓글"](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/jira-authoring.md#작업-완료-댓글-필수)

## 프로토콜 계약 게이트

이 레포는 **IDE↔Runtime WebSocket 프로토콜의 골든 픽스처 계약 테스트**로 보호됩니다.

### 픽스처 정본과 사본

- **정본**: davis-code-runtime 레포의 `tests/protocol_fixtures/`
  - Runtime Pydantic 모델에서 자동 생성
  - wire format (camelCase 필드명, kind/action/reqId 등) 정의
- **사본**: 이 레포의 `davis-code-ide-plugin/src/test/resources/protocol_fixtures/`
  - **읽기 전용**. 절대 손으로 수정하지 말 것.
  - 계약 테스트 실패 시 fixture 수정은 금지된 우회.

### 계약 테스트 위치

```
davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/protocol/ProtocolFixtureContractTest.java
davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolFixtureContractTest.java
```

실패 시 처방:

1. **IDE 코드가 wire format과 어긋난 경우** → IDE의 직렬화/파싱 코드를 fixture에 맞춘다.
2. **프로토콜 자체를 바꾸려면** → Runtime 정본(모델 + 생성기)을 먼저 수정해 dev에 머지한다.
   - 그러면 `sync-protocol-fixtures` 워크플로가 이 레포에 동기화 PR(`chore/sync-protocol-fixtures-*`)을 자동 생성.
   - 그 브랜치 위에 IDE 적응 커밋을 얹어 머지.

### 신규 필드 추가 절차

1. Runtime 모델 수정 (davis-code-runtime).
2. 픽스처 재생성 (Runtime의 pytest 자가검증이 누락 검사).
3. dev에 머지 → 자동 동기화 PR → IDE 코드 적응.
4. **IDE에서 먼저 필드 추가하지 말 것** — 프로토콜 버전 불일치 야기.

### 픽스처 구조

- **파일명**: `{kind}.{action}.{direction}.json`
  - direction: `c2s` (IDE→Runtime) 또는 `s2c` (Runtime→IDE)
  - prefix (checkpoint./hil./config.) 는 분류 라벨일 뿐, wire kind가 아님
- **wire format**: camelCase 최상위 필드 — kind, action, reqId, chatId, streamId, replyTo, timestamp, data
- **필드 규칙**:
  - optional 필드 (chatId, streamId, replyTo) → serialized as null when not set
  - data map → 항상 present (empty {} 가능)

## 함정 (Gotchas)

### 1. Tycho 느린 빌드
- **증상**: CI가 idle일 때도 mvn verify가 20분 이상.
- **대응**: 재실행 요청. 내부 network latency 또는 p2 repo 타임아웃 가능성.

### 2. WebView 자산 로딩 실패 (SWT Browser)
- **증상**: HTML/CSS/JS가 로드되지 않거나 스타일 무시됨.
- **원인**: 외부 `<link href="...">` / `<script src="...">` 는 bundleresource:// 미작동.
- **대응**: 모든 JS/CSS를 번들 내부에 인라인하거나 `bundleresource://` 프로토콜로 로드.
  - 예: `<img src="bundleresource:///path/to/image.png">`
- **신규 자산 등록 절차**: CSS/JS는 `ChatViewHtmlLoader`(`davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/view/ChatViewHtmlLoader.java`)가 `${css}`/`${js}` 자리에 문자열로 inline 주입하는 것이 정식 패턴. 새 파일은 `getCssContent()`/`getLightCssContent()`/`getJsContent()`에 `loadResourceFile("web/css/<file>.css")` 호출로 등록한다 (JS는 의존 순서 주의). chatview.html에 외부 `<link>`/`<script src>`를 추가하면 silent 미로드 — 금지. (외부 tag 패턴은 VSCode/IntelliJ webview에서만 유효) **로더 등록만으로 끝이 아니다** — 같은 파일을 `build.properties`의 `bin.includes`에도 넣어야 설치본 jar에 들어간다 (함정 14).

### 3. 테스트 격리 문제 (headless macOS)
- **증상**: UI 테스트가 로컬(darwin)에서만 실패. SWT/AWT는 headless X11 불가.
- **대응**: UI 로직은 단위테스트 대상 아님. 모델/유틸/프로토콜 순수 로직만 테스트.

### 4. 프로토콜 필드명 오타
- **증상**: s2c 메시지 파싱 실패. JSON 필드명과 Java 필드명 불일치.
- **원인**: wire format은 camelCase (reqId, chatId) 이지만 Java 필드는 snake_case 주석처리 누락.
- **대응**: Jackson @JsonProperty 또는 @JsonAlias로 명시적 매핑.

### 5. Manifest 버전 불일치
- **증상**: p2 저장소 설치 시 "버전이 없습니다" 오류.
- **원인**: MANIFEST.MF와 feature.xml의 버전 qualifier가 다름.
- **대응**: CI의 "Update version in manifests" 단계가 자동 동기화. 수동 수정 필요 없음.

### 6. 프로토콜 fixture 수정의 유혹
- **증상**: 테스트 실패 시 fixture JSON을 고쳐서 통과시키려는 유혹.
- **대응**: **절대 금지**. 픽스처는 Runtime 정본. 대신:
  1. IDE 코드를 fixture에 맞춘다 (직렬화/파싱 로직 수정).
  2. 또는 Runtime 정본을 먼저 수정하고 sync PR을 기다린다.

### 7. 다크/라이트 테마 CSS 패리티
- **증상**: 한쪽 테마에서만 스타일 누락·이중 렌더링 (다른 테마는 정상).
- **원인**: `ChatViewHtmlLoader`가 테마 공유 `web/css/chatview.base.css` 뒤에 다크=`web/css/chatview.css`, 라이트=`web/css/chatview.light.css` 중 **테마당 한 파일만** 붙여 주입한다. 레이아웃·구분자 같은 구조 규칙을 테마 파일 한쪽에만 두면 반대 테마에서 조용히 빠진다.
- **대응**: 색과 무관한 구조 규칙(`display`·`gap`·`cursor`·`::before` 구분자 등)은 `chatview.base.css`에 한 번만 정의하고, 테마 파일에는 색만 둔다. 턴 헤더·접힘 규칙은 `TurnCollapseCssParityTest`가 base 단일 정의와 테마 파일의 색 외 속성 부재를 검사한다. 색은 두 테마 파일을 함께 수정한다. 입력창은 `textarea#chat-input`(글자 transparent, 커서만 표시) 위에 `div#chat-input-highlight` 미러를 겹치는 2겹 구조라 특히 패리티에 민감. 빌드 없이 실 CSS 추출 + 로컬 HTTP 서버(Playwright는 file:// 차단) 스크린샷으로 두 테마를 빠르게 검증할 수 있다.
- **`chatview.css` 는 다크 테마 전용이다.** 라이트 테마 색은 `chatview.light.css` 에만 쓴다. `chatview.css` 안의 `body.theme-light` 접두사 규칙은 적용되지 않는다 — 라이트에서는 파일 자체가 로드되지 않고, `body` 에 `theme-light` 클래스를 붙이는 코드도 없다. `TurnCollapseCssParityTest.darkThemeCssHasNoLightThemePrefixedRules` 가 재유입을 막는다.

### 8. CSS concat 주입 시 UTF-8 BOM
- **증상**: `:root`에 정의한 디자인 토큰(`--panel-bg` 등)이 적용되지 않고 인라인 `var(--x, 폴백)`의 하드코딩 폴백만 렌더링.
- **원인**: 여러 리소스를 문자열 concat으로 주입하므로, 파일 선두의 BOM(U+FEFF)이 병합 스트림 **중간**에 남으면 바로 뒤 첫 셀렉터가 무효화되어 그 규칙 블록 전체가 드롭된다.
- **대응**: `ChatViewHtmlLoader.loadResourceFile()`에 선두 BOM strip 가드가 내장돼 있다 — concat 주입 로더를 새로 만들면 동일 가드를 반드시 둘 것. "토큰을 정의했는데 미적용"이면 mid-stream BOM 또는 앞 파일의 안 닫힌 brace를 의심. BOM은 비가시 문자라 편집기 치환이 모호하므로 `python3` byte-replace로 제거한다.

### 9. Java→JS 인라인 삽입 escape (U+2028/U+2029)
- **증상**: `Browser.execute("show('" + data + "')")` 류 호출이 특정 데이터에서만 SyntaxError로 깨져 모달 등 UI가 무반응.
- **원인**: U+2028/U+2029는 JS 문자열 리터럴을 끊는 line terminator인데, `\n`·quote만 escape하는 유틸은 이를 통과시킨다. 긴 본문 전달 시 노출 확률이 높다.
- **대응**: Java→JS 문자열 삽입은 반드시 `com.skax.davis.util.StringEscapeUtil.escapeJavaScript()`를 경유한다 (U+2028/2029 처리 포함). Java 소스에 해당 문자를 리터럴로 쓰면 컴파일러 lexer가 토큰화 전에 줄바꿈으로 치환해 unterminated string 컴파일 에러가 난다 — `String.valueOf((char) 0x2028)`로 우회할 것.

### 10. SWT.EDGE BrowserFunction 초기화 레이스 (Windows)
- **증상**: 채팅 뷰가 간헐적으로 `SWTException: waiting for Edge operation to terminate timed out`으로 초기화 실패. warm 상태에서는 정상이라 재현이 어렵다.
- **원인**: `new Browser(SWT.EDGE)` 직후의 BrowserFunction 등록은 내부적으로 WebView2 controller 준비를 최대 5초 동기 대기한다 — 콜드스타트가 5초를 넘으면 첫 함수 생성에서 타임아웃.
- **대응**: `ChatContentView`의 2단계 warm-up이 의도된 설계다: 빈 HTML `setText` → `completed`(= controller ready) 후 BrowserFunction 등록 + 실 HTML `setText` (`completed` 누락 대비 `timerExec` 폴백 + `browserInitSequenceStarted` 1회 가드). 이 순서를 "단순화"하지 말 것 — 실 페이지의 `completed`에서 등록하면 뷰 재오픈 시 캐시 HTML 동기 로드로 `davis*` 브릿지가 안 붙는 원 버그가 재발한다.

### 11. OSGi 의존 static 필드가 단위 테스트 클래스 init을 깨뜨림
- **증상**: 순수 로직 테스트인데 `ExceptionInInitializerError` → `NoClassDefFoundError: Could not initialize class ...`로 해당 클래스의 모든 테스트가 ERROR.
- **원인**: 대상 클래스 — 또는 **호출 체인의 어느 클래스든** — 에 `LoggerFactory.getLogger(...)` 같은 Eclipse Platform 의존 static 필드가 있으면 Tycho-surefire 환경에서 클래스 init이 실패한다. 예: `PluginUniqueId.createReqId()`를 부르는 메서드는 `PluginUniqueId`의 static logger 때문에 순수 유닛 테스트 대상이 될 수 없다.
- **대응**: 순수 로직을 의존성 없는 클래스로 추출하고 테스트는 추출 클래스를 대상으로 한다 (선례: `VersionChecker` → `runtime/update/VersionComparator` 위임). `mvn test-compile` 통과 ≠ 테스트 통과 — static init 실패는 런타임이므로 `mvn verify`로 확인. `ExceptionInInitializerError`는 `Error`라 `catch (Exception)`으로 못 잡는다.

### 12. 로컬 플러그인 업데이트 검증 시 p2 half-install
- **증상**: 업데이트 후에도 About·Plug-ins 탭이 구버전(옛 UI 포함)인데 Check for Updates는 "이미 최신".
- **원인**: p2 profile은 신버전으로 커밋됐지만 jar가 pool로 승격되지 않고 `bundles.info`도 미갱신 → 런타임은 구버전을 로드한다.
- **진단**: 세 값을 대조 — `<eclipse>/configuration/org.eclipse.equinox.simpleconfigurator/bundles.info`의 `com.skax.davis.ui` 라인(실 로드 버전), `~/.p2/org.eclipse.equinox.p2.engine/profileRegistry/*.profile/*.profile.gz`의 feature 버전, `~/.p2/pool/plugins/`의 신버전 jar 존재 여부. `Unable to resolve plug-in`이면 bundles.info가 가리키는 jar **실물 존재**부터 확인.
- **대응**: 수동 복구 시 jar는 반드시 `~/.p2/pool/plugins/`에 두고 bundles.info가 pool을 가리키게 한다 (상대경로 베이스 = install area). OSGi 캐시(`configuration/org.eclipse.osgi/.../plugins/`) 경로를 참조하면 `-clean` 재기동이 캐시와 함께 jar 실물까지 삭제한다. 영구 해결은 feature 완전 Uninstall 후 재설치 (profile/pool/bundles.info 재동기화).

### 13. data 모델 strict 파싱 (모르는 필드에 깨짐)
- **증상**: 런타임이 config류 응답(mcp_config, llm_config 등)에 새 필드를 추가하면 해당 설정 UI가 빈 목록·무응답이 된다 (채팅 정상, 크래시 없음).
- **원인**: 핸들러는 매 호출 기본 `new ObjectMapper()`(FAIL_ON_UNKNOWN_PROPERTIES=true)로 `convertValue(data, X.class)`를 호출한다. 모델이 모르는 필드를 허용하지 않으면 예외가 나고 try/catch가 응답을 버려 리스너가 통지받지 못한다. 런타임은 배포 매니페스트 기준으로 플러그인과 독립 갱신되므로 버전 스큐는 상시 발생한다.
- **대응**: `data`로 역직렬화되는 모델에는 **반드시 `@JsonIgnoreProperties(ignoreUnknown=true)`를 붙인다**. 런타임 프로토콜은 필드 추가(additive)를 하위호환으로 전제하며, Eclipse도 모르는 필드를 무시해야 그 전제가 성립한다 (VSCode·IntelliJ는 이미 관대). 현재 대상 모델(WebSocketMessage, LlmConfigMessage, McpConfigMessage, McpServerStatus, McpCredentialSchemaEntry, ToolPermissionMessage, ToolPermissionRuleInfo, TokenUsage, ContextBreakdown)은 전부 선언돼 있고, `ProtocolForwardCompatTest`가 이를 리플렉션으로 강제한다 — **새 data 모델을 추가하면 그 목록에도 넣을 것**. 채팅 경로(`ChatResponse`)는 `MessageFactory`의 수동 Map 추출이라 이 함정과 무관하다.
- **함께 볼 것**: 파싱 실패 경고를 새로 추가할 때 `MessageFactory` 같은 프로토콜 클래스에 static 로거 필드를 두지 말 것 — 함정 11에 걸린다. 실패 경로에서 지연 생성한다.

### 14. web/ 리소스가 설치본 jar에서만 빠짐 (build.properties 누락)
- **증상**: PDE 런타임 워크벤치에서는 정상인데 update site로 설치한 플러그인에서만 특정 UI(예: 백그라운드 잡 카드)가 오류 없이 표시되지 않는다. `.log`에 `Resource not found: web/js/<file>`만 남는다.
- **원인**: Tycho는 `build.properties`의 `bin.includes`에 나열된 파일만 jar에 넣는다. 개발 모드는 프로젝트 디렉터리 전체가 클래스패스라 누락이 드러나지 않는다. `ChatViewHtmlLoader.loadResourceFile()`은 리소스 부재를 error 로그 + 빈 문자열로 삼키므로(뷰 전체가 죽지 않게 하는 의도적 설계) 병합 HTML은 정상 생성되고, 그 파일이 정의하던 전역(`AxgenticJobs` 등)만 조용히 없어진다. 공유 자산 동기화(메타 리포 `tools/sync-davis-progress.sh`)는 사본과 sha256 매니페스트만 갱신하고 `bin.includes` 등록은 하지 않으며, CI 매니페스트 가드(`shasum -c`)도 사본 내용의 정본 일치만 검사한다. chatview.base.css·styles.css·davis-progress.iife.js·axgentic-jobs.iife.js가 모두 이 경로로 한 번씩 빠졌다.
- **대응**: `ChatViewHtmlLoader`에 `loadResourceFile("web/...")`을 추가하면 **같은 PR에서 `build.properties` `bin.includes`에도 등록한다** (`web/html/`처럼 디렉터리 항목으로 덮이는 경우만 예외). `ChatViewHtmlLoaderPackagingTest`가 로더 소스의 `loadResourceFile("web/...")` 리터럴 전부를 `bin.includes`와 대조해 누락을 실패시킨다 — 이 테스트가 빨간불이면 원인은 등록 누락이지 테스트가 아니다. 설치본 검증이 필요하면 `mvnw -pl davis-code-ide-plugin package` 후 `target/*.jar`의 `web/` 목록을 직접 확인한다.

### 15. 세션 단위 요청은 인증 완료 후에 보내고, 응답 구독은 화면 수명에 묶지 않는다
- **증상**: Runtime 재기동 후 개인 원격 MCP 로그인이 풀린 채로 남는다. 설정 화면을 열어야만 복구되고, 화면을 닫아 두면 갱신된 refresh token 이 저장되지 않아 다음 Eclipse 재시작에서 다시 로그인해야 한다. 연결 직후에 보내면 `세션 인증이 완료되지 않았습니다(project_id 없음)` 오류가 돌아온다.
- **원인**: Runtime 세션의 `project_id` 는 라이선스 인증 응답으로만 채워지므로 인증 전 요청은 정책 검증에서 거부된다. 인증 게이트는 전역 인증(같은 Runtime 프로세스에서 한 번이라도 인증 성공)이 있으면 요청을 통과시켜, 거부가 AUTH_REQUIRED 가 아니라 서비스 오류로 돌아온다. `mcp_config` 응답 리스너를 설정 화면(`PersonalMcpSection`)에서 등록·해제하면 화면이 없는 동안의 응답은 받을 대상이 없다.
- **대응**: 개인 원격 MCP OAuth 세션 복구는 `ChatContentView.proceedAfterAuth` 에서 연결당 1회 보낸다(`PersonalMcpOAuthRestoreService.restoreAfterAuth`). 연결 직후(`initCommAfterConnected`)나 설정 화면 진입에 두지 말 것. 응답 수신과 토큰 저장은 `PersonalMcpOAuthRestoreService` 가 플러그인 시작 시 등록하는 상시 리스너가 담당하고, 설정 화면은 같은 응답으로 표시만 갱신한다. 세션 시작 시 자동으로 나간 요청의 거부는 팝업하지 않는다 — 설정 화면은 자기 `pendingRequests` 에 있는 요청의 오류만 다이얼로그로 알린다. 백그라운드 복구가 `error` 로 거부돼도 저장된 토큰은 지우지 않는다(일시적 거부까지 재로그인 대상이 된다). 토큰 정리는 `mcp_oauth_complete` 실패 응답에서만 한다.

### 16. 웹뷰 JS 헬퍼 추가 시 tool-kind 테스트의 함수 목록 누락
- **증상**: `chatview.render.js`에 헬퍼를 추가하고 `buildToolDesc`·`buildToolInBlock` 등에서 호출하면, 로컬 개별 테스트는 통과하는데 CI `Build Eclipse Plugin`이 `tests/tool-kind.test.cjs`에서 `ReferenceError: <헬퍼> is not defined`로 실패한다.
- **원인**: `tests/tool-kind.test.cjs`는 `chatview.render.js` 전체를 싣지 않고 함수를 이름으로 골라 `vm` 샌드박스에 싣는다(파일 전체는 DOM 전역에 기대 샌드박스에서 실행되지 않는다). 목록에 없는 함수는 샌드박스에 없다. CI는 `node --test tests/*.test.cjs`로 전체 JS 테스트를 실행한다.
- **대응**: 목록에 있는 함수가 새 헬퍼를 호출하게 되면 같은 PR에서 `tool-kind.test.cjs`의 함수 목록에도 추가한다. 커밋 전에 `node --test tests/*.test.cjs`로 전체를 돌린다.

## 테스트 실행

```bash
# 플러그인만 테스트 (빠름)
mvn -pl davis-code-ide-plugin test

# 전체 (p2 저장소 생성 포함)
mvn clean verify

# 특정 테스트만
mvn -pl davis-code-ide-plugin test -Dtest=ProtocolFixtureContractTest
```

## 커버리지

- JaCoCo 자동 수집 (pom.xml 설정).
- CI 성공 후 `davis-code-ide-plugin/target/site/jacoco/` 에서 HTML 리포트 확인.
- 현재 목표: 80%+ (UI 제외, 모델/프로토콜/유틸 중심).

## 주요 파일·패키지

| 경로 | 용도 |
|------|------|
| `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/protocol/` | 프로토콜 직렬화/파싱 (MessageFactory) |
| `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/` | WebView 채팅 UI 로직 |
| `davis-code-ide-plugin/web/` | HTML/JS 자산 (bundleresource:// 로드) |
| `davis-code-ide-plugin/src/test/resources/protocol_fixtures/` | 프로토콜 픽스처 (읽기전용) |
| `.github/workflows/plugin-ci.yml` | CI/CD 게이트 정의 |

### 채팅 응답 대기와 종료 판단

요청 ID는 실제 요청 수명 동안 유지하고 완료·취소·오류·연결 종료에서 정리한다. 모델 추론·MCP 연결 준비·도구 사이 대기에는 도구 카드가 없을 수 있으므로 침묵 시간이나 연결 정상 여부만으로 턴을 종료하면 안 된다. terminal=false는 세그먼트 종료이며 턴을 유지한다. 서버 대화 ID를 복구하면 UI의 메시지 필터에도 같은 ID를 전달한다. 실행 상한은 Runtime이 집행하고 IDE는 확인된 종료 신호를 반영한다.
