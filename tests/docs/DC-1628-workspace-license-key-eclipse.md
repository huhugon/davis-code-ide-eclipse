# DC-1628 워크스페이스마다 다른 라이선스 키 쓰기 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1628](https://sk-ai-act.atlassian.net/browse/DC-1628) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

라이선스 키가 Equinox Secure Storage의 단일 고정 노드(`com/skax/davis` → `license.key`)에
저장되어 사용자 홈(OS 키체인) 기준으로 관리된다. 이 저장소는 워크스페이스와 무관하게 전역이라,
서로 다른 워크스페이스를 연 Eclipse 인스턴스 여러 개가 라이선스 키를 저장할 때마다 서로를
덮어썼다 — VSCode(DC-1626)가 겪던 문제와 동일한 원인.

**Eclipse 고유 사정**: 일반 `IPreferenceStore`(`InstanceScope`) 설정은 이미
`<workspace>/.metadata/.plugins/.../*.prefs`에 저장되어 워크스페이스별로 자연히 분리된다 —
문제는 오직 Equinox Secure Storage만 전역이라는 점이었다. VSCode와 달리 체크박스 상태 자체의
저장 위치는 고민할 필요가 없었다.

**변경**:
- `DavisSecureStorageUtil`에 워크스페이스 전용 보안 저장소를 추가. 없으면 기존 전역 노드로
  자동 폴백.
- 설정 화면에 "이 워크스페이스에만 적용" 체크박스(`WorkspaceScopeFieldEditor`) 추가 —
  `SecureLicenseKeyFieldEditor`와 동일하게 `IPreferenceStore`를 우회하고
  `DavisSecureStorageUtil`을 직접 다룬다. 체크 상태는 별도로 저장하지 않고 "워크스페이스 저장소에
  값이 있는지"로 파생시킨다(VSCode의 `getLicenseKeyScope()`와 동일 설계).
- 필드 등록 순서 제약: 체크박스가 `licenseKeyEditor`보다 먼저 `addField()`되어야
  `FieldEditorPreferencePage.performOk()`가 `doStore()`를 호출하는 순서상 스코프를 먼저 옮긴 뒤
  라이선스 키 텍스트가 올바른 저장소에 저장된다.

**설계 변경(실기기 검증 중 발견)**: 처음엔 워크스페이스 구분을 "공용 보안 저장소 안의 자식
노드"(`com/skax/davis/ws/<워크스페이스 경로 해시>`)로 구현했다. 그런데 Equinox Secure Storage는
노드 경로가 갈려도 **물리 파일은 사용자 계정당 하나**(`SecurePreferencesFactory.getDefault()`)를
공유한다 — 각 Eclipse 프로세스가 그 파일 전체를 메모리에 로드해뒀다가 저장 시점에 통째로 다시
쓰는 구조라, 두 Eclipse 인스턴스를 동시에 띄우면 어느 한쪽이 저장할 때마다 "Secure Storage — The
secure storage file has been modified by another program" 충돌 다이얼로그가 떴다. VSCode(DC-1626)
에서 이 문제가 없었던 건 SecretStorage 백엔드(Windows Credential Manager 등)가 단건 원자적 API라
"파일 전체를 읽어뒀다 다시 쓰는" 개념 자체가 없기 때문 — Equinox 고유의 구조적 제약이다.

**해결**: 워크스페이스 전용 라이선스 키는 공용 저장소의 자식 노드가 아니라 **완전히 별도의 보안
저장소 파일**에 둔다 — `Platform.getStateLocation(bundle)`(이 코드베이스의 기존 컨벤션,
`PluginFileLogger`·`NotificationCenter`가 이미 사용 — 워크스페이스별
`.metadata/.plugins/<plugin-id>/` 디렉터리)에 `secure_storage` 파일을
`SecurePreferencesFactory.open(URL, options)`로 연다. 이 위치 자체가 이미 워크스페이스마다
분리되어 있어 별도 해시 계산이 필요 없다 — 최초 구현에 있던 `WorkspaceKeyHasher`(경로 해시
유틸)는 이 변경으로 불필요해져 제거했다.

**부작용 하나 더(실기기 검증 중 발견, 같은 원인)**: 파일 분리 직후엔 워크스페이스를 새로 열 때마다
"Secure Storage - Password Hint Needed"(마스터 암호 새로 생성) 다이얼로그가 떴다. 옵션 없이
`SecurePreferencesFactory.open(url, null)`로 새 파일을 열면, Equinox가 그 파일마다 마스터 암호
설정 UI를 띄우기 때문이다. 기존 전역 저장소는 DC-450 때 이미 한 번 생성돼 있어 이 문제가 없었지만,
이번에 워크스페이스마다 새 파일을 만들면서 워크스페이스 수만큼 이 프롬프트가 반복됐다. 워크스페이스
전용 파일은 사용자가 개별적으로 마스터 암호를 관리할 이유가 없는 내부용 저장소이므로,
`IProviderHints.PROMPT_USER = false` 옵션을 줘서 프롬프트 없이 비대화형 기본 암호로 조용히
생성하도록 했다(`workspaceNode()`만 해당 — 전역 `node()`는 변경 없음).

