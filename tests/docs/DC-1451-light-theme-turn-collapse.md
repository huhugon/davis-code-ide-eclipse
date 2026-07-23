# DC-1451 라이트 테마 턴 컨테이너 접힘/펼침 미동작 수정 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1451](https://sk-ai-act.atlassian.net/browse/DC-1451) |
| 작성자 | skcc-20073960 |
| 관련 PR | #321 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

라이트 테마에서 채팅 뷰 턴 컨테이너(cc-turn) 헤더를 클릭해도 접힘/펼침이 동작하지 않는 버그 수정. JS(`toggleTurn()`)는 `.cc-turn-collapsed` 클래스만 토글하고 실제 숨김·화살표 표시는 CSS 담당인데, 해당 구조 규칙 4개가 다크 전용 `chatview.css` 에만 있었다. 색상 무관 구조 규칙이므로 테마 공유 `chatview.base.css` 로 이관해 양 테마 동일 동작을 보장한다 (thinking 블록 base 이관 선례와 동일 방식). 다크 파일의 중복 규칙은 제거.

## 2. 사전 조건

- Eclipse 플러그인 빌드·설치 후 대상 Eclipse 기동, Runtime 연결 → 인증 → workspace 등록 완료
- 턴 컨테이너가 toggleable 상태가 되려면 **멀티스텝 턴 완료** 필요 (step ≥1 + 턴 종료 — 도구 호출 유발 질문 사용)
- 테마 전환 확인은 Eclipse 테마를 라이트/다크 각각으로 두고 채팅 뷰 재로드

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 라이트 테마 접힘/펼침 | 라이트 테마에서 멀티스텝 턴 완료 → 턴 헤더 클릭 | step 노드가 접히고(display:none), 재클릭 시 펼쳐짐. 헤더·reply·interrupted 라벨은 항상 표시 | 정상 | High |
| TC-02 | 라이트 테마 토글 화살표 | TC-01 진행 중 헤더의 `>` 화살표 관찰 | toggleable 턴에서만 표시. 펼침 시 아래(90°) 회전, 접힘 시 오른쪽(0°) | 정상 | Mid |
| TC-03 | 다크 테마 무회귀 | 다크 테마에서 TC-01·TC-02 반복 | 기존과 동일 동작 (규칙이 base 로 이동했을 뿐 결과 동일) | 회귀 | High |
| TC-04 | 접힌 턴 rail 정렬 | 라이트 테마에서 접힌 턴의 reply 노드 관찰 | 숨겨진 step 노드 뒤 reply 가 첫 visible rail 노드로 정렬 (base 의 기존 collapsed rail 규칙과 결합) | 정상 | Mid |
| TC-05 | 비토글 턴 | 단일 답변 턴(step 없음) 헤더 클릭 | 화살표 미표시, 접힘 없음 — 기존 동작 유지 | 회귀 | Mid |
| TC-06 | 구조 규칙 위치 가드 | `TurnCollapseCssParityTest` 실행 | 접힘 구조 규칙이 base 에 존재하고 테마 파일에 재정의되지 않음 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **테마 파일에 구조 규칙을 다시 추가하면 안 된다** — 다크=`chatview.css`, 라이트=`chatview.light.css` 로 로드 파일이 갈리므로 (`ChatViewHtmlLoader.java`) 한쪽에만 추가하면 반대 테마가 조용히 깨진다. 이번 버그의 원인이며 `TurnCollapseCssParityTest` 가 정적으로 차단한다.
- **수정 전 재현 확인**: CSS 변경을 stash 한 base 상태에서 위 가드 테스트 2건 모두 FAILURE (RED) → 수정 후 PASS 확인함.
- 라이트 테마에는 턴 헤더 레이아웃(`.cc-turn-header` flex/gap)·`.cc-turn-agent`·`.cc-turn-step-count`·`.cc-turn-time` 스타일도 없다 — 접힘 동작과 무관해 이번 수정 범위에서 제외 (별도 패리티 과제).
- `chatview.css` 에 남아 있는 `body.theme-light` 오버라이드 다수는 현재 파일 분리 구조에서 죽은 코드 — 규모가 커(수백 건) 이번 PR 범위에서 제외.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-06 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/view/TurnCollapseCssParityTest.java` |
| TC-01~05 | (수동 — SWT Browser 렌더 경로라 단위 테스트 대상 아님) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-06 | ✅ Pass | 수정 전 RED(2건 FAILURE) → 수정 후 PASS, 모듈 전체 675건 통과 |
| TC-01~05 | ✅ Pass | 실기동 E2E 검증 완료 — 라이트/다크 각각 (2026-07-23) |
