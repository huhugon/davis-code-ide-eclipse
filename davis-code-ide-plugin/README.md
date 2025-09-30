# DAVIS Code IDE Plugin for Eclipse

DAVIS Code는 Eclipse IDE에서 AI 기반 코딩 어시스턴트를 제공하는 플러그인입니다.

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
- **Eclipse IDE**: 2020-09 (4.17) 이상
- **Java**: JDK 11 이상
- **브라우저**: SWT Browser (IE11 호환)

## 프로젝트 구조

```
davis-code-ide-plugin/
├── src/main/java/com/skax/davis/
│   ├── ui/
│   │   ├── chat/               # 채팅 관련 기능
│   │   │   ├── message/        # 메시지 모델
│   │   │   ├── protocol/       # WebSocket 프로토콜
│   │   │   ├── service/        # 서비스 레이어
│   │   │   ├── util/           # 유틸리티 (Flexmark 파서)
│   │   │   ├── view/           # UI 뷰
│   │   │   └── workspace/      # 워크스페이스 통합
│   │   ├── handler/            # 명령 핸들러
│   │   ├── listener/           # 이벤트 리스너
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
- 메인 채팅 UI 구현 (SWT Browser 기반)
- JavaScript 브리지를 통한 Eclipse-웹 통신
- IE11 호환 브라우저 컴포넌트 사용
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/view/ChatView.java`

### ChatWebSocketManager
- WebSocket 연결 관리
- 메시지 송수신 처리
- 스트리밍 응답 처리
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java`

### FlexmarkParser
- 마크다운 → HTML 변환
- GitHub Flavored Markdown 지원
- 스트리밍 중 incomplete 코드 블록 처리
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/util/FlexmarkParser.java`

### WorkspaceMessageBuilder
- Eclipse 워크스페이스 정보 수집
- 프로젝트 메타데이터 추출
- 파일 경로: `src/main/java/com/skax/davis/ui/chat/workspace/WorkspaceMessageBuilder.java`

### 웹 인터페이스 (IE11 호환)
- **HTML/CSS/JS**: ES5 JavaScript
- **코드 하이라이팅**: Highlight.js v9.18.5
- 파일 경로: `web/`

## 기술 스택

### Java
- **Java 11** (JavaSE-11)
- **OSGi/Eclipse RCP** - 플러그인 프레임워크
- **SWT/JFace** - UI 컴포넌트
- **Flexmark 0.64.8** - 마크다운 파싱
- **Jackson 2.17.2** - JSON 처리
- **Java-WebSocket 1.5.3** - WebSocket 클라이언트

### Web
- **JavaScript ES5** - IE11 호환
- **Highlight.js v9.18.5** - 코드 syntax highlighting (IE11 호환)
- **CSS3** - GitHub Dark 테마
- **SWT Browser** - IE11 렌더링 엔진

## 개발 환경
- **Eclipse IDE for RCP and RAP Developers** (2020-09 이상 권장)
- **JDK 11** 이상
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

### 메뉴 구조
```
메뉴바 > DAVIS-C
  ├── 채팅창 열기
  └── 정보
```

## 개발 가이드

### IE11 호환성 유지
1. **JavaScript**: ES5만 사용 (var, function, no arrow functions)
2. **Syntax Highlighting**: Highlight.js v9.18.5 사용 (v10+ 사용 금지)
3. **DOM API**: IE11 호환 메서드만 사용
   - ✅ `parentNode.removeChild()`
   - ❌ `element.remove()`
   - ✅ `indexOf() === 0`
   - ❌ `startsWith()`

### Java 11 호환성 유지
1. **Text Blocks 금지** (Java 15+)
2. **var 키워드 사용 가능**
3. **Pattern Matching 금지** (Java 16+)
4. **Records 금지** (Java 16+)

### 새 기능 추가
1. 적절한 패키지에 클래스 생성
2. 필요시 `plugin.xml`에 확장점 추가
3. UI 관련 기능은 `ChatView`와 연동
4. WebSocket 메시지는 `MessageFactory` 활용

## 라이선스

SKAX

## 문의

DAVIS Code 개발팀