**세 번째 부작용(실기기 검증 중 발견, 진짜 원인)**: 위 두 가지를 고친 뒤에도, 두 워크스페이스 모두
"이 워크스페이스에만 적용" 체크박스를 켠 채 각기 다른 키(`erp`/`skill`)를 저장했는데 여전히 Secure
Storage 충돌 다이얼로그가 떴다. 원인은 파일 분리가 아니라 저장 경로 자체의 버그였다:
`SecureLicenseKeyFieldEditor.doStore()`(라이선스 키 텍스트 필드)가 체크박스 상태와 무관하게
**항상** `DavisSecureStorageUtil.setLicenseKey(newValue)`(1-인자, 무조건 전역 노드)만 호출하고
있었다 — `WorkspaceScopeFieldEditor`는 체크박스가 "이번 Apply에서 바뀐 경우"에만 기존 값을
옮길 뿐, 텍스트 필드 자체의 저장 로직은 전혀 스코프를 몰랐다. 그 결과 체크박스를 켜고 새 키를
입력해도 실제 값은 전역(공유) 파일에 쓰였고, 두 창이 그 파일을 동시에 써서 충돌 다이얼로그가
반복됐다 — 즉 워크스페이스 스코프 기능 자체가 "새 값 입력" 경로에서는 사실상 동작하지 않고 있었다.
`SecureLicenseKeyFieldEditor.doStore()`가 `DavisSecureStorageUtil.setLicenseKey(newValue,
isWorkspaceScoped())`(2-인자, 현재 스코프 반영)를 호출하도록 수정했다 — `WorkspaceScopeFieldEditor`가
먼저 `doStore()`되는 필드 순서 제약 덕분에, 이 시점의 `isWorkspaceScoped()`는 이번 Apply에서
사용자가 고른 최종 스코프를 정확히 반영한다.

**스코프 확장(실기기 검증 중 발견, 티켓 원 범위 밖 — 사용자 승인 후 반영)**: 위 세 가지를 모두
고친 뒤에도 두 워크스페이스가 동시에 Secure Storage 충돌 다이얼로그를 만났다. 이번엔 라이선스 키가
아니라 **개인 MCP 서버 자격증명**(`PersonalMcpOAuthManager`의 Jira/GitHub OAuth 토큰,
`PersonalMcpManager`의 수동 입력 자격증명) 때문이었다 — 이 두 매니저와 `PersonalLlmManager`(개인
LLM API 키)는 애초에 DC-1628 스코프 밖이라 손대지 않았는데, 셋 다 여전히
`SecurePreferencesFactory.getDefault()`(계정 공유 파일)를 직접 썼다. 한쪽 창에서 Jira 개인 계정에
로그인해 토큰을 flush하면, 그 공유 파일을 이미 메모리에 로드해 둔 다른 창의 다음 flush에서 다시
같은 충돌이 재현됐다. 라이선스 키만 분리해서는 "워크스페이스 두 개를 동시에 켜두면 Secure Storage
충돌이 안 뜬다"는 걸 보장할 수 없다는 뜻이라, 사용자 승인을 받아 스코프를 확장했다: `DavisSecureStorageUtil`의
워크스페이스 전용 파일 오픈 로직을 `workspaceStorageRoot()`로 패키지 내 공개해, 세 매니저 모두
`SecurePreferencesFactory.getDefault()` 대신 이 파일 루트 아래 자기 노드 경로로 저장하게 하고
(해석 불가 시에만 계정 공유 파일로 폴백), 워크스페이스 하나 = 보안 저장소 파일 하나가 되도록
했다. 이 세 매니저는 라이선스 키와 달리 "이 워크스페이스에만 적용" 같은 별도 체크박스 없이
**항상** 워크스페이스 스코프를 우선한다 — 여러 워크스페이스에서 같은 개인 자격증명을 공유해야
한다는 요구가 나오면 그때 옵션화를 고려한다.

**마이그레이션 없음**: 이 변경 전에 계정 공유 파일에 저장돼 있던 개인 MCP/LLM 자격증명은 삭제되진
않지만(파일 자체는 그대로), 워크스페이스 전용 파일이 비어 있으므로 각 워크스페이스에서 다시 보이지
않는다 — 사용자가 워크스페이스별로 다시 입력해야 한다(라이선스 키의 평문→보안저장소 이전과 달리,
이번엔 "이전 값이 있으니 자동으로 가져오는" 마이그레이션을 넣지 않았다 — 개인 자격증명은 최초 설정
빈도가 낮고, 자동 이전 로직을 셋이나 새로 넣는 것보다 재입력이 더 단순하다고 판단).

