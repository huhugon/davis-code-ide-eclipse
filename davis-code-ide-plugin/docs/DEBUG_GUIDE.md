# Eclipse Plugin Debug 설정 및 실행 가이드

## 목차
1. [디렉토리 구조](#1-디렉토리-구조)
2. [Target Platform 설정](#2-target-platform-설정)
3. [Debug Configuration 생성 및 설정](#3-debug-configuration-생성-및-설정)
4. [Debug 실행](#4-debug-실행)
5. [트러블슈팅](#5-트러블슈팅)

---

## 1. Target Platform (Debugging Runtime Eclipse 환경) 디렉토리 구조

### 1.1 전체 구조 개요

```
d:/davis-c_target/                    # Target Platform 및 Workspace 루트
├── eclipse/                              # Eclipse Java IDE (Target Platform: 2024-12)
└── workspace/                            # Debug 실행 시 사용되는 Target Workspace
    └── .metadata/                        # workspace metadata resource
```

---

## 2. Target Platform 설정

### 2.1 Target Platform이란?

**Target Platform**은 Eclipse 플러그인이 실행될 **대상 환경**을 정의합니다.

- **개발 환경 (IDE)**: 플러그인 코드를 작성하는 Eclipse
- **Target Platform**: 개발한 플러그인이 실제로 실행될 Eclipse 환경
- 별다른 실행조건이 없는 경우는 clean버전의 **Eclipse 배포본**을 다운로드 받아 사용

#### 왜 필요한가?
1. **의존성 해결**: 플러그인이 필요로 하는 다른 플러그인들을 참조
2. **컴파일 타임 체크**: 빌드 시 올바른 API 사용 여부 검증
3. **버전 관리**: 여러 Eclipse 버전에 대해 테스트 가능
4. **격리된 환경**: 개발 환경과 실행 환경 분리

### 2.2 Target Platform 종류

#### Running Platform (현재 실행 중인 Eclipse)
- 장점: 설정 불필요, 빠른 시작
- 단점: 개발 환경과 실행 환경이 동일, 의존성 충돌 가능

#### Custom Target Platform (별도 Eclipse 설치)
- 장점: 격리된 환경, 버전별 테스트 가능, 깔끔한 의존성 관리
- 단점: 초기 설정 필요
- **설정**: `D:\davis-c_target\eclipse` 사용

---

### 2.3 Target Platform 설정 단계

#### Step 1: Preferences 열기
**Window** → **Preferences** (또는 MacOS에서 **Eclipse** → **Preferences**)

#### Step 2: Target Platform 메뉴 이동
좌측 트리에서:
```
Plug-in Development
  └─ Target Platform
```

#### Step 3: 새 Target Platform 추가

![Target Platform Settings](preference.png)

**3-1. Add 버튼 클릭**
- 우측 상단의 **Add...** 버튼 클릭

**3-2. Target Definition 유형 선택**
- **Nothing: Start with an empty target definition** 선택
- 또는 **Default: Default target for the running platform**
- **Next** 클릭

**3-3. Target Platform 이름 설정**
```
Name: 2024-12
```

**3-4. Add Content - Directory 추가**
- **Add...** 버튼 클릭
- **Directory** 선택 → **Next**
- **Browse...** 클릭하여 디렉토리 선택:
  ```
  D:\davis-c_target\eclipse
  ```
- **Finish** 클릭

**3-5. 플러그인 확인**
Location 정보 확인:
```
D:\davis-c_target\eclipse - D:\davis-c_target\eclipse 527 plug-ins available
```

**3-6. Finish**
- **Finish** 버튼으로 Target Definition 생성 완료

#### Step 4: Target Platform 활성화

Target Definitions 목록에서:
- ☑ **2024-12** 체크박스 선택
- 또는 선택 후 **Set as Target Platform** 버튼 클릭
- **(Active)** 표시 확인

#### Step 5: 적용 및 재빌드

- **Apply and Close** 버튼 클릭
- Eclipse가 자동으로 workspace를 재빌드합니다
  - 진행률: **"Reloading target definition"** 표시
  - 시간: 수십 초 ~ 몇 분 (플러그인 수에 따라)

---

### 2.4 Target Platform 버튼 설명

| 버튼 | 기능 |
|------|------|
| **Add...** | 새 Target Platform 추가 |
| **Edit...** | 선택된 Target Platform 수정 |
| **Remove** | 선택된 Target Platform 삭제 |
| **Reload...** | Target Platform 재로드 (변경사항 반영) |
| **Share...** | Target Definition 파일로 저장하여 팀 공유 |

**Reload 버튼 사용 시기:**
- Target Platform 디렉토리에 새 플러그인 추가 시
- 플러그인 버전 업데이트 시
- 플러그인 목록이 정상적으로 로드되지 않을 때

---

### 2.5 여러 버전 관리

스크린샷처럼 여러 Eclipse 버전을 Target Platform으로 관리 가능:

```
☑ 2024-12 (Active)          # Eclipse 2024-12
  2022-12                   # Eclipse 2022-12
  2020-09                   # Eclipse 2020-09
  2020-03                   # Eclipse 2020-03
  2019-03                   # Eclipse 2019-03
  2018-09                   # Eclipse 2018-09
  Running Platform          # 현재 실행 중인 Eclipse
```

**사용법:**
1. 각 버전별로 별도 디렉토리에 Eclipse 설치
2. 각각 Add로 Target Platform 등록
3. 체크박스로 원하는 버전 활성화
4. 버전별 호환성 테스트 수행

---

## 3. Debug Configuration 생성 및 설정

### 3.1 Debug Configurations 열기

**Run** → **Debug Configurations...**

### 3.2 Eclipse Application 생성

1. 좌측 목록에서 **Eclipse Application** 우클릭
2. **New Configuration** 선택
3. Name 입력:
   ```
   [[[ DAVIS-C ]]] debug
   ```

---

### 3.3 Main 탭 - 필수 설정 항목

![Debug Configuration Main Tab](debug1.png)

#### Workspace Data (필수 변경)

```
Location: D:\davis-c_target\workspace
```

**Clear 옵션**:
- ☑ **Clear**: `workspace` 선택
- ☑ **Ask for confirmation before clearing**: 체크 (안전장치)

**이유**: 이전 디버그 세션의 설정이나 데이터가 남아있으면 예상치 못한 동작 발생 가능

#### Program to Run (선택)

**기본값**: `org.eclipse.ui.ide.workbench` (표준 Eclipse IDE)

**변경이 필요한 경우**:
```
org.eclipse.epp.package.rcp.product
```
- RCP 패키지로 실행 시
- 특정 product 정의를 사용하는 경우

**대부분의 경우 기본값 사용**

#### Working directory (권장)

**변경하는 경우**: 
```
D:\davis-c_target\eclipse
```
- Target Platform과 동일한 위치로 설정
- 리소스 파일 참조 시 유용

---

### 3.4 Arguments 탭 - 추가 설정 (선택)

![Debug Configuration Arguments Tab](debug2.png)

#### Program arguments

**기본값도 동작하지만, 추가 로그를 보려면:**
```
-os ${target.os} -ws ${target.ws} -arch ${target.arch} -nl ${target.nl} -consoleLog
```

**주요 옵션**:
- `-consoleLog`: Eclipse 내부 로그를 Console 뷰에 출력 (디버깅 필수)

#### VM arguments (리소스 누수 감지 시)

```
-Dorg.eclipse.swt.graphics.Resource.reportNonDisposed=true
```

**용도**:
- SWT 리소스(Image, Font, Color 등) 해제 누락 감지
- 메모리 누수 디버깅 시 유용

---

### 3.5 Plug-ins 탭 (자동 설정)

**기본값**: `all workspace and enabled target plug-ins`

**변경이 필요한 경우**:
- 특정 플러그인만 로드하여 시작 속도 향상
- 플러그인 충돌 시 선택적 제외

**대부분의 경우 기본값 사용**

---

## 4. Debug 실행

### 4.1 디버그 시작

**방법 1**: Debug Configurations 창에서
1. **Apply** 버튼으로 설정 저장
2. **Debug** 버튼 클릭

**방법 2**: 빠른 실행 (설정 후)
- **F11** 키: 마지막 실행한 Debug Configuration으로 실행

### 4.2 새 Eclipse 인스턴스 실행

- **Workspace**: `D:\davis-c_target\workspace`로 새로운 Eclipse가 실행됩니다
- **플러그인**: 개발 중인 플러그인이 포함된 상태로 실행
- **타이틀바**: `Eclipse Platform` 또는 설정한 product 이름 표시

### 4.3 디버깅 수행

#### 브레이크포인트 설정
1. 원본 Eclipse(개발 환경)에서 Java 코드 라인 번호 더블클릭
2. 실행 중인 Eclipse에서 해당 코드 실행 시 멈춤

#### 변수 확인
- **Variables 뷰**: 현재 스코프의 변수 값 확인
- **Expressions 뷰**: 원하는 표현식 평가

#### Hot Swap
- 코드 수정 후 저장하면 자동 반영 (메서드 내부 코드만 가능)
- 클래스 구조 변경 시 재시작 필요

---

## 5. 트러블슈팅

### 5.1 Target Platform 로딩 실패

**증상**:
```
Error: Target platform not loaded
```

**해결**:
1. **Preferences** → **Plug-in Development** → **Target Platform**
2. **Reload...** 버튼 클릭
3. 여전히 실패 시:
   - Target Platform 디렉토리 경로 재확인
   - Remove 후 다시 Add

### 5.2 플러그인이 실행되지 않음

**증상**:
- 개발한 플러그인의 UI나 기능이 보이지 않음

**해결**:
1. **Debug Configurations** → **Plug-ins 탭**
2. **Validate Plug-ins** 버튼 클릭
3. 의존성 문제가 있으면 메시지 표시:
   ```
   Missing required plug-ins:
   - org.eclipse.ui.xxx
   ```
4. `MANIFEST.MF`에 의존성 추가 또는 Target Platform에 플러그인 추가

### 5.3 Workspace 초기화 문제

**증상**:
- 이전 설정이 남아있어 테스트가 정상적으로 되지 않음

**해결**:
1. Debug Configuration에서 **Clear workspace** 옵션 활성화
2. 또는 수동 삭제:
   ```bash
   rm -rf /mnt/d/davis-c_target/workspace/*
   ```
3. 재실행

### 5.4 JRE/JDK 버전 문제

**증상**:
```
Error: Unsupported class file major version 65
```

**해결**:
1. **Window** → **Preferences** → **Java** → **Installed JREs**
2. JDK 21 설치 경로 확인
3. **Debug Configurations** → **Main 탭** → **Execution environment**
   - `JavaSE-21 (jdk-21)` 선택

### 5.5 SWT 리소스 경고

**증상**:
```
Warning: 10 resources were not disposed
```

**해결**:
- VM arguments에 추가:
  ```
  -Dorg.eclipse.swt.graphics.Resource.reportNonDisposed=true
  ```
- 코드에서 dispose() 호출 누락 위치 확인 및 수정

---

## 6. 빠른 실행 팁

### 6.1 즐겨찾기 등록

**Run** → **Debug Configurations...**
- 우측 상단 **Organize Favorites...** 클릭
- 자주 사용하는 설정을 즐겨찾기에 추가
- 툴바의 드롭다운 메뉴에서 빠르게 접근 가능

### 6.2 단축키

| 단축키 | 기능 |
|--------|------|
| **F11** | Debug (마지막 실행한 Configuration) |
| **Ctrl+F11** | Run (디버그 모드 아님) |
| **F5** | Step Into (메서드 안으로) |
| **F6** | Step Over (다음 줄) |
| **F7** | Step Return (메서드 밖으로) |
| **F8** | Resume (다음 브레이크포인트까지) |

### 6.3 여러 버전 동시 관리

Debug Configurations에서 여러 버전별 설정 유지:
```
[[[ DAVIS-C ]]] debug
[[[ DAVIS-C ]]] debug - 2018-09
[[[ DAVIS-C ]]] debug - 2019-03
[[[ DAVIS-C ]]] debug - 2020-03
[[[ DAVIS-C ]]] debug - 2020-09
[[[ DAVIS-C ]]] debug - 2022-12
```

**활용**:
- 각 설정의 Target Platform만 다르게 지정
- Eclipse 버전별 호환성 테스트
- 특정 버전에서만 발생하는 버그 재현

---

## 참고 문서

- [DIRECTORY_STRUCTURE.md](./DIRECTORY_STRUCTURE.md) - 디렉토리 구조 상세 정보
- [Eclipse PDE Guide](https://www.eclipse.org/pde/)
- [Eclipse Platform Documentation](https://www.eclipse.org/eclipse/)

---

## 추가 참고사항

### Hot Swap 제한사항
- ✅ 가능: 메서드 내부 코드 수정
- ❌ 불가능: 메서드 시그니처 변경, 필드 추가/삭제, 클래스 구조 변경
- 구조 변경 시 Debug 인스턴스 재시작 필요

### Console 로그 활용
- `-consoleLog` 옵션 사용 시 **Console 뷰**에서 로그 확인
- Bundle 시작/중지, 에러 메시지 등 실시간 확인 가능

### 성능 최적화
- Workspace 크기 최소화 (Clear 옵션 사용)
- 불필요한 플러그인 제외 (Plug-ins 탭에서 선택)
- VM arguments에 메모리 설정:
  ```
  -Xmx2048m -Xms512m
  ```
