# DAVIS Code IDE Eclipse Plugin Project

DAVIS Code는 Eclipse IDE에서 AI 기반 코딩 어시스턴트를 제공하는 플러그인 프로젝트입니다. Eclipse RCP 개발 구조에 따라 Plugin, Feature, Update Site로 구성되어 있습니다.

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
- **버전**: `1.0.0.qualifier`
- **포함 플러그인**: `com.skax.davis.ui`
- **역할**: 플러그인의 라이선스, 설명, 의존성 정보 관리

### 3. davis-code-ide-update
**Update Site 프로젝트** - Eclipse 플러그인 배포 사이트

- **카테고리**: `davis.code`
- **역할**:
  - Feature를 설치 가능한 형태로 패키징
  - Eclipse IDE의 "Install New Software" 기능과 연동
  - 플러그인 업데이트 및 배포 관리

## 🛠️ 개발 환경 설정

### 필수 요구사항
- **Eclipse IDE**: Eclipse IDE for RCP and RAP Developers (2020-09 이상)
- **Java**: JDK 11 이상
- **PDE**: Plug-in Development Environment

### 워크스페이스 설정
1. Eclipse IDE 실행
2. 새 워크스페이스 생성 또는 기존 워크스페이스 사용
3. 프로젝트 임포트: `File` → `Import` → `Existing Projects into Workspace`
4. 세 개 프로젝트 모두 선택하여 임포트
5. **Window > Preferences > Java > Installed JREs**에서 JDK 11 추가 및 연결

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

### Option 1: Update Site를 통한 설치
1. Eclipse IDE에서 `Help` → `Install New Software`
2. `Add Local...` 선택
3. davis-code-ide-update 디렉터리 경로 지정
4. DAVIS Code 선택하여 설치

### Option 2: 직접 설치
1. Feature JAR 파일을 Eclipse dropins 폴더에 복사
2. Eclipse 재시작

## 🔧 개발 가이드

### 플러그인 수정 시
1. `davis-code-ide-plugin` 프로젝트에서 소스 코드 수정
2. `plugin.xml`에서 확장점 설정 업데이트
3. `MANIFEST.MF`에서 의존성 관리

### Feature 업데이트 시
1. `feature.xml`에서 버전 정보 업데이트
2. 새 플러그인 추가 시 `<plugin>` 엘리먼트 추가
3. 설명 및 라이선스 정보 업데이트

### Update Site 갱신 시
1. `site.xml`에서 Feature 버전 업데이트
2. "Build All"로 새 Update Site 생성

## 📚 주요 파일 설명

| 파일 | 목적 | 위치 |
|------|------|------|
| `plugin.xml` | Eclipse 확장점 정의 | davis-code-ide-plugin/ |
| `MANIFEST.MF` | OSGi 번들 메타데이터 | davis-code-ide-plugin/META-INF/ |
| `build.properties` | PDE 빌드 설정 (javacSource, javacTarget) | davis-code-ide-plugin/ |
| `feature.xml` | Feature 정의 및 설정 | davis-code-ide-feature/ |
| `site.xml` | Update Site 구조 정의 | davis-code-ide-update/ |

## 🎯 호환성 매트릭스

| 컴포넌트 | 최소 버전 | 권장 버전 | 비고 |
|---------|----------|----------|------|
| Eclipse IDE | 2020-09 (4.17) | 2024-12 | SWT Browser IE11 지원 |
| JDK | 11 | 11 | JavaSE-11 준수 |
| SWT Browser | IE11 | IE11 | Windows 환경 |
| JavaScript | ES5 | ES5 | IE11 호환 |
| Highlight.js | v9.18.5 | v9.18.5 | IE11 마지막 지원 버전 |

## 🚀 배포 워크플로우

1. **개발 완료** → 플러그인 코드 완성
2. **테스트** → Eclipse Application으로 기능 검증
3. **빌드** → Feature 및 Update Site 생성
4. **배포** → Update Site를 웹서버에 업로드 또는 로컬 배포

## 📄 라이선스

SKAX

## 📞 문의

DAVIS Code 개발팀

