# DC-1537 공지 배너 클릭 시 배너 닫힘 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | DC-1537 |
| 작성자 | 김태한 |
| 관련 PR | (IDE 3종 동시 — vscode·intellij 동일 티켓) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

공지 배너를 클릭하면 게시판은 열리지만 배너가 그대로 남아 있던 동작을, **게시판 열기 + 배너 닫기(읽음 처리)**로 바꾼다.

버그가 아니라 DC-993에서 "배너를 닫는 수단은 × 버튼 하나"로 정한 설계였으나, 실사용에서 게시판을 연 시점이 곧 읽음이라 배너가 남는 것이 부자연스럽다는 피드백(박완배)에 따른 정책 변경이다. 새 저장소·상태 관리 없이 기존 `_dismissPushBanner()` 경로를 재사용한다.

변경 파일은 `davis-code-ide-plugin/web/js/chatview.js` 한 곳(`_onPushBannerClick`)이며 Java 코드는 건드리지 않는다.

## 2. 사전 조건

- 채팅 뷰(SWT Browser)가 열려 있어야 한다.
- 게시판 분기는 `davisOpenBoard`(Java BrowserFunction)가 클릭 시점에 `adminBackendUrl`을 재확인해 성공 시 true를 반환할 때만 성립한다. false(standalone·실패)면 기존 모달 폴백이며 이번 변경 대상이 아니다.
- Java 변경이 없으므로 `mvn verify`는 회귀 확인 용도로만 의미가 있다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 배너 클릭 시 게시판 열기 + 배너 닫힘 | 공지 1건 수신 후 배너 본문을 클릭한다. | 게시판이 열리고 배너가 사라지며 해당 공지가 dismiss 된다. | 정상 | High |
| TC-02 | 큐 다건 일괄 dismiss | 공지 2건이 쌓여 `+1` 배지가 보이는 상태에서 배너를 클릭한다. | 큐 전체가 dismiss 되고 배너가 사라진다(× 버튼과 동일 정책). | 경계 | Mid |
| TC-03 | × 버튼 회귀 | 배너의 × 버튼을 클릭한다. | 게시판을 열지 않고 배너만 닫힌다(기존 동작 유지). | 회귀 | High |
| TC-04 | standalone 모달 폴백 회귀 | `davisOpenBoard`가 false를 반환하는 상태(Admin URL 미설정)에서 배너를 클릭한다. | 기존대로 모달이 열리고, 모달 닫기 시 dismiss 된다. 배너가 미리 닫히지 않는다. | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **`opened === true` 일 때만 닫는다** — Eclipse는 `davisOpenBoard`가 성공 여부를 반환하므로 이를 그대로 게이트로 쓴다. 반환값을 무시하고 무조건 닫으면 게시판 열기 실패 시 공지가 조용히 사라진다.
- **모달 폴백 경로는 건드리지 않는다** — 모달 닫기에서 dismiss 되는 기존 흐름이 그대로다.
- **3종 정책 동기화** — 주석에 "VS Code/IntelliJ 정책과 동일"이라 적혀 있어 한쪽만 바꾸면 주석이 거짓이 된다. 3개 repo를 같은 티켓으로 함께 변경하고 주석도 갱신했다.
- 배너 억제·안읽음 배지는 **본 티켓 범위 밖** — DC-1107에 남아 있다.
- 이 파일은 `ChatViewHtmlLoader`가 문자열로 inline 주입하는 자산이다. 외부 `<script src>` 추가가 아니라 기존 파일 내 함수 수정이므로 자산 등록 절차는 해당 없음.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~TC-04 | 자동화 없음 — SWT Browser 내 JS 동작이라 headless 단위 테스트 대상 아님(AGENTS.md §3 "UI 로직은 단위테스트 대상 아님"). 구문 검증은 `node --check web/js/chatview.js`, 동작 검증은 Eclipse 실행 후 수동 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 구문 검증 | Pass | 2026-08-03 `node --check web/js/chatview.js` OK |
| TC-01~TC-04 | Not run | Eclipse 실행 수동 확인 대상. 동일 로직의 VSCode 측은 자동화 3건 통과(`Announcements.dc1537.test.tsx`) |
