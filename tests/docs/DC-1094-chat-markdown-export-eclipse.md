# DC-1094 채팅 대화 Markdown 저장·클립보드 복사

| 관련 PR | [davis-code-ide-eclipse#366](https://github.com/skccmygit/davis-code-ide-eclipse/pull/366) · Runtime [#777](https://github.com/skccmygit/davis-code-runtime/pull/777) |

## 1. 개요

채팅 패널 헤더의 진입점 1개(히스토리 버튼 옆 "채팅 내보내기" 버튼 → 드롭다운)로 현재 대화
세션 전체를 Markdown 파일로 저장하거나 클립보드로 복사한다. Markdown 생성은
Runtime(DC-1615, `chat_history_export`)이 담당하며 응답에는 .md **파일 경로만** 실린다
(`{chat_id, path}`). 플러그인은 그 파일을 읽어 저장/복사만 한다. 메뉴 명칭·동작은
DC-1093(VSCode)/DC-1095(IntelliJ)와 동일.

- 진입점(webview): `chatview.html` `#header-actions` 에 `#export-btn` 1개 + `#export-menu-popup`
  드롭다운("Markdown 파일로 저장 / 클립보드에 복사"), `chatview.js` 의 모델 셀렉터 팝업과 동일한
  outside-click 닫기 패턴. **드롭다운 레이아웃은 `chatview.base.css`**(라이트 모드는 `chatview.css` 를
  로드하지 않음 — 테마 파일엔 색상만), 항목은 `#header-actions button` ID 특이도 flex-center 를
  override 해 좌측 정렬
- 브리지: `ExportChatSessionFunction`(`davisExportChatSession(mode)`, mode="save"|"clipboard") —
  `BrowserFunctionRegistry` 등록, rename(DC-1043) 선례와 동형
- Java: `ChatContentView.exportChatSession(mode)` — `chatSessionId` 는 Java 측에서 해석(레포 관례),
  비면 "내보낼 대화가 없습니다" 경고. `ChatWebSocketManager.exportChatHistory()` 가
  CompletableFuture + reqId 맵(`chatExportPending`, 60s 타임아웃 — `sendProposedDiffAndWait` 미러)으로
  replyTo 매칭. 같은 reqId 의 `chat_history/error` 는 예외 완료
- **수신 선분기 필수**: `receiveMessage` 의 proposedDiff 라우팅 뒤에서 `chat_history` +
  (`chat_history_export`|`error`) 를 가로챈다 — 없으면 `toLegacyChatResponse` default 분기가
  Unknown-type ERROR 버블을 만들고, `chat_history/error` 는 채팅 에러 버블로 노출된다.
  pending 미매칭이면 false 로 기존 경로 유지
- 저장/복사: `FileDialog(SWT.SAVE)`(기본 파일명 `{chat_id}.md`, `setOverwrite(true)`) +
  `Files.writeString`, 클립보드는 `SwtUtils.copyToClipboard`. 오류는 `MessageDialog.openError`
- 스레딩: 응답 대기·경로 파일 읽기는 백그라운드(whenComplete), 다이얼로그·클립보드는
  `SwtUtils.invokeOnDisplayThread`
- 픽스처: 복사하지 않음 — Runtime dev 머지 후 `chore/sync-protocol-fixtures-*` 자동 PR 로 유입
  (AGENTS 지침). 계약 테스트 `createMessageForFixture` 에 `chat_history/chat_history_export`
  라우팅 분기는 선반영(픽스처 유입 시 자동 검증)
- 범위 밖: 턴 단위 export(Runtime 이 세션 단위로 확정), HTML 저장, 과거 세션 export

## 2. 사전 조건

- Runtime 이 `chat_history_export` 지원 버전(DC-1615, runtime 브랜치
  `feature/DC-1615-chat-markdown-export` 이상)으로 실행 중
- Eclipse 런타임 워크벤치에서 플러그인 실행, Runtime 연결 후 대화 1턴 이상 진행

## 3. 테스트 케이스

| ID | 시나리오 | 기대 결과 |
|---|---|---|
| TC-01 | 헤더 확인 | 히스토리 버튼 옆 내보내기 버튼 1개(기존 헤더 버튼과 동일 스타일), 다른 곳에 저장 진입점 없음 |
| TC-02 | 대화 없는 상태(새 채팅 직후) | 버튼 비활성(회색), 클릭해도 드롭다운 안 열림. 첫 메시지·히스토리 재생 시 활성, clearChat 시 비활성. Java 측 chat_id 부재 경고는 2차 방어 |
| TC-03 | 버튼 클릭 | 버튼 아래 드롭다운 2항목(좌측 정렬 텍스트), 바깥 클릭 시 닫힘. **라이트 모드에서도 팝업이 헤더를 밀어내지 않고 overlay** (다크/라이트 동일) |
| TC-04 | "클립보드에 복사" | 붙여넣기 시 Markdown 전문(❯/● 트랜스크립트 형식) |
| TC-05 | "Markdown 파일로 저장" | FileDialog(SWT.SAVE) 기본 파일명 = 세션 제목.md(특수문자 정리, 비면 chat_id — 3-IDE 동일), 덮어쓰기 확인 동작, 저장 성공 |
| TC-06 | 저장 다이얼로그 취소 | 파일 미생성, 오류 없음 |
| TC-07 | 저장된 .md 내용 | 사용자 입력(❯), 어시스턴트 텍스트(●), 코드블록 언어 펜스, 도구 요약·파일 변경 diff 구조 유지 |
| TC-08 | Runtime 구버전/오류 응답 | "채팅 내보내기 실패" 에러 다이얼로그, 채팅창에 Unknown-type 에러 버블 없음 |
| TC-09 | 대기 중 타임아웃(60s) | 타임아웃 사유 에러 다이얼로그, pending 정리 |
| TC-10 | 같은 대화 재내보내기 | Runtime 이 `{chat_id}.md` 덮어써 최신 내용 반영 |

## 4. 엣지 케이스 · 회귀 포인트

- `FileDialog(SWT.SAVE)` 는 이 레포 최초 도입 (기존은 SWT.OPEN 2곳) — UI 스레드에서만 열 것
- 응답 path 는 Runtime 호스트 파일시스템 경로 — 로컬 Runtime 전제
- webview 외부 리소스 미작동 제약 → 드롭다운은 inline HTML/CSS/JS 로만 구현 (티켓 지침)
- i18n 프레임워크가 없는 레포라 문자열은 한국어 하드코딩 (레포 관례)

## 5. 자동화 테스트 매핑

| 항목 | 테스트 |
|---|---|
| 프로토콜 계약(c2s) | `ui/chat/protocol/ProtocolFixtureContractTest.java` — `chat_history/chat_history_export` 라우팅 분기 (픽스처 동기화 후 자동 활성) |
| UI/브리지/스레딩 | 수동 (headless SWT 단위 테스트 불가 — AGENTS 관례) |

## 6. 검증 결과

- `mvn -pl davis-code-ide-plugin test` — Tests run: 762, Failures: 0, BUILD SUCCESS
- E2E(수동, 2026-08-20): 사용자 실기 검증 완료 — 라이트/다크 드롭다운 overlay·좌측 정렬, 제목 기본 파일명, 저장·복사 확인
