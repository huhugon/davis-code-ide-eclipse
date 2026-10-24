# AXGentic Code IDE Plugin for Eclipse

AXGentic Code는 Eclipse IDE에서 AI 기반 코딩 어시스턴트를 제공하는 플러그인입니다.

## 프로젝트 정보

- **Bundle-SymbolicName**: `com.skax.davis.ui`
- **현재 버전**: `3.4.1.qualifier`
- **Eclipse 버전(사용)**: 2021-03 이상(Windows), 2021-12 이상(macOS Apple Silicon), Java 11 이상
- **Eclipse 버전(빌드)**: 2023-12 이상 (빌드 대상), 권장: 2024-12 (개발)
- **Java 버전**: JavaSE-11 (컴파일 타겟), JDK 17 (CI 빌드)

## 주요 기능

### 💬 AI 채팅 인터페이스
- WebSocket 기반 실시간 채팅
- 마크다운 지원 및 코드 하이라이팅
- 스트리밍 응답 지원
- IE11 브라우저 컴포넌트

### 🔧 코드 작업 도구
- **코드 복사**: 채팅에서 제공된 코드를 클립보드로 복사
- **코드 삽입**: 활성 에디터에 코드 직접 삽입
- **코드 비교(Diff)**: 기존 코드와 AI 제안 코드 비교
- **새 파일 생성**: AI가 제안한 코드로 새 파일 생성

### 🏢 워크스페이스 동기화
- Eclipse 프로젝트 정보 자동 수집
- 프로젝트 추가/수정/삭제 이벤트 전송
- Java 프로젝트 메타데이터 추출

## 시스템 요구사항
- **Eclipse IDE**: 2023-12 이상 (빌드 대상), 권장: 2024-12
- **Java**: JDK 11 이상 (컴파일 타겟), CI 빌드용 JDK 17
- **OS**: Windows (SWT Browser가 IE11 렌더링 엔진 사용)
- **WebSocket 서버**: AXGentic Code Runtime 서버

## 프로젝트 구조

```
davis-code-ide-plugin/
├── src/main/java/com/skax/davis/
│   ├── ui/
│   │   ├── chat/               # 채팅 관련 기능
│   │   │   ├── dnd/            # Drag & Drop 처리
│   │   │   ├── facade/         # Facade 패턴 인터페이스
│   │   │   ├── markdown/       # 마크다운 파서 (Flexmark)
│   │   │   ├── message/        # 메시지 모델
│   │   │   ├── model/          # 데이터 모델
│   │   │   ├── protocol/       # WebSocket 프로토콜
│   │   │   ├── service/        # 서비스 레이어
│   │   │   ├── state/          # 상태 관리
│   │   │   ├── view/           # UI 뷰 (ChatView, ChatContentView)
│   │   │   └── workspace/      # 워크스페이스 통합
│   │   ├── handler/            # 명령 핸들러
│   │   ├── listener/           # 이벤트 리스너
│   │   ├── preference/         # 환경 설정
│   │   ├── selection/          # 리소스 선택 관리
│   │   └── util/               # UI 유틸리티
│   └── util/                   # 프로젝트 유틸리티
├── web/                        # 웹 리소스
│   ├── css/
│   │   ├── chatview.css        # 메인 스타일시트
│   │   └── highlight-github-9.18.5.css  # 코드 하이라이팅 테마
│   ├── html/
│   │   └── chatview.html       # 채팅 UI 템플릿
│   └── js/
│       ├── chatview.js         # 메인 JavaScript (ES5)
│       └── highlight-9.18.5.min.js  # Highlight.js (IE11 호환)
├── icons/                      # 아이콘 리소스
├── lib/                        # 외부 라이브러리
│   ├── flexmark/               # 마크다운 파서 (0.64.8)
│   ├── Java-WebSocket-1.5.3.jar
│   ├── jackson-*.jar           # JSON 처리 (2.17.2)
│   ├── logback-*.jar           # 로깅 (1.5.18)
│   └── slf4j-api-2.0.17.jar
├── plugin.xml                  # Eclipse 플러그인 설정
├── META-INF/MANIFEST.MF        # OSGi 매니페스트
└── build.properties            # PDE 빌드 설정
```

## 주요 컴포넌트

### ChatView
- **위치**: `src/main/java/com/skax/davis/ui/chat/view/ChatView.java`
- **역할**: 다중 채팅 탭 관리 컨테이너 (ViewPart)
- **주요 기능**:
  - CTabFolder를 사용하여 여러 ChatContentView 인스턴스 관리
  - 탭 생성/삭제/전환 기능
  - 글로벌 메시지 히스토리 관리 (모든 탭 공유)
  - 탭 상태 저장 및 복원 (IMemento)
