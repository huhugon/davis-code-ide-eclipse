# DC-1046 프로젝트별 개인 LLM 설정 강제 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1046](https://sk-ai-act.atlassian.net/browse/DC-1046) |
| 작성자 | 김다은 |
| 관련 PR | #334 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime([davis-code-runtime#696](https://github.com/skccmygit/davis-code-runtime/pull/696))이 `personal_llm_forced=true`인 프로젝트에서 개인 LLM이 없거나 정책 위반이면 웹소켓 에러를 `code: "PERSONAL_LLM_REQUIRED"`로 보낸다. 이 문서는 Eclipse 플러그인이 이 에러를 받아 채팅 에러 노티 카드에 전용 안내(제목 "개인 LLM 설정 필요")와 "설정하러 가기" 액션 버튼을 정확히 보여주는지, 그리고 버튼이 개인 LLM 설정 섹션이 있는 `DavisPreferencePage`를 여는지를 확인한다.

## 2. 사전 조건

- Runtime PR #696이 반영된 dev 환경(또는 로컬 runtime)에 연결
- Admin에서 대상 프로젝트에 `personal_llm_forced=true` 설정
- Eclipse 플러그인에 개인 LLM 설정이 안 되어 있는 상태
- 단위 테스트는 JUnit5 — `ErrorMessageResolver`만 격리 테스트. `ChatContentView`는 이 저장소에서 직접 단위테스트하는 관례가 없음(SWT Browser·Display 의존) — 버튼 노출·클릭·화면 전환은 수동 검증

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | errorCode 매핑 — 제목/문구 | `ErrorMessageResolver.getTitle("PERSONAL_LLM_REQUIRED")` / `getSeverity` / `getMessage` | title="개인 LLM 설정 필요", severity="error", message에 "개인 LLM" 포함 | 정상 | High |
| TC-02 | errorCode 매핑 — 대소문자 구분(완전 일치) | `getTitle("personal_llm_required")` | 매핑 안 됨(기본 문구로 fallback) — `containsKey`가 완전 일치만 봄, IntelliJ와 동일 특성 | 경계 | High |
| TC-03 | 노티 카드 — 액션 버튼 노출 (수동) | forced=true·개인 LLM 미설정 상태에서 채팅 시도 | 에러 노티 카드에 "상세 보기" 옆 "설정하러 가기" 버튼 노출 | 정상 | High |
| TC-04 | 무관한 에러 코드는 버튼 없음 (수동, 회귀) | 예: `OPENAI_UNAUTHORIZED` 에러 발생 | "설정하러 가기" 버튼 미노출(기존 "상세 보기"만) | 회귀 | High |
| TC-05 | 버튼 클릭 — 설정 화면 이동 (수동) | "설정하러 가기" 클릭 | `DavisPreferencePage`(개인 LLM 섹션 포함)가 열림 — 기존 `davisOpenSettings` 브릿지(`OpenSettingsFunction`) 재사용 확인 | 정상 | High |
| TC-06 | UNAUTHORIZED 자동 다이얼로그와 충돌 없음 (수동, 회귀) | `UNAUTHORIZED` 에러 재현 | 기존처럼 `showAuthFailureAndDisconnect`가 그대로 동작 — `PERSONAL_LLM_REQUIRED` 분기 추가가 다른 errorCode 처리에 영향 없음 | 회귀 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **대소문자 처리(TC-02)**: VSCode의 `resolveErrorMessage`는 `toUpperCase()`로 정규화하지만, Eclipse(및 이를 포팅한 IntelliJ)의 `ErrorMessageResolver`는 `errorMessages.containsKey(errorCode)`로 완전 일치만 확인한다. Runtime은 항상 대문자로 보내므로 실서비스에는 문제없다.
- **버튼 클릭 처리 경로 — 죽은 브릿지 회피**: `chatview.js`의 `handleNotifyAction`은 `toggle_details`가 아닌 액션을 전부 `window.davisHandleNotifyAction(notifyId, action)`으로 위임하도록 되어 있는데, 이 브릿지는 `BrowserFunctionRegistry`에 등록된 적이 없는 죽은 경로였다(조사로 확인). `open_personal_llm_settings`는 이 위임을 타지 않고 별도 `else if` 분기에서 **이미 등록·동작 중인** `window.davisOpenSettings()`(auth 실패 시 설정 열기와 동일 함수)를 직접 호출하도록 구현 — 새 Java 브릿지를 만들지 않음.
- **UNAUTHORIZED와의 정책 차이(TC-06)**: `UNAUTHORIZED`는 노티 카드와 별개로 SWT `MessageDialog`를 강제로 띄워 연결을 끊는다(`showAuthFailureAndDisconnect`). `PERSONAL_LLM_REQUIRED`는 그 정도로 침습적이지 않게, 노티 카드의 버튼 클릭 시에만 설정 화면으로 이동하는 방식을 택했다 — VSCode/IntelliJ와 동일한 UX 정책.
- **개인 LLM 섹션 위치**: `DavisPreferencePage` 안에 `PersonalLlmSection`이 내장되어 있어 별도 페이지 ID 탐색 없이 `davisOpenSettings()` 한 번으로 충분하다(별도 서브페이지로 진입해야 했다면 추가 파라미터가 필요했을 것).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/view/ErrorMessageResolverTest.java::personalLlmRequired_hasDedicatedMessage` |
| TC-02 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/view/ErrorMessageResolverTest.java::personalLlmRequired_isCaseSensitive` |
| TC-03 ~ TC-06 | 해당 없음 — 수동 검증 필요 (ChatContentView 단위테스트 불가) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01, TC-02 | ⬜ 미실행 | 코드 검토(수동)로 로직 확인 — 빌드/테스트 실행은 사용자 요청 시 별도 진행 |
| TC-03 ~ TC-06 | ⬜ 미실행 | 실제 Eclipse 플러그인 조작 필요한 수동 시나리오 |
