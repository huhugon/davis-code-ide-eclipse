# 웹뷰 자산·CSS — 함정

이 레포 AGENTS.md 의 함정 항목 중 WebView 자산 등록, 테마 CSS, CSS 주입, 설치본 jar 패키징에 관한 것이다. 이 영역을 고치거나 리뷰하기 전에 읽는다.

#### 2. WebView 자산 로딩 실패 (SWT Browser)
- **증상**: HTML/CSS/JS가 로드되지 않거나 스타일 무시됨.
- **원인**: 외부 `<link href="...">` / `<script src="...">` 는 bundleresource:// 미작동.
- **대응**: 모든 JS/CSS를 번들 내부에 인라인하거나 `bundleresource://` 프로토콜로 로드.
  - 예: `<img src="bundleresource:///path/to/image.png">`
- **신규 자산 등록 절차**: CSS/JS는 `ChatViewHtmlLoader`(`davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/view/ChatViewHtmlLoader.java`)가 `${css}`/`${js}` 자리에 문자열로 inline 주입하는 것이 정식 패턴. 새 파일은 `getCssContent()`/`getLightCssContent()`/`getJsContent()`에 `loadResourceFile("web/css/<file>.css")` 호출로 등록한다 (JS는 의존 순서 주의). chatview.html에 외부 `<link>`/`<script src>`를 추가하면 silent 미로드 — 금지. (외부 tag 패턴은 VSCode/IntelliJ webview에서만 유효) **로더 등록만으로 끝이 아니다** — 같은 파일을 `build.properties`의 `bin.includes`에도 넣어야 설치본 jar에 들어간다 (함정 14).

#### 7. 다크/라이트 테마 CSS 패리티
- **증상**: 한쪽 테마에서만 스타일 누락·이중 렌더링 (다른 테마는 정상).
- **원인**: `ChatViewHtmlLoader`가 테마 공유 `web/css/chatview.base.css` 뒤에 다크=`web/css/chatview.css`, 라이트=`web/css/chatview.light.css` 중 **테마당 한 파일만** 붙여 주입한다. 레이아웃·구분자 같은 구조 규칙을 테마 파일 한쪽에만 두면 반대 테마에서 조용히 빠진다.
- **대응**: 색과 무관한 구조 규칙(`display`·`gap`·`cursor`·`::before` 구분자 등)은 `chatview.base.css`에 한 번만 정의하고, 테마 파일에는 색만 둔다. 턴 헤더·접힘 규칙은 `TurnCollapseCssParityTest`가 base 단일 정의와 테마 파일의 색 외 속성 부재를 검사한다. 색은 두 테마 파일을 함께 수정한다. 입력창은 `textarea#chat-input`(글자 transparent, 커서만 표시) 위에 `div#chat-input-highlight` 미러를 겹치는 2겹 구조라 특히 패리티에 민감. 빌드 없이 실 CSS 추출 + 로컬 HTTP 서버(Playwright는 file:// 차단) 스크린샷으로 두 테마를 빠르게 검증할 수 있다.
- **`chatview.css` 는 다크 테마 전용이다.** 라이트 테마 색은 `chatview.light.css` 에만 쓴다. `chatview.css` 안의 `body.theme-light` 접두사 규칙은 적용되지 않는다 — 라이트에서는 파일 자체가 로드되지 않고, `body` 에 `theme-light` 클래스를 붙이는 코드도 없다. `TurnCollapseCssParityTest.darkThemeCssHasNoLightThemePrefixedRules` 가 재유입을 막는다.

#### 8. CSS concat 주입 시 UTF-8 BOM
- **증상**: `:root`에 정의한 디자인 토큰(`--panel-bg` 등)이 적용되지 않고 인라인 `var(--x, 폴백)`의 하드코딩 폴백만 렌더링.
- **원인**: 여러 리소스를 문자열 concat으로 주입하므로, 파일 선두의 BOM(U+FEFF)이 병합 스트림 **중간**에 남으면 바로 뒤 첫 셀렉터가 무효화되어 그 규칙 블록 전체가 드롭된다.
- **대응**: `ChatViewHtmlLoader.loadResourceFile()`에 선두 BOM strip 가드가 내장돼 있다 — concat 주입 로더를 새로 만들면 동일 가드를 반드시 둘 것. "토큰을 정의했는데 미적용"이면 mid-stream BOM 또는 앞 파일의 안 닫힌 brace를 의심. BOM은 비가시 문자라 편집기 치환이 모호하므로 `python3` byte-replace로 제거한다.

#### 14. web/ 리소스가 설치본 jar에서만 빠짐 (build.properties 누락)
- **증상**: PDE 런타임 워크벤치에서는 정상인데 update site로 설치한 플러그인에서만 특정 UI(예: 백그라운드 잡 카드)가 오류 없이 표시되지 않는다. `.log`에 `Resource not found: web/js/<file>`만 남는다.
- **원인**: Tycho는 `build.properties`의 `bin.includes`에 나열된 파일만 jar에 넣는다. 개발 모드는 프로젝트 디렉터리 전체가 클래스패스라 누락이 드러나지 않는다. `ChatViewHtmlLoader.loadResourceFile()`은 리소스 부재를 error 로그 + 빈 문자열로 삼키므로(뷰 전체가 죽지 않게 하는 의도적 설계) 병합 HTML은 정상 생성되고, 그 파일이 정의하던 전역(`AxgenticJobs` 등)만 조용히 없어진다. 공유 자산 동기화(메타 리포 `tools/sync-davis-progress.sh`)는 사본과 sha256 매니페스트만 갱신하고 `bin.includes` 등록은 하지 않으며, CI 매니페스트 가드(`shasum -c`)도 사본 내용의 정본 일치만 검사한다. chatview.base.css·styles.css·davis-progress.iife.js·axgentic-jobs.iife.js가 모두 이 경로로 한 번씩 빠졌다.
- **대응**: `ChatViewHtmlLoader`에 `loadResourceFile("web/...")`을 추가하면 **같은 PR에서 `build.properties` `bin.includes`에도 등록한다** (`web/html/`처럼 디렉터리 항목으로 덮이는 경우만 예외). `ChatViewHtmlLoaderPackagingTest`가 로더 소스의 `loadResourceFile("web/...")` 리터럴 전부를 `bin.includes`와 대조해 누락을 실패시킨다 — 이 테스트가 빨간불이면 원인은 등록 누락이지 테스트가 아니다. 설치본 검증이 필요하면 `mvnw -pl davis-code-ide-plugin package` 후 `target/*.jar`의 `web/` 목록을 직접 확인한다.
