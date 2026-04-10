# Davis Code Eclipse IDE Plugin - 스크린샷 캡처 가이드

> 생성일: 2026-04-10 | 플러그인 버전: **2.5.0**

---

## 1. 수집된 플러그인 정보

### 모드

| 모드 | 기본 | 설명 |
|------|:----:|------|
| Edit | O | 파일 편집, 편집 전 사용자 승인 요청 |
| Quick | | 간단한 질문, 개념 설명 (토큰 최소) |
| Agent | | 멀티스텝 자율 작업, 변경 자동 적용 |

### 연결 상태 (색상 3종)

| 색상 | 상태 코드 | 표시 텍스트 |
|:----:|---------|-----------|
| 초록 | RUNNING | 연결됨 |
| 노랑 | STARTING, STOPPING, RESTARTING, CONFIGURING, UNKNOWN | 시작 중... / 종료 중... / 리로드 중... / 설정 중... / 확인 중... |
| 빨강 | STOPPED, DEGRADED, INCOMPATIBLE, AUTH_FAILED, ERROR, NOT_INSTALLED | 중지됨 / LLM 설정 필요 / 업데이트 필요 / 인증 실패 / 오류 / 미설치 |

### 메뉴 구조

```
DAVIS-C
├── 채팅창 열기
├── Runtime
│   ├── 업데이트 확인
│   ├── 재시작
│   ├── 로컬 파일로 설치...
│   ├── 로그 보기
│   └── 설정 폴더 열기
├── 설정...
└── 정보
```

### 설정 항목

| 설정 | 키 | 기본값 |
|------|-----|--------|
| License Key | davis.license.key | - |
| API Key | davis.api.key | - |
| Dark Theme | davis.dark.theme | true |
| Debug Log | davis.debug.log.enabled | false |
| Runtime I/F Log | runtime.if.log.enabled | false |
| Runtime Port | davis.runtime.port | 8000 (자동) |
| Admin Backend URL | admin.backend.url | (빈 값 = Standalone) |
| Stable Only | davis.runtime.stable.only | - |
| Auto Update Check | davis.runtime.auto.update.check | - |
| Show Console | davis.runtime.show.console | - |

### 단축키

| 단축키 | 기능 |
|--------|------|
| Ctrl+Alt+D | 채팅창 열기 |
| Enter | 메시지 전송 |
| Shift+Enter | 줄바꿈 |
| Esc | 응답 취소 |
| Ctrl+L | 채팅 지우기 |
| ↑+Tab | 모드 전환 |
| @ | 파일 검색 |

---

## 2. 캡처 유형별 기준

PDF에서 모든 이미지는 **동일 너비(140mm)**로 출력됩니다.
캡처 범위에 따라 가독성이 크게 달라지므로, 아래 4가지 유형에 맞춰 캡처합니다.

| 유형 | 범위 | 해당 캡처 |
|:----:|------|---------|
| **A. 전체 화면** | Eclipse IDE 전체 (타이틀바 ~ 상태바) | chatview-main, code-block-actions |
| **B. 대화상자** | 다이얼로그 창만 크롭 (외곽 그림자 포함) | install-new-software, settings-page, runtime-settings, bug-report-popup |
| **C. 팝업+맥락** | 팝업 + 어디서 열렸는지 알 수 있는 주변 영역 | mode-selector, resource-popup, at-file-search, context-menu-resource, menu-davis-c, runtime-submenu |
| **D. 영역 크롭** | 해당 UI 요소만 최소 범위 (주변 맥락 약간 포함) | status-indicator |

---

## 3. 캡처 작업 목록

캡처한 이미지를 아래 경로에 저장해 주세요:

```
C:\dev\workspace\admin\davis-code-ide-eclipse\docs\images\
```

> **형식**: PNG | **해상도**: 가로 1200px 이상 | **배율**: 100% | **도구**: Win+Shift+S

### 사용자 가이드용 (필수 9장)

