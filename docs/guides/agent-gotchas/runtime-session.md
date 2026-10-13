# 런타임 세션·응답 수명 — 함정

이 레포 AGENTS.md 의 함정 항목 중 세션 단위 요청 시점, 응답 구독, 채팅 응답 대기와 종료 판단, Runtime 정지·교체에 관한 것이다. 이 영역을 고치거나 리뷰하기 전에 읽는다.

#### 15. 세션 단위 요청은 인증 완료 후에 보내고, 응답 구독은 화면 수명에 묶지 않는다
- **증상**: Runtime 재기동 후 개인 원격 MCP 로그인이 풀린 채로 남는다. 설정 화면을 열어야만 복구되고, 화면을 닫아 두면 갱신된 refresh token 이 저장되지 않아 다음 Eclipse 재시작에서 다시 로그인해야 한다. 연결 직후에 보내면 `세션 인증이 완료되지 않았습니다(project_id 없음)` 오류가 돌아온다.
- **원인**: Runtime 세션의 `project_id` 는 라이선스 인증 응답으로만 채워지므로 인증 전 요청은 정책 검증에서 거부된다. 인증 게이트는 전역 인증(같은 Runtime 프로세스에서 한 번이라도 인증 성공)이 있으면 요청을 통과시켜, 거부가 AUTH_REQUIRED 가 아니라 서비스 오류로 돌아온다. `mcp_config` 응답 리스너를 설정 화면(`PersonalMcpSection`)에서 등록·해제하면 화면이 없는 동안의 응답은 받을 대상이 없다.
- **대응**: 개인 원격 MCP OAuth 세션 복구는 `ChatContentView.proceedAfterAuth` 에서 연결당 1회 보낸다(`PersonalMcpOAuthRestoreService.restoreAfterAuth`). 연결 직후(`initCommAfterConnected`)나 설정 화면 진입에 두지 말 것. 응답 수신과 토큰 저장은 `PersonalMcpOAuthRestoreService` 가 플러그인 시작 시 등록하는 상시 리스너가 담당하고, 설정 화면은 같은 응답으로 표시만 갱신한다. 세션 시작 시 자동으로 나간 요청의 거부는 팝업하지 않는다 — 설정 화면은 자기 `pendingRequests` 에 있는 요청의 오류만 다이얼로그로 알린다. 백그라운드 복구가 `error` 로 거부돼도 저장된 토큰은 지우지 않는다(일시적 거부까지 재로그인 대상이 된다). 토큰 정리는 `mcp_oauth_complete` 실패 응답에서만 한다.

#### 채팅 응답 대기와 종료 판단

요청 ID는 실제 요청 수명 동안 유지하고 완료·취소·오류·연결 종료에서 정리한다. 모델 추론·MCP 연결 준비·도구 사이 대기에는 도구 카드가 없을 수 있으므로 침묵 시간이나 연결 정상 여부만으로 턴을 종료하면 안 된다. terminal=false는 세그먼트 종료이며 턴을 유지한다. 서버 대화 ID를 복구하면 UI의 메시지 필터에도 같은 ID를 전달한다. 실행 상한은 Runtime이 집행하고 IDE는 확인된 종료 신호를 반영한다.

#### 17. 이전 Eclipse 가 남긴 Runtime 은 `/api/shutdown` 만으로 끝나지 않는다
- **증상**: 고정 포트에서 Runtime 업데이트·재시작을 해도 포트 충돌로 새 버전이 뜨지 않고, "새 버전 있음" 알림이 반복된다.
- **원인**: 이전 Eclipse 가 띄운 Runtime 이 부모 프로세스 없이 포트를 잡고 남아 있는데 이 Eclipse 에는 그 프로세스 핸들이 없다. Runtime `/api/shutdown` 은 실행 직전 연결 수를 다시 보고 연결이 있으면 거부한다.
- **대응**: 종료가 꼭 필요한 경로는 인스턴스 기록의 pid 를 끝내는 단계를 둔다(`RuntimeManager.forceStopByInstanceRecord`). kill 직전에 `/health` 의 `load` 를 다시 보고 연결·작업이 생겼으면 끝내지 않으며, 그 pid 가 실제로 포트를 잡고 있는지 `recordMatchesPortProcess` 로 확인한다. kill 은 종료를 기다리지 않으므로 kill 뒤에는 포트가 빌 때까지 기다린다(`waitForPortRelease`, 상한 10초) — 업데이트·재시작은 정지 직후 기동해서, 기다리지 않으면 자기가 끝낸 런타임 때문에 고정 포트 충돌이 난다. 고아 Runtime 판정(종료·유지·재접속)은 `OrphanRuntimePolicy` 순수 클래스에 두고 `OrphanRuntimePolicyTest` 로 시험한다 — `RuntimeManager` 는 단위 시험에서 띄울 수 없다.

