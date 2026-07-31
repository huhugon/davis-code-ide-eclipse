# DC-1507 인증 실패 후 런타임 자체 종료 시 상태 표시 고착 수정

| 항목 | 내용 |
|---|---|
| Jira | DC-1507 |
| 작성자 | skcc-20073960 |
| 관련 PR | #344 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

인증 실패(authFailed) 후 런타임 프로세스가 유휴 타임아웃으로 자체 종료되면 IDE 상태 표시가 "인증 실패"에 고착되던 문제를 검증한다. 원인은 RuntimeStatusPoller.updateStatus()의 `if (authFailed) return;`이 상태 판정(determineStatus) 자체를 건너뛰고, authFailed 해제 경로가 인증 성공 2곳뿐이라 프로세스 사망으로는 절대 풀리지 않던 것. 수정 후에는 폴러가 상태를 먼저 판정한 뒤, 런타임 부재(STOPPED/NOT_INSTALLED)가 확인되면 핀을 해제하고 실제 상태를 표시한다(AuthFailedStatusGate 정책). 함께 AUTH_FAILED 상태에서 액션 버튼이 하나도 표시되지 않던 문제(switch default로 "loading" 처리)를 "settings" 액션으로 보강했다. 또한 채택(adopted) 런타임 — 프로세스 핸들 없이 붙은 런타임 — 이 죽으면 내부 status가 RUNNING에 잔류해 evaluator가 ERROR를 반환, 게이트가 풀리지 않는 케이스를 health 사망 이중 확인 후 STOPPED로 down-sync하는 경로(AdoptedRuntimeDownSyncPolicy + RuntimeManager.maybeMarkStoppedWhenRunningButHealthDown)로 보강했다.

## 2. 사전 조건

- Eclipse 플러그인을 실행할 수 있는 환경 (JDK, Runtime 설치).
- 인증 실패를 유도할 수 있는 잘못된 라이선스 키(또는 Backend 인증 거부 상황).
- Runtime 유휴 타임아웃 자체 종료를 기다리거나, 외부에서 Runtime 프로세스를 종료할 수 있어야 한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 인증 실패 후 런타임 자체 종료 | 1. 잘못된 라이선스 키로 인증 실패 유도<br>2. Runtime이 유휴 타임아웃으로 자체 종료될 때까지 대기(또는 프로세스 강제 종료) | 상태 표시가 "인증 실패"에 머물지 않고 "Stopped"로 전환되며, "시작" 액션 버튼이 표시된다 | 정상 | High |
| TC-02 | 핀 해제 후 재시작·재인증 | TC-01 이후 "시작" 버튼으로 Runtime 재기동 → 올바른 키로 인증 | 폴러가 정상 동작하며 STARTING → RUNNING 전환이 표시되고, 인증 성공 후 입력이 활성화된다 | 정상 | High |
| TC-03 | 살아있는 런타임에서 인증 실패 유지 | 잘못된 키로 인증 실패 후 Runtime이 계속 떠 있는 상태로 대기 | 폴러가 "인증 실패" 표시를 덮어쓰지 않는다 (RUNNING/DEGRADED로 바뀌지 않음) — 무한 재인증 방지 가드 유지 | 회귀 | High |
| TC-04 | health 블립(ERROR)에서 핀 유지 | 인증 실패 상태에서 Runtime의 /health가 일시적으로 실패(예: 재기동 중 순단) | ERROR 판정으로는 핀이 풀리지 않고 "인증 실패" 표시가 유지된다 | 경계 | Mid |
| TC-05 | AUTH_FAILED 화면 액션 버튼 | 인증 실패 상태 화면 확인 | 액션 버튼이 숨겨지지 않고 설정(settings) 버튼이 표시되어 사용자가 인증 설정을 수정할 수 있다 | 정상 | High |
| TC-06 | Runtime 미설치 + 인증 실패 잔존 핀 | 인증 실패 상태에서 Runtime 제거(미설치 판정 유도) | NOT_INSTALLED로 핀이 해제되고 "Not Installed" + 설치 액션이 표시된다 | 경계 | Low |
| TC-07 | 채택(adopted) 런타임 사망 후 핀 해제 | 1. IDE가 프로세스 핸들 없이 런타임에 붙은 상태 확보(Eclipse 창 리로드 후 재접속 또는 이전 세션이 기동한 런타임에 연결)<br>2. 잘못된 키로 인증 실패 유도<br>3. 런타임 유휴 타임아웃 자체 종료(또는 외부에서 프로세스 종료) 대기 | 내부 status가 RUNNING에 잔류해 ERROR로 고착되지 않고, health 사망 이중 확인 후 STOPPED로 down-sync되어 "인증 실패" 핀이 해제되고 "Stopped" + 시작 버튼이 표시된다 | 정상 | High |
| TC-08 | 채택 런타임 일시 health 블립 | TC-07의 1~2 상태에서 런타임은 살아있으나 /health가 일시 실패(재기동 순단 등, 재확인 간격 내 회복) | health 재확인에서 생존이 확인되어 down-sync가 중단되고 "인증 실패" 표시가 유지된다 (STOPPED 오판·재인증 루프 플리커 없음) | 경계 | High |

