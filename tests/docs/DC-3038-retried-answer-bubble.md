# DC-3038 모델을 다시 부르면 답변이 한 말풍선에 두 번 붙는 문제 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-3038](https://sk-ai-act.atlassian.net/browse/DC-3038) |
| 작성자 | 김현수 |
| 관련 PR | 이 PR. 런타임 짝은 davis-code-runtime `tests/docs/DC-3038-retried-answer-bubble.md` |
| 대상 컴포넌트 | eclipse (프로토콜 파싱 · 채팅 뷰 텍스트 경로 · 웹뷰 렌더) |

## 1. 개요

런타임이 같은 턴 안에서 모델을 다시 부르면(스트리밍 도중 실패 → 재시도, 도구 호출 형식 오류 → 재요청) 두 번째 출력이 앞 출력과
같은 `segmentId` 로 와서 Eclipse 가 한 말풍선에 이어 붙였다. 같은 답이 두 번, 또는 출력한 뒤 거부하는 모순된 답이 한 말풍선에 보였다.

런타임은 이제 모델 호출마다 segment 를 새로 열고, 앞 segment 를 대체할 때 `stream_chunk` + `messageType: "text_retract"`
(`segmentId`) 를 대체 텍스트보다 먼저 보낸다. Eclipse 는 다음과 같이 동작한다.

- `text_retract` 를 `ChatResponse.Type.TEXT_RETRACT` 로 파싱한다 (`type_revision` 과 같은 lane·segment 필드).
- 현재 응답에서: 스로틀로 아직 그려지지 않은 꼬리를 먼저 확정 렌더한 뒤, 같은 `segmentId` 래퍼 중 가장 최근 것(`type_revision`
  과 같은 타겟 규칙)을 지운다. 누적 버퍼(외부 플러그인 결과·확정 커서 계산의 근거)에서도 그 segment 구간을 잘라낸다.
  맞는 segment 가 없으면 아무 일도 하지 않는다.
- 대체 텍스트는 새 `segmentId` 로 와서 새 말풍선이 된다. 도구 없이 segment 가 바뀌면 앞 segment 의 미확정 꼬리를 그 말풍선에
  먼저 확정해, 앞 텍스트가 새 말풍선에 섞이지 않게 한다.
- 철회 대상은 현재 스트림이 보낸 segment 로 한정한다. `segmentId` 는 스트림마다 1부터 다시 매겨지고 HIL 재개 스트림은 같은
  말풍선 컨테이너와 누적 버퍼를 이어 쓰므로, 재개 전 스트림의 같은 번호 텍스트·래퍼는 건드리지 않는다.
- 서브에이전트 lane(`taskId` 또는 `streamRole=sub`)의 철회는 `type_revision` 과 같은 정책으로 무시한다.
- 인터리브 스트림(외부 lane, 세션 루프 합성 턴)의 철회는 아직 DOM 이 없으므로(stream_end 일괄 렌더) lane 버퍼에서만 걷어낸다.

## 2. 사전 조건

