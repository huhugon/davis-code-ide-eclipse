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

## 함정 (Gotchas)

### 1. Tycho 느린 빌드
- **증상**: CI가 idle일 때도 mvn verify가 20분 이상.
- **대응**: 재실행 요청. 내부 network latency 또는 p2 repo 타임아웃 가능성.

### 2. WebView 자산 로딩 실패 (SWT Browser)
- **증상**: HTML/CSS/JS가 로드되지 않거나 스타일 무시됨.
- **원인**: 외부 `<link href="...">` / `<script src="...">` 는 bundleresource:// 미작동.
- **대응**: 모든 JS/CSS를 번들 내부에 인라인하거나 `bundleresource://` 프로토콜로 로드.
  - 예: `<img src="bundleresource:///path/to/image.png">`

### 3. 테스트 격리 문제 (headless macOS)
- **증상**: UI 테스트가 로컬(darwin)에서만 실패. SWT/AWT는 headless X11 불가.
- **대응**: UI 로직은 단위테스트 대상 아님. 모델/유틸/프로토콜 순수 로직만 테스트.

### 4. 프로토콜 필드명 오타
- **증상**: s2c 메시지 파싱 실패. JSON 필드명과 Java 필드명 불일치.
- **원인**: wire format은 camelCase (reqId, chatId) 이지만 Java 필드는 snake_case 주석처리 누락.
- **대응**: Jackson @JsonProperty 또는 @JsonAlias로 명시적 매핑.

### 5. Manifest 버전 불일치
- **증상**: p2 저장소 설치 시 "버전이 없습니다" 오류.
- **원인**: MANIFEST.MF와 feature.xml의 버전 qualifier가 다름.
- **대응**: CI의 "Update version in manifests" 단계가 자동 동기화. 수동 수정 필요 없음.

### 6. 프로토콜 fixture 수정의 유혹
- **증상**: 테스트 실패 시 fixture JSON을 고쳐서 통과시키려는 유혹.
- **대응**: **절대 금지**. 픽스처는 Runtime 정본. 대신:
  1. IDE 코드를 fixture에 맞춘다 (직렬화/파싱 로직 수정).
  2. 또는 Runtime 정본을 먼저 수정하고 sync PR을 기다린다.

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
