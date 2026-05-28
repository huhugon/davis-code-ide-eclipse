# AXGentic Code — Eclipse Plugin

> [AXGentic Code](https://github.com/skccmygit/davis-code) 시스템의 Eclipse IDE 플러그인. Eclipse IDE에서 AI 기반 코딩 어시스턴트를 제공한다. Eclipse RCP 개발 구조에 따라 Plugin, Feature, Update Site로 구성된다.

정식 명칭: **AXGentic Wire SW Engineering Code (AXGentic Code)**. 메타 리포: [`davis-code`](https://github.com/skccmygit/davis-code). 시스템 개요: [`ARCHITECTURE.md`](https://github.com/skccmygit/davis-code/blob/main/ARCHITECTURE.md).

## 📌 현재 버전

- **Plugin Version**: `3.2.0.qualifier`
- **Feature Version**: `3.2.0.qualifier`
- **최소 Eclipse 버전**: 2020-09 (4.17)

## 🎯 주요 기능 (사용자 관점)

### AI 코딩 어시스턴트
- 실시간 AI 채팅으로 코딩 질문 및 코드 생성
- 마크다운 및 코드 syntax highlighting 지원
- 스트리밍 응답으로 빠른 피드백
- 컨텍스트 기반 프로젝트 정보 자동 전송

### 코드 작업 도구
- **코드 복사**: 채팅에서 제공된 코드를 클립보드로 복사
- **코드 삽입**: 활성 에디터에 코드 직접 삽입
- **코드 비교(Diff)**: 기존 코드와 AI 제안 코드 비교
- **새 파일 생성**: AI가 제안한 코드로 새 파일 생성

### Eclipse 워크스페이스 통합
- 프로젝트 구조 자동 인식
- Java 클래스패스 및 의존성 정보 수집
- 프로젝트 변경사항 실시간 동기화

## 🏗️ 프로젝트 구조

```
davis-code-ide-eclipse/
├── davis-code-ide-plugin/          # 메인 플러그인 프로젝트
│   ├── src/main/java/              # Java 소스 코드
│   ├── web/                        # 웹 리소스 (HTML, CSS, JS)
│   ├── icons/                      # UI 아이콘
│   ├── lib/                        # 외부 라이브러리 JAR 파일
│   ├── plugin.xml                  # Eclipse 플러그인 설정
│   ├── META-INF/MANIFEST.MF        # OSGi 매니페스트
│   └── build.properties            # PDE 빌드 설정
├── davis-code-ide-feature/         # Feature 정의
│   ├── feature.xml                 # Feature 설정
│   └── feature.png                 # Feature 아이콘
└── davis-code-ide-update/          # Update Site
    └── site.xml                    # Update Site 설정
```

## 📦 프로젝트 컴포넌트

### 1. davis-code-ide-plugin
**메인 플러그인 프로젝트** - AI 코딩 어시스턴트의 핵심 기능을 포함

- **ID**: `com.skax.davis.ui`
- **주요 기능**:
  - WebSocket 기반 AI 채팅 인터페이스
  - 코드 복사, 삽입, 비교(Diff) 도구
  - Eclipse 워크스페이스 동기화
- **기술 스택**:
  - Java 11 (JavaSE-11)
  - Flexmark 0.64.8 (마크다운 파싱)
  - Highlight.js v9.18.5 (IE11 호환 코드 하이라이팅)
  - JavaScript ES5 (IE11 호환)

### 2. davis-code-ide-feature
**Feature 정의 프로젝트** - 플러그인을 배포 가능한 단위로 그룹화

- **ID**: `com.skax.davis.feature`
- **버전**: `2.0.0.qualifier`
- **포함 플러그인**: `com.skax.davis.ui`
- **역할**: 플러그인의 라이선스, 설명, 의존성 정보 관리

### 3. davis-code-ide-update
**Update Site 프로젝트** - Eclipse 플러그인 배포 사이트

- **카테고리**: `davis.code`
- **역할**:
  - Feature를 설치 가능한 형태로 패키징
  - Eclipse IDE의 "Install New Software" 기능과 연동
  - 플러그인 업데이트 및 배포 관리

## 🔗 프로젝트 간 의존성

```
davis-code-ide-update (Update Site)
    │
    └─── references ───> davis-code-ide-feature
                              │
                              └─── includes ───> com.skax.davis.ui (Plugin)
```

**의존성 흐름:**
1. **Plugin** (`com.skax.davis.ui`): 핵심 기능 구현
2. **Feature** (`com.skax.davis.feature`): Plugin을 하나의 설치 단위로 그룹화
3. **Update Site**: Feature를 Eclipse 설치 가능한 형태로 제공

**수정 시 주의사항:**
- Plugin 버전 변경 시 → Feature의 plugin 참조도 업데이트 필요
- Feature 버전 변경 시 → Update Site의 feature 참조도 업데이트 필요
- 세 프로젝트의 버전을 동기화하여 관리하는 것을 권장

## 🛠️ 개발 환경 설정

### 필수 요구사항
- **Eclipse IDE**: Eclipse IDE for RCP and RAP Developers (2024-12)
- **Java**: JDK 11 이상
- **PDE**: Plug-in Development Environment

### 워크스페이스 설정
1. Eclipse IDE 실행
2. 새 워크스페이스 생성 또는 기존 워크스페이스 사용
3. 프로젝트 임포트: `File` → `Import` → `Existing Projects into Workspace`
4. 세 개 프로젝트 모두 선택하여 임포트
5. **Window > Preferences > Java > Installed JREs**에서 JDK 11 이상 추가 및 연결

## 🔨 빌드 및 배포

### 1. 개발 테스트
```bash
# Eclipse PDE에서
1. davis-code-ide-plugin 프로젝트 우클릭
2. "Run As" → "Eclipse Application"
3. 새 Eclipse 인스턴스에서 플러그인 테스트
```

### 2. Feature 빌드
```bash
# Eclipse PDE에서
1. davis-code-ide-feature 프로젝트 우클릭
2. "Export" → "Deployable features"
3. 배포 가능한 Feature JAR 생성
```

**빌드 전 확인사항:**
- ✅ `MANIFEST.MF`: `Bundle-RequiredExecutionEnvironment: JavaSE-11`
- ✅ `build.properties`: `javacSource = 11`, `javacTarget = 11`
- ✅ `.settings/org.eclipse.jdt.core.prefs`: 모든 compiler 설정이 11

### 3. Update Site 생성
```bash
# Eclipse PDE에서
1. davis-code-ide-update 프로젝트 우클릭
2. site.xml 파일 더블클릭하여 Site Editor 열기
3. "Build All" 버튼 클릭
4. Update Site 생성 완료
```

## 📥 설치 방법

### Option 1: Update Site를 통한 설치 (권장)

1. Eclipse IDE에서 `Help` → `Install New Software`
2. `Add Local...` 선택
3. davis-code-ide-update 디렉터리 경로 지정
4. DAVIS Code 선택하여 설치
5. Eclipse 재시작

### Option 2: 직접 설치

1. Feature JAR 파일을 Eclipse dropins 폴더에 복사
2. Eclipse 재시작

### 설치 후 초기 설정

**WebSocket 서버 연결:**
1. Eclipse 메뉴: `Window` → `Preferences`
2. `DAVIS Code` → `Server Settings` 선택
3. WebSocket URL 입력 (기본값: `ws://localhost:8080/chat`)
4. `Apply and Close` 클릭

**Runtime 포트 변경 (선택 사항)**
- 기본 포트는 `8000`입니다. 특별히 다른 포트를 사용해야 한다면 `eclipse.ini`(또는 제품의 `*.ini`)에 아래 JVM 인자를 추가하세요.
  ```
  -Ddavis.runtime.port=9001
  ```
- 또는 동일한 값을 환경 변수 `DAVIS_RUNTIME_PORT`로 지정할 수도 있습니다. 예전 Preference 값은 더 이상 편집할 필요가 없습니다.

**플러그인 사용:**
- 메뉴바: `DAVIS-C` → `채팅창 열기` (또는 `Ctrl+Alt+D`)
- ChatView 하단에서 서버 연결 상태 확인

자세한 기능 설명 및 개발 가이드는 [플러그인 README](davis-code-ide-plugin/README.md)를 참조하세요.

## 🔧 개발 가이드

### 플러그인 코드 개발

플러그인 소스 코드 수정, API 사용법, IE11/Java11 호환성 가이드 등 세부 개발 가이드는 [플러그인 README](davis-code-ide-plugin/README.md)를 참조하세요.

**주요 내용:**
- 주요 컴포넌트 (ChatView, WebSocketManager, FlexmarkParser 등)
- API 사용 예시
- 새 기능 추가 방법
- IE11 및 Java 11 호환성 유지

### Feature 업데이트

**버전 변경:**
1. `davis-code-ide-feature/feature.xml` 열기
2. `version` 속성 업데이트 (예: `2.0.0.qualifier` → `2.1.0.qualifier`)
3. 플러그인 참조의 버전도 함께 업데이트

**새 플러그인 추가:**
```xml
<feature id="com.skax.davis.feature" version="2.0.0.qualifier">
  <plugin
      id="com.skax.davis.ui"
      download-size="0"
      install-size="0"
      version="0.0.0"
      unpack="false"/>
  <!-- 새 플러그인 추가 -->
  <plugin
      id="com.skax.davis.new"
      download-size="0"
      install-size="0"
      version="0.0.0"
      unpack="false"/>
</feature>
```

### Update Site 갱신

1. `davis-code-ide-update/site.xml` 열기
2. Feature 버전 업데이트
3. Site Editor에서 "Build All" 클릭
4. 생성된 `features/`, `plugins/` 폴더 확인

## 📚 주요 파일 설명

| 파일 | 목적 | 위치 |
|------|------|------|
| `plugin.xml` | Eclipse 확장점 정의 | davis-code-ide-plugin/ |
| `MANIFEST.MF` | OSGi 번들 메타데이터 | davis-code-ide-plugin/META-INF/ |
| `build.properties` | PDE 빌드 설정 (javacSource, javacTarget) | davis-code-ide-plugin/ |
| `feature.xml` | Feature 정의 및 설정 | davis-code-ide-feature/ |
| `site.xml` | Update Site 구조 정의 | davis-code-ide-update/ |

## 🎯 호환성 및 기술 제약사항

### 플랫폼 호환성

| 컴포넌트 | 최소 버전 | 권장 버전 | 제약사항 |
|---------|----------|----------|---------|
| Eclipse IDE | 2020-09 (4.17) | 2024-12 | RCP 플랫폼 필요 |
| JDK | 11 | 11 | JavaSE-11 엄수 (상위 버전 기능 사용 불가) |
| OS | Windows | Windows 10+ | SWT Browser가 IE11 엔진 사용 |
| WebSocket Server | N/A | N/A | DAVIS Code Runtime 서버 필요 |

### 기술 제약사항

**Java:**
- Text Blocks 사용 불가 (Java 15+)
- Pattern Matching 사용 불가 (Java 16+)
- Records 사용 불가 (Java 16+)
- var 키워드 사용 가능 (Java 11+)

**JavaScript:**
- ES5만 사용 (Arrow functions, const/let, Promise 등 사용 불가)
- Highlight.js v9.18.5 고정 (IE11 마지막 지원 버전)
- IE11 호환 DOM API만 사용

**이유:** Windows 환경의 망분리 등의 제약사항에 따라, SWT Browser가 IE11 렌더링 엔진을 사용

## 🚀 배포 워크플로우

### 전체 프로세스

```
1. 개발 & 테스트
   └─> davis-code-ide-plugin에서 코드 작성
   └─> Run As > Eclipse Application으로 테스트

2. 버전 업데이트
   └─> plugin/MANIFEST.MF에서 버전 변경
   └─> feature/feature.xml에서 버전 동기화
   └─> update/site.xml에서 feature 버전 동기화

3. 빌드
   └─> Feature Export: Deployable features
   └─> Update Site Build: Build All

4. 배포
   └─> 로컬 배포: Update Site 경로 공유
   └─> 원격 배포: 웹서버에 Update Site 업로드
```

### 상세 단계

**1. 개발 및 테스트**
- 플러그인 코드 작성 및 수정
- `Run As → Eclipse Application`으로 새 Eclipse 인스턴스에서 테스트
- 기능 동작 확인 및 버그 수정

**2. 버전 관리**
- 세 프로젝트의 버전을 동기화
- Semantic Versioning 준수 (major.minor.patch)
- qualifier는 빌드 시 자동으로 타임스탬프로 대체

**3. 품질 검증**
- Java 11 호환성 확인
- IE11 JavaScript 호환성 확인
- 빌드 에러 없음 확인

**4. 배포**
- **로컬 배포**: Update Site 디렉터리 경로를 다른 개발자와 공유
- **원격 배포**: 웹서버에 Update Site 전체 디렉터리 업로드
- **사용자 설치**: `Help → Install New Software`에서 URL 추가

## 📚 관련 문서

- 메타 리포: [`davis-code`](https://github.com/skccmygit/davis-code)
- 시스템 아키텍처: [`ARCHITECTURE.md`](https://github.com/skccmygit/davis-code/blob/main/ARCHITECTURE.md)
- Git Flow: [`docs/conventions/git-flow.md`](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/git-flow.md)
- ADR: [`docs/design-docs/adr/`](https://github.com/skccmygit/davis-code/tree/main/docs/design-docs/adr)
- 외부 IDE 통합 spec: [`docs/conventions/external-ide-integration.md`](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/external-ide-integration.md)
- 외부 Eclipse 플러그인 예제: [`docs/conventions/eclipse-external-plugin-example.md`](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/eclipse-external-plugin-example.md)

## 📄 라이선스

SK AX 내부 자산. 정식 명칭: AXGentic Wire SW Engineering Code.

