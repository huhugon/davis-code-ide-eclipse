# 빌드·설치 — 함정

이 레포 AGENTS.md 의 함정 항목 중 Tycho 빌드, manifest 버전, p2 설치 검증에 관한 것이다. 이 영역을 고치거나 리뷰하기 전에 읽는다.

#### 1. Tycho 느린 빌드
- **증상**: CI가 idle일 때도 mvn verify가 20분 이상.
- **대응**: 재실행 요청. 내부 network latency 또는 p2 repo 타임아웃 가능성.

#### 5. Manifest 버전 불일치
- **증상**: p2 저장소 설치 시 "버전이 없습니다" 오류.
- **원인**: MANIFEST.MF와 feature.xml의 버전 qualifier가 다름.
- **대응**: CI의 "Update version in manifests" 단계가 자동 동기화. 수동 수정 필요 없음.

#### 12. 로컬 플러그인 업데이트 검증 시 p2 half-install
- **증상**: 업데이트 후에도 About·Plug-ins 탭이 구버전(옛 UI 포함)인데 Check for Updates는 "이미 최신".
- **원인**: p2 profile은 신버전으로 커밋됐지만 jar가 pool로 승격되지 않고 `bundles.info`도 미갱신 → 런타임은 구버전을 로드한다.
- **진단**: 세 값을 대조 — `<eclipse>/configuration/org.eclipse.equinox.simpleconfigurator/bundles.info`의 `com.skax.davis.ui` 라인(실 로드 버전), `~/.p2/org.eclipse.equinox.p2.engine/profileRegistry/*.profile/*.profile.gz`의 feature 버전, `~/.p2/pool/plugins/`의 신버전 jar 존재 여부. `Unable to resolve plug-in`이면 bundles.info가 가리키는 jar **실물 존재**부터 확인.
- **대응**: 수동 복구 시 jar는 반드시 `~/.p2/pool/plugins/`에 두고 bundles.info가 pool을 가리키게 한다 (상대경로 베이스 = install area). OSGi 캐시(`configuration/org.eclipse.osgi/.../plugins/`) 경로를 참조하면 `-clean` 재기동이 캐시와 함께 jar 실물까지 삭제한다. 영구 해결은 feature 완전 Uninstall 후 재설치 (profile/pool/bundles.info 재동기화).

#### 20. CI 는 러너의 Maven 이 아니라 레포가 지정한 Maven 으로 빌드한다
- **증상**: 코드와 무관하게 "Build Eclipse Plugin" 이 `No implementation for MavenTargetLocationFactory was bound` 로 실패한다. 재실행해도 같다.
- **원인**: GitHub 러너 이미지의 Maven 은 이미지가 바뀔 때 함께 바뀐다. Tycho 4.0.x 는 Maven 3.10 에서 확장을 불러오지 못한다.
- **대응**: `plugin-ci.yml` 이 `.mvn/wrapper/maven-wrapper.properties` 의 `distributionUrl` 버전을 받아 PATH 앞에 둔다(공식 `.sha512` 로 대조, actions/cache 로 캐시). 빌드 로그 첫 줄의 `mvn -v` 로 쓰인 버전을 확인한다. Maven 이나 Tycho 를 올리려면 그 속성 파일과 Tycho 버전을 함께 바꾸고 로컬에서 같은 Maven 으로 `mvn clean verify` 를 돌린다.