- **주요 메서드**:
  - `createNewTab(String title, IMemento memento)`: 새 채팅 탭 생성
  - `getActiveContentView()`: 현재 활성 ChatContentView 반환
  - `handleSendMessage(String message)`: 활성 탭에 메시지 전송 위임
  - `addToRecentRequestMessage(String message)`: 메시지 히스토리 추가

### ChatContentView
- **위치**: `src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java`
- **역할**: 개별 탭의 실제 채팅 기능 구현
- **주요 기능**:
  - SWT Browser 컴포넌트 관리
  - JavaScript 브리지를 통한 Eclipse ↔ 웹 양방향 통신
  - WebSocket 메시지 수신 및 UI 업데이트
  - 코드 복사, 삽입, Diff, 파일 생성 등 코드 작업 기능
  - Drag & Drop 지원 (파일/폴더 드래그)
- **주요 메서드**:
  - `executeJavaScript(String script)`: JavaScript 코드 실행
  - `handleSendMessage(String message)`: 메시지 전송 및 WebSocket 통신
  - `createControl()`: UI 컨트롤 생성 (Browser, InputArea 등)
  - `refreshLayout()`: 브라우저 레이아웃 갱신
- **구현 인터페이스**:
  - `ChatUIOperations`: UI 조작 메서드
  - `ChatBrowserOperations`: 브라우저 조작 메서드
  - `ChatResourceOperations`: 리소스 작업 메서드

### ChatWebSocketManager
- **위치**: `src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java`
- **역할**: WebSocket 연결 및 메시지 처리
- **주요 기능**:
  - 스트리밍 응답 청크 처리
  - 연결 상태 관리 및 리스너 통지

### FlexmarkParser
- **위치**: `src/main/java/com/skax/davis/ui/chat/markdown/FlexmarkParser.java`
- **역할**: 마크다운 → HTML 변환
- **주요 기능**:
  - GitHub Flavored Markdown 지원
  - Incomplete 코드 블록 감지 및 처리
  - 코드 syntax highlighting 전처리
  - Streaming 중 부분 렌더링

### WorkspaceMessageBuilder
- **위치**: `src/main/java/com/skax/davis/ui/chat/workspace/WorkspaceMessageBuilder.java`
- **역할**: Eclipse 워크스페이스 정보 수집
- **수집 정보**:
  - 프로젝트 목록 및 구조
  - Java 프로젝트 클래스패스
  - 빌드 설정 및 소스 폴더
  - 프로젝트 간 의존성

### 웹 인터페이스 (IE11 호환)
- **위치**: `web/`
- **기술 스택**:
  - HTML5 + CSS3
  - JavaScript ES5 (IE11 호환)
  - Highlight.js v9.18.5
- **주요 파일**:
  - `html/chatview.html`: 채팅 UI 템플릿
  - `js/chatview.js`: 메인 로직 (ES5)
  - `css/chatview.css`: 스타일시트

## 기술 스택

### Java
- **Java 11** (JavaSE-11)
- **OSGi/Eclipse RCP** - 플러그인 프레임워크
- **SWT/JFace** - UI 컴포넌트
- **Flexmark 0.64.8** - 마크다운 파싱
- **Jackson 2.17.2** - JSON 처리
- **Java-WebSocket 1.5.3** - WebSocket 클라이언트

### Web
- **JavaScript ES5**
- **Highlight.js v9.18.5** - 코드 syntax highlighting
- **CSS3** - Web Style
- **SWT Browser** - Web Browser 렌더링 엔진

## 개발 환경
- **Eclipse IDE for RCP and RAP Developers** (2023-12 이상, 권장: 2024-12)
- **JDK 11** 이상 (컴파일 타겟), JDK 17 권장 (CI 빌드)
- **PDE (Plug-in Development Environment)**

## 빌드 방법

### 1. 소스 클론
```bash
git clone https://github.com/skccmygit/davis-code-ide-eclipse.git
cd davis-code-ide-eclipse/davis-code-ide-plugin
```

### 2. Eclipse PDE를 사용한 빌드
1. Eclipse IDE에서 프로젝트 임포트
2. **Window > Preferences > Java > Installed JREs**에서 JDK 11 추가
3. **Run As → Eclipse Application**으로 테스트
4. **Export → Deployable plug-ins and fragments**로 빌드

### 3. 빌드 설정 확인
- **MANIFEST.MF**: `Bundle-RequiredExecutionEnvironment: JavaSE-11`
- **build.properties**: `javacSource = 11`, `javacTarget = 11`
- **.settings/org.eclipse.jdt.core.prefs**: `compliance=11`, `source=11`, `target=11`

