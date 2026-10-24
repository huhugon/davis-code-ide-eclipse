# AXGentic Code — Eclipse Plugin

> [AXGentic Code](https://github.com/skccmygit/davis-code) 시스템의 Eclipse IDE 플러그인. Eclipse IDE에서 AI 기반 코딩 어시스턴트를 제공한다. Eclipse RCP 개발 구조에 따라 Plugin, Feature, Update Site로 구성된다.

정식 명칭: **AXGentic Wire SW Engineering Code (AXGentic Code)**. 메타 리포: [`davis-code`](https://github.com/skccmygit/davis-code). 시스템 개요: [`ARCHITECTURE.md`](https://github.com/skccmygit/davis-code/blob/main/ARCHITECTURE.md).

## 개요

AXGentic Code의 Eclipse IDE 플러그인은 Eclipse 환경에서 AI 기반 코딩 어시스턴트를 제공합니다. WebSocket을 통해 Runtime과 통신하며, SWT Browser 기반의 웹 인터페이스로 마크다운 기반 채팅 및 코드 조작 기능을 지원합니다.

## 기술 스택

### 현재 버전
- **Plugin Version**: `3.4.1.qualifier`
- **Feature Version**: `3.4.1.qualifier`
- **Update Site Version**: `3.4.1.qualifier` (site.xml — 빌드 시 qualifier가 타임스탬프로 대체됨)

### 의존성 및 도구
| 항목 | 버전 | 용도 |
|------|------|------|
| Java | 11 (JavaSE-11) | 플러그인 핵심 로직 |
| Tycho | 4.0.4 | Maven 기반 Eclipse 빌드 |
| Eclipse Repository | 2023-12 | 빌드 대상 플랫폼 |
| Eclipse RCP | 4.30 | 플러그인 프레임워크 |
| SWT/JFace | 3.30 | UI 컴포넌트 |
| Java-WebSocket | 1.5.3 | WebSocket 클라이언트 |
| Flexmark | 0.64.8 | 마크다운 → HTML 변환 |
| Jackson | 2.17.2 | JSON 직렬화/역직렬화 |
| Logback | 1.5.18 | 로깅 프레임워크 |
| Highlight.js | 9.18.5 | 코드 구문 강조 (IE11 호환) |
| JavaScript | ES5 | 웹 인터페이스 (IE11 호환) |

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

## 시작하기

### 사전 요구사항
- **Eclipse IDE**: Eclipse IDE for RCP and RAP Developers (2023-12 이상)
  - 빌드 대상 저장소: 2023-12
  - 권장 개발 버전: 2024-12
- **Java 개발 환경**:
  - 컴파일 타겟: JavaSE-11 (플러그인 MANIFEST.MF에서 엄격히 설정)
  - CI 빌드용: JDK 17
- **Git**: 소스 코드 클론 및 버전 관리

### 설치 및 실행

#### 1. 소스 코드 클론
```bash
git clone https://github.com/skccmygit/davis-code-ide-eclipse.git
cd davis-code-ide-eclipse
```

#### 2. Eclipse 워크스페이스 설정
1. Eclipse IDE 실행
2. 새 워크스페이스 생성 또는 기존 워크스페이스 사용
3. `File` → `Import` → `Existing Projects into Workspace` 선택
4. 프로젝트 폴더 선택 (최상위 디렉터리)
5. 세 개 프로젝트 모두 선택하여 임포트:
   - `davis-code-ide-plugin`
   - `davis-code-ide-feature`
   - `davis-code-ide-update`
6. `Window > Preferences > Java > Installed JREs`에서 JDK 11 이상 추가 및 연결

#### 3. 개발 테스트
```bash
# Eclipse PDE에서
1. davis-code-ide-plugin 프로젝트 우클릭
2. "Run As" → "Eclipse Application"
3. 새 Eclipse 인스턴스에서 플러그인 테스트
```

#### 4. Feature 빌드 및 설치

**Feature 빌드:**
```bash
# Eclipse PDE에서
1. davis-code-ide-feature 프로젝트 우클릭
2. "Export" → "Deployable features"
3. 배포 가능한 Feature JAR 생성
```

**Update Site 생성:**
```bash
# Eclipse PDE에서
1. davis-code-ide-update 프로젝트 우클릭
2. site.xml 파일 더블클릭하여 Site Editor 열기
3. "Build All" 버튼 클릭
4. Update Site 생성 완료
```

**설치 후 초기 설정:**
1. Eclipse 메뉴: `Window` → `Preferences`
2. `DAVIS Code` → `Server Settings` 선택
3. WebSocket URL 입력 (기본값: `ws://localhost:8080/chat`)
4. `Apply and Close` 클릭

### 사용자 설치 방법

#### 서버 업데이트 사이트로 설치

설치 절차, http 주소에 필요한 `eclipse.ini` 설정(`-Dp2.httpRule=allow`), "Contact all update sites during install" 체크 해제는 사용자 매뉴얼 "설치와 첫 연결"(관리 서버 `/guide/eclipse/start.html`, 원본은 davis-code-admin-frontend `guide/eclipse/start.md`)을 따른다.

dev·staging 은 https 업데이트 사이트 주소가 있다. 이 주소를 쓰면 `eclipse.ini` 설정이 필요 없다. 두 주소는 CloudFront WAF 허용 목록에 있는 네트워크에서만 열린다.

| 환경 | 업데이트 사이트 주소 |
|---|---|
| dev | `https://d27wb7f22epmgf.cloudfront.net/eclipse-update-site/` |
| staging | `https://d2vxxrtsfhbipw.cloudfront.net/eclipse-update-site/` |

#### Option 1: 로컬 빌드 Update Site를 통한 설치

1. Eclipse IDE에서 `Help` → `Install New Software` 선택
2. `Add Local...` 버튼 클릭
3. `davis-code-ide-update` 디렉터리 경로 선택
4. 목록에서 `AXGentic Code` 선택
5. 설치를 진행하고 Eclipse 재시작

#### Option 2: dropins 폴더를 통한 직접 설치

1. 빌드된 Feature JAR 파일을 `<Eclipse Home>/dropins/` 폴더에 복사
2. Eclipse 재시작
3. 자동으로 플러그인 설치됨

### Runtime 포트 설정

Eclipse Runtime은 기본적으로 `http://127.0.0.1:8000`에서 실행되는 Runtime 서버와 통신합니다. 다른 포트를 사용해야 하는 경우 다음 방법 중 하나를 선택하세요:

**방법 1: eclipse.ini 파일 수정 (권장)**
```
-Ddavis.runtime.port=9001
```
`eclipse.ini` 또는 제품의 `*.ini` 파일에 위 JVM 인자를 추가합니다.

**방법 2: 환경 변수 설정**
```bash
export DAVIS_RUNTIME_PORT=9001
eclipse
```
환경 변수 `DAVIS_RUNTIME_PORT`로 포트를 지정합니다.

이전 버전의 Preference 기반 포트 설정은 더 이상 필요하지 않습니다.

## 개발

### 빌드 명령

#### Maven/Tycho 기반 빌드
```bash
# 전체 빌드
mvn clean verify

# 특정 모듈만 빌드
mvn clean verify -pl davis-code-ide-plugin
```

#### Windows 로컬 빌드 스크립트
```bash
# build-local.cmd 실행 (선택 사항)
build-local.cmd
```

### 테스트
```bash
# CI와 동일한 방식으로 테스트
mvn clean verify
```

### 품질 게이트

빌드 전 확인사항:
- ✅ `MANIFEST.MF`: `Bundle-RequiredExecutionEnvironment: JavaSE-11`
- ✅ `build.properties`: `javacSource = 11`, `javacTarget = 11`
- ✅ `.settings/org.eclipse.jdt.core.prefs`: 모든 compiler 설정이 11
- ✅ Java 11 호환성 코드 (Text Blocks, Pattern Matching 등 사용 불가)
- ✅ IE11 호환 JavaScript (ES5, Arrow Functions 불가)

### 개발 가이드

세부 개발 가이드는 [플러그인 README](davis-code-ide-plugin/README.md)를 참조하세요.

**주요 내용:**
- 주요 컴포넌트 (ChatView, WebSocketManager, FlexmarkParser 등)
- API 사용 예시
- 새 기능 추가 방법
- IE11 및 Java 11 호환성 유지

### Feature 버전 변경

**버전 업데이트 절차:**

1. `davis-code-ide-feature/feature.xml` 파일 열기
2. 루트 요소의 `version` 속성 업데이트 (예: `3.4.1.qualifier` → `3.5.0.qualifier`)
3. 포함된 플러그인의 버전도 일치하도록 업데이트
4. 파일 저장

**예시:**
```xml
<feature
    id="com.skax.davis.feature"
    label="AXGentic Code"
    version="3.5.0.qualifier"
    provider-name="SKAX">
  <plugin
      id="com.skax.davis.ui"
      download-size="0"
      install-size="0"
      version="3.5.0.qualifier"
      unpack="false"/>
</feature>
```

**새 플러그인 추가:**
```xml
<feature id="com.skax.davis.feature" version="3.5.0.qualifier">
  <plugin
      id="com.skax.davis.ui"
      download-size="0"
      install-size="0"
      version="3.5.0.qualifier"
      unpack="false"/>
  <!-- 새 플러그인 추가 -->
  <plugin
      id="com.skax.davis.new"
      download-size="0"
      install-size="0"
      version="3.5.0.qualifier"
      unpack="false"/>
</feature>
```

### Update Site 갱신

Update Site를 재빌드하여 최신 Feature를 배포합니다:

1. Eclipse PDE에서 `davis-code-ide-update/site.xml` 파일 열기
2. Site Editor에서 feature 요소의 버전을 최신 버전으로 업데이트
3. `Build All` 버튼 클릭
4. `features/` 및 `plugins/` 폴더가 최신 JAR로 갱신됨 확인
5. Update Site 전체를 웹서버에 업로드 (원격 배포 시)

**site.xml 예시:**
```xml
<?xml version="1.0" encoding="UTF-8"?>
<site>
   <description name="AXGentic Code Update Site" url="http://www.example.com/updatesite/">
      Update site for AXGentic Code - AI-powered coding assistant for Eclipse IDE.
   </description>
   <!-- 버전은 feature.xml과 동일하게 qualifier로 기재 — Build All 시 타임스탬프로 대체됨 -->
   <feature url="features/com.skax.davis.feature_3.4.1.qualifier.jar" 
            id="com.skax.davis.feature" version="3.4.1.qualifier">
      <category name="axgentic-wire"/>
   </feature>
   <category-def name="axgentic-wire" label="AXGentic Wire">
      <description>
         AI-powered coding assistant tools for Eclipse IDE
      </description>
   </category-def>
</site>
```

> **주의**: Tycho 빌드 시 `qualifier`는 자동으로 타임스탐프(예: `202607031000`)로 대체됩니다.

## 프로젝트 구조

### 최상위 디렉터리 구조

```
davis-code-ide-eclipse/
├── .github/                        # GitHub CI/CD 설정
│   └── workflows/                  # GitHub Actions 워크플로우
├── .mvn/                           # Maven wrapper
├── davis-code-ide-plugin/          # 메인 플러그인 프로젝트
│   ├── src/main/java/              # Java 소스 코드
│   ├── web/                        # 웹 리소스 (HTML, CSS, JS)
│   ├── icons/                      # UI 아이콘
│   ├── lib/                        # 외부 라이브러리 JAR 파일
│   ├── META-INF/MANIFEST.MF        # OSGi 매니페스트
│   ├── build.properties            # PDE 빌드 설정
│   ├── plugin.xml                  # Eclipse 플러그인 확장점
│   └── README.md                   # 플러그인 상세 문서
├── davis-code-ide-feature/         # Feature 정의 프로젝트
│   ├── feature.xml                 # Feature 설정
│   └── feature.png                 # Feature 아이콘
├── davis-code-ide-update/          # Update Site 프로젝트
│   └── site.xml                    # Update Site 설정
├── pom.xml                         # 부모 POM (Tycho 설정)
├── mvnw.cmd                        # Maven wrapper (Windows)
├── build-local.cmd                 # 로컬 빌드 스크립트
└── README.md                       # 이 파일
```

### 프로젝트 컴포넌트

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
- **버전**: `3.4.1.qualifier`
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

### 주요 파일 설명

| 파일 | 목적 |
|------|------|
| `plugin.xml` | Eclipse 확장점 정의 (views, handlers, preferences) |
| `META-INF/MANIFEST.MF` | OSGi 번들 메타데이터 및 의존성 선언 |
| `build.properties` | PDE 빌드 설정 (javacSource, javacTarget) |
| `feature.xml` | Feature 정의 및 포함 플러그인 목록 |
| `site.xml` | Update Site 구조 및 카테고리 정의 |
| `pom.xml` | Maven/Tycho 부모 POM 설정 |

## 🎯 호환성 및 기술 제약사항

### 플랫폼 호환성

| 컴포넌트 | 최소 버전 | 권장 버전 | 제약사항 |
|---------|----------|----------|---------|
| Eclipse IDE | 2021-03 (4.19, Windows), 2021-12 (4.22, macOS Apple Silicon) | 2023-12 이상 | 빌드 저장소는 2023-12. Windows 2020-03~2020-12 는 채팅 화면이 IE 엔진으로 떠 쓸 수 없고, macOS 2021-09 이하는 x86_64 판이라 서버에서 런타임을 설치할 수 없다(실측 2026-10). 2023-06 이상은 http 업데이트 사이트 설치에 `-Dp2.httpRule=allow` 가 필요하다 |
| Java 컴파일 타겟 | 11 | 11 | JavaSE-11 엄수 (상위 버전 기능 사용 불가) |
| CI 빌드 JDK | 11 | 17 | 빌드 환경에서 JDK 17 사용 |
| OS | Windows | Windows 10+ | SWT Browser가 IE11 엔진 사용 |
| WebSocket Server | N/A | N/A | DAVIS Code Runtime 서버 필요 |

### 지원 플랫폼

빌드 저장소(Eclipse 2023-12)에 정의된 지원 OS/아키텍처:

| OS | 아키텍처 | 상태 |
|------|---------|------|
| Windows | x86_64 | ✅ |
| Linux | x86_64 | ✅ |
| macOS | x86_64 | ✅ |
| macOS | aarch64 (Apple Silicon) | ✅ |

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

## CI/CD

### 빌드 파이프라인

- **CI 워크플로우**: `.github/workflows/plugin-ci.yml`
- **빌드 도구**: Maven + Tycho
- **테스트 명령**: `mvn clean verify`
- **타겟 플랫폼**: Eclipse 2023-12 (p2 저장소)
- **CI 빌드 JDK**: JDK 17

### 배포 전략

**로컬 배포 (개발 단계):**
```bash
# Update Site 생성
mvn clean verify

# 생성된 Update Site 위치
davis-code-ide-update/target/repository/
```

**원격 배포 (운영 환경):**
- Update Site 전체를 웹서버에 업로드
- Eclipse IDE의 `Help → Install New Software`에서 URL 추가
- 사용자가 플러그인 설치 및 업데이트

### 배포 워크플로우

전체 배포 프로세스는 4단계로 진행됩니다:

```
┌─────────────────────────────────────────────────────────────┐
│ 1. 개발 & 테스트                                              │
│    - davis-code-ide-plugin 코드 작성                        │
│    - Run As > Eclipse Application으로 테스트               │
└─────────────────────────────────────────────────────────────┘
                            ↓
┌─────────────────────────────────────────────────────────────┐
│ 2. 버전 업데이트                                              │
│    - plugin/MANIFEST.MF 버전 변경                           │
│    - feature/feature.xml 버전 동기화                        │
│    - update/site.xml feature 버전 동기화                    │
└─────────────────────────────────────────────────────────────┘
                            ↓
┌─────────────────────────────────────────────────────────────┐
│ 3. 빌드                                                      │
│    - mvn clean verify (전체 빌드)                           │
│    - Feature JAR 및 Update Site 생성                       │
└─────────────────────────────────────────────────────────────┘
                            ↓
┌─────────────────────────────────────────────────────────────┐
│ 4. 배포                                                      │
│    - 로컬: Update Site 디렉터리 공유                        │
│    - 원격: 웹서버에 Update Site 전체 업로드                 │
└─────────────────────────────────────────────────────────────┘
```

### 배포 체크리스트

배포 전 확인사항:

- [ ] **버전 동기화**: Plugin, Feature, Update Site 버전 일치
- [ ] **Semantic Versioning**: major.minor.patch 형식 준수
- [ ] **빌드 성공**: `mvn clean verify` 무오류 완료
- [ ] **Java 11 호환성**: MANIFEST.MF의 JavaSE-11 확인
  ```
  Bundle-RequiredExecutionEnvironment: JavaSE-11
  ```
- [ ] **IE11 JavaScript 호환성**: ES5 문법만 사용 확인
  - Arrow functions (`=>`) 불가
  - const/let 변수 선언 불가
  - Promise 사용 불가
- [ ] **코드 하이라이팅**: Highlight.js v9.18.5 고정 확인
- [ ] **Update Site 구조**: features/, plugins/ 폴더 생성 확인

### 버전 관리

- **버전 형식**: `major.minor.patch.qualifier` (예: `3.4.1.qualifier`)
- **버전 동기화**: plugin/feature/update 세 프로젝트 버전을 일치시킬 것
- **빌드 시**: qualifier가 자동으로 타임스탬프로 대체됨 (Tycho)
  - 예: `3.4.1.qualifier` → `3.4.1.202607031000` (빌드 시간 기반)

## 📚 관련 문서

- 메타 리포: [`davis-code`](https://github.com/skccmygit/davis-code)
- 시스템 아키텍처: [`ARCHITECTURE.md`](https://github.com/skccmygit/davis-code/blob/main/ARCHITECTURE.md)
- Git Flow: [`docs/conventions/git-flow.md`](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/git-flow.md)
- ADR: [`docs/design-docs/adr/`](https://github.com/skccmygit/davis-code/tree/main/docs/design-docs/adr)
- 외부 IDE 통합 spec: [`docs/conventions/external-ide-integration.md`](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/external-ide-integration.md)
- 외부 Eclipse 플러그인 예제: [`docs/conventions/eclipse-external-plugin-example.md`](https://github.com/skccmygit/davis-code/blob/main/docs/conventions/eclipse-external-plugin-example.md)

## 📄 라이선스

SK AX 내부 자산. 정식 명칭: AXGentic Wire SW Engineering Code.

