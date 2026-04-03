# 공지사항 시스템 API 스펙

## 개요

Davis Code Eclipse 플러그인에 공지사항을 전달하기 위한 Admin 백엔드 API 스펙입니다.
플러그인은 두 가지 채널로 공지를 수신합니다:

1. **배치 (Polling)**: `GET /api/announcements` — 60분 주기 폴링
2. **즉시 (Push)**: Runtime WebSocket을 통한 실시간 전달

---

## 1. 배치 채널: REST API

### `GET /api/announcements`

플러그인이 주기적으로 호출하여 현재 활성 공지 목록을 조회합니다.

#### Request

```
GET {ADMIN_BACKEND_URL}/api/announcements
Headers:
  Accept: application/json
  X-License-Key: {사용자 라이선스 키}  (인증용)
```

#### Response (200 OK)

```json
{
  "announcements": [
    {
      "id": "ann-20260403-001",
      "type": "info",
      "title": "새로운 기능이 추가되었습니다",
      "message": "코드 리뷰 자동화 기능이 추가되었습니다. 자세한 내용은 문서를 확인해주세요.",
      "action_url": "https://docs.davis-code.com/release-notes/2.5.0",
      "action_label": "릴리즈 노트 보기",
      "starts_at": "2026-04-03T09:00:00Z",
      "expires_at": "2026-04-10T09:00:00Z",
      "dismissible": true,
      "priority": 0
    },
    {
      "id": "ann-20260405-001",
      "type": "maintenance",
      "title": "시스템 점검 안내",
      "message": "4/5(토) 02:00~06:00 정기 점검이 예정되어 있습니다.",
      "action_url": null,
      "action_label": null,
      "starts_at": "2026-04-03T00:00:00Z",
      "expires_at": "2026-04-05T06:00:00Z",
      "dismissible": true,
      "priority": 5
    }
  ]
}
```

#### 필드 설명

| 필드 | 타입 | 필수 | 설명 |
|------|------|------|------|
| `id` | string | ✅ | 공지 고유 ID (dismiss 추적에 사용) |
| `type` | enum | ✅ | `info` / `warning` / `critical` / `maintenance` |
| `title` | string | ✅ | 공지 제목 (한 줄) |
| `message` | string | ✅ | 공지 본문 |
| `action_url` | string | ❌ | 클릭 시 열릴 URL |
| `action_label` | string | ❌ | 액션 버튼 텍스트 (예: "자세히 보기") |
| `starts_at` | ISO8601 | ❌ | 공지 시작 시간 (null이면 즉시) |
| `expires_at` | ISO8601 | ❌ | 공지 만료 시간 (null이면 무기한) |
| `dismissible` | boolean | ❌ | 사용자가 닫을 수 있는지 (기본: true) |
| `priority` | integer | ❌ | 정렬 우선순위 (높을수록 위에 표시, 기본: 0) |

#### Type별 UI 표현

| Type | 아이콘 | 배경색 | 용도 |
|------|--------|--------|------|
| `info` | ℹ️ | 파란 tint | 새 기능, 일반 안내 |
| `warning` | ⚠️ | 노란 tint | 주의사항, 권장 업데이트 |
| `critical` | 🚨 | 빨간 tint | 긴급 보안 패치, 필수 업데이트 |
| `maintenance` | 🔧 | 보라 tint | 시스템 점검 예정 |

---

## 2. 즉시 채널: WebSocket Push

Runtime이 Admin으로부터 공지를 수신하면, 연결된 Plugin에 WebSocket 메시지로 전달합니다.

### WebSocket 메시지 형식

```json
{
  "kind": "system",
  "action": "announcement",
  "data": {
    "id": "ann-20260403-urgent",
    "type": "critical",
    "title": "긴급 보안 업데이트",
    "message": "보안 취약점이 발견되었습니다. 즉시 업데이트해주세요.",
    "action_url": "https://docs.davis-code.com/security/CVE-2026-001",
    "action_label": "보안 공지 보기",
    "starts_at": null,
    "expires_at": "2026-04-04T00:00:00Z",
    "dismissible": false,
    "priority": 100
  }
}
```

### Runtime 측 구현 가이드

Runtime은 Admin 백엔드와의 연결을 통해 공지를 수신하고,
연결된 모든 Plugin WebSocket 세션에 브로드캐스트합니다:

