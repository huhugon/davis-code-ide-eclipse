# DC-2062 런타임 재시작 후 개인 MCP 로그인 자동 복구 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2062](https://sk-ai-act.atlassian.net/browse/DC-2062) |
| 작성자 | skcc-20073960 |
| 관련 PR | [eclipse #458](https://github.com/skccmygit/davis-code-ide-eclipse/pull/458) (feature/DC-2062-mcp-oauth-restore-after-auth → dev) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

런타임이 재시작되면 개인 원격 MCP 서버의 로그인 상태가 풀린다. Runtime 은 access token 을 프로세스 메모리에만 두고 refresh token 은 IDE 보안 저장소에 있어, IDE 가 `mcp_oauth_restore` 를 다시 보내야 재발급된다.

Eclipse 는 두 가지가 잘못돼 있었다.

**요청 시점.** 복구 요청을 설정 화면(`PersonalMcpSection`)을 열 때만 보냈다. 설정을 열지 않으면 복구가 실행되지 않아 채팅에서 해당 MCP 도구만 실패한다.

**응답 수신.** 복구 응답을 받는 리스너와 토큰 저장이 설정 화면과 수명을 같이 했다. 화면이 닫혀 있으면 응답을 받을 대상이 없어 갱신된 refresh token 이 저장되지 않았다.

복구는 인증 완료 지점(`ChatContentView.proceedAfterAuth`)에서 연결당 1회 보내고, 응답 수신·토큰 저장은 플러그인 시작 시 등록하는 상시 리스너(`PersonalMcpOAuthRestoreService`)가 담당한다. 설정 화면은 같은 응답으로 표시만 갱신하고, 자기가 보낸 요청의 오류만 다이얼로그로 알린다. VSCode 의 같은 작업(DC-2057)과 구조를 맞췄다.

## 2. 사전 조건

- Eclipse 에 본 플러그인 설치, 라이선스 키 등록 완료
- 재연결은 런타임 재기동으로 만든다. Eclipse 에는 재연결 버튼이 없고 런타임이 돌아오면 자동 재접속한다
- 개인 MCP 사용 정책 활성화(`mcp_personal_credentials_enabled=true`), OAuth 로그인이 필요한 원격 MCP 서버가 프로젝트 설정에 하나 이상 존재
- 해당 서버에 설정 화면에서 OAuth 로그인 1회 완료 상태(보안 저장소에 refresh token 보관)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 런타임 재시작 후 설정 화면 없이 복구 | 1. 로그인 완료 상태<br>2. 런타임 종료 후 재기동, Eclipse 가 재연결·인증 완료<br>3. 설정 화면을 열지 않고 채팅에서 해당 MCP 도구 사용 | 도구가 정상 동작한다. 이후 설정 화면을 열면 서버가 `[로그인됨]` 으로 표시된다 | 정상 | High |
| TC-02 | 복구 요청 시점 | 런타임 로그를 연결 시점부터 관찰 | `mcp_oauth_restore` 가 인증(`auth_request` VALID) 이후에 도착한다. 연결 직후 `kind=mcp_config` 실패 응답이 없다 | 정상 | High |
| TC-03 | 화면 없이 갱신 토큰 저장 | 1. 설정 화면을 닫은 채 런타임 재시작으로 복구 발생<br>2. Eclipse 재시작<br>3. 다시 런타임 연결 | 브라우저 로그인 없이 로그인 상태가 복구된다 (복구 시 받은 refresh token 이 저장됐다는 뜻) | 정상 | High |
| TC-04 | 백그라운드 복구 실패 시 팝업 없음 | 1. 관리자 정책으로 개인 MCP 사용을 끔<br>2. 설정 화면을 연 채로 런타임 재기동(Eclipse 는 자동 재접속, 재연결 버튼 없음)<br>3. 정책 복원 후 런타임 재기동<br>4. 설정 화면을 닫았다가 다시 엶 | 2 에서 오류 다이얼로그가 뜨지 않는다. 4 에서 브라우저 로그인 없이 `[로그인됨]` 으로 표시된다 (거부 시 토큰을 지우지 않았다는 확인). 열어 둔 화면의 자동 갱신은 판정 대상이 아니다 | 예외 | Mid |
| TC-05 | 재발급 실패 시 토큰 정리 | 저장된 refresh token 이 무효인 상태(서버 측 취소)에서 런타임 재기동 | 설정 화면의 서버가 `[미로그인]` 으로 표시되고 `OAuth로 로그인` 버튼이 보인다 | 예외 | Mid |
| TC-06 | 사용자 로그인 실패 알림 유지 | 설정 화면에서 `OAuth로 로그인` 후 브라우저에서 취소 | 실패 다이얼로그가 표시된다 (회귀 방지) | 회귀 | Mid |
| TC-07 | 설정 화면 진입 시 복구 미발송 | 로그인 완료 상태에서 설정 화면을 여닫으며 런타임 로그 관찰 | 설정 화면을 열 때 `mcp_oauth_restore` 가 나가지 않는다. `mcp_config_status` 조회만 나간다 | 정상 | Low |

## 4. 엣지 케이스 · 회귀 포인트

- **연결당 1회 보장.** 인증 VALID 응답은 같은 연결에서 여러 번 올 수 있다(`auth_state` 와 `auth_request` 양쪽). `proceedAfterAuth` 의 기존 가드(`workspaceSyncSentAfterAuth`)가 복구 발송도 함께 막는다.
- **응답 리스너 이중 수신.** 서비스와 설정 화면이 같은 `mcp_oauth_complete` 를 받는다. 저장·정리는 서비스만 하고 화면은 표시만 하므로 이중 저장이 없다. 화면은 응답 후 `mcp_config_status` 를 재조회해 만료 시각·버튼 라벨을 최신화한다.
- **토큰 정리 경로 구분.** 재발급 실패(`mcp_oauth_complete` 실패 응답)일 때만 토큰을 지운다. 정책·인증 거부(`error` 응답)로는 지우지 않는다.
- **오류 다이얼로그 범위.** 설정 화면은 자기 `pendingRequests` 에 있는 요청(set·test·oauthStart)의 오류만 다이얼로그로 알린다. 이 화면이 보내지 않은 요청의 거부는 로그로만 남긴다. set 거부(정책 위반)는 계속 다이얼로그로 표시된다.
- **응답 대기 만료.** 서비스의 복구 대기 항목은 310초 뒤 다음 발송 시점에 정리된다. 그보다 늦게 도착한 `error` 는 복구 결과로 분류되지 않고 무시된다.
- **열어 둔 설정 화면의 갱신.** 런타임 재기동 후 열려 있는 설정 화면이 서버 상태를 다시 그리지 않는 현상이 있다. 이번 범위 밖(별도 티켓 후보)이며, 이 문서의 확인 절차는 화면을 닫았다 다시 여는 방식으로 우회한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `src/test/java/com/skax/davis/ui/preference/PersonalMcpOAuthRestoreCoordinatorTest.java::restoreAllSendsOnePerStoredServer` |
| TC-03 | `PersonalMcpOAuthRestoreCoordinatorTest::restoreSuccessSavesRefreshedToken` |
| TC-04 | `PersonalMcpOAuthRestoreCoordinatorTest::rejectedRestoreKeepsToken` |
| TC-05 | `PersonalMcpOAuthRestoreCoordinatorTest::reissueFailureClearsToken` |
| (경계) | `PersonalMcpOAuthRestoreCoordinatorTest::unrelatedErrorIsIgnored` |

TC-02·TC-06·TC-07 은 SWT 뷰·WebSocket 배선이라 단위 테스트 대상이 아니다(수동 확인).

## 6. 검증 결과

원격 OAuth MCP 서버(jira-personal·github)로 수동 검증했다. 재연결은 런타임 재기동으로 만들었다.

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 수동 |
| TC-02 | ✅ Pass | 수동 |
| TC-03 | ✅ Pass | 수동 + 자동화 |
| TC-04 | ✅ Pass | 수동(설정 화면 닫았다 다시 여는 절차) + 자동화 |
| TC-05 | ✅ Pass | 자동화만. 무효 refresh token 을 만들 수 없어 수동 미검증 |
| TC-06 | ✅ Pass | 수동 |
| TC-07 | ✅ Pass | 수동 |

플러그인 단위 테스트 전체 실행 시 `ArchiveExtractorTest` 2건이 실패하나 이번 변경과 무관한 기준선 실패다(변경 전 소스에서도 같은 결과).
