# DC-1526 채팅 웹뷰 런타임 상태 점 색상 VSCode 기준 통일

| 항목 | 내용 |
|---|---|
| Jira | [DC-1526](https://sk-ai-act.atlassian.net/browse/DC-1526) |
| 작성자 | yoomisun |
| 관련 PR | #346 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

채팅 웹뷰 헤더의 런타임 상태 점(dot) 색상·툴팁 이모지를 VSCode 디자인 시스템 기준 매핑(source of truth)과 통일한다. 핵심 보장 동작: (1) NOT_INSTALLED가 빨강이 아닌 회색 점으로 표시, (2) 라이트 테마 점 색상이 라이트 전용 값(초록 #1a7f37 / 회색 #6e7781 / 빨강 #cc0000)으로 렌더, (3) 툴팁 이모지가 상태 의미와 일치(중지 ⚪, 제한 🟠, 비호환 🟣). 오류 계열은 빨강 고정(blink 없음), 전이 계열은 노랑 blink를 유지한다.

## 2. 사전 조건

- Eclipse 플러그인 빌드·설치 후 대상 Eclipse 기동, 채팅 뷰 열기
- 테마 전환 확인: Eclipse 테마를 다크/라이트 각각으로 두고 채팅 뷰 재로드 (다크=`chatview.css`, 라이트=`chatview.light.css` 로드 — `ChatViewHtmlLoader`)
- 상태별 재현 방법:
  - RUNNING: Runtime 정상 기동 → 인증 → workspace 등록
  - STARTING/STOPPING/RESTARTING: 시작·중지·리로드 버튼 조작 직후 관찰
  - STOPPED: Runtime 중지 (또는 인증 실패 후 유휴 타임아웃 자체 종료 대기 — DC-1507 문서 TC-01 흐름)
  - AUTH_FAILED: 잘못된 라이선스 키로 인증 실패 유도 (DC-1507 문서 재현 흐름)
  - NOT_INSTALLED: Runtime 미설치 상태(설치 디렉토리 제거)로 기동
  - DEGRADED: Runtime 기동 + LLM 연결 설정 미비
  - ERROR: 포트 점유 등으로 health 실패 유도

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | RUNNING 점 색 | 정상 연결 후 상태 점 관찰 (다크/라이트 각각) | 초록 고정 — 다크 `#3fb950`, 라이트 `#1a7f37`. 툴팁 `🟢 연결됨` | 정상 | High |
| TC-02 | 전이 상태 노랑 blink | 시작/중지/리로드 직후 점 관찰 (STARTING·STOPPING·RESTARTING, 초기 UNKNOWN 포함) | 노랑 blink — 다크 `#e3b341`, 라이트 `#9a6700`. 툴팁 🟡 | 정상 | High |
| TC-03 | STOPPED 회색 점 + ⚪ 툴팁 | Runtime 중지 후 점·툴팁 관찰 | 회색 고정 — 다크 `#8b949e`, 라이트 `#6e7781`. 툴팁 `⚪ 중지됨` (🔴 아님) | 정상 | High |
| TC-04 | NOT_INSTALLED 회색 점 | Runtime 미설치 상태로 기동 | 점이 빨강이 아닌 **회색**(STOPPED와 동일). 툴팁 `⚪ 미설치` | 정상 | High |
| TC-05 | 오류 계열 빨강 고정 | ERROR / AUTH_FAILED / DEGRADED / INCOMPATIBLE 각각 유도 | 빨강 **고정**(blink 없음) — 다크 `#f85149`, 라이트 `#cc0000` | 정상 | High |
| TC-06 | 오류 계열 툴팁 이모지 구분 | TC-05 각 상태에서 툴팁 확인 | ERROR·AUTH_FAILED `🔴`, DEGRADED `🟠`, INCOMPATIBLE `🟣` | 정상 | Mid |
| TC-07 | RUNNING 전환 pulse 무회귀 | 비RUNNING → RUNNING 전환 순간 관찰 | 1회 pulse 애니메이션 후 초록 고정 (기존 동작 유지) | 회귀 | Mid |
| TC-08 | 다크 테마 무회귀 | 다크 테마에서 TC-01~05 반복 | 다크 값은 변경 전과 동일 (다크 CSS 무수정 — RUNNING·STOPPED·전이·오류 모두 기존 색 유지) | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **NOT_INSTALLED 분기**: 점 클래스 분기(`chatview.js` `updateRuntimeStatus`)에서 NOT_INSTALLED가 else(오류=빨강) 폴백에 걸리던 것을 STOPPED와 같은 회색 분기로 이동 — 상태 문자열 오타·신규 상태 추가 시 여전히 else 폴백(빨강)으로 떨어지는 것은 의도된 안전 기본값.
- **테마 파일 이원화 함정**(DC-1451과 동일 구조): 다크=`chatview.css`, 라이트=`chatview.light.css`로 로드 파일이 갈리므로 점 색을 한쪽에만 수정하면 반대 테마가 조용히 어긋난다. 이번 변경은 라이트 파일만 수정(다크는 이미 기준값과 일치).
- **blink 범위**: 오류 계열에 blink를 추가하지 않는다(빨강 고정이 기준). blink는 `status-connecting-blink` 클래스(전이 계열)에만 존재.
- 헤더 점과 별개인 버전 팝업 라벨(`getRuntimeStatusLabel`)은 모노크롬 기호(●○◐ 등) 기반이라 색 매핑 대상 아님 — 무수정.
- `#runtime-status.status-green/yellow/red` 텍스트 색 규칙은 현재 점 렌더(자식 span의 background)에 영향 없는 잔존 규칙 — 동작 무관이라 이번 범위에서 제외.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~08 | (수동 — SWT Browser 렌더 경로라 단위 테스트 대상 아님. Java 회귀는 플러그인 모듈 전체 테스트로 확인) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| Java 회귀 | ✅ Pass | `mvnw -pl davis-code-ide-plugin test` 통과 (본 변경은 web/js·css만 수정) |
| TC-01~08 (UI) | 미완료 | Eclipse 실기동 수동 검증 필요 (다크/라이트 각각) |
