# DC-1421 백그라운드 잡 패널 + 완료 배너 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1421](https://sk-ai-act.atlassian.net/browse/DC-1421) |
| 작성자 | skcc-20073960 |
| 관련 PR | 본 작업 [eclipse #423](https://github.com/skccmygit/davis-code-ide-eclipse/pull/423). 선행: Runtime `kind=job` 프로토콜(DC-1417, [runtime #913](https://github.com/skccmygit/davis-code-runtime/pull/913)) · 픽스처 동기화 [#420](https://github.com/skccmygit/davis-code-ide-eclipse/pull/420) · 공통 로직 IIFE 사본(DC-1418, [#421](https://github.com/skccmygit/davis-code-ide-eclipse/pull/421)) · VSCode 정본 패널(DC-1419, [vscode #417](https://github.com/skccmygit/davis-code-ide-vscode/pull/417)) · IntelliJ 포팅(DC-1420, [intellij #348](https://github.com/skccmygit/davis-code-ide-intellij/pull/348)) |
| 대상 컴포넌트 | eclipse plugin (Java + SWT Browser webview) |

## 1. 개요

Runtime 백그라운드 셸 잡(ADR-051 결정 7)의 상태를 Eclipse 채팅 뷰에 표시하고 취소한다 — VSCode 정본
(DC-1419)의 포팅. wire 는 `kind=job` 3액션(`job_list`/`job_status`/`job_cancel` + `job_status` 상태 push +
replyTo 없는 `job_list` catch-up push). 픽스처는 #420 으로 동기화돼 있었고 `MessageFactory` 에 job/* do-nothing
스텁만 있었다. 티켓 본문의 `job_cancel_request` 는 DC-1417 확정 이름 `job_cancel` 로 구현했다.

**티켓의 "네이티브 토스트 부재 → webview 배너" 전제는 낡았다.** 티켓 작성 뒤 DC-781 로 SWT 비모달 토스트
`NotificationToast` + `NotificationCenter` 가 들어왔고 source=job 알림을 이미 처리한다(라벨 "백그라운드 작업").
그래서 webview 배너를 새로 만들지 않고 기존 토스트 채널을 쓴다.

- **수신 경로**: `ChatWebSocketManager.receiveMessage` 가 `kind=job` 을 상류에서 가로채(`handleJobMessage`) 거부
  응답(ok=false)은 `JobEventBroker.notifyRejected`, 그 외 envelope(kind·action·replyTo·data)을 `publish`.
  `JobEventBroker`(신규, workbench 전역 싱글턴)는 **목록을 보유하지 않고** 원문을 broadcast 만 한다 —
  `LoopStatusBroker` 와 다른 점. `ChatContentView` 리스너가 Jackson 직렬화 → `StringEscapeUtil.escapeJavaScript`
  (U+2028/2029 포함) → `SwtUtils.invokeOnDisplayThread` 로 `davisHandleJobMessage('…')` 실행.
- **목록 계산은 webview**: `chatview.js` 의 `davisHandleJobMessage` 가 공통 IIFE(전역 `AxgenticJobs`, DC-1418
  사본)의 `applyJobEnvelope` 로 스냅샷 upsert·종결 sticky·`job_list` 통째 교체를 한 곳에서 처리한다. Java 는 IIFE
  를 못 쓰고 같은 규칙을 두 곳에 두지 않기 위한 결정(VSCode·IntelliJ 와 동일 구조). 무관 envelope·거부 응답은
  같은 참조를 돌려주므로 리렌더하지 않는다.
- **IIFE 주입**: `ChatViewHtmlLoader.getJsContent` 가 `axgentic-jobs.iife.js` 를 davis-progress 뒤·chatview.js 앞에
  이어붙인다(문자열 concat — 태그 치환 없음). IIFE 미로드면 잡 패널만 비활성이고 루프 패널은 영향 없다.
- **표시**: 기존 `#loop-panel`(입력창 위 고정)의 타입 구분 리스트에 `{type:'job'}` 변형이 합류한다
  (`AxgenticJobs.jobToBackgroundTask`). 현재 대화의 활성 잡만 카드로, 다른 대화의 활성 잡은 루프와 합산해
  "다른 대화에서 작업 N개 실행 중" 한 줄. 카드 표시값(상태 라벨·경과·출력 크기·명령 제목·취소 가능 여부)은
  공통 뷰모델 `buildJobCardModel` 만 쓴다. 실행 중 잡이 있으면 1초 틱(경과 갱신) — 루프 카운트다운과 같은
  타이머. 종결 잡은 active=false 라 카드가 사라지고 결과는 토스트·알림 센터·다음 턴 주입이 맡는다.
- **대화 전환**: `pushLoopStateToBrowser` 가 호출될 때마다 `davisSetJobPanelChat(chatId)` 로 잡 카드 필터 기준만
  갱신한다(목록 유지). 루프 push 가 chatSessionId 확정마다 호출되는 기존 경로에 편승.
- **취소**: 카드 [중지](running 만 노출) → inline `onclick="davisJobCancelClick(this)"` → `davisJobCancel`
  (`JobCancelFunction` BrowserFunction, `BrowserFunctionRegistry` 등록) → `cancelJobById` → `sendJobCancel`.
  거부는 Runtime message 를 `NotificationToast`(source=job) 로 표면화. BrowserFunction 초기화 race 는 loop 와
  같이 클릭 시점 `typeof` 검사 + console.error(ConsoleLogFunction → Java 로그)로 표면화한다.
- **완료 토스트**: 신규 코드 없음. Runtime `kind=notification`(source=job, title "백그라운드 잡 종료")을 기존
  `NotificationCenter` 가 토스트 + 알림 센터 + 상태바 배지로 처리. `receiveMessage` 는 source=job 알림에
  `sendJobList` 재조회로 종결 확정치를 맞춘다(종결 push 는 유실 허용).
- **재접속 catch-up**: Runtime 이 workspace ready 직후 replyTo 없는 `job_list` 를 push 한다. 선분기·broker·리듀서
  모두 replyTo 를 보지 않으므로 응답과 같은 경로로 목록이 교체된다. IDE 측도 `loop_list` 와 같은 두 자리
  (`proceedAfterAuth` 인증 경로·`initCommAfterConnected` 비인증 경로)에서만 `job_list` 를 요청한다 — 다른 곳의
  연결 직후 발신은 AUTH_REQUIRED 오탐(DC-1251 ⑤).
- **뷰 재오픈 복원**: 목록이 webview 에 있어 새 `ChatContentView` 는 비어 있다. 뷰가 기존 연결(csid 레지스트리
  공유)에 붙으면 위 두 경로를 다시 타므로 그 `job_list` 요청이 복원을 담당한다 — 별도 ready 훅 없음.

## 2. 사전 조건

- 자동화(PowerShell): `.\mvnw.cmd -B -pl davis-code-ide-plugin test "-Dtest=JobEventBrokerTest,MessageKindConstantsTest,ProtocolFixtureContractTest*" "-Dsurefire.failIfNoSpecifiedTests=false"`
- 수동 E2E: DC-1417 이 반영된 Runtime(dev) 과 연결(External Runtime). 잡 생성은 채팅에서 `run_command(background=true)`
  를 유도 — 예: `python -c "import time\nfor i in range(20): print('tick', i, flush=True); time.sleep(5)"` 를 백그라운드로 실행 요청

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | job wire (c2s 3종) | `ui/chat/protocol/ProtocolFixtureContractTest` job 빌더 | `sendJob*` 와 같은 형태의 builder 산출이 골든 픽스처 `job.*.c2s.json` 과 kind·action·data 일치 | 회귀 | High |
| TC-02 | 상수 계약 | `MessageKindConstantsTest` | `MessageKind.JOB == "job"`, 고유·형식 검사 통과 | 회귀 | Mid |
| TC-03 | s2c 라우팅 계약 | `runtime/protocol/ProtocolFixtureContractTest` | job s2c 픽스처 6종(3 route)이 채팅 ERROR 버블로 새지 않음 (`ALLOWED_UNROUTED_S2C` job 3 route), do-nothing 스텁 제거 후에도 GREEN | 회귀 | High |
| TC-04 | broker 전달 | `JobEventBroker.publish(envelope)` | listener 에 같은 참조로 전달, kind/action 결손은 버림 | 정상 | High |
| TC-05 | broker 거부 | `notifyRejected(msg)` | rejection listener 만 수신, 일반 listener 무관 | 정상 | Mid |
| TC-06 | broker 해제·격리 | removeListener 후 publish / 예외 던지는 listener 동거 | 해제 후 미수신, 예외가 다른 listener 를 막지 않음 | 회귀 | Low |
| TC-07 | IIFE 표면 스모크 | node vm 에 `web/js/axgentic-jobs.iife.js` 로드 + 픽스처 재생 | running 추가 → terminal 교체 → 늦은 running 무시(같은 참조) → catch-up 교체, 카드 뷰모델 `실행 중`/`12초`/`4.0 KB`/canCancel | 회귀 | High |
| TC-08 | chatview.js 문법 | `node --check web/js/chatview.js` | 통과 | 회귀 | Mid |
| TC-09 | 시작→진행→종결 (수동) | 백그라운드 잡 실행 | 카드 등장(`실행 중`, 경과 1초 틱, 출력 크기 5초 간격 증가) → 종결 시 카드 제거 + "백그라운드 잡 종료" 토스트 + 알림 센터 항목·상태바 배지. 채팅에 Unknown 에러 없음 | 정상 | High |
| TC-10 | 취소 (수동) | 실행 중 카드 [중지] | 카드 제거, 종결 토스트 "사용자 취소" 문구, 로그 `[job] davisJobCancel invoked` → `job_cancel sent` | 정상 | High |
| TC-11 | BrowserFunction race (수동) | 뷰 로드 직후 잡 카드 [중지] | 정상 발신. 실패 시 콘솔 `[job] cancel click failed: fnType=…` 가 Java 로그에 남음 | 예외 | Mid |
| TC-12 | 뷰 재오픈 (수동) | 잡 실행 중 채팅 뷰 닫고 다시 열기 | 새 뷰가 기존 연결에 붙어 `job_list` 재조회 → 카드 복원 | 회귀 | Mid |
| TC-13 | 재접속 catch-up (수동, 완료 기준) | 잡 실행 중 Runtime 재접속(플러그인 재연결 또는 Eclipse 재시작, Runtime 유지) | workspace ready 직후 replyTo 없는 `job_list` 수신(Runtime 로그 `잡 catch-up … snapshot=True`) → 카드 복원. 창 닫힘 중 종결된 잡은 재접속 직후 토스트 1회 | 정상 | High |
| TC-14 | 다른 대화 전환 (수동) | 잡 띄운 대화 A → 대화 B | B 에서는 "다른 대화에서 작업 1개 실행 중" 한 줄, A 로 돌아오면 카드 (`davisSetJobPanelChat`) | 정상 | Mid |
| TC-15 | 루프 카운트다운 회귀 (수동) | waiting 루프만 있을 때 | `다음 실행 N초 후` 카운트다운이 종전처럼 흐름 — 틱 조건 확장 뒤에도 유지 | 회귀 | High |
| TC-16 | 인증 게이트 (수동) | 재연결 로그 확인 | `job_list` 가 loop_list 와 같은 자리(인증 완료·연결 경로)에서만 발신 (AUTH_REQUIRED 오탐 없음) | 회귀 | Mid |
| TC-17 | 이스케이프 (수동) | 명령 문자열에 따옴표·줄바꿈 포함 잡 | `browser.execute` 문자열 리터럴이 깨지지 않고 카드 제목·hover 전문이 정상 | 예외 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- `kind=job` 선분기(`receiveMessage`)의 `return` 은 필수 — do-nothing 스텁을 제거했으므로 선분기가 빠지면
  MessageFactory default 가 "Unknown message type: job/…" ERROR 버블을 만든다. TC-03 이 이를 잡는다.
- 목록은 webview 가 든다. Java 에 목록 캐시를 추가하면 종결 sticky 규칙이 두 곳으로 갈라진다 — Java 는
  전달·거부 토스트·재조회만.
- `job_list` 발신은 `loop_list` 와 같은 두 자리에만 — 다른 곳에 연결 직후 발신을 추가하지 말 것(DC-1251 ⑤).
- 잡 카드 [중지] 는 **inline onclick** — 1초 재렌더(innerHTML 교체)로 addEventListener 바인딩이 유실되는 문제의
  루프 선례를 따른다. 이벤트 위임으로 바꾸려면 루프 카드와 함께.
- 패널 틱 조건이 "waiting 루프의 nextRunAt" 에서 "그것 또는 실행 중 잡" 으로 넓어졌다. 활성 잡 0 이면 타이머 해제.
- `davisHandleJobMessage`/`davisSetJobPanelChat` 은 chatview.js 전역 함수(window.X 아님) — `executeJavaScript`
  가 `typeof` 가드로 호출한다. IIFE 주입 순서(davis-progress 뒤·chatview.js 앞)를 바꾸면 `AxgenticJobs` 가
  없어 잡 패널이 조용히 비활성이 된다.
- `job_list` 는 워크스페이스 전체 목록(대화 무관)이라 다른 대화의 잡도 store 에 들어온다. 카드 필터는 webview 가
  `chatId` 로 한다 — Java 에서 미리 거르면 "다른 대화 카운트" 가 사라진다.
- IIFE 사본은 손으로 고치지 않는다 — CI "Verify shared davis-progress assets" 매니페스트 가드. 갱신은 메타 스크립트.
- 종결 카드는 띄우지 않는다(루프와 같은 규칙). `outputPath` 열기 버튼은 범위 밖으로 미포함(DC-1419 와 동일 결정).
  webview 배너도 만들지 않았다(기존 토스트 채널 재사용 — 위 개요).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `ui/chat/protocol/ProtocolFixtureContractTest` — job c2s 빌더 3 route |
| TC-02 | `ui/chat/protocol/MessageKindConstantsTest` — JOB |
| TC-03 | `runtime/protocol/ProtocolFixtureContractTest` — `ALLOWED_UNROUTED_S2C` job 3 route |
| TC-04~06 | `job/JobEventBrokerTest` |
| TC-07/08 | 수동 node 스모크 (§6 기록) — 리듀서 규칙 자체는 VSCode 정본 `webview/lib/axgentic-jobs/__tests__/jobs.test.ts` 30건이 핀 |
| TC-09~17 | 수동 E2E |

## 6. 검증 결과

- `.\mvnw.cmd -B -pl davis-code-ide-plugin test "-Dtest=JobEventBrokerTest,MessageKindConstantsTest,ProtocolFixtureContractTest*,LoopStatusBrokerTest,MessageFactoryLoopTest"` — 163건 통과 (2026-09-09; JobEventBroker 4 · MessageKindConstants 15(JOB 신규 1) · ui/chat/protocol 계약 110(job c2s 3 route 포함) · runtime/protocol 계약 26 · Loop 8). TC-07 node vm 스모크: running 추가 → terminal 교체 → 늦은 running 같은 참조 → catch-up 1건 교체, 카드 `실행 중`/`12초`/`4.0 KB`/canCancel 확인. TC-08 `node --check` 통과.
- 전체 `.\mvnw.cmd -B -pl davis-code-ide-plugin clean test` — 782건 통과, 실패·에러 0 (2026-09-09). `clean` 없이 돌리면 DC-1385(#409)에서 소스가 삭제된 merge 테스트의 옛 클래스(`target/test-classes/.../merge/`)가 NoSuchMethodError 28건을 내는데, 이 브랜치와 무관한 로컬 잔재다.
- 수동 E2E 완료 (2026-09-09, Runtime dev #913 연동, External Runtime): 시작·진행·종결(카드 등장 → 출력 크기 증가 → 카드 제거 + "백그라운드 잡 종료" 토스트 + 알림 센터·상태바 배지), 카드 [중지] 취소, 뷰 로드 직후 [중지](BrowserFunction race 없음), 뷰 재오픈 복원(job_list 재조회), 다른 대화 전환 시 합산 카운트 한 줄, 루프 카운트다운 회귀 없음, 인증 게이트(AUTH_REQUIRED 오탐 없음) 확인.
- **재접속 catch-up(TC-13)은 Runtime 재기동 경로로 실측**: Eclipse 를 재시작하면 플러그인이 Runtime 을 함께 내리므로(ADR-049/063 계약과 어긋나는 현행 동작 — 이 티켓 범위 밖, 후속 후보) Eclipse 는 두고 Runtime 만 재기동 → 자동 재연결 → replyTo 없는 job_list 스냅샷 + 미통지 종결(orphaned) 토스트 1회 수신 확인. 실행 중 카드 복원은 같은 리듀서 경로인 뷰 재오픈(TC-12)으로 확인.
- **이스케이프(TC-17)는 따옴표 혼합 명령으로 실측**: Runtime 정책이 `python -c` 를 막아 줄바꿈 포함 명령은 못 띄웠고, `echo "tick 'x'" && ping …` 로 큰따옴표·작은따옴표 경로를 확인 — 카드 제목·hover 정상, `davisHandleJobMessage failed` 없음.
