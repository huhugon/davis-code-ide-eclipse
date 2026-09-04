# DC-1251 세션 루프 시작·목록·상태·취소 UI (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1251](https://sk-ai-act.atlassian.net/browse/DC-1251) |
| 작성자 | yoomisun |
| 관련 PR | 본 작업 [eclipse #412](https://github.com/skccmygit/davis-code-ide-eclipse/pull/412) — Runtime 엔진(DC-1248, [runtime #861](https://github.com/skccmygit/davis-code-runtime/pull/861))·VSCode 정본(DC-1250, [vscode #393](https://github.com/skccmygit/davis-code-ide-vscode/pull/393)) 선행, 픽스처는 dev 정본 동기화(#408)에 포함 |
| 대상 컴포넌트 | eclipse plugin (SWT Browser webview) |

## 1. 개요

Runtime 세션 루프(DC-1248)를 Eclipse 에서 시작·관찰·취소하는 UI — VSCode 정본(DC-1250)의 포팅. wire 는 `kind=loop` 3액션(list/status/cancel + loop_status 상태 push)과 `kind=notification`(source='loop') 종료 알림을 사용한다 — **loop_create 액션은 제거됨**(생성은 /loop 채팅 경로·create_loop 도구 전용). 프로토콜 추가는 `ChatData.isMeta` 1필드(Runtime 발신 합성 요청 표식, 기본 false — 구 IDE 는 무시). 픽스처는 dev 의 정본 동기화(chore/sync-protocol-fixtures, runtime@1854ab96)에 loop 델타(loop.\* sourceLabel 추가·loop_create 2종 삭제·c2s isMeta 추가)가 포함되어 본 브랜치에는 픽스처 변경이 없다.

핵심 보장 사항:

- ① **시작**: 채팅 입력 `/loop [간격] [횟수] 반복할 지시` — 인터셉트 없이 **일반 chat 텍스트로 전송**되고 Runtime 이 파싱·`create_loop` tool_call 을 합성한다. IDE 는 자동완성 노출만 담당 — `/loop` 은 **1단계(카테고리 레벨) topLevel 커맨드**로 agent/skill/mcp/command 와 나란히 노출된다. topLevel 은 /command 네임스페이스 소속이 아니다 — `DavisSlash.itemsOfType` 이 목록·제출 재조립에서 모두 제외해 `/command loop …` 는 미존재 에러, 직접 `/loop …` 만 유효(passthrough).
- ② **표시**: `#loop-panel` 은 **메시지 스크롤 flow 밖, 입력창 바로 위 고정** (queued-msg-area 와 나란히) — 현재 대화 활성 루프 카드(상태·반복 i/N·다음 실행 카운트다운(1초 틱)·지시 요약) + 다른 대화 활성 루프 수 한 줄. 카드 제목은 `LoopInfo.sourceLabel`(사용자 원문) 우선, 실행 prompt 는 hover. 데이터는 `LoopStatusBroker`(workbench 전역 singleton, WorktreeStatusBroker 패턴) ← `ChatWebSocketManager.handleLoopMessage` 라우팅 → `ChatContentView.pushLoopStateToBrowser`(`davisUpdateLoopPanel`) push. 패널은 webview 에서 `loopToBackgroundTask` 로 매핑한 **타입 구분 BackgroundTask 리스트**(`{type:'loop', id, chatId, active, loop}`)를 소비한다 — vscode `shared/backgroundTasks.ts` 동일 계약. 2단계 background job 은 `{type:'job'}` 변형 + `switch(task.type)` 카드 분기 추가로 합류한다.
- ③ **취소**: 카드 [중지] → `davisLoopCancel`(BrowserFunction) → `sendLoopCancel`. 거부(ok=false)는 Runtime message 를 NotificationToast 로 표면화.
- ④ **종료 알림**: 기존 NotificationCenter 범용 처리(토스트+알림 센터) 재사용, receiveMessage 가 source='loop' 감지 시 loop_list 재조회로 endReason 반영.
- ⑤ **인증 게이트**: loop_list 최초 발신은 **인증 완료 후**(proceedAfterAuth)에만 — 인증 전 kind=loop 발신은 AUTH_REQUIRED 를 유발해 재인증 카운터를 오염시킨다 (DC-1250 E2E 발견 사항의 선반영).
- ⑥ **루프 턴 스트림 게이트**: 사용자 미요청 stream_start 가 활성 루프(또는 종료 직후 60초 유예 — 종료 요약 턴) 대화에 도착하면 **입력 잠금 없이** 정상 버블로 렌더한다 (`isLoopStreamAllowed`). 종전 동작은 stray 스트림으로 보고 `setInputEnabled(false)` — 루프가 도는 내내 입력이 잠겼다.
- ⑦ **루프 턴 HIL 큐잉**: 루프 턴 HIL 카드 대기 중 입력은 즉시 전송이 아니라 큐잉(`hasActiveInterrupts` 를 큐 조건·flush 가드에 합류) — 사용자 턴 HIL 과 동작 일치.
- ⑧ **합성 프롬프트 숨김 = 보이지 않는 턴 경계**: `isMeta`/`is_meta`(재생 snake_case) chat_request 는 사용자 버블을 렌더하지 않되(ChatContentView, `StreamLaneUtil.isMetaChatRequest`) JS 의 같은 턴 버블 재사용 매핑(DC-1112)을 리셋한다(`davisMarkLoopTurnBoundary`). MessageFactory 에서 걸러버리면 경계가 사라져 루프 턴들이 직전 버블에 병합된다(E2E 발견 — vscode 는 메시지별 버블이라 무관). 라이브 루프 턴은 stream_start 의 isLoopTurn 판정이 같은 경계를 심는다.
- ⑨ **인터리브 스트림(외부 lane)**: Runtime 은 루프 합성 턴을 current 스트림이 열려 있는 동안 인터리브 발신할 수 있다(실측: 사용자 턴 마지막 세그먼트 종료 전에 반복 1 의 stream_start 도착). Eclipse 의 단일 current 스트리밍 상태로 받으면 버퍼 오염·조기 finalize·확정 커서 역전이 생기므로, 이런 스트림은 **외부 lane**(별도 버블 + 자체 텍스트 버퍼, stream_end 일괄 렌더)으로 분리한다 — `StreamLaneUtil.isForeignStream*`, `davisAppendForeignTurnBubble`. 턴 경계(turn_start/end)·도구 행은 자신의 replyTo 를 따른다. lane 전환은 양방향이다: **foreign→current 인계**(lane 으로 수집되던 reqId 가 current 빈 시점에 재개하면 lane 버퍼를 먼저 확정 렌더)와 **current→foreign 강등**(루프 턴이 current 로 스트리밍 중 사용자가 전송하면 미확정 꼬리를 확정 렌더 후 lane 등록 — `demoteActiveCurrentStreamToForeignLane`). lane 의 terminal 종료는 `davisOnForeignStreamEnd` — current 스트림 진행 중이면 전역 idle/스피너를 건드리지 않고 자기 버블만 마감한다. (vscode 실측: vscode 도 단일 current 스트림 모델이나 메시지 배열 tail-append 라 경계 겹침을 버블 병합 정도로 흡수 — Eclipse 는 누적 버퍼+확정 커서 구조라 lane 분리가 필요한 플랫폼 적응, 동작 목표는 동일)

## 2. 사전 조건

- 자동화: `mvn -pl davis-code-ide-plugin test`
- 수동 E2E: DC-1248 이 반영된 Runtime(dev)과 연결
- 픽스처는 runtime `tests/protocol_fixtures/fixtures` 정본 사본 — 손으로 수정 금지

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | /loop 파싱 (Runtime 이관) | `/loop 5m 지시` 제출 | 파싱은 Runtime 단일 정본 — IDE 는 텍스트 그대로 전송(passthrough). 지시 없으면 Runtime 이 사용법 안내를 채팅 버블로 회신 | 정상 | High |
| TC-02 | loop wire (list/status/cancel) | sendLoopList/Status/Cancel | 골든 픽스처와 동일 형태 발신 — loop_create 는 액션·픽스처 모두 제거됨 | 회귀 | Mid |
| TC-03 | topLevel 자동완성 | `/` 입력 → 1단계 팝업 | /loop 이 카테고리와 나란히 노출, `/command` 하위 목록에는 없음, `/command loop …` 는 미존재 에러 | 정상 | High |
| TC-04 | 거부 표시 | 미존재 loopId 취소 등 | kind=loop 거부(ok=false)는 Runtime message 그대로 토스트 | 정상 | High |
| TC-05 | 루프 턴 렌더 | 루프 반복 스트림 도착 (사용자 미요청) | 어시스턴트 응답 버블 정상 렌더, 입력 잠금 없음·새 채팅 버튼 잠금 없음 | 정상 | High |
| TC-06 | 취소 | LoopPanel [중지] | loop_cancel 발신 → 상태 cancelled 반영(카드 제거), 종료 알림 토스트 | 정상 | High |
| TC-07 | 종료 알림 갱신 | 상한 도달 등 자연 종료 | notification 토스트 + 목록 재조회로 카드 제거 + 모델의 종료 요약 버블 렌더 (종료 직후 60초 유예 게이트) | 정상 | High |
| TC-08 | 대화 전환 복원 | 루프 실행 중 히스토리 로드/새 채팅 | chatSessionId 확정 시점마다 패널 재push — 현재 대화 카드/다른 대화 카운트 정합 | 회귀 | Mid |
| TC-09 | 인증 후 목록 동기화 | 재연결 | proceedAfterAuth 에서만 loop_list 발신 — 인증 전 발신 없음 (AUTH_REQUIRED 오탐 방지) | 회귀 | High |
| TC-10 | 합성 프롬프트 숨김 (히스토리·라이브) | 루프 돌린 대화 재생 | `isMeta`(재생 `is_meta`) 유저 메시지 미표시 — 어시스턴트 응답만. 플래그 없는 일반 메시지는 그대로 표시 | 정상 | High |
| TC-11 | 루프 턴 HIL 중 입력 큐잉 | 루프 턴 HIL 카드 대기 중 채팅 입력 + Enter | 즉시 전송 아닌 큐잉 칩 — 카드 응답 후 그 턴이 terminal 로 끝나면 자동 방출 | 정상 | High |
| TC-12 | 승인 대기 중 취소 — 빈 변경사항 박스 없음 | 루프 턴이 셸 승인 카드로 대기 중 패널 [중지] | 종료 요약 버블만 렌더 — 파일 정보 없는 "변경 사항 진행 중(0개 파일)" 박스가 합성되지 않음 (vscode/IntelliJ 동일 조합 미재현과 정합). 승인 카드는 응답 전까지 유지(기존 계약 — 응답 시 그 턴이 독립적으로 마무리) | 예외 | High |
| TC-13 | 루프 턴별 버블 분리 (라이브·재생) | 루프 2회+ 실행 후 관찰 + 같은 대화 히스토리 재로드 | 반복 턴·종료 요약 턴이 각각 **별도 어시스턴트 버블/턴 헤더**로 렌더 — 한 버블(step 수 합산)로 병합되지 않음. vscode 와 나란히 비교 시 턴 구조 일치 | 정상 | High |
| TC-14 | 인터리브 스트림 정합 | 자연어 create_loop 생성(생성 턴이 스트리밍 중 반복 1 시작) | 생성 턴의 마지막 응답 텍스트가 생성 턴 버블에, 반복 1 내용이 반복 1 버블에 각각 렌더 — 텍스트 새치기·유실 없음(레일·reply 도트 포함). 종료 요약 버블 정상 렌더 | 예외 | High |
| TC-15 | 카드 대기 중 타 턴 종료 — 인디케이터 정리 | 승인 카드 대기 중 [중지] → 요약 버블 → 카드 닫힘(응답/해제) | 카드가 닫히면(재개 스트림 없을 때) 진행 인디케이터가 idle 로 꺼짐 — "다듬는 중…" 영구 잔존 없음 (보류 idle 재적용) | 예외 | High |
| TC-16 | 루프 스트리밍 중 사용자 전송 (current→foreign 강등) | 루프 턴이 응답 스트리밍 중일 때(입력 비잠금) 채팅 입력 + Enter | 루프 턴의 지금까지 텍스트는 루프 버블에 그대로 확정, 이후 도착분·종료도 루프 버블로(유실·새치기 없음). 사용자 턴은 자기 버블에 정상 스트리밍. 루프 턴이 먼저 끝나도 사용자 턴 스피너는 유지 | 예외 | High |

## 4. 엣지 케이스 · 회귀 포인트

- `kind=loop` 수신 선분기(`receiveMessage`)가 없으면 MessageFactory default 가 채팅창에 Unknown-type ERROR 버블을 만든다 — 분기 + `return` 유지 필수 (`ProtocolFixtureContractTest.ALLOWED_UNROUTED_S2C` 의 loop 3종이 이 계약을 핀).
- **loop_list 는 인증 완료 후에만 발신** — proceedAfterAuth(인증 경로)·비인증 경로 연결 시에만. 다른 곳에 연결 직후 발신을 추가하지 말 것 (DC-1250 에서 인증 오탐 토스트로 실증).
- 루프 턴 게이트(`isLoopStreamAllowed`)를 제거하면 루프 활성 대화에서 매 반복마다 입력이 잠긴다 (STREAM_START 의 stray 스트림 분기).
- 알림 auto-refresh 는 receiveMessage 의 notification 분기가 NotificationCenter 와 **공유 소비**한다 — `return` 위치를 옮기면 한쪽이 끊긴다.
- **turn_status(status-only push)는 일치하는 활성 리뷰의 기존 패널 갱신 전용** (`TurnStatusRenderPolicy`, VSCode 패리티) — 가드를 제거하면 열린 턴 경계(루프 취소 직후 종료 요약 턴 등)의 turn_status 가 JS "패널 없으면 전체 렌더" 폴백을 타고 빈 "변경 사항 진행 중" 박스를 합성한다 (E2E 발견 — vscode 는 활성 리뷰 없으면 hide, IntelliJ 는 finalized 시 hide 라 미재현).
- **isMeta chat_request 를 MessageFactory 에서 거르지 말 것** — 뷰의 CHAT_REQUEST 분기가 숨김+턴 경계 리셋을 담당한다. 팩토리에서 null 로 걸러버리면 DC-1112 버블 재사용이 루프 턴들을 병합한다 (E2E 발견 — vscode 나란히 비교로 확정).
- **외부 lane 가드(`isForeignStream*`)를 제거하면** 인터리브 시 ① 사용자 턴 텍스트가 루프 버블로 새고 ② 사용자 턴의 stream_end 가 루프 턴을 조기 finalize + 확정 커서(lastConfirmedPosition) 역전으로 이후 텍스트 렌더가 유실된다 (E2E 발견 — 종료 요약 버블 미표시의 원인).
- 외부 lane 은 stream_end 일괄 렌더(비스트리밍) — current 와 동시 진행 중인 루프 턴에서만 발생하는 의도된 트레이드오프. current 가 비어 있으면 루프 턴은 종전대로 current 경로(증분 렌더)를 탄다. lane 렌더는 `updateLastParagraph`(블록 생성) + segment 메타(segmentId·semanticType, type_revision 반영) 필수 — `finalizeLastSegment` 는 블록 없으면 no-op 라 텍스트가 유실되고, 메타 없이 렌더하면 레일/reply 도트가 빠진다.
- **HIL 카드 대기 중 다른 턴이 터미널 종료하면 idle 이 보류**(`finalizeMessageStreamingUi` 의 isHilUiOpen 스킵)된다 — 보류분은 `__davisPendingIdleAfterHil` 로 기록하고 `davisHilLeave` 가 활성 스트림 없을 때 적용한다. 이 재적용을 제거하면 루프 취소 요약 턴 뒤 카드가 닫혀도 "다듬는 중…" 인디케이터가 영구 잔존한다 (E2E 발견). vscode 는 재적용 없이 30초 stale recovery/5분 failsafe 타이머에 기대나 Eclipse 에는 그 타이머가 없어 보류 재적용이 대응물이다.
- **사용자 전송 시 current→foreign 강등을 제거하면** 루프 턴이 current 로 스트리밍 중 전송하는 순간 currentReqId 가 전환되어 ① 루프 꼬리 텍스트가 lane 버퍼에 고아로 남아 유실되고 ② 루프 스트림의 terminal 종료가 current 경로로 빠져 새 사용자 턴의 입력 잠금 해제·큐 flush 를 오염시킨다 (`demoteActiveCurrentStreamToForeignLane`).
- **lane terminal 종료는 `davisOnForeignStreamEnd` 를 경유** — `davisOnStreamEnd` 를 직접 부르면 사용자 스트림 진행 중에도 전역 `__davisStreamActive`/idle 모드가 꺼져 스피너가 죽는다.
- **diff 패널 렌더의 인디케이터 재부착은 `__davisStreamActive` 게이트 필수** (`renderDiffPanel`·`renderTurnReview`) — 패널이 스트리밍 중에만 렌더된다는 레거시 전제라, 게이트 없이는 승인 응답 직후 **스트림 종료 후** 도착하는 turn_changes/turn_status 의 패널 렌더가 스피너를 되살리고(재부착 initialMode 는 idle 이어도 'requesting' 강제), `_currentStreamingMessageId` 가 종료 시 지워지지 않아 타깃이 항상 잡히며, 제거 주체(davisOnStreamEnd)가 다시 오지 않아 영구 잔존한다 (TC-15 실패의 실제 원인 — E2E 발견 2차. HIL idle 보류/재적용과는 무관한 별개 경로라 그쪽 수정만으로는 재발한다).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-02 | `ui/chat/protocol/ProtocolFixtureContractTest` (c2s loop 3종 골든 픽스처 대조) + `runtime/protocol/ProtocolFixtureContractTest` (s2c 라우팅 계약) |
| TC-04 (거부 broadcast) | `loop/LoopStatusBrokerTest` — replaceAll/upsert/isActive/notifyRejected 핀 |
| TC-10 (숨김 판정) | `ui/chat/protocol/MessageFactoryLoopTest` — isMeta/is_meta 숨김 + 오탐 없음 + 상수 계약 |
| kind 상수 | `ui/chat/protocol/MessageKindConstantsTest` — LOOP 추가 |
| TC-12 (렌더 정책) | `ui/diff/model/TurnStatusRenderPolicyTest` — 활성 리뷰 없음/불일치 렌더 금지 + 일치 갱신 허용 핀 |
| TC-13/14 (lane 판정) | `ui/chat/view/StreamLaneUtilForeignStreamTest` — 인터리브 start/chunk/end 외부 lane 판정 + isMeta 경계 판정 핀. 렌더 실물은 수동 E2E |
| TC-01/03/05~09/11~14 | 수동 E2E — UI·스트림 정합은 실물 검증 |

## 6. 검증 결과

- `mvn -pl davis-code-ide-plugin test` 891건 통과 (2026-09-04, dev d094546 — 픽스처 정본 동기화 #408 포함 — 기반, 신규 LoopStatusBrokerTest·MessageFactoryLoopTest·TurnStatusRenderPolicyTest·StreamLaneUtilForeignStreamTest 포함).
- 수동 E2E 진행 중 — 1차(2026-09-03)에서 발견·수정: ① 승인 대기 중 취소 시 빈 "변경 사항" 박스 합성(TC-12), ② 루프 턴 병합·종료 요약 버블 미표시(TC-13/14 — DC-1112 버블 재사용 오판 + 인터리브 스트림의 단일 current 오염, vscode 나란히 비교·히스토리 JSONL 실측으로 확정). 이후 lane 수명주기 보강(양방향 전환 TC-16, lane 종료의 전역 idle 가드) 반영. 2차(2026-09-04)에서 TC-15 재실패 → 원인은 diff 패널 렌더의 인디케이터 재부착(위 회귀 포인트)으로 확정·수정, 게이트 적용 후 같은 조합(승인 카드 → 중지 → 승인)으로 TC-15 통과 실측 — 세션 JSONL 로 스트림 시퀀스(반복 턴 HIL 정지 → 취소 요약 턴 terminal=false 종료 → 승인 후 재개·terminal 종료)를 확인해 채팅 경로는 정상 idle 로 추적됐고, 잔존 스피너는 diff 채널 렌더 유발로 특정.
- **수동 E2E 전 항목 통과 (2026-09-04, Runtime dev 연동, vscode 나란히 비교)** — TC-16(루프 스트리밍 중 사용자 전송, current→foreign 강등) 포함.
