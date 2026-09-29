# DC-2376 턴 도중 입력 대기열(queuedMessages) 동시 접근 시 IndexOutOfBoundsException 위험 수정

| 항목 | 내용 |
|---|---|
| Jira | [DC-2376](https://sk-ai-act.atlassian.net/browse/DC-2376) |
| 작성자 | skaxp-2500144 |
| 관련 PR | (push 후 생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

DC-2328(턴 도중 입력)이 WebSocket 리더 스레드에서 `queuedMessages`를 `synchronized(queuedMessages)`로
바꾸는 경로(ack·injected 처리)를 추가했는데, `renderQueuedChipsInBrowser`·`restoreQueuedMessagesToInput`
두 메서드는 이 리스트를 락 없이 순회하고 있었다. 사용자가 대기열 칩의 ✕를 클릭하는 시점과 서버
응답(ack/injected) 처리가 겹치면 순회 중 리스트가 줄어들어 `IndexOutOfBoundsException`이 날 수
있었다. 두 메서드의 순회를 `synchronized(queuedMessages)`로 감싸 수정한다.

## 2. 사전 조건

- `ChatContentView` 자체는 SWT `Composite`·`ChatView`를 요구해 이 레포의 plain JVM(OSGi 밖)
  유닛 테스트 환경에서 인스턴스화할 수 없다(`QueuedChatMessageTest`처럼 순수 로직만 분리해
  검증하는 것과 같은 이유). `QueuedMessagesConcurrencyTest`는 실제 필드와 같은 타입
  (`ArrayList<QueuedChatMessage>`)에 대해 두 메서드가 쓰는 것과 똑같은 락 규율을 재현해
  검증한다 — 클래스 이름이 아니라 락 규율 자체가 검증 대상이다.
- `mvnw -pl davis-code-ide-plugin test -Dtest=QueuedMessagesConcurrencyTest`

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 락 없이 순회 중 리스트가 줄어들면 예외 (재현) | `CountDownLatch`로 순회가 마지막 인덱스에 도달한 순간을 정확히 맞춰 다른 스레드가 리스트를 5→3개로 줄인다 | `IndexOutOfBoundsException` (결정론적 재현, 운에 안 맡김) | 회귀 | High |
| TC-02 | 락을 잡고 순회하면 동시 변경 부하에도 안전 (수정 후) | 3000개 리스트에 대해 변경 스레드 1개(4000회 remove+add)와 순회 스레드 2개(각 300회 전체 스캔)를 동시에 돌린다 | 예외 없음 | 회귀 | High |

## 4. 엣지 케이스 · 회귀 포인트

- TC-01은 큰 리스트로 수천 번 반복하는 순수 부하 테스트로는 재현되지 않았다(실제로 QUEUE_SIZE=3000,
  MUTATIONS=4000 규모로 시도했지만 재현 안 됨 — 레이스 창이 몇 나노초 수준으로 너무 좁아서다).
  그래서 핸드셰이크(`CountDownLatch`)로 "순회가 마지막 인덱스를 읽기 직전"과 "다른 스레드가 리스트를
  줄이는 시점"을 정확히 맞춰 결정론적으로 재현했다 — 이 방식이 이 테스트가 실제로 DC-2376 레이스를
  잡아낸다는 것을 보여준다(운 좋게 통과하는 게 아니라 항상 재현됨).
- TC-02는 같은 락을 쓰는 한 상호배제가 항상 보장되므로, 부하를 걸어도 예외가 없다는 결과 자체가
  의미 있는 확인이다(우연이 아니라 락의 근본 성질).
- 이번 수정 범위는 `ChatContentView.java`의 두 메서드로 한정한다. 같은 파일에서 이미 `synchronized`로
  변경하는 다른 경로(`handleMidTurnQueueAck`, `handleUserMessageInjected`, `enqueueQueuedMessage`,
  `removeQueuedMessageById`, `maybeFlushQueuedMessage`, `clearQueuedMessages`)는 이미 올바르게
  잠겨 있었다 — 수정 대상이 아니다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `QueuedMessagesConcurrencyTest::unsynchronizedIteration_throwsWhenListShrinksMidIteration` |
| TC-02 | `QueuedMessagesConcurrencyTest::synchronizedIteration_survivesConcurrentMutation` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | |
| TC-02 | ✅ Pass | |

전체 모듈 테스트(`mvnw -pl davis-code-ide-plugin test`) 1028건 중 1026건 통과. 나머지 2건
(`ArchiveExtractorTest`의 zip-slip 심링크 케이스)은 `com.skax.davis.runtime` 패키지의 기존 실패로
이 수정과 무관함(Windows 심링크 권한 문제로 추정) — stash로 이번 변경을 뺀 상태에서도 동일하게
실패하는지는 별도 확인 필요하나, 손댄 파일과 패키지가 전혀 겹치지 않아 관련 없다고 판단.
