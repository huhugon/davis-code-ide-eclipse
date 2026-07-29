# DC-1402 설치 경로에 따옴표가 있으면 런타임 실행이 깨지는 문제

| 항목 | 내용 |
|---|---|
| Jira | [DC-1402](https://sk-ai-act.atlassian.net/browse/DC-1402) |
| 작성자 | skaxp-2500144 |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Eclipse 플러그인이 macOS에서 런타임을 실행할 때, 실행 파일 경로를 셸 명령 문자열에 작은따옴표로 감싸 넣고 `/bin/sh -c`로 실행했다. 경로에 작은따옴표(또는 셸 메타문자)가 포함되면 따옴표 구조가 깨져 명령이 오해석되어 실행이 실패하고, 임의 명령이 주입될 여지도 생긴다. 이 변경은 전 플랫폼 공통으로 명령을 **인자 배열**로 구성해 셸을 거치지 않고 직접 실행하도록 바꾼다. 셸 경유 사유였던 Gatekeeper 처리는 설치 시점의 `applyMacOSCodeSignature`(xattr quarantine 제거 + ad-hoc codesign)가 이미 담당하므로 실행 시 셸 우회가 필요하지 않다. 공백·작은따옴표·한글이 포함된 경로에서도 정상 실행되고 인자가 리터럴로 전달되는지 검증한다.

## 2. 사전 조건

- 명령 조립 로직은 `com.skax.davis.runtime.RuntimeLaunchCommand`(OSGi/Platform 의존 없는 순수 클래스)로 추출되어 단위·통합 테스트가 가능하다.
- 자동화 검증: `mvn -pl davis-code-ide-plugin test`. 특정 실행: `-Dtest=RuntimeLaunchCommandTest,RuntimeLaunchCommandIntegrationTest`.
- 통합 테스트는 더미 실행 파일을 특수문자 경로에 두고 `ProcessBuilder`로 실제 spawn한다 (OS별 스크립트: POSIX `#!/bin/sh`, Windows `.bat`).

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 인자 배열 구성 | 평범한 경로로 `RuntimeLaunchCommand.build(exe, port, dir)` 호출 | `[exe, "--port", "<port>", "--instance-dir", dir]` 정확히 일치 | 정상 | High |
| TC-02 | 공백 경로 리터럴 | 공백 포함 경로로 build | 인자가 쪼개짐/이스케이프 없이 리터럴로 유지 | 경계 | High |
| TC-03 | 작은따옴표 경로 리터럴 | `o'brien` 등 작은따옴표 포함 경로로 build | 따옴표 보존, 추가 인자로 분해되지 않음 (핵심 회귀) | 회귀 | High |
| TC-04 | 한글 경로 리터럴 | 한글 포함 경로로 build | 리터럴 유지 | 경계 | Mid |
| TC-05 | 실제 spawn 실행 | 공백+작은따옴표+한글 경로의 더미 실행 파일을 `ProcessBuilder(build(...))`로 실제 실행 | 셸 없이 정상 기동(exit 0) + 프로세스가 받은 인자가 `[--port, <port>, --instance-dir, <dir>]`로 리터럴 일치 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **핵심 회귀(TC-03/05)**: 기존 macOS 경로가 `String.format("'%s' ...")`로 작은따옴표를 수동 조합 후 `/bin/sh -c`로 실행 → 경로 내 작은따옴표가 셸 따옴표 구조를 깨뜨렸다. 인자 배열 직접 전달로 셸 해석 자체를 제거해 재발을 차단한다.
- Gatekeeper: `/bin/sh` 우회를 없애도 안전한 근거는 설치/업데이트 시점(`removeSecurityRestrictions` → `applyMacOSCodeSignature`)에 quarantine 제거 + ad-hoc codesign이 파일에 영구 적용되기 때문. 본 티켓은 실행 경로만 수정하고 이 보안 처리 로직은 건드리지 않는다(관련 DC-1400 소관).
- 플랫폼 불변: 비-macOS(Windows/Linux)는 이미 인자 배열 방식이었고 동작이 바뀌지 않는다 — 이제 macOS도 동일 경로로 수렴.
- 통합 테스트 이식성: POSIX는 `--instance-dir` 값에도 한글을 포함해 검증하고, Windows는 `echo` 코드페이지 라운드트립 안정화를 위해 해당 값을 ASCII로 두되 실행 파일 경로에는 공백+작은따옴표+한글을 포함해 실제 launch를 검증한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~04 | `src/test/java/com/skax/davis/runtime/RuntimeLaunchCommandTest.java` |
| TC-05 | `src/test/java/com/skax/davis/runtime/RuntimeLaunchCommandIntegrationTest.java` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~TC-05 | ✅ Pass | 2026-07-28 `mvn -pl davis-code-ide-plugin test -Dtest=RuntimeLaunchCommandTest,RuntimeLaunchCommandIntegrationTest` — 6 tests, 0 failures (Windows 환경 실제 spawn 포함) |
| 빌드 | ✅ Pass | 동 실행에서 BUILD SUCCESS (Tycho 컴파일 + JUnit5 + JaCoCo) |
