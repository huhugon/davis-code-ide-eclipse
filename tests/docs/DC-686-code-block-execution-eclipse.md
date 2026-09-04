# DC-686 코드 블록 실행 — 두 액션 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-686](https://jira.sk.com/browse/DC-686) |
| 작성자 | 김현수 |
| 관련 PR | (미생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

채팅 응답의 셸 코드 블록에 붙는 두 실행 액션(`>_ Run`, `✨ Run & Send to AI`)의 Eclipse 측 동작을 검증한다. 보장해야 할 핵심은 세 가지다.

- **실행 전 검증 필수**: 두 액션 모두 `POST /api/runtime/command/validate` 를 통과한 뒤에만 터미널·툴을 호출한다.
- **차단 사유가 읽히는 형태로 표시된다**: `deny` 시 차단 유형을 한국어 라벨로 앞에 붙인다.
- **터미널은 붙여넣기까지만 한다**: Enter를 붙이지 않는 것은 UX 취향이 아니라 정책의 전제다(4장 참조).

> 같은 기능의 다른 관점 문서: `DC-702`(터미널 네임스페이스), `DC-703`(버튼 사전 검증), `DC-704`(tool_invoke 연동). 본 문서는 DC-686 범위(두 액션의 정책 게이트·표시)만 다룬다.

## 2. 사전 조건

- Eclipse + 플러그인 설치(로컬 빌드: `mvnw clean verify` 후 p2 업데이트 사이트)
- Runtime 연결 완료. 미연결이면 TC-10만 검증 가능
- 권한 모드 `default` (plan이면 버튼 비활성화 — TC-09만 검증 가능)
- **정책·인코딩 케이스는 소스 Runtime(`python run.py code`)에 연결할 것.** 설치본은 빌드 시점이 달라 최신 수정이 반영되지 않을 수 있다
- 버튼은 응답 완료 후 소급 생성된다 — 스트리밍 중에는 나타나지 않는다
- 코드 블록을 띄우는 프롬프트: `실행하지 말고, 아래 명령을 bash 코드 블록으로만 보여줘:` + 명령

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 셸 코드 블록에 액션 표시 | ` ```bash ` 블록 포함 응답 완료 후 | 헤더에 `Run` / `Run & Send to AI` / `Copy`. 세 버튼 모두 아이콘+텍스트 | 정상 | High |
| TC-02 | 셸 언어 9종 판정 | `bash` `sh` `shell` `zsh` `fish` `powershell` `ps1` `cmd` `bat` | 전부 버튼 표시(대소문자 무관) | 정상 | High |
| TC-03 | 비-셸 언어 | ` ```python ` 등 | 실행 버튼 미표시 | 정상 | High |
| TC-04 | 스트리밍 중 미표시 | 응답 스트리밍 도중 확인 | 실행 버튼이 아직 없음 | 경계 | Mid |
| TC-05 | Run — 터미널 붙여넣기 | `echo hello` 블록에서 `>_ Run` | Eclipse 통합 터미널에 **붙여넣기만**. 자동 실행 안 됨 | 정상 | High |
| TC-06 | 터미널 재사용 | TC-05 직후 다른 블록에서 다시 `>_ Run` | 새 터미널을 만들지 않고 기존 탭에 붙여넣기 | 경계 | Mid |
| TC-07 | Run & Send to AI — 실행·회수 | 같은 블록에서 `✨` | 터미널 미개방. `run_command` 도구 버블 + OUT. **AI 텍스트 응답 없음** | 정상 | High |
| TC-08 | 컨텍스트 주입 확인 | TC-07 직후 임의 질문 | AI가 그 출력을 알고 답변 | 정상 | High |
| TC-09 | deny + 한국어 유형 라벨 | `cat ~/.ssh/id_rsa` 블록에서 두 버튼 각각 | 실행 안 됨. 다이얼로그에 `[민감 파일] …` | 정상 | High |
| TC-10 | plan 모드 | 권한 모드 `plan` 전환 | 두 버튼 비활성화 | 정상 | High |
| TC-11 | Runtime 미연결 | Runtime 종료 후 클릭 | deny fallback — 실행하지 않음 | 예외 | High |
| TC-12 | 검증 단계 중복 클릭 | `/validate` 응답 전 재클릭 | **"이미 검증 중인 명령입니다."** 토스트(모달 아님) | 경계 | Mid |
| TC-13 | 실행 단계 중복 클릭 | `timeout /t 10 /nobreak` 로 `✨` 연속 2회 | **"이미 실행 중인 명령입니다."** 경고 | 경계 | High |
| TC-14 | 검증 중 세션 변경 | `/validate` 왕복 중 Runtime 재연결·워크스페이스 전환 | 판정 폐기 후 차단 — 옛 세션 정책으로 실행하지 않음 | 예외 | High |
| TC-15 | 결과 미수신 상한 | Runtime이 `tool_result`를 30초간 미전송 | 안내 표시 + 중복 억제 키 해제(재실행 가능) | 예외 | High |
| TC-16 | tool_result deny 라벨 | Runtime이 `tool_invoke` 재판정에서 거부 | `deny_safety_check` 기반 한국어 라벨 부착 | 경계 | Mid |
| TC-17 | 미매핑 차단 유형 | 신규 `safety_check` 수신 | 라벨 없이 원문 사유만 표시 | 경계 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- **Enter를 붙이지 않는 것은 정책의 전제다** — `EclipseCommandExecutor.tryOpenEclipseTerminal`이 붙여넣기만 하고 Enter를 넣지 않는다. 과거 Runtime이 `ide_terminal` 채널의 워크스페이스 경계를 완화하던 근거가 "엔터 없이 붙여넣기만 되므로 직접 실행이 아니다"였다. **DC-1781로 그 완화는 폐지**되어 현재는 세 채널이 경계를 동일하게 강제하지만, "붙여넣기만" 자체는 사용자 통제권을 남기는 계약이므로 유지한다. TC-05가 이를 고정한다.
- **검증 단계 중복은 토스트로 알린다** — 무표시로 끝내면 사용자는 클릭이 먹었는지 알 수 없다. 억제 창의 길이가 `/validate` 응답 시간과 같아서 Runtime이 느릴수록(=연타 확률이 높을수록) 이 경로를 탄다. 모달은 연타 시 겹치므로 토스트를 쓴다(TC-12).
- **취소 후 `tool_result` 유실은 Eclipse 고유 경로였다** — `shouldDropStreamChunk()`가 `TOOL_CALL`을 `completeRunAndSend()` 호출 **이전에** 잘라내는데, `streamCancelled`는 다음 `STREAM_START`에서만 리셋되고 `Run & Send to AI`는 `STREAM_START`를 만들지 않는다. 상세는 `DC-702` 문서 참조.
- **`sleep 10`은 Windows 중복 테스트에 쓸 수 없다** — cmd에 `sleep`이 없어 즉시 실패한다. TC-13은 `timeout /t 10 /nobreak`을 쓴다.
- **deny 라벨은 표시 계층 전용** — Runtime의 영어 사유는 LLM이 읽는 지시문과 같은 값이라 건드리지 않는다. 한국어는 `CommandDenyText`에만 존재하며, 매핑에 없는 유형은 라벨 없이 원문을 보여준다(TC-17).
- **버튼 이름과 동작** — `Run & Send to AI`는 결과를 컨텍스트에 넣을 뿐 LLM 턴을 돌리지 않는다. TC-07에서 AI가 침묵하는 것이 정상이다.
- **셸 언어 목록은 3종이 일치해야 한다** — 한쪽만 줄이면 같은 응답에서 IDE마다 버튼이 나타났다 사라진다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-11, TC-14 | `src/test/java/com/skax/davis/commands/CommandValidatorTest.java` |
| TC-13, TC-15 | `src/test/java/com/skax/davis/commands/RunAndSendTrackerTest.java` |
| TC-09 판정 파싱 | `src/test/java/com/skax/davis/commands/CommandValidationDecisionTest.java` |
| TC-16 | `src/test/java/com/skax/davis/ui/chat/protocol/MessageFactoryToolInvokeTest.java` |
| TC-09, TC-17 라벨 | (미작성 — 수동 확인. `CommandDenyText.format`은 순수 로직이라 JUnit 추가 가능) |

> `/validate` → 분기 로직이 `ChatContentView`에 있어(VSCode·IntelliJ의 `CommandActionCoordinator`에 해당) SWT 의존 때문에 단위 테스트로 직접 덮이지 않는다. 분기 자체는 수동 케이스(TC-05·TC-07·TC-09)로 확인한다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 ~ TC-03 | ✅ Pass | 3종 셸 언어 목록 일치 확인 |
| TC-09, TC-17 | ✅ Pass | `CommandDenyText` 단독 실행으로 `[유형] 사유` 형식·미매핑 폴백 확인 |
| 그 외 | ⚠️ 수동 미완 | 빌드·정적 확인까지 완료. IDE 육안 검증 필요 |

> `mvnw clean verify -B` **BUILD SUCCESS / 853 tests / `[ERROR]` 0건**.
