# DC-1477 notification 채널 수신 — 토스트·배지·알림 센터 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1477](https://sk-ai-act.atlassian.net/browse/DC-1477) |
| 작성자 | yoomisun |
| 관련 PR | [davis-code-ide-eclipse#337](https://github.com/skccmygit/davis-code-ide-eclipse/pull/337) · 픽스처 동기화: [#336](https://github.com/skccmygit/davis-code-ide-eclipse/pull/336) · 레퍼런스: [davis-code-ide-vscode#324](https://github.com/skccmygit/davis-code-ide-vscode/pull/324) · Runtime: [davis-code-runtime#702](https://github.com/skccmygit/davis-code-runtime/pull/702) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime 이 신설한 사용자 대면 알림 단일 채널(`kind=notification`, s2c push 전용)을
Eclipse 플러그인이 수신해 토스트·상태바 미읽음 배지·알림 센터로 표시한다. 발신원은
에이전트(notify_user)·루프 종료·잡 종결(예정)이며 payload 의 `source`/`status`
data 필드로 구분한다. VSCode(Phase 3) 구현을 UI 매핑 레퍼런스로 삼되, 표시 수단은
Eclipse 관례에 맞춘다.

핵심 보장 사항:

① **디스패치 선분기 필수** — `ChatWebSocketManager.receiveMessage` 가
   `kind=notification` 을 `NotificationCenter` 로 가로챈다. 선분기 없이 범용 chat
   경로로 흘리면 `MessageFactory.toLegacyChatResponse` default 분기가 채팅에
   "Unknown message type" 가짜 에러 버블을 만든다 (worktree/working_dir 와 동일 패턴).
   앞선 픽스처 동기화 PR(#336)에서 넣은 **무시 가로채기를 실제 라우팅으로 교체**한 것이
   본 작업이다.

② **Eclipse 에는 표준 토스트가 없다** — IntelliJ `NotificationGroup` 벌룬에 대응하는
   플랫폼 API 가 없고, `MessageDialog` 는 모달이라 턴 밖에서 도착하는 알림에 쓰면
   작업을 가로막는다. 그래서 **포커스를 빼앗지 않는 경량 SWT 팝업**(`NotificationToast`)을
   쓴다 — `Shell.open()` 이 아니라 `setVisible(true)` 로 띄워 활성 편집기 포커스를 유지한다.
   외부 번들(`org.eclipse.jface.notifications` 등) 의존은 추가하지 않는다 — 에어갭
   배포 대상 Eclipse 배포판마다 번들 유무가 다르기 때문.

③ **표시 수명은 status 로 갈린다** — `normal` 은 10초 뒤 자동 소멸,
   `proactive` 는 자동 소멸하지 않는다(사용자가 닫거나 알림 센터로 이동해야 사라짐).
   사용자가 시작하지 않은 알림을 놓치지 않게 하는 것이 이 채널의 존재 이유다.

④ **첨부는 절대경로 계약** — IDE 는 상대경로를 해석하지 않는다. 워크스페이스 밖 경로도
   열 수 있어야 하므로 `IFile` 이 아니라 `IDE.openEditorOnFileStore`(EFS) 로 연다.
   파일이 없거나 열기 실패 시 경고만 표시하고 경로를 추측하지 않는다.

⑤ **표시 on/off 설정은 두지 않는다** — `normal` 은 사용자가 요청한 작업의 결과이고
   `proactive` 는 놓치면 안 되는 알림이라, 이 채널을 신설한 이유 자체가 "턴이 끝난 뒤
   도착하는 결과를 사용자가 인지하게 하는 것"이다. 끄는 스위치를 설정 화면에서 먼저
   권할 성질이 아니다. (초기 구현에는 VSCode 를 따라 체크박스를 뒀다가 제거했다 —
   VSCode 쪽 설정은 배포된 뒤라 별도 판단 대상.)

⑥ **알림 센터는 IDE 로컬 영속** — Runtime 채널은 at-most-once(미영속)이므로 보관
   책임은 IDE 다. 번들 state location 의 `notifications.json`, 최신순, 상한 100건
   (초과 시 오래된 것부터 드롭).

⑦ **상태바 진입점은 "보관 건수" 기준으로 노출한다** — 미읽음 기준으로만 노출하면 전부 읽고
   알림 센터를 닫는 순간 다시 열 방법이 사라진다. 미읽음이 있으면 `🔔 N`, 전부 읽었어도
   보관분이 있으면 종만, 비어 있을 때만 숨긴다. "모두 지우기" 이후에만 사라진다
   (그때는 볼 것도 없다).

⑧ **종 아이콘은 PNG 대신 {@code GC} 로 그린다** — 이 플러그인에는 종 아이콘 리소스가 없다.
   직접 그리면 상태바 전경색을 그대로 써서 라이트/다크에 자동으로 맞고, 아이콘 두 벌 관리와
   build.properties 등재가 필요 없다. 글리프 좌표는 14px 정사각 안에 들어가야 하며,
   벗어나면 Canvas 밖으로 잘린다.

## 2. 사전 조건

- 단위 테스트: `mvnw.cmd -B verify` (오프라인 캐시 사용 시 `-o`)
- 실기기: Runtime(notification 채널 반영 브랜치) 기동 → Eclipse 에서 플러그인 실행 →
  채팅으로 "notify_user 도구로 알림 보내줘" 지시. Runtime 코드 수정 시 프로세스 재시작 필수
- 계약 픽스처(`notification.*.s2c.json`)는 Runtime dev 머지 후 sync PR 로 유입 —
  **사본 손수정 금지** (본 레포는 PR #336 에서 이미 동기화 완료)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 픽스처 payload 매핑 | `notification.notify.agent.s2c.json` 파싱 | source/status/title/message/attachments 전부 매핑, refId=null | 정상 | High |
| TC-02 | proactive + refId | `notification.notify.loop_end.s2c.json` 파싱 | `isProactive()=true`, refId 보존, title 없으면 발신원 라벨 대체 | 정상 | High |
| TC-03 | 결함 payload | message 없음 / 공백 / data=null | `fromWire` → null (조용히 무시, 보관·토스트 없음) | 예외 | High |
| TC-04 | 미지 source | `source="scheduler"` | 라벨은 원문 그대로, status 미상은 normal 취급 | 경계 | Mid |
| TC-05 | 첨부 정제 | attachments 에 비문자열·빈 문자열·null 혼입 | 문자열 항목만 남김 | 경계 | Mid |
| TC-06 | inbox 보관·읽음 관리 | add 3건 → markRead 1건 → markAllRead | 최신순 정렬, unreadCount 3→2→0 | 정상 | High |
| TC-07 | id 충돌 방지 | 같은 밀리초에 50건 add | id 50개 전부 유일 (충돌 시 markRead 오작동) | 경계 | High |
| TC-08 | 재시작 후 유지 | add → markRead → 새 store 인스턴스 로드 | 항목·읽음 상태 모두 유지 | 정상 | High |
| TC-09 | inbox 상한 | 110건 add | 100건 유지, 오래된 항목부터 드롭 | 경계 | Mid |
| TC-10 | 저장본 손상 | 깨진 JSON 파일로 시작 | 예외 없이 빈 inbox, 이후 저장 정상 | 예외 | High |
| TC-11 | 비-OSGi 환경 | storePath=null | 메모리 전용 동작 (예외 없음) | 경계 | Mid |
| TC-12 | 계약 라우팅 | 전체 s2c 픽스처 → `toLegacyChatResponse` | `notification/notify` 가 채팅 ERROR 버블로 떨어지지 않음 | 회귀 | High |
| TC-12b | 읽음 후 진입점 유지 | add 2건 → markAllRead → clear | unread 0 이어도 size=2 유지, clear 후에만 0 | 회귀 | High |
| TC-13 | 실기기 토스트 (수동) | notify_user 지시 (normal) | 우하단 토스트 표시 → 10초 뒤 자동 소멸, 편집기 포커스 유지, 채팅창 오류 미노출 | 정상 | High |
| TC-14 | 실기기 proactive (수동) | proactive 알림 수신 | 토스트가 자동 소멸하지 않음, 상태바 `알림 N` 배지 표시 | 정상 | High |
| TC-15 | 실기기 알림 센터 (수동) | 배지 클릭 → 항목 선택 | 목록·상세 표시 + 선택 시 읽음 처리(배지 감소), 전체 읽음/모두 지우기 동작 | 정상 | High |
| TC-15b | 실기기 재진입 (수동) | 전체 읽음 → 센터 닫기 → 재오픈 시도 | 상태바에 종만 남아(개수 없음) 클릭으로 다시 열림 | 회귀 | High |
| TC-15c | 실기기 비운 뒤 (수동) | 모두 지우기 → 센터 닫기 | 상태바 항목 사라짐 (볼 알림이 없으므로 정상) | 경계 | Mid |
| TC-15d | 실기기 목록 렌더 (수동) | 제목·긴 본문·첨부·미읽음 혼합 5건 | 2단 행(1행 마커+제목+발신원·시각, 2행 본문 미리보기+첨부 건수), 선택 행 텍스트 가독 유지, 라이트/다크 테마 모두 확인 | 정상 | High |
| TC-15e | 실기기 오버·선택 색 (수동) | 목록에 마우스 오버 / 행 클릭, 라이트·다크 | 파란 계열 오버레이 없음. 선택 행은 은은한 톤 배경 + 평소 글자색으로 구분되고 읽힘 | 회귀 | High |
| TC-15f | 실기기 종 아이콘 (수동) | 미읽음 0/1/12건, 라이트·다크 | 종 글리프가 잘리지 않고 전경색을 따름, 개수에 따라 폭이 재계산돼 숫자가 안 잘림 | 정상 | High |
| TC-16 | 실기기 첨부 열기 (수동) | 첨부 절대경로 포함 알림 → `첨부 열기` | 에디터로 열림(워크스페이스 밖 경로 포함), 없는 경로는 경고 | 정상 | High |
| TC-17 | 설정 화면 (수동) | AXGentic Preferences 확인 | 알림 토스트 on/off 항목이 없음 (⑤ — 끄는 스위치를 제공하지 않는다) | 회귀 | Mid |
| TC-18 | 토스트 다중 수신 (수동) | 연속 5건 수신 | 우하단에 최대 4개까지 쌓이고 오래된 것부터 정리 | 경계 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **미지 kind 함정 (①의 배경)** — `toLegacyChatResponse` default 분기는 kind 가
  SYSTEM/WORKSPACE 가 아니면 "Unknown message type" 을 ERROR 버블로 채팅에 노출한다.
  ADR-053 결정 7 은 이를 **결함**으로 규정한다 — Runtime 은 capability 게이팅 없이
  발신하므로 미지 kind 무시가 IDE 의 기본 동작이어야 한다. 신규 kind 는 반드시
  `receiveMessage` 선분기에서 가로챌 것.
- **계약 테스트 allowlist** — `ProtocolFixtureContractTest.ALLOWED_UNROUTED_S2C` 의
  `notification/notify` 항목은 "표시 미구현 무시"가 아니라 "NotificationCenter 라우팅"으로
  사유가 바뀌었다. 상위 라우팅으로 가로채는 kind 는 이 목록에 사유와 함께 남는다.
- **SWT 리소스 해제** — 토스트는 Color/Font 를, 알림 센터 목록은 굵은 제목 Font 와 흐린
  Color 를 직접 만든다. dispose 리스너에서 전부 해제하지 않으면 알림이 올 때마다,
  센터를 열 때마다 리소스가 누수된다.
- **목록 owner-draw** — VSCode QuickPick 과 같은 2단 행을 만들려면 SWT `Table` 의 한 줄
  제약을 owner-draw 로 우회해야 한다. `EraseItem` 에서 `SWT.FOREGROUND`·`SWT.HOT`·
  `SWT.SELECTED` 를 모두 해제하고, 선택 배경만 직접 칠한다. **OS 기본 선택색을 그대로 쓰면
  안 된다** — Windows 테마가 행 전체에 진한 파랑을 깔아, 두 줄 텍스트가 들어가는 이 목록에서는
  눈이 피로하다(실사용 피드백). 대신 배경을 전경 쪽으로 14%만 당긴 은은한 톤을 쓴다.
  선택 배경이 옅으므로 텍스트 색은 선택 여부와 무관하게 평소와 같다 — OS 선택색일 때 필요했던
  흰 글씨 전환은 여기서 오히려 배경에 묻힌다. 흐린 보조색도 같은 방식으로 전경·배경에서
  파생시킨다(고정 회색은 다크 테마에서 뭉개짐).
- **상태바 폭 재계산** — 종만 있을 때와 `종 + 숫자` 일 때 폭이 다르다. `GridData.widthHint`
  를 갱신하고 상위까지 `layout(true, true)` 하지 않으면 첫 렌더 폭에 갇혀 글리프·숫자가
  잘린다(다른 상태바 contribution 과 동일 함정).
- **접근성** — owner-draw 로 그려도 `TableItem.setText` 는 채워 둔다. 화면에는 안 그려지지만
  스크린리더·키보드 탐색이 읽는 표현이다.
- **listener 누적** — 상태바 contribution 은 리스너를 **생성자에서 1회만** 등록한다.
  `fill()` 은 status line 이 여러 번 호출할 수 있어 거기서 등록하면 누적된다
  (StatusLineWorktreeContribution 선례). `ChatView.dispose()` 에서 해제 필수.
- **UI 스레드 계약** — `NotificationCenter.handlePush` 는 WebSocket 스레드에서 호출된다.
  토스트 생성·배지 갱신은 `Display.asyncExec` 로 넘긴다.
- **비-OSGi 유닛 테스트** — `NotificationInboxStore` 는 플러그인 `LoggerFactory` 가 아니라
  slf4j 를 직접 쓴다. 플러그인 로거는 `Platform.getLog` 를 타서 OSGi 없는 환경에서
  클래스 초기화가 깨진다 (`FileChatHistoryManager` 선례).
- **알림 유실 허용 채널** — Runtime 은 재발송하지 않는다. IDE 미접속 중 발신분은
  유실이 계약 (발신원 정본이 있는 loop/job 은 pull 로 복원 가능).

## 5. 실행 결과

- `mvnw.cmd -B -o verify -pl davis-code-ide-plugin` → **714 tests green, BUILD SUCCESS**
  (신규 14건: `NotificationPayloadTest` 6, `NotificationInboxStoreTest` 8)
- 계약 테스트(`ProtocolFixtureContractTest`) 통과 — 전체 s2c 픽스처 라우팅 검증 포함
- 실기기 확인(2026-07-29): 수동 케이스 TC-13~TC-18 수행 완료. 실측 피드백으로 반영한 수정 4건 —
  상태바 표기를 텍스트 "알림"에서 종 글리프로 교체, 알림 센터 목록의 마우스 오버·선택
  하이라이트를 OS 기본 파란색에서 은은한 톤으로 교체(`EraseItem` 에서 `HOT`·`SELECTED` 해제 후
  직접 칠), 토스트 메타 문구 축약("클릭하여 알림 센터 열기" → "알림 센터"), 메뉴 진입점 제거
  (상태바가 보관 건수 기준으로 남아 재진입 경로가 확보되어 불필요).
