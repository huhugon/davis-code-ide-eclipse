# DC-1929 설정 새로고침 버튼 + 반영 시점 호버 툴팁 (Eclipse)

| 관련 PR | (push 후 채움) — Runtime DC-1926 · VSCode DC-1927 |

## 1. 개요

DC-1859 에픽("변경한 설정이 재기동 없이 반영되고 반영 시점이 보인다")의 IDE 진입점을 VSCode와
동일한 범위로 Eclipse 플러그인에 이식한다. Runtime의 `config_reload`/`config_status` 프로토콜
액션은 DC-1926에서 이미 완성돼 있고, Eclipse가 새로 만드는 것은 그 프로토콜에 대한 송수신
코드와 헤더 UI뿐이다.

- 채팅 헤더에 **상시 노출 아이콘 버튼**(새로고침 아이콘, 내보내기 버튼 옆) — 클릭 시
  `config_reload` 전송, Runtime이 조립한 결과 문구를 토스트로 노출
- 같은 버튼에 **마우스 오버 시** `config_status`를 조회해 5개 항목(프로젝트 설정·에이전트·
  MCP 서버·스킬·훅)의 다음 자동 갱신까지 남은 시간을 툴팁으로 표시. 훅은 별도 캐시가 없어
  "설정" 항목의 `next_refresh_in_seconds` 값을 그대로 재사용(Runtime·VSCode와 동일 규칙)
- 신규 Jackson 모델 없음 — `WebSocketMessage.data`가 이미 범용 `Map<String,Object>`라
  `chat_history_list`/`permission_mode_changed`와 같은 패스스루 관례를 그대로 따름
  (`ProtocolForwardCompatTest` 등록 대상 아님)
- 송신은 `MessageFactory.createXxx()`를 거치지 않고 `ChatWebSocketManager`에서
  `WebSocketMessage.builder()`로 직접 구성(`sendToolPermissionStatus` 선례와 동형, chatId 불필요)
- 범위 밖: IntelliJ(DC-1928, 별도 티켓), config_status/config_reload에 대한 자동 폴링(호버
  시점에만 조회 — VSCode와 동일)

## 2. 사전 조건

- Runtime이 `config_reload`/`config_status` 지원 버전(DC-1926 브랜치
  `feature/DC-1926-config-reload-refresh-status` 이상)으로 실행 중
- Eclipse 런타임 워크벤치에서 플러그인 실행, Runtime 연결 후 대화 1턴 이상 진행

## 3. 테스트 케이스

| ID | 시나리오 | 기대 결과 |
|---|---|---|
| TC-01 | 헤더 확인 | 내보내기 버튼과 피드백 버튼 사이에 새로고침 아이콘 버튼 1개, 상시 노출(비활성 상태 없음) |
| TC-02 | 아이콘 클릭 | `config_reload` 전송 → 응답 도착 시 토스트로 결과 문구("다음 요청부터 적용됩니다" 류) 노출, 연타 방지(2초간 재비활성화) |
| TC-03 | 아이콘 마우스 오버 | `config_status` 전송 → 응답 도착 시 5개 항목(프로젝트 설정·에이전트·MCP 서버·스킬·훅)과 각각의 "OO분 후 자동 갱신"/"곧 자동 갱신"/"자동 갱신 없음" 텍스트가 팝업으로 표시 |
| TC-04 | 마우스 아웃 | 툴팁 팝업이 닫힘 |
| TC-05 | 다크/라이트 테마 전환 | 툴팁 배경·테두리·텍스트 색상이 각 테마에 맞게 렌더(레이아웃은 `chatview.base.css` 공통, 색상만 `chatview.css`/`chatview.light.css`로 분리) |
| TC-06 | Runtime을 내린 상태에서 클릭 | 실패 응답(있다면) 또는 무응답 — 기존 설정은 그대로 유지(stale fallback, Runtime 쪽 계약) |
| TC-07 | 새로고침 중 진행 중인 스트림 | 스트림이 끊기지 않고 계속 진행 |
| TC-08 | 훅 항목 값 | "훅"의 남은 시간이 "프로젝트 설정"과 항상 동일한 값(같은 `next_refresh_in_seconds` 재사용) |

## 4. 엣지 케이스 · 회귀 포인트

- `data`는 신규 POJO 없이 `Map<String,Object>` 그대로 전달 — `items` 배열의 각 원소는
  `{label, next_refresh_in_seconds}` (Jackson 자동 매핑, 필드 추가 시에도 무시됨)
- `config_status` 응답 JSON은 `JsonUtil.toJsonString` → `StringEscapeUtil.escapeJavaScript` →
  `browser.execute`로 전달(기존 `chat_history_list`와 동일 이스케이프 경로) — U+2028/U+2029
  포함 문자열이 와도 JS 파싱이 깨지지 않아야 함
- `config_reload`/`config_status`는 `chatId` 없이 프로젝트 스코프로 전송 — 여러 대화 탭이 있어도
  동작에 영향 없음
- 헤더 팝업은 `#header-actions` 컨테이너 기준 `right:0` 앵커(export-menu-popup과 동일 관례) —
  버튼 바로 아래가 아니라 헤더 우측 끝에 뜬다(기존 export 드롭다운과 같은 기존 한계)

## 5. 자동화 테스트 매핑

| 항목 | 테스트 |
|---|---|
| 프로토콜 계약(c2s/s2c) | `ui/chat/protocol/ProtocolFixtureContractTest.java` — `agent_config/config_reload`, `agent_config/config_status` 라우팅 분기(디렉터리 동적 스캔이라 픽스처 추가만으로 대상에 포함, 이번에 route 매핑 + `createConfigStatus()` 헬퍼 추가) |
| 라우팅 미적응 방지 | `runtime/protocol/ProtocolFixtureContractTest.java` — `testAllS2CFixturesRouteToKnownHandler`(config_status가 default 분기로 새지 않는지) |
| UI/브리지/스레딩(호버 툴팁, 토스트) | 수동(headless SWT 단위 테스트 불가 — AGENTS 관례) |

## 6. 검증 결과

- `mvn -pl davis-code-ide-plugin compile` — BUILD SUCCESS
- `mvn -pl davis-code-ide-plugin test` — Tests run: 807, Failures: 0, Errors: 0, BUILD SUCCESS
  (`ui.chat.protocol.ProtocolFixtureContractTest` 113건, `runtime.protocol.ProtocolFixtureContractTest`
  전 스위트 포함 — `agent_config.config_reload`/`agent_config.config_status` c2s·s2c 모두 통과)
- E2E(수동): 미실시 — 실제 Eclipse 워크벤치 기동 및 Runtime 연결 필요, PR 리뷰 전 사용자 확인 예정
