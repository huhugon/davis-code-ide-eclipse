# DC-2383 입력 대기열 자동 전송과 첨부 이미지 목록의 락 없는 접근 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2383](https://sk-ai-act.atlassian.net/browse/DC-2383) |
| 작성자 | 박완배 |
| 관련 PR | feature/DC-2383-queue-flush-image-lock → dev |
| 대상 컴포넌트 | eclipse |

## 1. 개요

턴 도중 입력 대기열(`queuedMessages`)과 첨부 이미지 목록(`pendingImages`)은 UI 스레드(칩 ✕·붙여넣기·이미지 삭제·전송)와 WebSocket 리더 스레드(STREAM_END 뒤 대기열 자동 전송·복원)가 함께 바꾼다. 대기열 순회 두 곳은 DC-2376 에서 락으로 보호했고, 이번에는 남은 경로를 보호한다.

- 자동 전송은 비었는지 확인과 선두 꺼내기를 한 락 안에서 한다(`QueuedChatMessage.pollForFlush`). 락 밖 확인 뒤 칩 ✕ 가 마지막 항목을 지우면 `remove(0)` 이 `IndexOutOfBoundsException` 으로 실패하던 경로다.
- 새 채팅 전환의 대기열 폐기와 대기열 추가 로그의 크기 읽기도 락 안에서 한다.
- 첨부 이미지 목록은 `PendingImageList` 로 감싸, 범위 확인과 삭제·복사와 비우기·교체를 한 락 안에서 한다. 락 안에서는 목록만 다루고 브라우저·UI 호출(`syncExec`)은 락 밖에서 한다.

## 2. 사전 조건

- Eclipse 에 플러그인 설치, Runtime 연결·인증 완료
- 응답 생성 중 입력을 대기열에 넣을 수 있는 채팅 세션, 클립보드 이미지 붙여넣기 가능

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 자동 전송 직전 대기열이 빈 경우 | 턴 종료 자동 전송 시점에 다른 스레드가 마지막 항목을 지워 대기열이 비어 있다 | 꺼낼 항목 없이 끝난다(예외 없음) | 경계 | High |
| TC-02 | 자동 전송 정상 흐름 | 즉시 전송·전달됨 상태의 항목 2개에서 자동 전송 | 선두를 꺼내고 남은 항목의 즉시 전송 상태가 초기화된다 | 정상 | Mid |
| TC-03 | 이미지 삭제 중 목록 비우기 | 삭제의 범위 확인 직후 다른 스레드가 목록을 비운다 | 예외 없이 삭제가 끝나고, 비우기는 그 뒤에 반영된다 | 회귀 | High |
| TC-04 | 자동 전송의 이미지 교체 중 붙여넣기 | 대기열 항목 이미지로 목록을 교체하는 중 다른 스레드가 이미지를 추가한다 | 추가한 이미지가 교체 뒤에 남는다 | 회귀 | High |
| TC-05 | 전송·대기열 추가의 이미지 꺼내기 중 붙여넣기 | 목록을 꺼내 비우는 중 다른 스레드가 이미지를 추가한다 | 꺼낸 목록에는 기존 이미지만 있고, 추가한 이미지는 다음 전송을 위해 남는다 | 회귀 | High |
| TC-06 | 수동 확인 | 응답 생성 중 이미지 첨부 입력 2건을 대기열에 넣고, 턴 종료 직전 칩 ✕·이미지 붙여넣기를 반복 | 자동 전송이 정상 진행되고 `.log` 에 `IndexOutOfBoundsException`·"메시지 처리 오류" 가 없다 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- DC-2376 의 칩 렌더링·입력창 복원 락 구조는 그대로 둔다.
- 이미지 없이 전송하면 전송 요청의 이미지 인자는 종전처럼 null 이다.
- `getPendingImages()` 는 이제 복사본을 돌려준다(현재 외부 호출부 없음).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `QueuedChatMessageTest::pollOnEmptyQueueReturnsNull` |
| TC-02 | `QueuedChatMessageTest::pollRemovesHeadAndResetsState` |
| TC-03 | `PendingImageListTest::removeAtSurvivesConcurrentClear` |
| TC-04 | `PendingImageListTest::replaceKeepsImageAddedConcurrently` |
| TC-05 | `PendingImageListTest::takeAllKeepsImageAddedConcurrently` |

TC-03~05 는 목록이 확인·복사·비우기를 하는 순간 다른 스레드가 목록 락을 잡고 변경하게 해 경합을 결정적으로 만든다. 수정 전 형태에서 TC-01·TC-03 은 `IndexOutOfBoundsException`, TC-04 는 붙여넣은 이미지 유실, TC-05 는 붙여넣은 이미지가 이미 꺼낸 목록에 섞이는 것으로 실패했다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~05 | ✅ Pass | `mvn -o clean verify` 전체 1040건 통과, JS 시험 61건 통과 |
| TC-06 | 미실시 | 실제 IDE 수동 확인은 하지 않음 |
