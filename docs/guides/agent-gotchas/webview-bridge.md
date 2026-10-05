# 웹뷰 브릿지 — 함정

이 레포 AGENTS.md 의 함정 항목 중 Java 와 JS 사이 문자열 삽입, SWT.EDGE BrowserFunction 초기화에 관한 것이다. 이 영역을 고치거나 리뷰하기 전에 읽는다.

#### 9. Java→JS 인라인 삽입 escape (U+2028/U+2029)
- **증상**: `Browser.execute("show('" + data + "')")` 류 호출이 특정 데이터에서만 SyntaxError로 깨져 모달 등 UI가 무반응.
- **원인**: U+2028/U+2029는 JS 문자열 리터럴을 끊는 line terminator인데, `\n`·quote만 escape하는 유틸은 이를 통과시킨다. 긴 본문 전달 시 노출 확률이 높다.
- **대응**: Java→JS 문자열 삽입은 반드시 `com.skax.davis.util.StringEscapeUtil.escapeJavaScript()`를 경유한다 (U+2028/2029 처리 포함). Java 소스에 해당 문자를 리터럴로 쓰면 컴파일러 lexer가 토큰화 전에 줄바꿈으로 치환해 unterminated string 컴파일 에러가 난다 — `String.valueOf((char) 0x2028)`로 우회할 것.

#### 10. SWT.EDGE BrowserFunction 초기화 레이스 (Windows)
- **증상**: 채팅 뷰가 간헐적으로 `SWTException: waiting for Edge operation to terminate timed out`으로 초기화 실패. warm 상태에서는 정상이라 재현이 어렵다.
- **원인**: `new Browser(SWT.EDGE)` 직후의 BrowserFunction 등록은 내부적으로 WebView2 controller 준비를 최대 5초 동기 대기한다 — 콜드스타트가 5초를 넘으면 첫 함수 생성에서 타임아웃.
- **대응**: `ChatContentView`의 2단계 warm-up이 의도된 설계다: 빈 HTML `setText` → `completed`(= controller ready) 후 BrowserFunction 등록 + 실 HTML `setText` (`completed` 누락 대비 `timerExec` 폴백 + `browserInitSequenceStarted` 1회 가드). 이 순서를 "단순화"하지 말 것 — 실 페이지의 `completed`에서 등록하면 뷰 재오픈 시 캐시 HTML 동기 로드로 `davis*` 브릿지가 안 붙는 원 버그가 재발한다.
