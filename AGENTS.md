# AI 코딩 에이전트 지침 (AGENTS.md)

이 문서는 Claude Code, Codex, Cursor 등 AI 코딩 도구가 이 프로젝트의 CI 게이트·컨벤션·함정을 사전 인지하도록 하는 **완전자기완결** 지침입니다. 다른 레포 또는 메타 레포 참조에 의존하지 않습니다.

## 프로젝트 개요

**DAVIS Code Eclipse RCP 플러그인** — Java 11 컴파일, Java 17 실행의 멀티모듈 Tycho/Eclipse 프로젝트. IDE↔Runtime 간 WebSocket 프로토콜로 AI 채팅 기능을 지원합니다.

## 빌드·테스트 커맨드

| 작업 | 커맨드 | 소재 |
|------|--------|------|
| 전체 빌드 | `mvn clean verify -B` | 루트 pom.xml (Tycho 4.0.4) |
| 플러그인만 테스트 | `mvn -pl davis-code-ide-plugin test` | davis-code-ide-plugin/pom.xml |
| 빌드 속도 저하 시 | `mvn clean verify -B -T 1C` | 병렬 빌드 비활성 (OSGi 레이아웃 충돌 회피) |

## CI 머지 게이트

PR이 dev로 머지되려면 다음이 모두 통과해야 합니다.

| 게이트 | 조건 | 로컬 재현 |
|--------|------|----------|
| **Build Eclipse Plugin** | mvn verify (Tycho 빌드 + JUnit 5 테스트 + JaCoCo 커버리지) | `mvn clean verify -B` — 러너 idle 상황에서도 20분 이상 가능하면 재실행 요청 |
| 변경 감지 (changes job) | 코드 파일 변경 감지 (docs-only PR은 skip→success) | 문서만 수정한 PR도 merge 가능 |

## Git 규칙

- **공유 브랜치** (main/dev/staging) **직접 push 금지**. 기능 브랜치 → PR → dev는 squash merge.
- **커밋 메시지** (스쿼시 시 최종 메시지): `DC-{번호} {type}({scope}): {한글 제목}`
  - type: `feat` | `fix` | `docs` | `style` | `refactor` | `test` | `chore` | `ci`
  - scope: `eclipse` (주로 사용) 또는 기타
  - 예: `DC-1171 docs(eclipse): AI 에이전트 지침(AGENTS.md) 신설`
- **AI 도구 표식 금지**: 커밋/PR에 `Co-Authored-By: Claude ...` 또는 `Generated with ...` 절대 금지.
- **staging 버그 수정**: dev가 아니라 staging 기반 `fix/*` 브랜치로 진행 — dev 미검증 기능 오염 방지.

## 작업 완료 댓글 (필수)

기능 개선·버그 수정 티켓은 변경이 dev 에 머지되면 그 Jira 티켓에 완료 댓글을 남긴다. 여러 레포에 걸치면 마지막 PR 이 머지된 뒤 한 번 남긴다. AI 에이전트가 작업했어도 같다.

