# Admin 공지사항 팝업 알림 시스템

## Context
Admin에서 생성한 공지사항을 Eclipse Plugin 사용자에게 팝업으로 전달하는 기능. 현재 공지사항 CRUD API와 Plugin AnnouncementManager가 존재하지만, 전달 경로(polling 호출, push relay)와 팝업 UI가 미구현 상태.

## 설계

### 1. 표시 방식 (priority 기반 분기)

| Priority | 표시 | 동작 |
|----------|------|------|
| urgent / critical | **모달 팝업** — 화면 중앙 오버레이 | 확인 버튼 클릭해야 닫힘, 배경 클릭 불가 |
| normal / low | **토스트 알림** — 우측 하단 | 5초 후 자동 사라짐, 클릭으로 즉시 닫기 가능 |

### 2. 전달 경로

```
[Plugin 시작]
  → AnnouncementManager.fetchAnnouncements()
  → GET /api/announcements (Admin API)
  → 응답 파싱 → dismissed 필터 → UI 표시

[실시간 Push]
  Admin → POST /api/announcements 생성
  → Backend가 Runtime WebSocket으로 relay
  → Runtime → Plugin WebSocket: {kind:"system", action:"announcement", data:{...}}
  → ChatWebSocketManager 수신 → AnnouncementManager.handlePushAnnouncement()
  → UI 표시
```

### 3. Dismiss 처리 (로컬 파일 저장)

- 파일: `~/.davis-code/dismissed-announcements.json`
- 형식: `["announcement-id-1", "announcement-id-2", ...]`
- AnnouncementManager가 시작 시 로드, dismiss 시 추가 저장
- fetchAnnouncements/handlePush에서 dismissed ID 필터링

### 4. 수정 파일

#### 4.1 Plugin — JS (chatview.js)
- `showAnnouncementModal(announcement)` — 모달 팝업 렌더링
- `showAnnouncementToast(announcement)` — 토스트 알림 렌더링
- `showAnnouncements()` 수정 — priority에 따라 modal/toast 분기
- 토스트 자동 dismiss 타이머 (5초)

#### 4.2 Plugin — HTML (chatview.html)
- 모달 오버레이 HTML 컨테이너 추가
- 토스트 컨테이너 (우측 하단 고정) 추가

#### 4.3 Plugin — CSS (chatview.css, chatview.light.css)
- 모달: 중앙 정렬, backdrop blur, 둥근 카드
- 토스트: position fixed, bottom-right, slideUp 애니메이션, fadeOut

#### 4.4 Plugin — Java (AnnouncementManager.java)
- `fetchAnnouncements()` 호출부 추가 (Plugin 시작 시 + 주기적 polling)
- `loadDismissedIds()` / `saveDismissedIds()` — 로컬 파일 읽기/쓰기
- dismiss 시 메모리 Set + 파일 저장

#### 4.5 Plugin — Java (ChatContentView.java)
- initViewAfterBrowserLoaded()에서 fetchAnnouncements() 호출
- 주기적 polling 스케줄러 (5분 간격)

#### 4.6 Backend — Push relay (선택)
- 공지 생성 시 Runtime에 WebSocket push (향후 구현 가능, 우선 polling으로 동작)

### 5. 검증
1. Admin에서 urgent 공지 생성 → Plugin에서 모달 팝업 확인
2. Admin에서 normal 공지 생성 → Plugin에서 토스트 알림 확인
3. 공지 dismiss → Eclipse 재시작 → 다시 안 보이는지 확인
4. dismissed-announcements.json 파일 생성 확인
