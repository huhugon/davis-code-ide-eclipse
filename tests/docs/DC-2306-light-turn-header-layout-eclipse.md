# DC-2306 라이트 테마 턴 헤더 간격·구분자 표시 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2306](https://sk-ai-act.atlassian.net/browse/DC-2306) |
| 작성자 | skcc-20073960 |
| 관련 PR | [eclipse #482](https://github.com/skccmygit/davis-code-ide-eclipse/pull/482) (feature/DC-2306-light-turn-header-layout → dev) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

라이트 테마에서 응답 턴 헤더가 `AXGentic Code1 step7s` 로 붙어 보였다. 다크 테마와 VSCode 는 `AXGentic Code · 1 step · 7s` 로 간격과 가운뎃점이 있다.

원인은 CSS 배치다. `ChatViewHtmlLoader` 는 테마 공유 `chatview.base.css` 뒤에 테마 파일 하나(다크 `chatview.css` / 라이트 `chatview.light.css`)만 붙여 주입하는데, 턴 헤더의 레이아웃(flex·gap)·굵기·크기·`::before` 가운뎃점 규칙이 다크 파일에만 있었다. 라이트 테마에서는 헤더가 inline 흐름으로 그려졌다.

헤더 구조 규칙(`.cc-turn-header` 레이아웃, 토글 가능 헤더의 `cursor`·`transition`, `.cc-turn-agent` 굵기, `.cc-turn-step-count`·`.cc-turn-time` 크기와 `::before` 구분자)을 `chatview.base.css` 로 옮기고 테마 파일에는 색만 남겼다. `TurnCollapseCssParityTest` 가 이 배치를 검사한다.

변경 파일: `web/css/chatview.base.css`, `web/css/chatview.css`, `web/css/chatview.light.css`, `src/test/.../TurnCollapseCssParityTest.java`, `AGENTS.md`(함정 7번 갱신·16번 추가).

## 2. 사전 조건

- Eclipse에 본 플러그인 설치, 라이선스 키 등록, Runtime 연결 완료
- Eclipse 테마를 라이트/다크로 전환할 수 있는 환경 (채팅 뷰는 테마에 맞는 CSS 로 다시 로드된다)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 라이트 테마 헤더 (결함 재현) | 라이트 테마에서 도구를 1회 이상 쓰는 요청을 보내고 턴 종료 | 헤더 `AXGentic Code · N step · Ns`, 항목 사이 간격 | 회귀 | High |
| TC-02 | 다크 테마 헤더 | 다크 테마에서 TC-01 과 같은 요청 | 표시·색이 수정 전과 같다 | 회귀 | High |
| TC-03 | 헤더 토글 | 두 테마에서 종료된 턴 헤더에 마우스를 올리고 클릭 | 포인터 커서, hover 색 변화, 클릭 시 step 접힘/펼침 | 회귀 | Mid |
| TC-04 | 진행 중 턴 | 응답 진행 중 헤더 확인 | step 수·시간이 없을 때는 에이전트명만, 생기면 가운뎃점과 함께 표시 | 정상 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- 다크 테마는 규칙 위치만 바뀌었다. base 가 테마 파일보다 먼저 주입되므로 다크 파일에 남긴 색(`#7d8590`, hover `#d6d9de`)이 그대로 적용된다 (TC-02).
- 라이트 테마 헤더 기본 색은 지정하지 않았다(본문 글자색 상속, 수정 전과 같다). hover 색 `#343a40` 은 라이트 파일에 그대로 있다.
- 접힘·토글 화살표 규칙은 이미 base 에 있었고 이번 변경과 무관하다 (TC-03).
- `chatview.css` 안의 `body.theme-light …` 규칙은 이 클래스를 붙이는 코드가 없어 적용되지 않는다. 이번 변경 범위가 아니다.

## 5. 자동화 테스트 매핑

| 테스트 | 대응 TC |
|---|---|
| `TurnCollapseCssParityTest.headerStructuralRulesLiveInSharedBaseCss` — 헤더 구조 규칙 5개가 base 에 있고, flex 레이아웃·가운뎃점 구분자를 포함한다 | TC-01 |
| `TurnCollapseCssParityTest.themeFilesKeepOnlyColorForHeaderRules` — 두 테마 파일의 같은 셀렉터 규칙에 `color` 외 속성이 없다 | TC-01·TC-02 |

실행: `mvnw -pl davis-code-ide-plugin test -Dtest=TurnCollapseCssParityTest`

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 자동화 + 브라우저 + IDE. 수정 전 `display: block`·구분자 없음·`AXGentic Code1 step7s` 재현, 수정 후 `display: flex`·`gap 6px`·`::before "· "` |
| TC-02 | ✅ Pass | 브라우저 + IDE. 수정 전·후 display·gap·cursor·색·구분자·굵기 모두 같음 |
| TC-03 | ✅ Pass | IDE (두 테마) |
| TC-04 | ✅ Pass | IDE |

자동화: 확장한 패리티 테스트 2건이 수정 전 실패, 수정 후 통과(4건). 플러그인 전체 단위 테스트 1000건 중 실패 2건은 `ArchiveExtractorTest` 의 Windows 환경 기준선 실패로 이번 변경과 무관하다. `node --test tests/*.test.cjs` 46건 통과.

브라우저 검증: `chatview.html` 에 `ChatViewHtmlLoader` 와 같은 순서로 테마별 CSS·JS 를 주입해 라이트·다크 × 수정 전·후 4개 화면을 띄우고, `ensureTurnHeader` 로 헤더를 만든 뒤 계산된 스타일과 표시 텍스트를 비교했다.

### IDE 실측

수정본 소스로 Eclipse 를 띄우고 로컬 Runtime 연결 상태에서 라이트·다크 테마로 TC-01~04 를 실행했다. 전 항목 통과.
