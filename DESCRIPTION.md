<!--
  Eclipse 설치/업데이트 화면(Install > Details, Installed Software)에 표시되는 feature 설명.
  Tycho 는 .md 를 읽지 못하므로 이 파일이 정본이고,
  `python3 scripts/sync-description.py` 가 davis-code-ide-feature/feature.properties 를 생성한다.
  feature.xml 은 %description 으로 그 값을 참조한다.
-->

AXGentic Code - IDE 안에서 바로 쓰는 사내 AI 코딩 어시스턴트.
채팅으로 작업을 지시하면 현재 작업 중인 프로젝트를 이해한 상태에서 코드를 읽고, 고치고, 필요한 명령을 실행합니다.
주요 기능: 채팅, 코드 변경 검토(전체 또는 일부 적용), 컨텍스트 인식, 파일 첨부, 대화 이력, 외부 도구(MCP) 연동.
요구 사항: Eclipse 2021-03 이상(Windows), 2021-12 이상(macOS Apple Silicon), Java 11 이상, 사내 네트워크 접속, 유효한 라이선스 키.
사내 배포 소프트웨어입니다. 문의는 AXGentic Code 담당자에게 연락해 주세요.
