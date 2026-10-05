# DC-2382 컨텍스트 사용량 위험 경고의 소멸 결함 수정과 표시 위치 통일

| 항목 | 내용 |
|---|---|
| Jira | [DC-2382](https://sk-ai-act.atlassian.net/browse/DC-2382) |
| 작성자 | skcc-20073960 |
| 관련 PR | [#504](https://github.com/skccmygit/davis-code-ide-eclipse/pull/504) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

컨텍스트 사용량이 위험 수준(`usageWarningLevel=danger`)이면 헤더 아래 `#context-danger-banner-area` 에 경고 배너를
띄운다. 1회 표시 플래그 `_contextDangerBannerShown` 을 새 채팅에서 되돌리지 않아 웹뷰가 살아 있는 동안 한 번만 떴다.

- 플래그를 채팅 단위로 바꿨다. `clearChat()` 이 `resetContextDangerBanner()` 를 불러 되돌린다.
  새 채팅·이력 열기·라이선스 변경 리셋이 모두 `clearChat()` 을 거친다.
- 배너를 닫을 때 영역에 남기던 전환 스타일(`opacity: 0`)을 다음 표시 전에 걷어낸다. 남아 있으면 플래그를
  되돌려도 새 배너가 보이지 않는다.
- 문구·아이콘을 세 IDE 공통으로 맞췄다: "⚠️ 컨텍스트 사용량이 위험 수준입니다. 대화를 정리하거나 새 채팅을 시작해주세요."
- 배너의 구조 규칙(`display: flex`·여백 등)을 `chatview.base.css` 로 옮겼다. 다크 전용인 `chatview.css` 에만
  있어 라이트 테마에서는 배너가 여백·정렬 없이 그려졌다. 턴 한도 안내도 같은 클래스를 쓴다.
- 표시 위치(턴 한도 안내 위의 형제 영역), 5초 자동 소멸, 닫기(×) 버튼은 그대로다.

## 2. 사전 조건

- 자동화: `node --test tests/context-danger-banner.test.cjs`
- 수동: 프로젝트 설정 `model_effective_working_window`(유효 작업 윈도우)를 16000 으로 낮추고 런타임을 다시 시작한다.
  기본 프롬프트만으로 90% 를 넘어 첫 턴에 `usageWarningLevel=danger` 가 온다. 확인 뒤 원래 값으로 되돌린다.
  턴 한도 안내와 같이 띄우려면 `conversation_max_turns` 를 1 로 둔다.
  라이트·다크 테마 각각 확인한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 문구·닫기 버튼 | `showContextDangerBanner()` | 공통 문구, × 버튼 있음 | 정상 | Mid |
| TC-02 | 자동 소멸 | 배너 표시 → 5초 경과 | 4.999초까지 유지, 5초에 닫힘 | 정상 | High |
| TC-03 | 채팅당 한 번 | 배너를 닫은 뒤 같은 채팅에서 다시 호출 | 다시 뜨지 않음 | 정상 | High |
| TC-04 | 새 채팅에서 재표시(결함 재현 경로) | 배너 닫기 → `resetContextDangerBanner()` → 다시 호출 | 다시 뜨고, 영역의 `opacity`·`transform` 이 비어 있음. 앞선 닫기의 정리 타이머가 새 배너를 지우지 않음 | 정상 | High |
| TC-05 | 초기화 경로 | `clearChat()` 본문 | `resetContextDangerBanner()` 호출 | 회귀 | High |
| TC-06 | 라이트 테마 구조 | `chatview.base.css` | `.context-danger-banner-content` 에 `display: flex` | 회귀 | Mid |
| TC-07 | 수동 E2E | 새 채팅에서 질문 1개 → 같은 채팅에서 1개 더 → 새 채팅에서 질문 후 × → 이력에서 첫 채팅 열기 | 배너가 뜨고 5초 뒤 사라짐. 같은 채팅에서는 다시 뜨지 않고 새 채팅·이력 열기에서는 다시 뜸. `conversation_max_turns=1` 로 턴 한도 안내와 같이 띄우면 컨텍스트 경고가 위 | 정상 | High |
| TC-08 | 수동 E2E — 라이트 테마 | 라이트 테마에서 TC-07 | 배너에 여백·정렬이 적용되고 × 버튼이 기본 버튼 모양이 아님 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- 배너가 떠 있는 채로 새 채팅으로 바꾸면 바로 내려간다. 남아 있던 5초 타이머와 닫힘 정리 타이머는 취소한다.
- 턴 한도 안내(`#turn-limit-notice-area`)는 별도 영역·별도 함수라 서로 지우지 않는다. 판정·초기화는 바꾸지 않았다.
- 이력을 열면 재생된 `stream_end` 의 `usageWarningLevel` 로 다시 판정한다. 위험 수준인 대화는 여는 즉시 배너가 한 번 뜬다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~06 | `tests/context-danger-banner.test.cjs` |
| TC-07~08 | 수동 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-04(수정 전) | ❌ 재현 | 웹뷰를 jsdom 에 올려 실행 — `clearChat()` 뒤 `danger` 에서 배너가 뜨지 않음 |
| TC-01~06 | ✅ Pass | `node --test` |
| TC-07~08 | ✅ Pass | Eclipse 실행, 로컬 런타임. 위험 수준인 대화는 이력을 여는 즉시 배너가 뜸 |
