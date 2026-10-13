# DC-1058 Eclipse 이미지 미지원 모델 첨부 비활성화

| 항목 | 내용 |
|---|---|
| Jira | DC-1058 |
| 작성자 | 김현수 |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

이미지 전송이 `stream_end.errorCode = OPENAI_BADREQUEST_IMAGE_UNSUPPORTED` 로 실패하면 그 모델을 "이미지 미지원"으로 IDE 로컬에 기억하고, 그 모델이 선택된 동안 이미지 첨부를 막고 사유를 툴팁으로 보인다.

- 선행: `MessageFactory` 가 `chat/stream_end` 의 `data.errorCode` 를 `ChatResponse.errorCode` 로 읽는다 (이전에는 읽지 않았다)
- 모델 키: `(provider, model, base_url)` — 같은 모델명이라도 엔드포인트가 다르면 다른 모델
- 저장: 플러그인 preference `chat.image_unsupported_models` (JSON), 인증된 프로젝트(project_id)별로 나눔
- 판정: 모델 선택이 웹뷰 상태라, Java 는 "지금 LLM(provider, base_url)의 미지원 모델 → 만료 시각"을 push 하고 웹뷰(`chatview.js`)가 선택 모델로 판정한다
- 무효화: 라이선스 키 변경 시 전부 삭제, 다른 프로젝트로 인증되면 그 프로젝트의 학습만 사용, TTL 24시간

## 2. 사전 조건

- Runtime 이 연결되어 `llm_config_status`(provider_type·model·base_url) 를 받는다
- 이미지를 지원하지 않는 모델 1개 + 지원하는 모델 1개가 모델 스위처(DC-1322)에 노출된다

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | stream_end errorCode 읽기 | 이미지 미지원으로 실패한 stream_end 수신. | `ChatResponse.getErrorCode()` 가 코드를 돌려준다. 정상 종료는 null. | 정상 | High |
| TC-02 | 첫 실패 후 첨부 비활성 | 미지원 모델로 이미지를 첨부해 전송한다. | 오류 안내 후 이미지 버튼이 비활성(흐림), 툴팁에 사유가 보인다. | 정상 | High |
| TC-03 | 붙여넣기 차단 | 이미지 붙여넣기. | 첨부되지 않는다. 텍스트 붙여넣기는 그대로. | 정상 | High |
| TC-04 | 모델 전환 즉시 갱신 | 스위처로 지원 모델 → 미지원 모델로 왕복. | 즉시 허용 / 비활성으로 바뀐다. | 정상 | High |
| TC-05 | 라이선스 변경 초기화 | 라이선스 키를 바꾼다. | 첨부가 다시 가능하다. | 정상 | High |
| TC-06 | 엔드포인트·프로젝트 구분 | 같은 모델명 다른 base_url / 다른 프로젝트. | 막히지 않는다. | 경계 | Mid |
| TC-07 | TTL / 재시작 | 24시간 뒤 / Eclipse 재시작. | TTL 뒤 허용, 재시작 후 유지. | 경계 | Mid |
| TC-08 | 라이트 테마 | 라이트 테마에서 TC-02. | 비활성 표시(흐림·not-allowed 커서)가 같다 — 구조 규칙은 `chatview.base.css`. | 회귀 | Low |

## 4. 엣지 케이스 · 회귀 포인트

- `chatview.css` 는 다크 전용이라 `opacity`·`cursor` 는 `chatview.base.css` 에 두고 색만 테마 파일에 둔다.
- 실패한 턴의 모델은 사용자 턴 `stream_start` 시점(전송 직전 웹뷰가 넘긴 선택 모델 기준) 키로 기억한다.
- 히스토리 재생·외부 lane(루프) 스트림 종료는 학습하지 않는다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/MessageFactoryStreamEndErrorCodeTest.java` |
| TC-06, TC-07(TTL) | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/service/ImageSupportRegistryTest.java` |
| TC-02~05, TC-07(TTL) | `tests/image-attach-state.test.cjs` |
| TC-08 | 수동 확인 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 자동화 | Pass | 2026-10-01 `mvnw -o -pl davis-code-ide-plugin -am verify` 의 신규 테스트 8건, `node --test tests/image-attach-state.test.cjs` 5건 |
| 수동 | Not run | IDE 실행 확인 필요 |

## 7. 추가 — 콘텐츠 필터 OCR strip 경로 (2026-10-02)

이미지 OCR 콘텐츠 필터가 켜진 프로젝트에서는 텍스트 전용 모델이 이미지를 거부해도 턴이 실패하지 않는다 — OCR 이 이미지를
빼고(strip) 답변이 정상 종료된다. Runtime 이 이 경우 `stream_end.imageStripReason = "image_unsupported"` 를 싣도록
바뀌었고(Runtime `tests/docs/DC-1058-image-strip-reason.md`), IDE 는 `errorCode` 와 같이 이 값도 학습 신호로 본다.

| ID | 시나리오 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|
| TC-S1 | `imageStripReason=image_unsupported`, `failed=false` 인 정상 종료 턴 | 그 턴의 모델 학습 → 첨부 비활성 | 정상 | High |
| TC-S2 | 승인 대기로 끊긴 세그먼트(`terminal=false`)에 실린 경우 | terminal 과 무관하게 학습 | 경계 | Mid |
| TC-S3 | `imageStripReason=ocr_call`(네트워크·일시 오류) | 학습하지 않음 | 예외 | Mid |

- 자동화: `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/service/ImageSupportRegistryTest.java (imageUnsupportedStreamEnd)`
- E2E: 2026-10-02 온라인 런타임(AWS 개발서버, 필터·OCR 켜짐) + 텍스트 전용 모의 LLM 으로 캡처한 실제 프레임을 리플레이해 학습 확인 — Pass

