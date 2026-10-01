# DC-2486 서브태스크 텍스트 버퍼(subTaskTextBuffers 등) 동시 접근 ConcurrentModificationException 위험 수정

| 항목 | 내용 |
|---|---|
| Jira | [DC-2486](https://sk-ai-act.atlassian.net/browse/DC-2486) |
| 작성자 | skaxp-2500144 |
| 관련 PR | (push 후 생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`ChatContentView`의 `subTaskTextBuffers`/`subTaskTextSegmentStart`/`subTaskRenderedLength` 세
`HashMap`은 WebSocket 리더 스레드(서브태스크 TEXT/TOOL chunk 처리 — `handleSubTaskChatMessage`,
`handleSubTaskToolCall`, `registerSubTask`, `beginSubTaskTextSegment` 등)가 `computeIfAbsent`/
`put`/`remove`로 바꾸는 동안, Display(UI) 스레드가 "채팅 비우고 세션 유지"(`clearChatKeepSession` →
`setHistoryLoading` → `clearSubTaskStreamState`)에서 평범한 `.clear()`를 호출할 수 있어 평범한
(비동기화) `HashMap`으로는 안전하지 않았다. 바로 옆에 선언된 `activeSubTaskIds`는 같은 이유로 이미
`Collections.synchronizedSet`으로 고쳐져 있었는데, 이 세 맵만 그 조치에서 빠져 있었다. 세 맵을
`Collections.synchronizedMap`으로 교체한다.

## 2. 사전 조건

- `ChatContentView` 자체는 SWT `Composite`·`ChatView`를 요구해 이 레포의 plain JVM(OSGi 밖)
  유닛 테스트 환경에서 인스턴스화할 수 없다(`QueuedMessagesConcurrencyTest`와 같은 이유).
  `SubTaskBufferConcurrencyTest`는 실제 필드와 같은 타입(`HashMap`, 수정 후엔
  `Collections.synchronizedMap`)에 실제 메서드가 쓰는 것과 똑같은 호출(`computeIfAbsent`/
  `clear()`)을 재현해 검증한다.
- `mvnw -pl davis-code-ide-plugin test -Dtest=SubTaskBufferConcurrencyTest`

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | `computeIfAbsent` 진행 중 다른 스레드가 `clear()` 하면 예외 (재현) | `CountDownLatch`로 `computeIfAbsent`의 매핑 함수가 실행되는 순간을 정확히 맞춰, 그 안에서 다른 스레드가 `clear()`를 끼워 넣는다 | `ConcurrentModificationException` (결정론적 재현) | 회귀 | High |
| TC-02 | `synchronizedMap`으로 감싸면 같은 타이밍에서도 `clear()`가 `computeIfAbsent` 완료 뒤로 밀린다 (수정 후) | TC-01과 같은 핸드셰이크를 `synchronizedMap`에 대해 재현. 매핑 함수 안에서 Display 스레드의 `clear()`가 그 사이 끝나버리면(=락이 안 걸렸다는 뜻) 즉시 실패 처리 | `clear()`가 `computeIfAbsent` 완료 전에 끝나지 않음(블록됨), 예외 없음 | 회귀 | High |

## 4. 엣지 케이스 · 회귀 포인트

- `HashMap`은 `ArrayList`의 "인덱스 경계"처럼 외부에서 조준하기 쉬운 결정적 지점이 없다. 처음엔
  `QueuedMessagesConcurrencyTest`의 TC-02 스타일로 순수 부하 테스트(리더 스레드 2만회 반복 × Display
  스레드 2만회 `clear()`)를 먼저 시도했는데, 실행마다 들쭉날쭉했다 — 어떤 실행은 151번째 연산에서
  `ConcurrentModificationException`이 났지만(`HashMap.computeIfAbsent(HashMap.java:1229)`에서 실제
  확인), 다음 실행은 2만회를 다 돌아도 예외가 안 났다. 그래서 `computeIfAbsent`의 매핑 함수 실행
  구간을 핸드셰이크 지점으로 써서 결정론적으로 재현했다 — `HashMap.computeIfAbsent`가 매핑 함수
  실행 전후의 내부 `modCount`를 비교해 바뀌었으면 예외를 던지는 성질을 그대로 이용한다.
- TC-02는 "예외가 안 난다"만 보면 `computeIfAbsent`가 애초에 실행도 안 됐거나 락이 걸리지 않았는데
  운 좋게 안 겹친 것인지 구분이 안 된다. 그래서 매핑 함수 안에서 Display 스레드의 `clear()`가 300ms
  안에 끝나버리면(=락이 안 걸려 바로 들어올 수 있었다는 뜻) 테스트가 즉시 `fail()`하도록 만들어,
  "진짜로 블록됐다"는 것 자체를 검증 대상으로 삼았다.
- 이번 수정 범위는 세 맵(`subTaskTextBuffers`/`subTaskTextSegmentStart`/`subTaskRenderedLength`)의
  선언부로 한정한다. 같은 파일에서 이미 동기화된 `activeSubTaskIds`/`activeStreamIds`/
  `cancelledStreamIds`(`Collections.synchronizedSet`), `queuedMessages`(DC-2376, `synchronized` 블록)
  는 수정 대상이 아니다. `computeIfAbsent`/`putIfAbsent` 같은 compound 연산이 `synchronizedMap`
  에서도 "두 호출에 걸친" 완전한 원자성까지 보장하진 않지만(예: 서로 다른 taskId를 등록하는 두 호출
  사이의 lost-update는 synchronizedMap으로도 막지 못함), 이번 버그가 보고된 증상 — 평범한 HashMap의
  내부 테이블이 `clear()`와 동시에 깨지는 것 — 은 완전히 막힌다. 이는 바로 옆 `activeSubTaskIds`가
  이미 받아들인 것과 같은 수준의 보호다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `SubTaskBufferConcurrencyTest::unsynchronizedMap_throwsWhenClearedDuringComputeIfAbsent` |
| TC-02 | `SubTaskBufferConcurrencyTest::synchronizedMap_blocksClearUntilComputeIfAbsentFinishes` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 5회 반복 실행 모두 결정론적으로 통과(핸드셰이크 기반, 플레이키 아님) |
| TC-02 | ✅ Pass | 5회 반복 실행 모두 결정론적으로 통과 |

`mvnw -pl davis-code-ide-plugin -am test -Dtest=SubTaskBufferConcurrencyTest`만 실행(이번 변경이
닿는 클래스의 전용 테스트만 — 전체 회귀 스위트는 새로 돌리지 않음).