- 넣는 것: 변경 요약, 확인 방법(신규 기능은 사용법), 증적(실행한 테스트와 결과, 화면이 바뀌면 캡처 이미지), 영향·주의, 관련 PR.
- 화면을 캡처할 수 없으면 사유를 적는다. 캡처가 없다고 댓글을 생략하지 않는다.
- 형식·이미지 첨부 방법: [메타 레포 jira-authoring.md "작업 완료 댓글"](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/jira-authoring.md#작업-완료-댓글-필수)

## 프로토콜 계약 게이트

이 레포는 **IDE↔Runtime WebSocket 프로토콜의 골든 픽스처 계약 테스트**로 보호됩니다.

### 픽스처 정본과 사본

- **정본**: davis-code-runtime 레포의 `tests/protocol_fixtures/`
  - Runtime Pydantic 모델에서 자동 생성
  - wire format (camelCase 필드명, kind/action/reqId 등) 정의
- **사본**: 이 레포의 `davis-code-ide-plugin/src/test/resources/protocol_fixtures/`
  - **읽기 전용**. 절대 손으로 수정하지 말 것.
  - 계약 테스트 실패 시 fixture 수정은 금지된 우회.

### 계약 테스트 위치

```
davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/protocol/ProtocolFixtureContractTest.java
davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolFixtureContractTest.java
```

실패 시 처방:

1. **IDE 코드가 wire format과 어긋난 경우** → IDE의 직렬화/파싱 코드를 fixture에 맞춘다.
2. **프로토콜 자체를 바꾸려면** → Runtime 정본(모델 + 생성기)을 먼저 수정해 dev에 머지한다.
   - 그러면 `sync-protocol-fixtures` 워크플로가 이 레포에 동기화 PR(`chore/sync-protocol-fixtures-*`)을 자동 생성.
   - 그 브랜치 위에 IDE 적응 커밋을 얹어 머지.

### 신규 필드 추가 절차

1. Runtime 모델 수정 (davis-code-runtime).
2. 픽스처 재생성 (Runtime의 pytest 자가검증이 누락 검사).
3. dev에 머지 → 자동 동기화 PR → IDE 코드 적응.
4. **IDE에서 먼저 필드 추가하지 말 것** — 프로토콜 버전 불일치 야기.

### 픽스처 구조

- **파일명**: `{kind}.{action}.{direction}.json`
  - direction: `c2s` (IDE→Runtime) 또는 `s2c` (Runtime→IDE)
  - prefix (checkpoint./hil./config.) 는 분류 라벨일 뿐, wire kind가 아님
- **wire format**: camelCase 최상위 필드 — kind, action, reqId, chatId, streamId, replyTo, timestamp, data
- **필드 규칙**:
  - optional 필드 (chatId, streamId, replyTo) → serialized as null when not set
  - data map → 항상 present (empty {} 가능)

## 함정 (Gotchas) — 작업별 참고 문서

함정 본문은 `docs/guides/agent-gotchas/` 에 주제별로 둔다. 아래 작업을 하거나 리뷰하기 전에 해당 문서를 읽는다. 새 함정은 맞는 주제 문서에 추가하고, 맞는 문서가 없으면 새 문서를 만들어 이 표에 한 줄 더한다.

| 이런 작업을 할 때 | 읽을 문서 |
|---|---|
| Tycho 빌드가 느리거나, MANIFEST·feature 버전, 로컬 p2 업데이트(half-install)를 검증할 때 | [`docs/guides/agent-gotchas/build-and-install.md`](docs/guides/agent-gotchas/build-and-install.md) |
| WebView HTML/CSS/JS 자산을 추가하거나 테마 CSS·BOM·build.properties 등록을 고칠 때 — 함정 2·7·8·14 | [`docs/guides/agent-gotchas/webview-assets.md`](docs/guides/agent-gotchas/webview-assets.md) |
| Java 에서 JS 로 문자열을 넣거나 SWT.EDGE BrowserFunction 초기화를 고칠 때 — U+2028, warm-up 레이스 | [`docs/guides/agent-gotchas/webview-bridge.md`](docs/guides/agent-gotchas/webview-bridge.md) |
| 프로토콜 필드·픽스처·data 모델을 고치거나 static 로거가 있는 클래스를 테스트할 때 — ignoreUnknown, 픽스처 정본 | [`docs/guides/agent-gotchas/protocol-models.md`](docs/guides/agent-gotchas/protocol-models.md) |
| UI·웹뷰 JS 테스트를 추가하거나 CI 에서만 깨질 때 — headless macOS, tool-kind.test.cjs 함수 목록 | [`docs/guides/agent-gotchas/testing.md`](docs/guides/agent-gotchas/testing.md) |
| Runtime 세션 요청(MCP OAuth 복구), 채팅 응답 대기·턴 종료 판단, Runtime 정지·업데이트 교체를 고칠 때 — 인증 후 전송, 상시 리스너, 고아 Runtime 종료와 포트 해제 대기, 정지 대상 판정, 연결마다 기능 확인, 버전 변경 실패 시 선택 되돌리기, 정지 요청 전 자기 연결 닫기, 시작 실패 대화상자 하나만, 매니저당 소켓 하나 | [`docs/guides/agent-gotchas/runtime-session.md`](docs/guides/agent-gotchas/runtime-session.md) |

## 테스트 실행

```bash
# 플러그인만 테스트 (빠름)
mvn -pl davis-code-ide-plugin test

# 전체 (p2 저장소 생성 포함)
mvn clean verify

# 특정 테스트만
mvn -pl davis-code-ide-plugin test -Dtest=ProtocolFixtureContractTest
```

## 커버리지

- JaCoCo 자동 수집 (pom.xml 설정).
- CI 성공 후 `davis-code-ide-plugin/target/site/jacoco/` 에서 HTML 리포트 확인.
- 현재 목표: 80%+ (UI 제외, 모델/프로토콜/유틸 중심).

## 주요 파일·패키지

| 경로 | 용도 |
|------|------|
| `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/protocol/` | 프로토콜 직렬화/파싱 (MessageFactory) |
| `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/chat/` | WebView 채팅 UI 로직 |
| `davis-code-ide-plugin/web/` | HTML/JS 자산 (bundleresource:// 로드) |
| `davis-code-ide-plugin/src/test/resources/protocol_fixtures/` | 프로토콜 픽스처 (읽기전용) |
| `.github/workflows/plugin-ci.yml` | CI/CD 게이트 정의 |