## 2. 사전 조건

- 단위 테스트: `mvnw.cmd -pl davis-code-ide-plugin test`
- 전체 빌드: `mvnw.cmd clean verify` (Tycho, p2 저장소 생성 포함)
- 실기기: Eclipse 인스턴스 2개를 서로 다른 `-data <workspace>`로 기동(같은 설치 디렉터리 공유 가능).

## 3. 테스트 케이스

| ID | 시나리오 | 절차 | 기대 결과 | 유형 |
|---|---|---|---|---|
| TC-01 | 워크스페이스 시크릿 없음 (수동) | 전역 값만 있는 상태로 설정 화면 오픈 | 체크박스 미체크, 라이선스 키는 전역 값 표시 |
| TC-02 | 워크스페이스 스코프 저장 (수동) | 체크박스 체크 + 키 입력 후 저장 | 워크스페이스 전용 저장소에 저장, 재기동 후에도 유지 |
| TC-03 | 두 워크스페이스 동시 사용 — 충돌 다이얼로그 없음 (수동) | 워크스페이스 A/B를 **동시에** 띄운 채 각각 다른 키 + 체크박스로 저장 | 서로의 창을 재기동해도 서로의 값에 영향 없음, **"다른 프로그램이 파일을 수정했습니다" 다이얼로그가 뜨지 않음**(최초 노드-분리 구현에서 실측으로 발견된 회귀, 파일 분리로 해결) |
| TC-04 | 스코프 해제 (수동) | 워크스페이스 스코프 상태에서 체크박스 해제 후 저장 | 워크스페이스 저장소 파일에서 엔트리 삭제, 전역 값으로 복귀 |
| TC-05 | 재연결 트리거 (수동) | 스코프만 변경(텍스트 미변경) 후 저장 | `ChatWebSocketManager`가 재연결 확인 다이얼로그를 띄움 |
| TC-06 | 신규 워크스페이스 첫 사용 — 마스터 암호 프롬프트 없음 (수동) | 한 번도 연 적 없는 새 워크스페이스에서 체크박스 체크 + 키 입력 후 저장 | "Secure Storage - Password Hint Needed" 다이얼로그가 뜨지 않음(최초 구현에서 실측으로 발견된 회귀, `PROMPT_USER=false`로 해결) |
| TC-07 | 두 워크스페이스에서 개인 MCP/LLM 자격증명 동시 저장 — 충돌 다이얼로그 없음 (수동) | 워크스페이스 A/B를 동시에 띄운 채, A는 jira-personal OAuth 로그인, B는 개인 LLM API 키 저장(또는 그 반대) | Secure Storage 충돌 다이얼로그가 뜨지 않음, 서로 다른 워크스페이스에 독립적으로 저장됨 |

## 4. 자동화 테스트

없음 — 워크스페이스 스코프 로직 전체가 `Platform.getStateLocation`/`SecurePreferencesFactory`
등 OSGi 런타임에 의존해 순수 로직으로 뽑아낼 부분이 없다(`DavisSecureStorageUtil`의 기존
get/setLicenseKey 등도 애초에 단위테스트 대상이 아니었던 것과 동일). AGENTS.md 컨벤션대로 실기기
수동 검증으로만 커버한다.

## 5. 검증 결과 (2026-09-08)

