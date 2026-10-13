# DC-2334 다크 테마 CSS의 미적용 라이트 테마 규칙 정리 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2334](https://sk-ai-act.atlassian.net/browse/DC-2334) |
| 작성자 | skcc-20073960 |
| 관련 PR | [eclipse #490](https://github.com/skccmygit/davis-code-ide-eclipse/pull/490) (feature/DC-2334-chatview-css-light-cleanup → dev) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`chatview.css` 는 다크 테마 전용 파일이다. `ChatViewHtmlLoader` 가 다크는 `chatview.base.css` + `chatview.css`, 라이트는 `chatview.base.css` + `chatview.light.css` 로 조립하므로 라이트 테마에서는 `chatview.css` 가 로드되지 않는다. 그런데 이 파일 안에 `body.theme-light …` 접두사 규칙이 91개(규칙 블록 78개) 있었고, `body` 에 `theme-light` 클래스를 붙이는 코드는 Java·JS 어디에도 없어 어느 테마에서도 적용되지 않았다. 라이트 색을 고치려는 사람이 이 규칙을 수정해도 화면이 바뀌지 않아 혼동을 줬다.

91개 셀렉터 모두 `chatview.light.css` 에 같은 셀렉터 규칙이 있음을 확인한 뒤(누락 0), `chatview.css` 에서 해당 규칙 블록과 라이트 전용 구역 주석을 삭제했다. `chatview.light.css` 는 바꾸지 않았다. `TurnCollapseCssParityTest` 에 `chatview.css` 가 `body.theme-light` 셀렉터를 갖지 않는지 검사를 추가해 재유입을 막고, `AGENTS.md` 함정 7번에 "chatview.css 는 다크 전용, 라이트 색은 chatview.light.css 에만" 규칙을 적었다.

변경 파일: `web/css/chatview.css`(삭제만 260줄), `src/test/.../TurnCollapseCssParityTest.java`, `AGENTS.md`.

## 2. 사전 조건

- Eclipse에 본 플러그인 설치, 라이선스 키 등록, Runtime 연결 완료
- Eclipse 테마를 라이트/다크로 전환할 수 있는 환경 (채팅 뷰는 테마에 맞는 CSS 로 다시 로드된다)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 정리 결과 | `chatview.css` 에서 `body.theme-light` 검색 | 0건 | 정상 | High |
| TC-02 | 다크 테마 화면 동일 | 다크 테마에서 턴 헤더·도구 카드·승인 창·질문 카드·코드 블록·연결 상태·환영 카드·피드백 창의 계산 스타일을 정리 전·후 비교 | 전 항목 동일 | 회귀 | High |
| TC-03 | 라이트 테마 화면 동일 | 라이트 테마에서 TC-02 와 같은 화면 비교 | 전 항목 동일 | 회귀 | High |
| TC-04 | 재유입 차단 | `chatview.css` 에 `body.theme-light .x { color: red; }` 를 넣고 패리티 테스트 실행 | `darkThemeCssHasNoLightThemePrefixedRules` 실패, 위반 줄이 메시지에 표시 | 예외 | Mid |
| TC-05 | 범위 외 변경 없음 | `chatview.light.css`·`chatview.base.css`·Runtime·VSCode·IntelliJ diff | 변경 없음 | 정상 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- 삭제한 규칙 블록의 셀렉터 목록(콤마 구분)은 모두 `body.theme-light` 접두사였다. 접두사 없는 셀렉터가 섞인 목록은 없어 규칙 블록 단위 삭제로 다크 규칙이 빠질 여지가 없다.
- 접두사가 4번 중복된 `body.theme-light body.theme-light body.theme-light body.theme-light .code-content` 도 함께 삭제했다.
- 삭제한 규칙의 선언 값은 `chatview.light.css` 의 같은 셀렉터와 91개 중 55개가 같고 36개가 다르다(예: 도구 상태 성공색 `#16a34a` ↔ `#3fb950`, 연결 상태·런타임 상태 색 `#1a7f37`/`#cf222e` ↔ `#3fb950`/`#f85149`, 코드 블록 배경 `#f6f8fa` ↔ `#ffffff`). 삭제한 쪽은 어느 테마에서도 적용된 적이 없으므로 화면에는 정리 전부터 `chatview.light.css` 값이 나왔고, 정리 후에도 같다. 라이트 색 자체를 바꾸는 것은 이번 범위가 아니다.
- `flashHighlightLight` 키프레임은 `body.theme-light` 규칙이 아니므로 남겼다(이번 범위 밖).
- 정리 전 파일에서 `body` 에 `theme-light` 클래스를 강제로 붙이면 71개 요소의 색이 바뀌고, 정리 후 파일에서는 0개다. 삭제한 규칙이 클래스 부재 때문에만 잠자고 있었다는 뜻이며, 비교 방법이 차이를 잡아낼 수 있음을 함께 보여 준다.

## 5. 자동화 테스트 매핑

| 테스트 | 대응 TC |
|---|---|
| `TurnCollapseCssParityTest.darkThemeCssHasNoLightThemePrefixedRules` — `chatview.css` 에 `body.theme-light` 를 포함한 줄이 없다. 있으면 첫 위반 줄을 메시지에 넣는다 | TC-01·TC-04 |

실행: `mvnw -pl davis-code-ide-plugin test -Dtest=TurnCollapseCssParityTest`

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | `grep -c body.theme-light` 91 → 0 |
| TC-02 | ✅ Pass | 브라우저. 91개 셀렉터 전부 계산 스타일 차이 0 |
| TC-03 | ✅ Pass | 브라우저. 91개 셀렉터 전부 계산 스타일 차이 0 |
| TC-04 | ✅ Pass | 정리 전 `chatview.css` 로 실행 시 새 테스트 실패(RED), 정리 후 통과(GREEN) |
| TC-05 | ✅ Pass | diff 는 `chatview.css`·패리티 테스트·`AGENTS.md`·본 문서뿐 |

브라우저 검증: `chatview.html` 의 `${css}`·`${js}` 를 `ChatViewHtmlLoader.getCssContent/getLightCssContent/getJsContent` 와 같은 순서로 치환해 라이트·다크 × 정리 전·후 4개 화면을 조립하고, 로컬 HTTP 서버로 띄운 상위 페이지에서 4개 iframe 을 열었다. 삭제한 91개 셀렉터(`:hover` 등 상태 의사 클래스는 제거) 각각에 맞는 요소를 DOM 에 만들어 `getComputedStyle` 전 속성과 `::before` content 를 비교했다. 다크 정리 전·후 차이 0, 라이트 정리 전·후 차이 0. 대조군으로 다크·라이트 사이에는 91개 셀렉터 전부 차이가 있어 비교가 테마 차이를 잡아낸다.

자동화: 패리티 테스트 5건 통과. 새 테스트는 정리 전 CSS 에서 실패한다. 플러그인 전체 단위 테스트 1021건 중 실패 2건은 `ArchiveExtractorTest` 의 Windows 환경 기준선 실패로 이번 변경과 무관하다. `node --test tests/*.test.cjs` 53건 중 실패 5건(`injected-split`·`renderQueuedChips`)은 이 머신(Node 24) 로컬에서만 나는 실패다. 분기 기준 커밋(bb1b8f9)을 같은 머신에서 돌려도 같은 5건이 실패하고, dev CI(Node 22)는 같은 커밋이 통과한다. 이번 변경은 JS 를 건드리지 않아 무관하다.

IDE 실측은 수행하지 않았다. 삭제한 규칙은 `body.theme-light` 접두사라 이 클래스를 붙이는 코드가 없는 한 어떤 DOM·hover 상태에서도 매칭되지 않으며, 티켓 완료 기준도 브라우저 조립 비교로 정해져 있다. 파일명·경로·`build.properties` 를 바꾸지 않아 패키징 영향도 없다.
