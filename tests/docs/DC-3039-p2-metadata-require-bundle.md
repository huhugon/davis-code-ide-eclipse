# DC-3039 소스로 디버그 실행할 때 p2 의존 번들이 없어 빌드가 실패함

| 항목 | 내용 |
|---|---|
| Jira | [DC-3039](https://sk-ai-act.atlassian.net/browse/DC-3039) |
| 작성자 | TBD |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`UpdateSiteServerUrlAutofill` 이 쓰는 `IMetadataRepositoryManager`(`org.eclipse.equinox.p2.repository`)는 `IRepositoryManager<IInstallableUnit>` 를 상속하고, `IInstallableUnit` 은 `org.eclipse.equinox.p2.metadata` 번들에 있다. MANIFEST `Require-Bundle` 에 이 번들이 없어 PDE 워크스페이스 빌드(소스에서 디버그 실행)가 컴파일 오류로 실패했다. `org.eclipse.equinox.p2.metadata;resolution:=optional` 을 더해 소스 실행이 되는지, Tycho 빌드와 설치본 동작이 그대로인지 확인한다.

## 2. 사전 조건

- PDE 확인: Eclipse IDE(PDE 포함)에 이 레포의 `davis-code-ide-plugin` 프로젝트를 가져온 상태. 대상 플랫폼은 실행 중인 Eclipse
- Tycho 확인: 레포 루트에서 `mvnw -pl davis-code-ide-plugin -am package` (이 PC 는 `TEMP=C:\Temp`)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 소스에서 디버그 실행 | 1. Eclipse 에서 `davis-code-ide-plugin` 프로젝트를 빌드한다.<br>2. Run As / Debug As → Eclipse Application 으로 실행한다. | `UpdateSiteServerUrlAutofill.java` 에 `IInstallableUnit` 관련 컴파일 오류("indirectly referenced from required .class files")가 없고 실행된다. 수정 전에는 이 오류로 빌드가 실패한다. | 회귀 | High |
| TC-02 | Tycho 빌드 | `mvnw -pl davis-code-ide-plugin -am package` | 빌드 성공(CI 와 같은 경로) | 정상 | High |
| TC-03 | p2 가 없는 환경 설치 | `resolution:=optional` 이라 p2 번들이 없어도 플러그인 번들이 resolve 된다(기존 `p2.core`·`p2.repository` 와 같은 처리) | 설치 실패 없음, 서버 주소 자동 채움만 건너뜀 | 경계 | Low |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- Tycho 는 간접 의존 번들도 컴파일 경로에 넣어 이 누락이 CI 에서 드러나지 않는다. PDE 는 MANIFEST 에 적힌 번들만 넣는다.
- 실행 시에는 호출하는 `getKnownRepositories(int)` 가 `IInstallableUnit` 을 쓰지 않아, 설치본의 서버 주소 자동 채움 동작은 바뀌지 않는다.
- `org.eclipse.equinox.p2.repository` 는 `org.eclipse.equinox.p2.metadata` 를 필요로 하므로 p2 가 있는 환경에는 두 번들이 함께 있다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-02 | Tycho 빌드(CI `Eclipse Plugin CI/CD`) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 같은 한 줄을 로컬에 넣은 dev 체크아웃에서 디버그 실행 성공(사용자 확인), 수정 전 컴파일 오류 재현 |
| TC-02 | ✅ Pass | `mvnw -B -pl davis-code-ide-plugin -am package -DskipTests`(staging c388188 기준) 성공, 산출 jar `com.skax.davis.ui-3.6.3-SNAPSHOT.jar` MANIFEST 에 `org.eclipse.equinox.p2.metadata;resolution:=optional` 포함 확인 |
| TC-03 | 미검증 | p2 가 없는 Eclipse 배포판 미보유. 기존 p2 의존 두 개와 같은 `resolution:=optional` 처리 |
