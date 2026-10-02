# DC-1087 설정 화면에서 전체 MCP 서버(공용 포함) 연결 상태 확인

| 항목 | 내용 |
|---|---|
| Jira | [DC-1087](https://sk-ai-act.atlassian.net/browse/DC-1087) |
| 작성자 | skaxp-2500144 |
| 관련 PR | (push 후 생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime의 `mcp_config_status` 응답 범위가 "개인 자격이 필요한 서버"에서 "프로젝트에 설정된 서버
전체(공용 포함)"로 넓어지고, 각 서버 항목에 `connected`·`last_error` 필드가 추가됐다. 개인 자격이
필요 없는 공용 서버는 새 `auth_mode` 값 `"shared"`로 내려온다.

최초 설계에 있던 "턴마다 연결 실패 안내문" Runtime 미들웨어는 팀 논의로 제거하고, **설정 화면에서
사용자가 원할 때 확인하는 방식**으로 완전히 대체했다. 따라서 이 IDE 변경이 DC-1087의 사용자 노출
경로 전부다.

Eclipse 쪽 변경:

- `McpServerStatus`(Jackson DTO): `connected`(Boolean, 미수신 시 null)·`lastError` 필드와
  `isShared()` 헬퍼 추가.
- `PersonalMcpSection`: `createSharedServerRow()` 신설 — 공용 서버는 자격 입력 필드·버튼 없이
  이름 + 연결 배지만 있는 `Group`으로 그린다. 개인 MCP 자격 정책과 무관하므로 `policyEnabled`
  게이팅 밖에 둔다. 기존 stdio/oauth 행에도 연결 배지를 추가한다.
- 배지 색상은 기존 `updateTestResult`/`updateOAuthStatus`와 같은
  `SWT.COLOR_DARK_GREEN`/`SWT.COLOR_RED` 패턴을 따른다.

`last_error`는 Runtime의 raw exception 텍스트라 사용자 화면에 노출하지 않는다(팀 판단) — 표시는
"연결됨"/"연결 끊김" 두 가지뿐이다.

## 2. 사전 조건

- DTO 와이어 포맷은 Jackson 라운드트립 단위 테스트로 검증:
  `mvnw -pl davis-code-ide-plugin test -Dtest=McpConfigMessageTest`
- SWT UI 자체(`PersonalMcpSection`)는 이 레포에 렌더링 단위 테스트 선례가 없어 **컴파일 확인 +
  실사용 검증**으로 대체한다(IntelliJ와 동일한 이유).

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 공용 서버 DTO 역직렬화 | `auth_mode:"shared"`, `connected:false`, `last_error:"401 Unauthorized"` JSON | `isShared()`=true, `isOAuth()`=false, `connected`=false, `lastError`="401 Unauthorized" | 신규 | High |
| TC-02 | 구버전 Runtime 응답(필드 없음) | `connected`/`last_error` 키가 없는 JSON | `connected`=null, `lastError`=null, `isShared()`=false | 회귀 | High |
| TC-03 | 공용 서버 카드가 그려진다 | `auth_mode:"shared"` 서버 포함 status 수신 | 서버 이름 타이틀 + 연결 배지만 있는 `Group`(입력 필드·버튼 없음) | 신규 | High |
| TC-04 | 공용 서버는 개인 자격 정책이 꺼져도 보인다 | `policy_enabled:false` + 공용 서버 | 정책 미허용 안내와 **함께** 공용 카드가 보인다 | 신규 | High |
| TC-05 | 기존 카드에도 배지가 붙는다 | `configured:true` stdio 서버, `connected:false` | `[설정됨]` 타이틀 아래 빨간 "연결 끊김" | 신규 | Mid |
| TC-06 | 자격이 아직 없는 개인 서버에는 배지를 안 단다 | `configured:false` 또는 `oauthAuthenticated:false` | `[미설정]`/`[미로그인]`만 보이고 "연결됨"은 안 보임 | 회귀 | High |
| TC-07 | 개인 자격 빈 안내는 공용 서버를 제외한 개수로 판정한다 | 공용 서버만 1개, `policy_enabled:true` | 공용 카드 + "개인 자격이 필요한 MCP 서버가 없습니다." 동시 표시 | 신규 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- **구버전 Runtime과의 조합(TC-02/TC-05)**: `connected`가 아예 안 오는 경우 "연결됨"으로 보면 실제
  장애가 가려지고(fail-open), "연결 끊김"으로 보면 멀쩡한 서버가 전부 빨갛게 뜬다(fail-closed).
  둘 다 거짓말이므로 DTO 필드를 원시 `boolean`(기본 false/true)이 아니라 **`Boolean`(null 허용)**
  으로 두고, null이면 배지를 생략한다.
- **"미로그인 · 연결됨" 모순(TC-06)**: Runtime의 `connected`는 네거티브 캐시를 비차단으로 훑은
  결과라 "최근 실패 기록이 없다"는 뜻이지 "지금 살아 있다"는 보장이 아니다. 연결을 시도해본 적
  없는 서버도 `connected=true`로 내려오므로, 자격이 갖춰진 뒤에만 배지를 보여준다. 공용 서버는
  자격 전제 자체가 없어 항상 보여준다.
- `@JsonIgnoreProperties(ignoreUnknown = true)` 덕분에 Runtime이 더 많은 필드를 보내도 서버 목록
  전체가 드롭되지 않는다(기존 DC-1225 설계 유지).
- `rebuildBody()`는 공용 서버를 `policyEnabled` 밖에서 먼저 그린다. 정책이 꺼져 있으면 개인 자격
  서버는 (DC-1225부터의 기존 동작대로) 목록 자체가 보이지 않는다 — 이번 변경의 범위 밖.
- VSCode·IntelliJ에도 같은 UI가 적용됨 — 각 레포의 `tests/docs/DC-1087-mcp-connection-status-*.md` 참고.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/McpConfigMessageTest.java` — `DC-1087: shared server deserializes auth_mode/connected/last_error and isShared() is true` |
| TC-02 | 같은 파일 — `DC-1087: connected stays null when a pre-DC-1087 Runtime omits it (unknown, not connected)` |
| TC-03~07 | (없음 — SWT UI 렌더링 테스트 선례가 없어 컴파일 확인 + 실사용 검증으로 대체) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~02 | ✅ Pass | `mvnw -pl davis-code-ide-plugin test -Dtest=McpConfigMessageTest` 6 테스트 통과 |
| TC-03~07 | ✅ Pass | 외부 Runtime 모드(`-Ddavis.runtime.external=true`)로 DC-1087 브랜치 런타임에 연결해 설정 화면 확인 — 공용 `github`은 "연결 끊김"(토큰 만료), 자격 미설정인 `github-personal`은 배지 없음, 로그인된 `jira-personal`은 "연결됨" |
