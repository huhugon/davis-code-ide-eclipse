# DC-2527 런타임이 끝낸 확인 요청의 카드를 닫고 이미 끝난 요청 오류를 안내한다 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2527](https://sk-ai-act.atlassian.net/browse/DC-2527) |
| 관련 PR | skccmygit/davis-code-ide-eclipse#532 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime 은 대기 중이던 확인 요청(승인·질문·계획)을 사용자 응답 없이 끝내면(시간 초과 자동 거부, 새 입력이 대기를 대체)
`chat/interrupt_expired` 에 그 id(`interruptIds`)를 실어 보낸다. 이 알림은 `auth_request.client_capabilities` 에
`"interrupt_expired"` 를 선언한 세션에만 오며, Eclipse 는 연결할 때 이를 선언한다. Eclipse 는 그 id 와 일치하는 카드·대기열 항목·
`InterruptManager` 대기 id 만 응답 없이 닫는다. 같은 대화의 다른 스트림(슬래시 커맨드 등)은 확인 카드를 건드리지 않는다.
뒤늦은 응답에 Runtime 이 보내는 `INTERRUPT_NOT_PENDING` 오류는 전용 문구로 안내하고, 그 대화에 진행 중인 스트림도
남은 확인 창도 없을 때만 진행 표시를 끝낸다.

## 2. 사전 조건

- 자동 시험: `node --test tests/hil-interrupt-expired.test.cjs`,
  `mvn -pl davis-code-ide-plugin test -Dtest=ExpiredInterruptPolicyTest,MessageFactoryInterruptExpiredTest,ErrorMessageResolverTest`
- 수동 확인: Runtime PR skccmygit/davis-code-runtime#1270 포함본(확인 대기 시간 초과를 짧게 설정)에 연결한 Eclipse

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 확인 대기 중 같은 대화 슬래시 커맨드 | 승인 카드 대기 중 `/compact` 등 실행(stream_start → 텍스트 → 종단 stream_end) | 카드가 그대로 남고 응답을 보내지 않는다 | 회귀 | High |
| TC-02 | 병렬 확인 중 하나만 만료 | 승인 2건·계획 1건 대기 중 `interrupt_expired` 가 한 id 로 옴 | 그 카드(또는 대기열 항목)만 닫히고 다음 카드가 뜬다. 응답 프레임 없음 | 정상 | High |
| TC-03 | id·대화 불일치 | 모르는 id, 또는 다른 chatId 의 `interrupt_expired` | 아무 카드도 닫히지 않는다 | 예외 | High |
| TC-04 | 마지막 카드 만료 | 남은 카드가 하나일 때 그 id 만료 | 카드가 닫히고 HIL 대기가 풀려 진행 표시가 끝날 수 있다 | 정상 | High |
| TC-05 | 히스토리 재생 중 만료 알림 | 재생 중 `interrupt_expired` 도착 | 무시한다 | 경계 | Mid |
| TC-06 | 이미 끝난 요청 오류 문구 | `error` code=`INTERRUPT_NOT_PENDING` | 제목 "이미 끝난 확인 요청", 경고. "잘못된 요청"·"알 수 없는 오류"가 아니다 | 예외 | High |
| TC-07 | 오류 — 스트림·창 없음 | 진행 중 스트림·남은 확인 창 없이 오류 수신 | 진행 표시가 끝나고 입력이 열린다 | 정상 | High |
| TC-08 | 오류 — 남은 확인 창 있음 | 병렬 확인 중 하나에 늦게 답해 오류 수신 | 안내만 붙고 진행 상태 유지. `data.interruptId` 카드가 남아 있으면 닫힌다 | 경계 | High |
| TC-09 | 오류 — 스트림 진행 중 | 재개 스트림이 도는 중 오류 수신 | 안내만 붙고 턴 유지. "응답이 완전히 생성되지 못했습니다" 문구 없음 | 경계 | Mid |
| TC-10 | 시간 초과 직후 답함(오류가 안내 스트림보다 먼저) | 카드에 답함 → `interrupt_expired`(같은 id) → `INTERRUPT_NOT_PENDING` → 안내 stream_start·비종단 end → 재개 stream_start·종단 end | 오류 때 안내만 붙고 턴 유지(진행 표시·입력 대기 상태·대기열 그대로). 재개 스트림 응답이 같은 버블에 표시되고 종단 end 에서 진행 표시가 끝나며 대기열이 전송된다 | 경계 | High |

## 4. 엣지 케이스 · 회귀 포인트

- v1(같은 대화 stream_start 로 카드 닫기)은 Runtime 이 슬래시 커맨드를 확인 대기 게이트보다 앞에서 처리해 같은 대화에 스트림을 여는 경우 살아 있는 카드를 닫았다. 그 판정은 지웠고 TC-01 이 재유입을 막는다.
- 대기 id 가 남으면 이후 중단(Stop)이 HIL 대기로 오인돼 무시되고(`shouldIgnoreStreamCancelForHilWait`) 입력이 대기열에만 쌓인다(`maybeFlushQueuedMessage`). 만료 id 를 지워 함께 해소한다.
- `interrupt_expired` 는 chat/* 라 대화 id 회수 대상이 될 수 있어 회수 제외 목록에 넣었다(빈 새 대화가 옛 대화 id 로 묶이지 않게).
- 시간 초과 직후 답하면 Runtime 은 만료 알림 → 오류 → 안내·재개 스트림 순으로 보낸다. 만료 알림을 받은 id 를 기억해 두고(`runtimeExpiredInterruptIds`), 같은 id 의 오류는 턴을 끝내지 않는다. 기억이 없으면(오류가 만료 알림보다 먼저 온 경우) 오류가 턴을 끝내고, 이어지는 스트림이 진행 표시를 다시 켠다 — 이때는 대기열 메시지가 입력창으로 돌아간다.
- `InterruptManager` 는 static 로거 때문에 단위 시험에서 초기화되지 않는다(함정 11). 판정은 `ExpiredInterruptPolicy`, 연결은 JS 시험의 소스 검사로 고정한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `tests/hil-interrupt-expired.test.cjs` — same-chat slash command stream leaves the open HIL card alone |
| TC-02 | `tests/hil-interrupt-expired.test.cjs` — interrupt_expired for one of parallel requests closes only that card |
| TC-03 | `tests/hil-interrupt-expired.test.cjs` — interrupt_expired with unknown id or other chat closes nothing; `ExpiredInterruptPolicyTest::applies_onlyToLiveFramesOfCurrentChat` |
| TC-04 | `tests/hil-interrupt-expired.test.cjs` — last expired card releases the HIL wait so progress can finish |
| TC-05 | `ExpiredInterruptPolicyTest::applies_onlyToLiveFramesOfCurrentChat` |
| TC-06 | `ErrorMessageResolverTest::interruptNotPending_hasDedicatedMessage`, `MessageFactoryInterruptExpiredTest::interruptNotPending_keepsInterruptId` |
| TC-07~09, TC-10 | `ExpiredInterruptPolicyTest::interruptNotPending_endsTurnOnlyWhenNothingRemains`, `notPendingInterruptId_readsInterruptIdField`, `interruptNotPending_afterExpiredNotice_keepsTurnForResume`; `tests/hil-interrupt-expired.test.cjs` — answer just after timeout…, Java keeps the turn… |
| 변환 | `MessageFactoryInterruptExpiredTest::interruptExpired_isRouted` |
| capability 선언 | `MessageFactoryInterruptExpiredTest::authRequest_declaresInterruptExpired` |