#### 18. 정지 대상은 포트 응답이 아니라 이 Eclipse 가 띄웠거나 접속한 런타임이다
- **증상**: 런타임 미설치인 Eclipse 에서 포트를 바꿔 적용하면, 옛 포트를 쓰는 다른 IDE 런타임을 두고 "Runtime 정지 확인 — 다른 연결 1개가 끊깁니다" 를 묻는다.
- **원인**: 재시작(`requestRestart`)이 그 포트의 `/health` 응답만 보고 대상으로 삼았고, `confirmStopIfShared` 는 그 포트의 `load` 를 그대로 보여 줬다. 포트 점유·응답·인스턴스 기록은 신원이나 종료 권한을 입증하지 않는다(ADR-063).
- **대응**: 정지 대상 판정은 `RuntimeManager.isStopTarget()`(정책은 `SharedRuntimeStopPolicy.isStopTarget`) 한 곳에 둔다. 대상은 프로세스 핸들이 있거나, `startedByThisSession` 이거나, 그 포트에 이 Eclipse 의 WebSocket 이 붙어 있는 런타임뿐이다. 대상이 아니면 묻지도 끄지도 않는다.
  - 재시작(`requestRestart`)은 대상이 아니면 바로 돌아가고, 이어지는 재연결(`ensureOwnRuntimeBeforeConnect`)이 새 포트로 자기 런타임을 준비하거나 미설치를 안내한다.
  - 정지 확인(`confirmStopIfShared` — 채팅 뷰 재시작·업데이트·파일 설치)은 대상이 아니면 묻지 않는다.
  - 핸들 없는 정지(`stop(force)`)도 대상이 아니면 강제 정지여도 로컬 상태만 정리한다(`OrphanRuntimePolicy.terminatesWithoutHandle`). `PortRuntimeStopGuard` 는 다른 Eclipse 가 살아서 쓰는 런타임의 기록도 통과시키므로, 확인 대화상자를 건너뛴 호출자가 이 단계에서 남의 런타임을 끄지 않게 하는 마지막 확인이다. 이어받은 고아의 종료(#17)와 시작 경로의 고아 교체(`replaceOrphanedRuntime`)는 그대로다.
  - 판정 시험은 `SharedRuntimeStopPolicyTest`·`OrphanRuntimePolicyTest` 에 둔다.

#### 19. 연결마다 할 일은 `onConnectionEvent` 에 둔다 — WebSocket 을 여는 경로가 셋이다
- **증상**: 응답 중 Enter 로 보낸 입력이 진행 중인 턴에 전달되지 않고 로컬 대기열에만 남는다. Eclipse 가 런타임을 직접 띄운 뒤 붙은 연결(Eclipse 시작, 포트 변경 뒤 재연결)에서만 나고, 이미 떠 있는 런타임에 붙으면 정상이다. `.log` 에 그 연결의 `Runtime v… protocol …` 줄이 없다.
- **원인**: `ChatWebSocketManager` 는 연결 경로마다 `WebSocketClient` 를 따로 만든다 — 떠 있는 런타임에 붙는 `connect` 재시도 루프, 런타임을 띄운 뒤 붙는 `connectWebSocketInternal`, 외부 런타임 `connectExternalRuntime`. 기능 확인(`/info`)을 첫 경로의 `onOpen` 에만 두면 나머지 연결에서는 턴 도중 입력 기능이 꺼진 채로 남는다.
- **대응**: 세 경로가 모두 부르는 `onConnectionEvent(true/false)` 에서 기능을 확인하고 끊김 때 버린다. `/info` 는 `RuntimeManager` 포트가 아니라 소켓이 실제로 붙은 포트(`getConnectedPort()`)에서 읽는다 — 외부 런타임 연결은 `RuntimeManager` 포트를 갱신하지 않는다. `RuntimeFeatureNegotiationTest` 가 소스로 확인한다.

#### 21. 버전 변경은 기동 전에 선택을 바꾼다 — 기동하지 못하면 되돌린다
- **증상**: 버전 변경이 기동 실패(포트 충돌 등)로 끝난 뒤 배너의 [변경]을 다시 누르면 "변경할 버전이 없습니다" 가 나와 같은 변경을 다시 시도할 수 없다.
- **원인**: 사용할 설치본은 `.version` 수정 시각이 가장 늦은 버전이다(`RuntimeLayout.resolve`). 설치·재사용이 이 시각을 바꾸므로 선택은 기동 전에 확정된다. 런타임이 꺼져 있으면 현재 버전을 설치본 기준으로 읽어 목표 버전과 같다고 판단한다.
- **대응**: `UpdateManager.performUpdate` 는 새 런타임 기동에 성공하지 못하고 끝나면(실패·취소·정지 거절) 변경 전 버전으로 선택을 되돌린다(`RuntimeVersionInstall.restoreSelection`). 실패한 버전의 설치본은 지우지 않는다. 판정 시험은 `RuntimeVersionInstallTest`, 연결은 `RuntimeVersionChangeRecoveryTest` 가 소스로 확인한다.

#### 22. 정지를 요청하기 전에 자기 채팅 연결을 닫는다
- **증상**: 버전 변경·재시작 때마다 정지가 10초 넘게 걸린다. 런타임 로그에 `Graceful shutdown aborted — … (connections=1, jobs=0)` 가 남고, Eclipse 가 직접 띄운 런타임은 10초 뒤 SIGTERM 으로, 핸들 없는 런타임은 kill 로 끝난다.
- **원인**: 런타임 `/api/shutdown` 은 0.5초 뒤 연결 수를 다시 보고 연결이 있으면 정지를 거부한다. 그 연결은 이 Eclipse 자신의 채팅 WebSocket 이다.
- **대응**: `RuntimeManager.requestGracefulShutdown` 이 요청 전에 그 포트에 붙은 이 Eclipse 의 연결만 닫고(`ChatWebSocketManagerRegistry.closeConnections`) 런타임의 `load.connections` 가 0 이 될 때까지 최대 1.5초 기다린다(`SharedRuntimeStopPolicy.awaitOwnDisconnect`). 다른 클라이언트 연결은 닫지 않으므로 그때는 지금처럼 거부된다. 닫기 전에 상태를 `STOPPING` 으로 둔다 — `RUNNING` 이면 채팅 뷰의 자동 재연결이 그 사이 다시 붙는다. `RuntimeStopOwnConnectionTest` 가 소스로 확인한다.

#### 23. 자체 대화상자를 띄운 Job 은 ERROR 결과를 돌려주지 않는다
- **증상**: Runtime 시작이 한 번 실패했는데 플러그인의 "Runtime 시작 실패"(또는 "포트 충돌") 대화상자와 플랫폼의 "Problem Occurred" 대화상자가 함께 뜬다.
- **원인**: 플랫폼 `ProgressManager` 는 Job 이 `IStatus.ERROR` 결과로 끝나면 `setUser`·`setSystem` 과 상관없이 `StatusManager.SHOW` 로 대화상자를 띄운다. 시작 Job 이 자기 대화상자를 띄운 뒤에도 ERROR 를 돌려줬다.
- **대응**: 로그와 자기 대화상자로 이미 알린 Job 은 `Status.OK_STATUS` 를 돌려준다. 시작 실패 대화상자는 `DavisCodeUI.showRuntimeStartFailure` 하나로 띄우고 문구는 `RuntimeStartFailureText` 에 둔다 — 포트 충돌은 그 포트에 맞는 안내만 보여 준다. 자기 대화상자 없이 실패하는 Job 은 ERROR 를 돌려줘 플랫폼 대화상자로 알린다. `RuntimeStartFailureTextTest` 가 시작 경로를 소스로 확인한다.

#### 24. 채팅 매니저의 소켓은 `installClient` 로만 들인다 — 매니저당 열린 소켓은 하나다
- **증상**: 런타임 정지·업데이트 때 이 Eclipse 외에 다른 클라이언트가 없는데 "Runtime 정지 확인 — 다른 연결 1개가 끊깁니다" 를 묻는다. 자기 연결을 닫은 뒤에도 정지가 `connections=1` 로 거부된다. 런타임 로그에 같은 `client=<csid>` 의 `WebSocket connected` 가 같은 초에 두 번 있다.
- **원인**: Eclipse 재기동 직후나 업데이트 뒤 재연결처럼 연결 경로가 겹치면, 소켓 필드를 덮어쓰며 앞 소켓을 닫지 않아 열린 소켓이 둘이 됐다. `connect()` 의 확인은 열린 소켓만 보고 핸드셰이크 중인 소켓은 통과시켰다. 런타임은 소켓마다 연결을 세지만 자기 연결 수(`getConnectedCount`)는 매니저의 지금 소켓만 센다.
- **대응**: 세 연결 경로는 지역 변수로 소켓을 만들고 `installClient` 로 들인다. `SocketSlot` 이 앞 소켓을 닫는다. 앞 소켓의 콜백은 `clientSlot.isCurrent(this)` 로 걸러 매니저 상태를 바꾸지 않는다. 걸러진 콜백이 하던 정리(세션 ID, 핑 감시, 끊김 알림)와 의도한 종료 표시(`userInitiatedDisconnect`) 초기화는 `installClient` 가 한다. `SocketSlotTest` 가 시험한다.
