# DC-3319 워크스페이스 밖 파일의 변경 검토 화면 열기

| 항목 | 내용 |
|---|---|
| Jira | [DC-3319](https://sk-ai-act.atlassian.net/browse/DC-3319) |
| 작성자 | skaxp-20073961 |
| 관련 PR | [#732](https://github.com/skccmygit/davis-code-ide-eclipse/pull/732) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

워크스페이스 밖 파일을 만들거나 고친 뒤, 턴 변경 요약에서 그 파일 행을 눌러도 Eclipse 에서 **아무 일도 일어나지 않던** 문제. 오류 창조차 뜨지 않아 "버튼이 먹통" 으로만 보였다.

되돌리기에서도 같은 뿌리의 문제가 있었다. 파일은 디스크에서 지워지지만 **열어둔 편집기가 옛 내용을 든 채 남아**, Eclipse 가 *"The file … has been deleted or is not accessible. Save your changes or close the editor without saving?"* 를 물어본다. 여기서 [Save] 를 고르면 **되돌린 파일이 되살아난다** — 되돌리기가 무효가 되므로 UX 문제가 아니라 정합성 문제다.

선행인 외부 파일 쓰기(DC-3192)는 머지 완료. 이 변경에 프로토콜 변경은 없다.

## 2. 사전 조건

- Eclipse 플러그인을 워크스페이스 소스 프로젝트로 임포트해 PDE 런타임 워크벤치(`Run As > Eclipse Application`)로 실행
- 관리자 설정에서 `external_file_create_enabled` = true, `agent_boundaries.outside_workspace_write` = `ask`
- 샌드박스 워크스페이스에 **프로젝트가 1개 이상** 존재할 것 — 워크스페이스 디렉터리 바로 아래 파일은 프로젝트 밖이라 리소스가 아니므로, 그것만으로는 "워크스페이스 안" 케이스를 만들 수 없다
- 워크스페이스 밖 대상 폴더가 **미리 있어야 한다**. 외부 쓰기는 폴더를 만들지 않는다
- `.metadata/.log` 에서 `[DC-603-IDE]`·`[DC-976-IDE]`·`[DiffCtrl]` 로그 확인 가능

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 워크스페이스 밖 파일의 변경 검토 열기 (버그 재현 케이스) | 워크스페이스 밖 경로에 파일 생성 → 승인 → 변경 요약의 그 행 클릭 | 편집기가 열리고 첫 변경 위치로 이동, inline diff 하이라이트 부착. 로그: `[DiffCtrl] openTurnReviewFile external` → `revealFirstChange` → `V2 inline diff attached` | 회귀 | High |
| TC-02 | 워크스페이스 밖 파일 되돌리기 (버그 재현 케이스) | TC-01 로 **편집기를 열어둔 채** 되돌리기 | 디스크 파일 삭제 + 편집기가 저장 없이 닫힘 + inline diff 해제. Save/Close 를 묻는 창이 **뜨지 않음**. 로그: `turn/reject ok` → `[DiffCtrl] external editor closed` → `inline detach` | 회귀 | High |
| TC-03 | 워크스페이스 안 파일의 변경 검토 열기 (대조군) | 프로젝트 안 파일을 수정하게 한 뒤 그 행 클릭 | 기존과 동일. 로그에 `openTurnReviewFile resolved … workspacePath=/<project>/<file>` 과 `refresh ok` 가 찍히고 **`external` 은 찍히지 않음** | 정상 | High |
| TC-04 | 워크스페이스 안 파일 되돌리기 (대조군) | TC-03 상태에서 되돌리기 | 기존과 동일하게 원복·행 제거. 워크스페이스 파일에 `external editor closed` 가 **찍히지 않음** | 정상 | High |
| TC-05 | 편집기에 사용자 수정이 있는 채로 외부 파일 되돌리기 | 외부 파일 편집기에서 손으로 한 글자 입력(dirty) 후 되돌리기 | 편집기를 닫지 않고 Eclipse 의 물음을 그대로 둔다. 로그: `[DiffCtrl] external editor kept (dirty)` | 경계 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- **원인**: `DiffController.resolveWorkspaceFile()` 의 마지막 폴백 `IWorkspaceRoot.getFile(IPath)` 는 워크스페이스 상대 경로를 전제로 하지만, **파일 시스템 절대 경로를 넘겨도 예외 없이 존재하지 않는 핸들을 만들어 돌려준다.** 실제 로그에서 `C:\tmp\ext-test\sample.txt` 가 `L/tmp/ext-test/sample.txt`(`exists=false`) 로 돌아왔다. 호출부는 `file == null || !file.exists()` 로 걸러 조용히 return 했다.
- **주의 — null 이 아니다**: "`resolveWorkspaceFile` 이 null 을 돌려준다" 고 보고 *"null 이면 EFS 폴백"* 으로 구현하면 **그 분기를 영영 타지 않는다.** 실재 여부(`exists()`)로 갈라야 한다.
- **절대경로라고 폴백을 통째로 막으면 안 된다**: Eclipse 워크스페이스 full path(`/project/src/A.java`)도 `IPath.isAbsolute()` 가 `true` 다. 이 폴백은 그 경로를 받으려고 있는 것이라(호출부 주석: "workspace 절대 경로일 수도, IDE 상대 경로일 수도") 조건을 경로 형태가 아니라 실재 여부로 걸었다.
- **inline diff 는 손댈 필요가 없었다**: `revealFirstChange`·`attachInlineDiffForOpenedFile` 은 `IFile` 이 아니라 `IEditorPart`·`getEditorInput()` 기반이라 `FileStoreEditorInput` 에서도 그대로 동작한다. 실측으로 `hunks=1 insertLines=1` 부착을 확인했다.
- **되돌리기 후 편집기**: 워크스페이스 파일은 리소스 삭제 이벤트로 편집기가 알아서 닫히지만, 외부 파일은 리소스가 아니라 `refreshLocal` 이 닿지 않는다. 같은 결과를 만들려고 `closeExternalEditorIfFileGone()` 을 `refreshLocalFile()` 과 `onChatRewound()` 의 **부모 컨테이너 refresh 가 실패한 뒤**(= 부모까지 워크스페이스 밖) 에만 호출한다.
- **dirty 편집기는 건드리지 않는다**: 저장 없이 닫으면 사용자가 손으로 고친 내용을 잃는다. 그 경우는 잃을 것이 있으므로 Eclipse 의 물음을 그대로 두는 편이 안전하다.
- **재발 방지 대상**: `resolveWorkspaceFile` 을 다시 만질 때 **워크스페이스 안/밖 두 경로를 모두** 확인한다. 외부 파일은 원래 동작하지 않던 기능이라 더 나빠질 게 없지만, 워크스페이스 파일은 납품본에서 돌아가는 기능이라 여기가 깨지면 회귀가 된다.
- **연관 이슈**: DC-3192(외부 파일 쓰기, 선행 · 머지 완료), DC-3320(폴더 승인 선택지, 후속), DC-603·DC-976(변경 검토·파일 단위 되돌리기 원 구현).

## 5. 자동화 테스트 매핑

해당 없음 — `DiffController` 는 SWT `Display`/`Browser` 와 OSGi 의존 static 로거(`Platform.getLog()`)에 강결합돼 헤드리스 JUnit 에서 클래스 로딩 자체가 실패한다(AGENTS.md 함정 #11). 변경 지점도 워크스페이스 리소스 해석·편집기 열기/닫기라 플랫폼 없이 돌릴 수 있는 순수 계산 로직으로 떼어낼 부분이 없다. 회귀 방지는 아래 실기 검증에 의존한다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 컴파일 | ✅ Pass | `javac` 로 플러그인 소스 327개를 Eclipse 번들 1032개와 함께 컴파일 — 오류 0. Eclipse Clean 빌드 결과물 559개 중 `Unresolved compilation problems` 스텁 0개 |
| TC-01 (실기) | ✅ Pass | `C:\tmp\ext-test\sample.txt`·`revert-test.txt` — `[DiffCtrl] openTurnReviewFile external` → `revealFirstChange line0=0` → `V2 inline diff attached hunks=1 insertLines=1` |
| TC-02 (실기) | ✅ Pass | `turn/reject ok … turnFinalized=true restoredFiles=[C:\tmp\ext-test\revert-test.txt]` → `[DiffCtrl] external editor closed` → `inline detach`. 디스크 파일 삭제 확인, 묻는 창 없음 |
| TC-03 (실기) | ✅ Pass | `sandbox-project/sample.md`·`revert-ws.md` — `openTurnReviewFile resolved … workspacePath=/sandbox-project/…` + `refresh ok` + inline diff 부착. `external` 미출력 |
| TC-04 (실기) | ✅ Pass | `turn/reject ok … turnFinalized=true` 후 원복·행 제거 정상. 워크스페이스 파일에 `external editor closed` 미출력 |
| TC-05 (실기) | ⬜ 미검증 | dirty 분기는 방어 코드로만 두었다. 되돌리기 직전 편집기를 손으로 고치는 상황이 드물어 실기 확인을 생략했다 |
| 전체 회귀(자동) | ✅ Pass | 개발 PC 에 Maven 이 없어 로컬에서는 돌리지 못했고, CI 의 **Build Eclipse Plugin**(Tycho + JUnit 5) 2m41s 통과로 확인했다. **Turn lifecycle (Windows)** 도 통과 |

### 화면 캡처

- 수정 전 되돌리기 증상 — 지워진 외부 파일의 편집기가 남아 *"The file 'C:\tmp\ext-test\sample.txt' has been deleted or is not accessible. Save your changes or close the editor without saving?"* 를 묻는 창. Jira DC-3319 에 첨부한다.
- 수정 후에는 이 창이 뜨지 않고 편집기가 조용히 닫히므로, "없음" 자체가 결과라 별도 캡처를 두지 않는다. 로그 `[DiffCtrl] external editor closed` 로 갈음한다.