- JDK 17 이상, Maven 래퍼(`mvnw.cmd`), Node.js 18 이상 (`node --test`)
- 수동 확인: staging 런타임(이 티켓 런타임 수정 포함 빌드) + 이 PR 의 Eclipse 플러그인 빌드, Runtime 연결·인증 완료
- 수동 재현 시 런타임 콘솔에서 `도구 호출이 모두 형식 오류로 걸러져`, `LLM 호출 실패 (시도` 로그로 어느 재호출 경로였는지 확인한다

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 프로토콜 파싱 | 런타임 정본 `chat.text_retract.s2c.json` 과 같은 JSON 파싱 (테스트 안 상수) | `TEXT_RETRACT`, `segmentId=1`, 메인 lane | 정상 | High |
| TC-02 | 픽스처 계약 (동기화 PR 뒤) | 런타임 동기화 PR 로 `chat.text_retract.s2c.json`·manifest 가 들어온 브랜치에서 계약 테스트 실행 | 새 픽스처가 파싱되고 알려진 핸들러로 라우팅, manifest 개수 일치 | 회귀 | High |
| TC-03 | 대상 segment 만 철회 | 버퍼에 seg1 → seg2 텍스트, `text_retract(2)` | 버퍼에서 seg2 구간만 빠지고 seg1 은 남는다 | 정상 | High |
| TC-04 | 맞는 segment 없음 | `text_retract(7)` | 버퍼·화면 변화 없음 | 예외 | High |
| TC-05 | 철회 후 대체 | text(seg1) → `text_retract(1)` → text(seg2) | 버퍼에는 seg2 텍스트만, 확정 커서는 대체 텍스트 시작 | 정상 | High |
| TC-06 | 같은 번호가 도구를 사이에 두고 반복 | seg1 → (도구) → seg1 → seg3, `text_retract(1)` | 가장 최근 seg1 만 빠지고 뒤 구간은 당겨진다 | 경계 | Mid |
| TC-07 | 구버전 런타임 / 새 버퍼 | segmentId 없는 텍스트, 스트림 시작으로 버퍼 교체 | 구간을 기록하지 않음, 이전 버퍼 구간은 버림 (동작 변화 없음) | 회귀 | Mid |
| TC-08 | 서브 lane 철회 | `taskId`/`streamRole=sub` 가 붙은 `text_retract` | 서브 lane 으로 판별되어 메인 말풍선을 지우지 않는다 | 경계 | High |
| TC-09 | 뷰 분기 순서 | ChatContentView 소스 | 서브 lane → 외부 lane → current 순으로 거르고, 꼬리 확정 → 버퍼 → DOM 순으로 지운다 | 회귀 | Mid |
| TC-10 | segment 전환 시 꼬리 확정 | 도구 없이 seg1 → seg2 텍스트 | 앞 꼬리를 seg1 말풍선에 확정한 뒤 seg2 로 바뀐다 (seg1 텍스트가 seg2 말풍선에 섞이지 않음) | 회귀 | High |
| TC-11 | DOM — 대상 래퍼 제거 | 래퍼 seg1, 도구 그룹, seg2 에 `retractSegment(2)` | seg2 래퍼만 사라지고 도구 그룹·seg1 유지, 턴 헤더 step 수 재계산 | 정상 | High |
| TC-12 | DOM — 같은 번호 여럿 | seg1, 도구, seg1 에 `retractSegment(1)` | 가장 최근 seg1 래퍼만 사라진다 | 경계 | Mid |
| TC-13 | DOM — 대상 없음 | 없는 번호·다른 버블로 `retractSegment` | no-op | 예외 | Mid |
| TC-14 | DOM — 철회 후 대체 | seg1 렌더 → 철회 → seg2 렌더 | 화면에 seg2 말풍선 하나, 유일한 본문을 지운 동안은 빈 상태 표시 | 정상 | High |
| TC-15 | 수동 — T06 재현 절차 | Eclipse 에서 "axg-cua-test/not_exist_xyz.py 파일의 내용을 보여주고 거기 있는 함수 목록을 알려줘" 반복 | 답변이 한 말풍선에 한 번만 보인다. 재호출 로그가 나온 회차도 같다 | 정상 | High |
| TC-16 | 수동 — 철회 뒤 step 수·내보내기 | TC-15 에서 재호출 로그가 나온 회차의 턴 헤더 step 수 확인, 대화 마크다운 내보내기 | step 수에 철회된 말풍선이 들어가지 않고, 내보낸 마크다운에 철회된 답이 없다(내보내기는 런타임 기록 기반) | 정상 | Mid |
| TC-17 | 수동 — 이력 재생 | TC-15 대화를 닫았다가 히스토리에서 다시 연다 | 철회된 답 없이 대체한 답만 보인다 (런타임이 기록에서 걷어냄) | 회귀 | Mid |
| TC-18 | 재개 스트림 철회 — 버퍼 | seg1 "빌드 돌려볼게요" → 도구·HIL → 재개 스트림 seg1 "부분" → `text_retract(1)` | 버퍼에 "빌드 돌려볼게요" 가 남는다. 재개 스트림이 그 번호로 보낸 텍스트가 없으면 no-op | 회귀 | High |
| TC-19 | 재개 스트림 철회 — 화면 | 재개 전 seg1 래퍼 → 재개(컨테이너 스트림 변경) → `retractSegment(1)` / 재개 스트림 seg1 래퍼 생성 뒤 `retractSegment(1)` | 재개 전 래퍼는 남고, 재개 스트림이 만든 래퍼만 지워진다 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **꼬리 먼저 확정**: 스트리밍 텍스트는 100ms 스로틀로 간헐 렌더되므로 철회 시점에 대상 segment 가 한 번도 그려지지 않았을 수
  있다. 꼬리를 먼저 확정해 래퍼를 만든 뒤 지우므로 "아직 안 그려진 철회 텍스트가 나중에 붙는" 경우가 없다. 확정 렌더는 sync,
  라이브 텍스트 렌더와 철회는 같은 SWT 큐(FIFO)에 들어가 순서가 보장된다.