```python
# Runtime pseudocode
async def on_admin_announcement(announcement_data):
    message = {
        "kind": "system",
        "action": "announcement",
        "data": announcement_data
    }
    # 연결된 모든 Plugin 세션에 전송
    for session in connected_sessions:
        await session.send(json.dumps(message))
```

---

## 3. Admin 백엔드 구현 가이드

### 데이터베이스 스키마 (참고)

```sql
CREATE TABLE announcements (
    id VARCHAR(64) PRIMARY KEY,
    type VARCHAR(20) NOT NULL DEFAULT 'info',  -- info/warning/critical/maintenance
    title VARCHAR(200) NOT NULL,
    message TEXT NOT NULL,
    action_url VARCHAR(500),
    action_label VARCHAR(100),
    starts_at TIMESTAMP,
    expires_at TIMESTAMP,
    dismissible BOOLEAN DEFAULT TRUE,
    priority INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT NOW(),
    created_by VARCHAR(100),
    is_active BOOLEAN DEFAULT TRUE
);

-- 인덱스
CREATE INDEX idx_announcements_active ON announcements (is_active, starts_at, expires_at);
```

### API 구현 로직

```
GET /api/announcements
  1. X-License-Key 헤더 검증 (선택)
  2. is_active = true
  3. starts_at IS NULL OR starts_at <= NOW()
  4. expires_at IS NULL OR expires_at > NOW()
  5. ORDER BY priority DESC, created_at DESC
  6. 응답: { "announcements": [...] }
```

### 즉시 Push 로직

```
POST /admin/announcements  (Admin UI에서 공지 등록)
  1. DB에 저장
  2. starts_at이 현재 시간 이전이면 → Runtime에 즉시 Push
  3. starts_at이 미래면 → 스케줄러에 등록 → 해당 시간에 Push
```

### 스케줄러 (예약 공지)

```python
# 매분 실행
def check_scheduled_announcements():
    announcements = db.query("""
        SELECT * FROM announcements
        WHERE is_active = TRUE
        AND starts_at <= NOW()
        AND pushed = FALSE
    """)
    for ann in announcements:
        push_to_runtime(ann)
        db.update(ann.id, pushed=True)
```

---

## 4. 플러그인 측 동작 요약

### 폴링 흐름
```
Eclipse 시작 → 30초 후 첫 폴링 → 60분마다 반복
  ↓
GET /api/announcements
  ↓
AnnouncementManager.parseAndUpdate()
  ↓
starts_at/expires_at 필터링 + dismissed ID 필터링
  ↓
priority 정렬 → UI 배너 렌더링
```

### Push 흐름
```
Admin에서 공지 등록
  ↓
Runtime WebSocket으로 전달
  ↓
Plugin WebSocket 수신 (kind: "system", action: "announcement")
  ↓
AnnouncementManager.handlePushAnnouncement()
  ↓
즉시 UI 배너 표시
```

### Dismiss 흐름
```
사용자가 × 클릭
  ↓
JS: dismissAnnouncement(id)
  ↓
BrowserFunction → Java: AnnouncementManager.dismiss(id)
  ↓
dismissedIds에 기록 (메모리, 세션 동안 유지)
  ↓
다음 폴링에서도 해당 ID는 표시하지 않음
```

---

## 5. 테스트 방법

### 플러그인 단독 테스트 (Admin 없이)

Admin API 없이도 JS 콘솔에서 직접 테스트 가능:

```javascript
// 브라우저 개발자 도구 또는 Java에서 browser.execute()로 호출
showAnnouncements('[{"id":"test-1","type":"info","title":"테스트 공지","message":"이것은 테스트 공지입니다.","dismissible":true,"priority":0},{"id":"test-2","type":"critical","title":"긴급 업데이트","message":"즉시 업데이트가 필요합니다.","action_url":"https://example.com","action_label":"업데이트","dismissible":false,"priority":10}]');
```

### Admin API Mock

```bash
# 간단한 Mock 서버 (Node.js)
echo '{"announcements":[{"id":"mock-1","type":"maintenance","title":"점검 안내","message":"내일 점검 예정","starts_at":null,"expires_at":null,"dismissible":true,"priority":0}]}' > /tmp/announcements.json
npx http-server /tmp -p 8888 --cors
# Admin URL을 http://localhost:8888/announcements.json 으로 설정
```
