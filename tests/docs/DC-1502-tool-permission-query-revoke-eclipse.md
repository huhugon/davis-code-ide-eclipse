# DC-1502 이 PC에 저장된 도구 허용 설정 확인·해제 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1502](https://sk-ai-act.atlassian.net/browse/DC-1502) |
| 관련 PR | 생성 후 연결 (VSCode UX를 그대로 이식) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime이 제공하는 `kind=tool_permission`(`tool_permission_status`/`revoke`/`reset`)을 소비해,
"이 PC에서 항상 허용"(local_allow)으로 등록된 도구 허용 설정을 Davis Preference Page의
"이 PC에서 항상 허용한 도구" 섹션에 노출한다. 행 단위(rule_id) 개별 해제와 전체 초기화
버튼을 제공하며, 이미 이 레포에 구현돼 있던 VSCode DC-1502 UX(설명 문단 없이 섹션 제목만,
행 = 도구명·args_pattern·source 배지 + "해제" 버튼, 목록 아래 "전체 초기화" 버튼)를 그대로
Eclipse SWT로 이식했다.

Runtime 프로토콜/서비스는 별도 PR(davis-code-runtime, 동일 티켓)에서 구현됐다 — 이 PR은
그 프로토콜을 소비하는 IDE 측 배선과 UI만 다룬다. `PersonalMcpSection`(DC-1225)과 동일한
"임베드형 섹션 + static 리스너 레지스트리" 패턴을 그대로 따른다.

**VSCode와의 의도된 차이**: 설정 페이지가 열리는 시점에는 활성 chatId를 알 수 없다는 제약이
VSCode·Eclipse 모두 동일해, 이 섹션은 session_allow는 조회하지 않고 local_allow(현재
프로젝트)만 조회·표시한다(`sendToolPermissionStatus(null)`). 해제도 항상 `source="local"`로만
보낸다.

## 2. 변경 파일

- `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/protocol/ToolPermissionMessage.java` (신규)
- `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/protocol/ToolPermissionRuleInfo.java` (신규)
- `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java`
  — `sendToolPermissionStatus`/`sendToolPermissionRevoke`/`sendToolPermissionReset` 발신,
  `receiveMessage`의 `tool_permission` kind 분기, `handleToolPermissionMessage` +
  `ToolPermissionListener` 정적 레지스트리(mcp_config와 동일한 패턴)
- `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/preference/PersonalToolPermissionSection.java` (신규)
- `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/preference/DavisPreferencePage.java`
  — 섹션 생성/performOk/performDefaults/dispose 배선
- `davis-code-ide-plugin/src/test/resources/protocol_fixtures/tool_permission.*.{c2s,s2c}.json` (6개, Runtime에서 복사)
  + `manifest.json` (count 108→114, 6개 항목 추가)
- `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolFixtureContractTest.java`
  — c2s 3개 액션에 대한 `createToolPermissionRequest` 라우팅 추가
- `davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/protocol/ProtocolFixtureContractTest.java`
  — `ALLOWED_UNROUTED_S2C`에 `tool_permission/*` 3개 추가(mcp_config와 동일하게
  `receiveMessage`가 채팅 경로 도달 전에 가로채므로 default 분기 미도달이 정상)
- `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ToolPermissionMessageTest.java` (신규)

## 3. 테스트 케이스

### 3.1 프로토콜 계층 (자동화)

| ID | 시나리오 | 절차 | 기대 결과 |
|---|---|---|---|
| TC-01 | forRevokeRequest 직렬화 | `ToolPermissionMessage.forRevokeRequest("rule-abc","local")` 직렬화 | `rule_id`/`source` snake_case로 정확히 실림 |
| TC-02 | forStatusOrResetRequest | 정적 팩토리 호출 | `ruleId`/`source` 모두 null |
| TC-03 | status 응답 역직렬화 | local+session 혼합 rules[] JSON 파싱 | `session_rules_included`, 각 rule의 `toolName`/`argsPattern`/`isLocal()` 정확 |
| TC-04 | reset 응답(빈 목록) | 초기화 후 응답 JSON 파싱 | `rules`가 빈 리스트, message에 안내 문구 포함 |
| TC-05 | 모르는 필드 무시 | 응답에 미지 필드 포함 | 예외 없이 파싱 성공 (AGENTS.md #13 가드) |
| TC-06 | c2s 골든 픽스처 계약 | `tool_permission.*.c2s.json` 3개 | `createToolPermissionRequest`가 만든 메시지가 fixture 구조와 일치 |
| TC-07 | s2c 골든 픽스처 계약 | `tool_permission.*.s2c.json` 3개 | `ALLOWED_UNROUTED_S2C` 등록으로 "미적응 채팅 버블 노출" 아님을 검증 |

### 3.2 실사용 검증 (수동, 로컬 Runtime+Eclipse 함께 기동)

| ID | 시나리오 | 절차 | 기대 결과 |
|---|---|---|---|
| TC-08 | 목록 노출 | `run_command`를 "이 PC에서 항상 허용"으로 승인 후 Preference Page 열기 | "이 PC에서 항상 허용한 도구" 섹션에 도구명·스코프(첫 서브커맨드)·"이 PC" 표시로 행 노출 |
| TC-09 | 개별 해제 | 특정 행의 "해제" 클릭 | 그 행만 사라지고 다른 행은 유지, 이후 같은 호출에 승인 모달 다시 뜸 |
| TC-10 | 전체 초기화 | "전체 초기화" 클릭 | 목록 전체가 비워지고, 이후 모든 이전 승인 대상이 다시 모달을 요구함 |
| TC-11 | 빈 상태 표시 | 아무 것도 승인한 적 없는 프로젝트에서 Preference Page 열기 | "저장된 도구 허용 설정이 없습니다." 표시 |

## 4. 엣지 케이스 · 회귀 포인트

- 구버전 Runtime과 연결된 상태에서 설정 페이지를 열면 `tool_permission` kind를 모르는
  Runtime이 에러를 반환하거나 무응답일 수 있다 — 이 경우 "저장된 도구 허용 설정이
  없습니다."만 보이고 별도 에러 팝업은 뜨지 않는다(VSCode와 동일한 known gap, 이번 범위
  밖).
- `PersonalMcpSection`과 달리 정책 게이트(policy on/off)가 없다 — 도구 허용 조회·해제는
  항상 노출된다.
- 설정 페이지가 닫히기 전에 응답이 도착하면 `Display.getDefault().asyncExec` 내부에서
  `sectionRoot`/`bodyComposite` disposed 여부를 재확인해 SWTException을 막는다
  (`PersonalMcpSection`의 DC-878 CRITICAL 함정과 동일 패턴).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~05 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ToolPermissionMessageTest.java` |
| TC-06 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolFixtureContractTest.java` |
| TC-07 | `davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/protocol/ProtocolFixtureContractTest.java` |
| TC-08~11 | 자동화 없음 — SWT 위젯 조작 + Runtime WebSocket 연동이라 headless 단위 테스트 대상 아님(AGENTS.md §3), 수동 검증으로 커버 |

## 6. 검증 결과

| 검증 | 결과 | 비고 |
|---|---|---|
| `mvn -pl davis-code-ide-plugin test` | 실행 예정 | 신규 `ToolPermissionMessageTest` + 두 `ProtocolFixtureContractTest` 회귀 |
| `mvn clean verify` | 실행 예정 | Tycho 전체 빌드 + JaCoCo |
| TC-08~11 (실사용) | 실행 예정 | 로컬 Runtime+Eclipse를 함께 띄워 실제 승인 모달·설정 화면·재승인 흐름 클릭 검증 |