| 항목 | 결과 | 비고 |
|---|---|---|
| `mvnw.cmd -pl davis-code-ide-plugin test` | ✅ Pass | 768건 전체 통과, 기존 회귀 0건 (본 기능은 자동화 테스트 대상 없음 — 4번 참고) |
| `mvnw.cmd clean verify` | ✅ Pass | Tycho 전체 빌드(플러그인·feature·update site) 성공 |
| TC-03 (실기기, 최초 구현) | ❌ Fail → ✅ 수정 후 Pass | 워크스페이스 A/B 동시 기동 중 "Secure Storage — modified by another program" 다이얼로그가 반복적으로 뜸을 실측으로 발견. 원인: 노드만 나뉘고 물리 파일은 공유(Equinox 기본 저장소). `Platform.getStateLocation` 기반 파일 분리로 수정 후 재현 안 됨 확인 |
| TC-06 (실기기, 파일 분리 직후) | ❌ Fail → ✅ 수정 후 Pass | 새 워크스페이스를 열 때마다 "Password Hint Needed" 마스터 암호 생성 다이얼로그가 뜸을 실측으로 발견. 원인: `workspaceNode()`가 옵션 없이 새 파일을 열어 Equinox가 파일마다 프롬프트. `IProviderHints.PROMPT_USER=false`로 수정 후 재현 안 됨 확인 |
| TC-03 (실기기, 세 번째 수정 반영 후) | ❌ Fail → 수정 완료, 재검증 대기 | 두 창 모두 체크박스를 켜고 각기 다른 키(`erp`/`skill`)를 저장했는데도 충돌 다이얼로그 재현. 원인: `SecureLicenseKeyFieldEditor.doStore()`가 체크박스 상태와 무관하게 항상 전역 노드에 저장(위 "세 번째 부작용" 참고). 스코프 인식 저장으로 수정, 이후 재현 확인차 다시 테스트했을 때 TC-07 원인(개인 MCP/LLM 공유 파일)으로 여전히 재현됨 |
| TC-07 (실기기, 스코프 인식 저장 반영 후) | ❌ Fail → 수정 완료, 재검증 대기 | 라이선스 키는 정상적으로 워크스페이스별 분리됐는데도(erp/skill로 정상 표시) 충돌 다이얼로그 재현. 원인: `PersonalMcpOAuthManager`/`PersonalMcpManager`/`PersonalLlmManager`가 여전히 계정 공유 파일(`SecurePreferencesFactory.getDefault()`) 사용(위 "스코프 확장" 참고). `workspaceStorageRoot()` 공유로 수정 완료, 실기기 재검증 필요 |
| TC-01, TC-02, TC-04, TC-05 | 미실시 | 네 가지 수정(파일 분리 + PROMPT_USER + 스코프 인식 저장 + MCP/LLM 스코프 확장) 모두 반영 후 재검증 필요 |

## 6. 엣지 케이스 · 회귀 포인트

- **`SecureLicenseKeyFieldEditor.doStore()`는 반드시 `isWorkspaceScoped()`를 반영해서 저장해야
  한다**: 최초 구현에선 이 필드를 "변경 없음"으로 남겨뒀다가, 항상 전역 노드에만 저장하는 버그를
  실기기에서 발견해 수정했다(위 "세 번째 부작용" 참고). `WorkspaceScopeFieldEditor`가 먼저
  `doStore()`되는 순서 제약 덕분에 가능한 수정이므로, 필드 등록 순서를 바꾸는 리팩터링을 할 때는
  이 암묵적 의존성을 깨지 않도록 주의.
- **`clearLicenseKey()`(전체 삭제)는 전역 노드만 대상**: 워크스페이스 스코프 삭제는
  `clearWorkspaceLicenseKey()`로 분리되어 있다 — 두 메서드를 혼동해 호출하면 워크스페이스 키가
  안 지워지거나 전역 키가 잘못 지워질 수 있다.
- **워크스페이스(인스턴스 위치) 해석 실패(headless 등)**: `hasWorkspace()`가 false를 반환하며
  체크박스가 비활성화되고, `setLicenseKey(value, true)`도 조용히 전역 노드로 폴백한다 — 예외를
  던지지 않는다(fail-open 정책, 클래스 상단 문서 참고).
- **전역 노드는 여전히 공유 파일**: 라이선스 키를 전역 스코프(체크박스 끔)로 여러 창이 동시에
  저장하면, 전역 노드는 원래 Equinox 공용 저장소이므로 그 조합에서는 여전히 "다른 프로그램이
  수정했습니다" 다이얼로그가 뜰 수 있다 — 이는 DC-1628 이전부터 있던 기존 동작(회귀 아님)이며,
  애초에 "여러 창이 전역 키 하나를 동시에 쓰는" 시나리오 자체가 이 티켓이 없애려는 문제(워크스페이스별
  분리)의 대상이 아니다.
- **`DavisSecureStorageUtil.workspaceStorageRoot()`는 패키지 공용 진입점이 됐다**: `PersonalMcpOAuthManager`·
  `PersonalMcpManager`·`PersonalLlmManager`가 모두 이 메서드로 얻은 같은 파일 루트 아래 자기
  노드 경로(`SECURE_NODE_PATH`)를 쓴다. 새로운 개인용 보안 저장소 소비자를 추가할 때
  `SecurePreferencesFactory.getDefault()`를 직접 호출하면 이 워크스페이스 분리가 다시 깨지므로,
  반드시 `workspaceStorageRoot()`(없으면 `getDefault()`로 폴백)를 거치도록 한다.
- **개인 MCP/LLM 자격증명은 마이그레이션 없이 스코프가 바뀌었다**: DC-1628 이전에 계정 공유
  파일에 저장돼 있던 값은 삭제되지 않았지만, 워크스페이스 전용 파일이 비어 있는 한 각 워크스페이스
  화면에는 "설정 안 됨"으로 보인다 — 버그가 아니라 의도된 동작(위 "마이그레이션 없음" 참고)이니,
  기존 사용자가 문의하면 워크스페이스별 재입력을 안내한다.