- **공백뿐인 꼬리는 확정하지 않는다**: 재개 경계의 개행 같은 공백 꼬리를 `finalizeLastSegment` 로 흘리면 래퍼의 마지막 확정 블록이
  빈 내용으로 덮인다. 보이는 글자가 있을 때만 확정한다(`confirmVisiblePendingAiText`).
- **도구 없는 segment 전환**: 런타임이 모델 호출마다 segment 를 나누면서 도구 없이 segment 가 바뀌는 경우(철회 없는 새 단계 재호출
  포함)가 생겼다. 전에는 확정 커서가 도구 경계에서만 전진해 앞 segment 꼬리가 새 말풍선에 함께 렌더될 수 있었다(TC-10).
  도구 경계에서는 `confirmPendingStreamTail` 이 이미 확정해 두므로 추가 동작이 없다.
- **step 수·reply 선정**: 웹뷰가 DOM 노드로 세므로 래퍼 삭제로 함께 바로잡힌다. 런타임의 `turn_end.stepCount` 는 참고용 힌트다.
- **서브에이전트 lane**: 서브 타임라인은 segment 래퍼 없이 텍스트를 누적하므로 철회 대상이 없다 — `type_revision` 과 같은 정책으로
  무시한다. 서브에이전트가 같은 턴 안에서 재시도하면 서브 타임라인에는 앞 출력이 남는다(메인 말풍선은 영향 없음).
- **구버전 런타임**: `text_retract` 를 보내지 않고 `segmentId` 도 도구 경계에서만 바뀌므로 동작 변화가 없다.
- **프로토콜 픽스처**: 픽스처 사본(`src/test/resources/protocol_fixtures/`)은 읽기 전용이라 이 PR 에서 추가하지 않는다. 런타임 정본(`tests/protocol_fixtures/fixtures/chat.text_retract.s2c.json`)이 dev 에 머지되면 동기화 PR 로 들어온다. 그 전까지 파싱은 `TextRetractTest` 안에 정본과 같은 JSON 을 상수로 두고 확인한다.
- **스트림 범위(HIL 재개)**: 재개 스트림은 `segmentId` 를 1부터 다시 매긴다. 버퍼 구간은 스트림 세대로 나눠 기록하고(증분 렌더
  모드의 도구 경계는 버퍼에 아무것도 붙이지 않아 구간이 이어져 보여도 합치지 않는다) 현재 세대만 철회한다. 화면 래퍼에는 만든
  스트림(`data-seg-stream`)을 표시해 현재 스트림 래퍼만 지운다. 이 스트림 구간이 없으면 화면 철회를 부르지 않는다(TC-18·19).
  알려진 한계: 재개 전 마지막 노드가 같은 번호 래퍼이고 사이에 다른 노드가 없으면 재개 텍스트가 그 래퍼를 이어 쓰는데(기존
  동작), 이때 철회는 버퍼에서만 재개분을 빼고 화면 래퍼는 남긴다 — 재개 전 내용을 지우지 않는 쪽을 택했다. HIL 은 도구 행이
  사이에 생기므로 실제로는 드물다.
