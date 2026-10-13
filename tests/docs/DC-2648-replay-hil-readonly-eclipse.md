# DC-2648 Eclipse 대화 재생 시 끝난 확인 요청 읽기 전용 처리

| 항목 | 내용 |
|---|---|
| Jira | [DC-2648](https://sk-ai-act.atlassian.net/browse/DC-2648) |
| 작성자 | 김현수 |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

과거 대화로 돌아가면 이미 처리된 승인 창이 다시 뜨고, 불러오는 중 받은 요청에 거부·취소를 보내 "이미 끝난 확인 요청" 오류가 발생했다. 플러그인은 `isReplay` 인 승인·질문·계획 요청에 창을 띄우지도 응답하지도 않고, 불러오기 완료를 마지막 프레임 기준으로 판정하며, 대화를 옮겼다 돌아왔을 때 Runtime 이 다시 보낸 대기 요청을 창으로 띄우는지 검증한다.

## 2. 사전 조건

- Eclipse 에 플러그인이 설치되어 있고 Runtime 에 연결되어 있어야 한다.
- Runtime 은 DC-2648 이 반영된 버전(재생 프레임에 `isReplay` 표시, 대기 중 요청 재전송)이어야 한다.
- 승인·질문·계획 요청 기록이 있는 대화, 재생에 10초 이상 걸리는 큰 대화가 있어야 한다.
- 자동화 검증: 레포 루트에서 `mvnw.cmd -pl davis-code-ide-plugin test -Dtest=ReplayedInterruptPolicyTest`.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 끝난 요청은 창을 띄우지 않음 | 승인·질문·계획 요청이 처리된 대화를 히스토리에서 불러온다. | 승인·질문·계획 위젯이 뜨지 않는다. 불러오기 완료 뒤 도착한 `isReplay` 프레임도 마찬가지다. | 정상 | High |
| TC-02 | 끝난 대화 재불러오기 시 응답 0건 | TC-01 을 수행하면서 플러그인 로그·Runtime 로그를 확인한다. | 승인·질문·계획 응답이 한 건도 나가지 않고, 채팅에 "이미 끝난 확인 요청" 오류가 표시되지 않는다. | 회귀 | High |
| TC-03 | 승인 대기 중 대화 전환 후 복귀 | 1. 승인 위젯이 뜬 상태에서 응답하지 않는다.<br>2. 다른 대화를 불러온다.<br>3. 원래 대화를 다시 불러온다. | 그 요청이 거부되지 않고, 불러오기 완료 뒤 승인 위젯이 다시 뜬다. 승인하면 턴이 이어진다. | 정상 | High |
| TC-04 | 큰 대화 불러오기 | 재생에 10초 이상 걸리는 대화를 불러온다. | 재생 도중 완료 처리되지 않는다 — 과거 응답이 진행 중처럼 보이지 않고 승인 위젯이 뜨지 않는다. | 경계 | High |
| TC-05 | 구 Runtime 대비 완료 판정 | `chat_history_load_complete` 를 보내지 않는 Runtime 으로 대화를 불러온다. | 마지막 프레임 뒤 10초 동안 아무것도 오지 않으면 불러오기를 끝내고 입력이 활성화된다. | 예외 | Mid |
| TC-06 | 실시간 확인 요청 회귀 | 새 대화에서 승인이 필요한 도구를 실행한다. | 승인 위젯이 정상으로 뜨고 승인·거부가 Runtime 에 전달된다. | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **재발 방지 대상 1**: 불러오기 완료를 재생 시작 후 10초 고정 타이머로 판정해, 큰 대화는 재생 도중 완료로 처리됐다. 이제 프레임 수신 시각(`lastHistoryReplayFrameAt`)을 기록하고, 타이머가 만료되면 남은 시간(`ReplayedInterruptPolicy.idleRemainingMs`)만큼 다시 건다.
- **재발 방지 대상 2**: 불러오는 중 받은 요청에 거부·취소를 자동으로 보냈다(`cancelSuppressedInterrupt`). 자동 응답 경로를 삭제했고, 판정은 `ReplayedInterruptPolicy.isReplayed` 로 한다.
- **재발 방지 대상 3**: 대화 전환 시 위젯만 닫고 `InterruptManager` 의 대기 id 를 남겨, 돌아왔을 때 Runtime 이 다시 보낸 같은 id 를 중복으로 버렸다. `setHistoryLoading(true)` 에서 `forgetAllInterrupts()` 로 응답 없이 비운다.
- 새 재생이 시작되면 이전 재생의 타이머는 동작하지 않는다(타이머 객체 동일성 확인) — 연속으로 대화를 바꿔도 새 재생이 일찍 끝나지 않는지 확인한다.
- `InterruptManager` 는 static 로거 때문에 OSGi 밖 단위 시험에서 초기화되지 않아 `forgetAll` 은 자동화하지 않았다 — TC-03 수동 검증으로 확인한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01, TC-02 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/interrupt/ReplayedInterruptPolicyTest.java::isReplayed_replayFlagWinsRegardlessOfLoading`, `::isReplayed_unmarkedOnlyWhileLoading` |
| TC-03 | 수동 |
| TC-04, TC-05 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/interrupt/ReplayedInterruptPolicyTest.java::idleRemainingMs_measuresFromLastFrame` |
| TC-06 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/interrupt/ExpiredInterruptPolicyTest.java` (기존 확인 요청 판정 회귀) |