## 4. 엣지 케이스 · 회귀 포인트

- 핀 유지 가드의 본래 목적(잘못된 키로 폴러가 상태를 덮어써 무한 재인증 루프 발생 방지)이 깨지지 않아야 한다 — 해제 조건은 런타임 부재(STOPPED/NOT_INSTALLED)로만 한정.
- ERROR는 살아있는 런타임의 일시적 health 실패(블립)일 수 있으므로 해제 조건에서 제외 — ERROR에서 풀리면 가드가 무력화된다.
- 핀 해제 시 authFailed 플래그도 함께 해제(false)해야 한다 — 표시만 바꾸고 플래그를 남기면 "시작" 클릭 후 재인증 성공 전까지 폴러가 다시 막힌다 (VSCode clearDerivedStatusFlags 패리티).
- 전이 상태(STARTING/STOPPING/RESTARTING/CONFIGURING)·UNKNOWN에서는 핀을 유지해 재기동 중 순간 상태로 인한 조기 해제를 방지.
- **채택 런타임 down-sync**: 프로세스 핸들 없이 붙은 런타임(runtimeProcess=null)이 죽으면 내부 status가 RUNNING에 잔류해 evaluator가 ERROR를 반환 → 게이트가 안 풀리는 케이스. ERROR + 핀 상태에서 health 사망을 이중 확인(추가 재확인 2회, 300ms 간격)한 뒤에만 내부 status를 STOPPED로 down-sync한다.
- **부재 판정에 isRunning() 사용 금지**: WS 연결 여부를 포함하므로 인증 실패 시(WS 이미 끊김) 살아있는 런타임까지 부재로 오판 → "인증 실패↔RUNNING 재인증 루프" 플리커 유발. health 재확인으로만 판정.
- **블립 오판 시 복원 경로**: down-sync는 startedByThisSession·manuallyStopped를 건드리지 않으므로, 세션이 기동/채택한 런타임(startedByThisSession=true)이라면 evaluator STOPPED 분기의 health 재확인 → syncStatusFromHealth(true)로 RUNNING 자동 복원된다. startedByThisSession=false인 외부 런타임은 자동 복원이 없으나, down-sync 자체가 이중 확인 사망 시에만 발동하므로 오판 확률이 낮고, 사용자 시작/재연결로 복구 가능.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01, TC-03, TC-04, TC-06 (정책 판정) | `davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/status/AuthFailedStatusGateTest.java` (전수 검증 포함) |
| TC-07, TC-08 (down-sync 판정) | `davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/status/AdoptedRuntimeDownSyncPolicyTest.java` (후보 판정·probe 생존/사망 전수 검증) |
| TC-02, TC-05 | SWT Browser 기반 UI 수동 검증 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 정책 단위 테스트 | ✅ Pass | AuthFailedStatusGateTest·AdoptedRuntimeDownSyncPolicyTest — mvn 플러그인 모듈 테스트 통과 |
| TC-01~TC-08 (UI) | 미완료 | Eclipse 플러그인 수동 검증 필요 (유휴 타임아웃·채택 런타임 재현 포함) |

> **검증 범위**: external 런타임 모드는 본 검증에서 제외. external은 기대값이 다르다 — IDE가 런타임을 기동할 수 없으므로 "시작" 안내 대신 연결/설정 경로 노출이 기대값이며, "인증 실패 고착 없음"(핀 해제)만 공통 요구사항이다. (IntelliJ는 external 사망 시 "중지됨"이 아닌 "오류"+설정으로 표시 — 알려진 IDE 간 문구 차이, 후속 판단)
