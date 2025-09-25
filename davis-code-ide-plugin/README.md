# DAVIS Code IDE Plugin for Eclipse

DAVIS Code는 Eclipse IDE에서 AI 기반 코딩 어시스턴트를 제공하는 플러그인입니다.

## 주요 기능

### 💬 AI 채팅 인터페이스
- WebSocket 기반 실시간 채팅
- 마크다운 지원 및 코드 하이라이팅
- 스트리밍 응답 지원

### 🔧 코드 작업 도구
- **코드 복사**: 채팅에서 제공된 코드를 클립보드로 복사
- **코드 삽입**: 활성 에디터에 코드 직접 삽입
- **코드 비교(Diff)**: 기존 코드와 AI 제안 코드 비교

### 📁 리소스 관리
- 프로젝트 파일/폴더를 채팅 컨텍스트에 추가

### 🏢 워크스페이스 동기화
- Eclipse 프로젝트 정보 자동 수집
- 프로젝트 추가/수정/삭제 이벤트 전송
- Java 프로젝트 메타데이터 추출

## 시스템 요구사항

- Eclipse IDE 4.x 이상 (2024-12)
- Java 11 이상 (Java 21)

## 프로젝트 구조

```
davis-code-ide-plugin/
├── src/main/java/com/skax/davis/
│   ├── preference/              # MCP 환경설정
│   ├── ui/
│   │   ├── chat/               # 채팅 관련 기능
│   │   │   ├── message/        # 메시지 모델
│   │   │   ├── protocol/       # WebSocket 프로토콜
│   │   │   ├── service/        # 서비스 레이어
│   │   │   ├── util/           # 유틸리티
│   │   │   ├── view/           # UI 뷰
│   │   │   └── workspace/      # 워크스페이스 통합
│   │   ├── handler/            # 명령 핸들러
│   │   ├── listener/           # 이벤트 리스너
│   │   ├── preference/         # UI 환경설정
│   │   ├── selection/          # 리소스 선택 관리
│   │   └── util/               # UI 유틸리티
│   └── util/                   # 프로젝트 유틸리티
├── web/                        # 웹 리소스
│   ├── css/                    # 스타일시트
│   ├── html/                   # HTML 템플릿
│   └── js/                     # JavaScript
├── icons/                      # 아이콘 리소스
├── lib/                        # 외부 라이브러리
│   ├── flexmark/               # 마크다운 파서
│   └── *.jar                   # 기타 라이브러리
├── plugin.xml                  # Eclipse 플러그인 설정
└── META-INF/MANIFEST.MF        # OSGi 매니페스트
```

## 주요 컴포넌트

### ChatView
- 메인 채팅 UI 구현 (SWT Browser 기반)
- JavaScript 브리지를 통한 Eclipse-웹 통신
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/view/ChatView.java`

### ChatWebSocketManager
- WebSocket 연결 관리
- 메시지 송수신 처리
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java`

### WorkspaceMessageBuilder
- Eclipse 워크스페이스 정보 수집
- 프로젝트 메타데이터 추출
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/workspace/WorkspaceMessageBuilder.java`

### 웹 인터페이스
- HTML/CSS/JS 기반 채팅 UI
- Flexmark를 통한 마크다운 렌더링
- Prism.js를 통한 코드 하이라이팅
- 파일 경로: `web/`

## 개발 환경

- Eclipse IDE for RCP and RAP Developers (버전 2024-12 권장)
- Java 21 이상 (Java SE 21 권장)

## 빌드 방법

### 1. 소스 클론
```bash
git clone https://github.com/skccmygit/davis-code-ide-eclipse.git
cd davis-code-ide-eclipse
```

### 3. Eclipse PDE를 사용한 빌드
1. Eclipse IDE에서 프로젝트 임포트
2. Run As → Eclipse Application으로 테스트
3. Export → Deployable plug-ins and fragments로 빌드

## 설정

### WebSocket 서버 설정
기본 서버 주소: `ws://localhost:8000/ws`
변경 필요시 `ChatWebSocketManager.java`의 `serverUri` 수정

### 로깅 설정
SLF4J/Logback 사용
설정 파일: `src/main/resources/logback.xml`

## 개발 가이드

### 새 기능 추가
1. 적절한 패키지에 클래스 생성
2. 필요시 `plugin.xml`에 확장점 추가
3. UI 관련 기능은 `ChatView`와 연동
4. WebSocket 메시지는 `MessageFactory` 활용

### 커스텀 로깅 시스템 (SLF4J 사용으로 대체됨)
- `src/main/java/com/skax/davis/ui/logger/DavisLogger.java`
- `src/main/java/com/skax/davis/ui/logger/ConsoleHandler.java`
- `src/main/java/com/skax/davis/ui/logger/LogLevel.java`

## 라이선스

SKAX

## 문의

DAVIS Code 개발팀