## 설정

### WebSocket 서버 연결
플러그인은 WebSocket을 통해 AXGentic Code 백엔드 서버와 통신합니다.

**기본 설정값:**
- 서버 URL: `ws://localhost:8080/chat`

**서버 URL 변경 방법:**
1. Eclipse 메뉴: `Window` → `Preferences`
2. `AXGentic Code` → `Server Settings` 선택
3. WebSocket URL 입력
4. `Apply and Close` 클릭

### Runtime 포트
- 기본적으로 IDE는 `http://127.0.0.1:8000`에 있는 Runtime과 통신합니다.
- 다른 포트를 사용하려면 `eclipse.ini`에 JVM 인자를 추가하세요.
  ```
  -Ddavis.runtime.port=9001
  ```
- 또는 환경 변수 `DAVIS_RUNTIME_PORT`로 지정할 수도 있습니다. 과거 Preference에 있던 포트 설정은 더 이상 필요하지 않습니다.

### 메뉴 구조
```
메뉴바 > DAVIS-C
  ├── 채팅창 열기 (Ctrl+Alt+D)
  └── 정보
```

## 개발 가이드

### IE11 호환성 유지
1. **JavaScript**: ES5
2. **Syntax Highlighting**: Highlight.js v9.18.5
3. **DOM API**: IE11 호환 메서드 사용

### Java 11 호환성 유지

### 새 기능 추가

**1. 새로운 WebSocket 메시지 타입 추가:**
```java
// 1. WebSocketMessage 빌더 패턴 사용
WebSocketMessage message = WebSocketMessage.builder()
    .kind("custom")              // 메시지 종류 (chat, workspace, system 등)
    .action("custom_action")     // 액션 타입
    .reqId(PluginUniqueId.createReqId())  // 고유 요청 ID
    .addData("key", "value")     // 데이터 추가
    .build();

// 2. MessageFactory로 직렬화 및 전송
String json = MessageFactory.serialize(message);
websocketManager.send(json);

// 3. MessageFactory에 변환 로직 추가 (필요 시)
// MessageFactory.toLegacyChatResponse()에 새 메시지 타입 처리 추가
case "custom/custom_action":
    response = convertCustomMessage(message);
    break;
```

**2. UI 확장점 추가:**
- `plugin.xml`에서 `org.eclipse.ui.commands` 확장점 추가
- Handler 클래스 작성 및 등록
- 메뉴/툴바 기여 설정

**3. 워크스페이스 이벤트 리스닝:**
```java
IResourceChangeListener listener = event -> {
    // 리소스 변경 처리
};
ResourcesPlugin.getWorkspace()
    .addResourceChangeListener(listener,
        IResourceChangeEvent.POST_CHANGE);
```

### API 사용 예시

**WebSocket 매니저 접근:**
```java
// ChatContentView 내에서
ChatWebSocketManager wsManager = this.getWebSocketManager();

// 또는 Registry를 통해
ChatWebSocketManager wsManager = DavisCodeUI.getPlugin()
    .getWebsocketManagerRegistry()
    .getOrCreate(chatSessionId);
```

**메시지 전송 (ChatContentView 내부):**
```java
// handleSendMessage 메서드 사용 (권장)
handleSendMessage("사용자 메시지");

// 또는 직접 WebSocket 매니저 사용
String reqId = this.websocketManager.sendChatMessageWithCurrentResource(
    message,
    currentResource,
    resourceRepository
);
```

**마크다운 파싱:**
```java
FlexmarkParser parser = new FlexmarkParser();
String html = parser.parse("# Hello\n```java\nSystem.out.println();\n```");
```

**워크스페이스 정보 수집:**
```java
WorkspaceMessageBuilder builder = new WorkspaceMessageBuilder();
WorkspaceInfo info = builder.buildWorkspaceInfo();
```

**JavaScript 실행 (ChatContentView 내부):**
```java
// Browser에 JavaScript 명령 실행
executeJavaScript("updateMessageContent('" + messageId + "', '" + content + "');");
```

## 배포 정보

### Feature 및 Update Site
이 플러그인은 다음 프로젝트들과 함께 배포됩니다:
- **Feature**: `davis-code-ide-feature` (상위 디렉터리)
- **Update Site**: `davis-code-ide-update` (상위 디렉터리)

자세한 배포 방법은 상위 디렉터리의 [README.md](../README.md)를 참조하세요.

## 라이선스

SKAX

## 문의

AXGentic Code 개발팀