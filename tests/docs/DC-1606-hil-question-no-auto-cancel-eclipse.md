# DC-1606 user_question 자동 취소 제거 + 취소 신호 null 정합 (Eclipse 측)

| 항목 | 내용 |
|---|---|
| Jira | DC-1606 |
| 작성자 | yoomisun |
| 관련 PR | #362 · Runtime 선행: davis-code-runtime#761·#762 |
| 대상 컴포넌트 | eclipse (plugin + webview) |

## 1. 개요

ask_user 질문 위젯이 표시 후 30초(웹뷰)/31초(Java 안전망)에 자동 취소되어 사용자 답변이 유실되던 문제의 Eclipse 측 수정. Jira 코멘트에서 합의된 Phase 1의 ①에 해당한다.

- **플러그인(31초 안전망)**: `InterruptManager.scheduleUserQuestionSafetyTimeout`을 no-op으로 변경 — 표시된 질문은 사용자가 답하거나 명시적으로 취소할 때까지 대기. 웹뷰 표시 훅(`davisUserQuestionDisplayed`)과의 브리지 호환을 위해 메서드는 유지. 승인류·플랜의 31초 안전망은 기존 유지
- **웹뷰(chatview.js)**: user_question 위젯의 30초 카운트다운·자동 취소 제거 (승인 모달·플랜 카드 카운트다운은 유지)
- **취소 신호 null 정합**: 기존 Eclipse는 취소 버튼이 빈 문자열 `""`을 전송해 Runtime이 취소와 빈 제출을 구분할 수 없었다. 취소 버튼 → `null` 전송으로 변경 (JS `submitUserAnswer(null)` → `UserAnswerFunction` null 보존 → `sendUserAnswer`가 `"answer": null` 직렬화) — Runtime(#761)이 취소 상황 설명 문장(STOP)으로 정규화해 모델이 취소를 인지한다
- **중단 = 대기 질문 취소** (VSCode 정본 포팅): 중단(stop/ESC)의 실제 진입점인 `CancelStreamFunction`이 HIL 대기(활성 스트림 없음) 시 취소 플래그·UI 정리·interrupted 라벨 대신 `davisCancelPendingUserQuestionsForStop()`을 호출 — 큐 대기분부터 취소·비운 뒤 열린 위젯 취소(다음 질문이 뜨지 않게 순서 보장). 취소 재개 스트림이 턴을 정상 종료로 그린다
- **재개 스트림 렌더 드리프트 복구**: `streamCancelled` 플래그가 STREAM_START 에서 리셋되지 않아(주석과 코드 불일치) 중단 후 재개 스트림이 통째로 드롭되던 결함 수정. 비터미널 STREAM_END 의 `activeStreamIds` 미정리(북키핑 누락)도 함께 수정
- **히스토리 재생 중 억제 취소** (신규 — 기존엔 조용히 버려 Runtime 턴 영구 정지): 재생 중 도착한 user_question/tool_approval/plan_approval 에 즉시 취소/거절 응답(`cancelSuppressedInterrupt`, VSCode DC-866 포팅). 라이선스 변경 후 대화 복귀 시 무반응 해소
- **빈 제출 무시**: 자유 입력 폼의 빈 제출은 no-op — 빈 답("")이 모델에 전달되지 않는다. 답 없이 넘기는 유일한 경로는 취소 버튼 (3사 공통 규약)

**선행 조건**: Runtime PR(davis-code-runtime#761)이 먼저 머지·배포되어야 한다 — 역순이면 서버 워치독이 5분에 빈 답으로 끊어 버그가 잔존한다.

## 2. 사전 조건

- 빌드 검증: `mvn clean verify -B` (Tycho + JUnit 5)
- 수동 E2E: 로컬 Runtime(#761 수정분) + RCP 실행, ask_user 유발 프롬프트

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 위젯 장시간 유지 | 카드 표시 후 10분 방치 | 자동 취소·위젯 닫힘 없음, 늦은 답변 정상 전달 | 정상 | High |
| TC-02 | 명시적 취소 | 취소 버튼 클릭 | `"answer": null` 전송 → Runtime이 취소 설명 문장으로 재개 | 정상 | High |
| TC-03 | 빈 제출 무시 | 자유 입력 빈 채로 제출 | 아무 일도 없음(위젯 유지) — 전송 없음 | 경계 | Mid |
| TC-04 | 승인류 안전망 유지 | tool_approval/plan_approval 31초 무응답 | 기존대로 자동 거부 | 회귀 | High |
| TC-05 | 큐 두 번째 질문 | 질문 2개 큐잉 후 장시간 경과 | 두 번째 질문도 자동 취소 없음, 순차 표시 유지 | 정상 | High |
| TC-06 | 중단 = 질문 취소 | 위젯 표시 중 스트림 중단(stop/ESC) | 위젯 닫힘 + 취소(null) 전송 → 모델이 취소 인지 후 턴 종료 (interrupted 라벨 없음) | 정상 | High |
| TC-07 | 중단 후 재개 렌더 | (병렬 스트림 등으로) 중단 후 HIL 답변 재개 | 재개 스트림이 드롭 없이 렌더 (STREAM_START 플래그 리셋) | 회귀 | High |
| TC-08 | 재생 중 억제 취소 | 위젯 pending 상태로 연결 리셋 → 히스토리 복귀 | 재생이 질문을 만나면 즉시 취소 → 취소 문장 재개 → 모델 인지 응답 | 정상 | High |

## 4. 엣지 케이스 · 회귀 포인트

- `activeQuestionIds`는 응답(`cancelUserQuestionTimeout`)·dispose에서만 제거된다 — 안전망 소멸로 무응답 방치 시에도 잔존하지만, 동일 id 중복 억제 목적이라 의도된 동작(재전송 dedup에 유리)
- `pendingQuestionTimeouts` 맵은 더 이상 채워지지 않지만 취소 경로의 null-safe 정리는 유지
- `sendUserAnswer`의 answer null 허용은 user_question 전용 시맨틱 — 다른 호출자(승인류)는 이 메서드를 쓰지 않는다. Jackson은 null을 `"answer": null`로 직렬화하며 Runtime pydantic Optional이 수용
- 구버전 Runtime과 조합 시(스큐): 위젯 타이머가 없어도 Runtime 워치독(300초)이 빈 답으로 끊는다 — Runtime 선행 배포로 회피. 구버전 Runtime에 null 취소는 기존에도 VSCode가 보내던 형식이라 호환

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~TC-08 | 전용 유닛 없음 — InterruptManager는 Eclipse Platform static logger 의존으로 Tycho-surefire 순수 유닛 불가(레포 AGENTS.md 함정 항목). 빌드(`mvn clean verify`) + 수동 E2E로 커버 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 빌드 | Pass | 2026-08-13 `mvn clean verify -B` 통과 (유닛 762건 — 1회차 실패 1건은 1ms 타임스탬프 플레이크로 재실행 통과) |
| TC-01~TC-08 (live) | Pass | 2026-08-13 로컬 Runtime(#761 수정분) + RCP 조합 E2E — 장시간 유지·취소 문장 재개·중단 시 위젯 닫힘·재생 중 억제 취소·빈 제출 무시 확인 |