| # | 파일명 | 유형 | 캡처 대상 | 캡처 방법 | 완료 |
|---|--------|:----:|---------|---------|:----:|
| 1 | `install-new-software.png` | B | Install New Software 다이얼로그 | 다이얼로그 창만 크롭 (DAVIS Code 선택 상태) | ☐ |
| 2 | `chatview-main.png` | A | IDE 전체 + 채팅창 | Eclipse 전체 화면 (좌측 코드 + 우측 웰컴 채팅창) | ☐ |
| 3 | `status-indicator.png` | D | 하단 툴바 연결 상태 dot | 하단 입력바 영역 크롭 (초록색 ● + 모드 버튼 포함) | ☐ |
| 4 | `mode-selector.png` | C | 모드 선택 팝업 | 하단 입력바 + 모드 팝업 열린 상태 (채팅 영역 하단부 포함) | ☐ |
| 5 | `code-block-actions.png` | A | AI 코드 응답 화면 | Eclipse 전체 화면 (채팅창에 AI가 코드를 응답한 상태) | ☐ |
| 6 | `resource-popup.png` | C | 리소스 관리 팝업 | 채팅 영역 + 리소스 팝업 열린 상태 (파일 1-2개 추가됨) | ☐ |
| 7 | `at-file-search.png` | C | @ 파일 검색 자동완성 | 채팅 영역 + @ 입력 후 파일 목록 팝업 | ☐ |
| 8 | `context-menu-resource.png` | C | 우클릭 컨텍스트 메뉴 | Package Explorer + 우클릭 메뉴 (DAVIS-C > 리소스 지정) | ☐ |
| 9 | `settings-page.png` | B | DAVIS Code 설정 화면 | Preferences 다이얼로그만 크롭 | ☐ |

### 운영자 가이드용 (필수 5장)

| # | 파일명 | 유형 | 캡처 대상 | 캡처 방법 | 완료 |
|---|--------|:----:|---------|---------|:----:|
| 10 | `menu-davis-c.png` | C | DAVIS-C 메뉴 전체 | 상단 메뉴바 + 메뉴 펼쳐진 상태 | ☐ |
| 11 | `runtime-submenu.png` | C | Runtime 서브메뉴 | DAVIS-C 메뉴 + Runtime 서브메뉴 펼쳐진 상태 | ☐ |
| 12 | `runtime-settings.png` | B | Runtime 설정 페이지 | Preferences 다이얼로그만 크롭 (Runtime 페이지) | ☐ |
| 13 | `update-banner.png` | C | 업데이트 알림 배너 | 채팅창 상단 배너 영역 포함 (없으면 생략 가능) | ☐ |
| 14 | `bug-report-popup.png` | B | 버그/건의 리포트 팝업 | 리포트 다이얼로그만 크롭 | ☐ |

### 선택 사항 (있으면 좋음)

| # | 파일명 | 유형 | 캡처 대상 | 완료 |
|---|--------|:----:|---------|:----:|
| 15 | `chat-history.png` | C | 채팅 히스토리 팝업 | ☐ |
| 16 | `diff-viewer.png` | A | Diff 비교 화면 (Eclipse 전체) | ☐ |
| 17 | `announcement-modal.png` | B | 공지사항 모달 팝업 | ☐ |
| 18 | `dark-light-comparison.png` | A | 다크/라이트 테마 비교 | ☐ |

---

## 4. 캡처 팁

1. **모니터 배율**: 100%에서 캡처하면 가장 선명합니다
2. **도구**: Windows 캡처 도구 (Win+Shift+S) 사용 권장
3. **상태**: 실제 사용 중인 모습 (데이터가 있는 상태)이 빈 화면보다 이해하기 쉽습니다
4. **민감정보**: 코드나 파일명에 민감한 정보가 포함되지 않도록 주의
5. **유형 확인**: 캡처 전 해당 항목의 유형(A/B/C/D)을 확인하고 범위를 맞추세요

---

## 5. 완료 후

모든 캡처가 완료되면 다음과 같이 요청하세요:
- `/eclipse-guide step2`
- 또는 "캡처 완료, 가이드 만들어줘"
