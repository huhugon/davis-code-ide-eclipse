# DC-1858 슬래시 자동완성 워크스페이스 범위 전달 (eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1858](https://sk-ai-act.atlassian.net/browse/DC-1858) |
| 작성자 | 김현수 |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

한 런타임에 여러 워크스페이스가 연결되면 `/skill` 목록에 **다른 워크스페이스의 로컬 스킬
(`.axgentic-code/skills`)이 섞여 나온다.** 그 스킬은 실행 경로(세션 기준)에서 찾지 못하므로
"목록에는 있는데 실행되지 않는" 상태가 된다. 자동완성 요청이 `project_id` 만 보내고, 프로젝트↔
워크스페이스는 다대다라 런타임이 요청한 워크스페이스를 구분하지 못하는 것이 원인이다.

`SkillsSearchProvider` 가 자동완성 요청에 `workspace_path` 를 포함해 런타임이 범위를 좁힐 수
있게 한다.

## 2. 사전 조건

- Java 17 이상, Eclipse 플러그인 설치, Runtime 연결.
- 런타임은 `workspace_path` 를 받는 버전이어야 적용된다(`davis-code-runtime` 레포
  `tests/docs/DC-1858-workspace-local-skills.md`). 구버전 런타임은 파라미터를 무시하므로 기존
  동작이 유지된다.
- TC-01 재현에는 서로 다른 Eclipse 워크스페이스 2개를 같은 런타임에 연결하고, 각 워크스페이스
  루트의 `.axgentic-code/skills/` 에 서로 다른 스킬을 둔다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 워크스페이스별 목록 | 1. 워크스페이스 A·B 를 같은 런타임에 연결<br>2. 각각 채팅에서 `/skill` 입력 | 각자 자기 워크스페이스의 로컬 스킬만 표시 | 정상 | High |
| TC-02 | 경로 출처 일치 | `workspace_path` 값 확인 | `workspace_sync` 와 같은 `WorkspaceMessageBuilder.getWorkspacePath()` 값 | 정상 | High |
| TC-03 | `project_id` 만 있음 | 경로 없이 쿼리 조립 | `?project_id=N` (기존 동작) | 회귀 | High |
| TC-04 | 둘 다 없음 | `project_id`·경로 없이 쿼리 조립 | 빈 문자열 — 엔드포인트만 호출 | 경계 | Mid |
| TC-05 | `project_id = 0` | `project_id` 0 으로 쿼리 조립 | 유효한 값이므로 포함 | 경계 | Mid |
| TC-06 | 경로만 있음 | `project_id` 없이 경로만으로 쿼리 조립 | `workspace_path` 만 포함 | 정상 | Mid |
| TC-07 | 둘 다 있음 | `project_id`·경로 모두 지정 | 두 파라미터 모두 포함 | 정상 | High |
| TC-08 | 공백·한글·구분자 경로 | `D:\workspace\스킬 레퍼런스 파일`, `D:\a&b\c=d\e?f` 등 | `URLEncoder` 로 인코딩, 디코딩하면 원문과 동일 | 경계 | High |
| TC-09 | 원문 문자 노출 | 역슬래시·공백이 있는 경로 | 쿼리에 raw 역슬래시·공백이 남지 않는다 | 경계 | Mid |
| TC-10 | 구버전 런타임 | 구버전 런타임에서 `/skill` 입력 | 기존과 같은 목록 — 파라미터 무시 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- **경로 출처** — `WorkspaceMessageBuilder.getWorkspacePath()` 를 `public` 으로 바꿔 그대로 쓴다.
  `workspace_sync` 와 다른 방식으로 경로를 구하면 런타임이 가진 문자열과 달라져 매칭에
  실패하고 **로컬 스킬이 통째로 빠진다.**
- **클래스 분리** — 쿼리 조립을 `SkillsSearchProvider` 가 아닌 `SlashAutocompleteQuery` 에 둔다.
  `SkillsSearchProvider` 는 Eclipse 플랫폼에 의존하는 static 초기화(Logger)가 있어 일반 JVM
  단위 테스트에서 클래스 로딩이 실패한다.
- **인코딩** — 문자열 연결로 경로를 붙이면 `&`·`=`·공백에서 파라미터가 깨진다.
- **빈 문자열 경로** — 파라미터를 만들지 않는다(`getWorkspacePath()` 실패 시 대비).

## 5. 자동화 테스트 매핑

`davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/autocomplete/SlashAutocompleteQueryTest.java`

| TC ID | 테스트 메서드 |
|---|---|
| TC-03 | `projectIdOnly` |
| TC-04 | `noParams` |
| TC-05 | `projectIdZero` |
| TC-06 | `workspacePathOnly` |
| TC-07 | `bothParams` |
| TC-08 | `pathRoundTrip` (파라미터화) |
| TC-09 | `encodesUnsafeCharacters` |

TC-01·TC-02·TC-10 은 IDE 실행이 필요해 수동으로 검증한다. 런타임 쪽 E2E
(`test_ide_query_encodings_agree`)가 `URLEncoder` 방식 URL 로 범위 한정을 확인한다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-03 ~ TC-09 | ✅ Pass | 11건 통과 |
| TC-01, TC-02, TC-10 | ⏳ | 플러그인 실행 후 수동 확인 필요 |