- **누적 재전송 prefix 제거(검토 결과, 코드 유지)**: 텍스트 경로는 새 청크가 "확정된 버퍼 전체" 로 시작하면 누적 재전송으로 보고
  그 부분을 떼어낸다(DC-839). segment 전환 시 꼬리를 확정하면서 확정 커서가 버퍼 끝까지 가는 경우가 늘어, 턴 텍스트가 아주
  짧을 때(예: 확정 "확인" + 새 청크 "확인했습니다") 새 청크 앞부분이 잘릴 수 있다. 같은 segment 로 한정하면 segment 를 넘는
  누적 재전송(원래 막으려던 경우 — 도구 뒤 새 segment 로 턴 전체가 다시 옴)을 놓치고, 그 경로를 오프라인으로 재현해 확인할
  수 없어 바꾸지 않았다. 잘림은 새 청크가 "그때까지의 턴 텍스트 전체" 로 시작해야 생기므로 턴 앞부분이 한 청크보다 짧을
  때로 한정된다. 철회 뒤에는 철회 구간이 버퍼에서 빠져 비교 대상이 줄어든다. 같은 상황은 도구 경계에서 이미 있던 동작이다.
- **이력 재생**: 런타임이 철회 레코드·철회된 텍스트를 모두 걷어내 보낸다. 재생 중 철회가 와도 같은 처리(sync 실행)라 무해하다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/view/TextRetractTest.java::fixtureParsesToTextRetract` |
| TC-02 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolFixtureContractTest.java`, `.../runtime/protocol/ProtocolFixtureContractTest.java` (픽스처 디렉터리 전수 — 동기화 PR 로 픽스처가 들어오면 자동 포함) |
| TC-03 | `TextRetractTest.java::retractRemovesMatchingSegmentOnly` |
| TC-04 | `TextRetractTest.java::unknownSegmentIsNoOp` |
| TC-05 | `TextRetractTest.java::retractThenReplacementLeavesOnlyReplacement`, `::shiftPosition` |
| TC-06 | `TextRetractTest.java::sameIdAcrossGapRetractsMostRecent` |
| TC-07 | `TextRetractTest.java::legacyAndBufferReset` |
| TC-08 | `TextRetractTest.java::subLaneRetract_isSubLane` |
| TC-09 | `TextRetractTest.java::viewFiltersSubLaneBeforeApplying`, `::viewFlushesBeforeRemoving` |
| TC-10 | `TextRetractTest.java::viewRecordsSpansAndConfirmsOnSegmentSwitch` |
| TC-11 | `tests/text-retract-segment.test.cjs` — 대상 segment 래퍼를 지우고 다른 말풍선은 남긴다 |
| TC-12 | `tests/text-retract-segment.test.cjs` — 같은 segmentId 래퍼가 여럿이면 가장 최근 것만 지운다 |
| TC-13 | `tests/text-retract-segment.test.cjs` — 맞는 segment 가 없으면 no-op |
| TC-14 | `tests/text-retract-segment.test.cjs` — text(seg1) → retract(1) → text(seg2) |
| TC-18 | `TextRetractTest.java::resumedStreamRetractKeepsPreResumeText`, `::retractIgnoresPreviousStreamSpans`, `::viewSeparatesStreamsAndSkipsDomWithoutSpan` |
| TC-19 | `tests/text-retract-segment.test.cjs` — HIL 재개 스트림의 철회는 재개 전 스트림의 같은 번호 래퍼를 지우지 않는다 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01, TC-03 ~ TC-10 | ✅ Pass | `mvnw.cmd -o -pl davis-code-ide-plugin test -Dtest=TextRetractTest,...` |
| TC-02 | 미확인 | 픽스처 사본은 손으로 고치지 않는다 — 런타임 정본 머지 뒤 `sync-protocol-fixtures` 동기화 PR 에서 확인 |
| TC-11 ~ TC-14 | ✅ Pass | `node --test tests/text-retract-segment.test.cjs` |
| TC-18 | ✅ Pass | `TextRetractTest` |
| TC-19 | ✅ Pass | `node --test tests/text-retract-segment.test.cjs` |
| TC-15 ~ TC-17 | 미확인 | 런타임 짝 빌드와 Eclipse 실행 환경에서 화면 확인 필요 |
