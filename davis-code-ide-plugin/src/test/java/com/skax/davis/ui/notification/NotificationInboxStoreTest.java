package com.skax.davis.ui.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 알림 센터(inbox) 저장소 계약 테스트.
 *
 * <p>Runtime은 알림을 영속하지 않으므로 IDE 재시작 후에도 알림이 남아 있어야 한다는 것이
 * 이 저장소의 존재 이유다 — 라운드트립·읽음 상태 유지가 핵심 검증 대상.</p>
 */
@DisplayName("알림 센터 저장소")
class NotificationInboxStoreTest {

    private static NotificationPayload payload(String message) {
        return new NotificationPayload("agent", "proactive", message, null,
                Collections.emptyList(), null);
    }

    @Test
    @DisplayName("최신순 정렬 + 미읽음 카운트")
    void listIsNewestFirstAndCountsUnread(@TempDir Path dir) {
        NotificationInboxStore store = new NotificationInboxStore(dir.resolve("notifications.json"));

        store.add(payload("first"), "chat-1");
        store.add(payload("second"), "chat-1");
        store.add(payload("third"), null);

        List<NotificationInboxItem> items = store.list();
        assertEquals(3, items.size());
        assertEquals("third", items.get(0).getPayload().getMessage(), "최신 알림이 맨 앞");
        assertEquals(3, store.unreadCount());
    }

    @Test
    @DisplayName("같은 밀리초에 도착해도 최신순은 도착 역순 — 동점 정렬이 비결정적이면 안 된다")
    void newestFirstHoldsWithinSameMillisecond(@TempDir Path dir) {
        NotificationInboxStore store = new NotificationInboxStore(dir.resolve("notifications.json"));

        // 연속 add는 같은 밀리초에 다수 몰린다(아래 id 충돌 테스트와 같은 전제).
        // receivedAt만으로 비교하면 동점이라, 안정 정렬이 삽입 순서를 남겨 최신이
        // 앞에 오지 않았다 — dev CI에서 실측된 실패("third"가 아니라 "second").
        for (int i = 0; i < 50; i++) {
            store.add(payload("n" + i), null);
        }

        List<NotificationInboxItem> items = store.list();
        for (int i = 0; i < 50; i++) {
            assertEquals("n" + (49 - i), items.get(i).getPayload().getMessage(),
                    "list()는 동점 여부와 무관하게 도착 역순이어야 한다 (index " + i + ")");
        }
    }

    @Test
    @DisplayName("같은 밀리초에 도착한 알림도 id가 충돌하지 않는다")
    void idsAreUniqueWithinSameMillisecond(@TempDir Path dir) {
        NotificationInboxStore store = new NotificationInboxStore(dir.resolve("notifications.json"));

        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            ids.add(store.add(payload("burst " + i), null).getId());
        }

        assertEquals(50, ids.size(), "id 충돌 시 markRead가 엉뚱한 항목을 읽음 처리한다");
    }

    @Test
    @DisplayName("읽음 처리가 파일에 반영되고 재로드 후에도 유지된다")
    void readStateSurvivesReload(@TempDir Path dir) {
        Path file = dir.resolve("notifications.json");
        NotificationInboxStore store = new NotificationInboxStore(file);
        String id = store.add(payload("keep me"), null).getId();
        store.add(payload("another"), null);

        store.markRead(id);
        assertEquals(1, store.unreadCount());

        // 새 인스턴스 = IDE 재시작 등가
        NotificationInboxStore reloaded = new NotificationInboxStore(file);
        assertEquals(2, reloaded.list().size());
        assertEquals(1, reloaded.unreadCount(), "읽음 상태가 저장본에 반영돼야 한다");

        reloaded.markAllRead();
        assertEquals(0, new NotificationInboxStore(file).unreadCount());
    }

    @Test
    @DisplayName("보관 상한 초과 시 오래된 항목부터 드롭된다")
    void oldestItemsAreDroppedBeyondCap(@TempDir Path dir) {
        NotificationInboxStore store = new NotificationInboxStore(dir.resolve("notifications.json"));

        for (int i = 0; i < NotificationInboxStore.MAX_ITEMS + 10; i++) {
            store.add(payload("n" + i), null);
        }

        List<NotificationInboxItem> items = store.list();
        assertEquals(NotificationInboxStore.MAX_ITEMS, items.size());
        assertEquals("n" + (NotificationInboxStore.MAX_ITEMS + 9),
                items.get(0).getPayload().getMessage(), "최신 항목은 남아 있어야 한다");
        for (NotificationInboxItem item : items) {
            assertNotEquals("n0", item.getPayload().getMessage(), "가장 오래된 항목부터 드롭");
        }
    }

    @Test
    @DisplayName("전부 읽어도 보관 건수는 남는다 — 상태바 진입점 유지 근거")
    void sizeSurvivesMarkAllRead(@TempDir Path dir) {
        NotificationInboxStore store = new NotificationInboxStore(dir.resolve("notifications.json"));
        store.add(payload("a"), null);
        store.add(payload("b"), null);

        store.markAllRead();

        assertEquals(0, store.unreadCount());
        // size가 0으로 떨어지면 상태바 배지가 사라져 알림 센터를 다시 열 수 없게 된다.
        assertEquals(2, store.size(), "읽음 처리는 보관 건수를 줄이지 않는다");

        store.clear();
        assertEquals(0, store.size(), "명시적으로 비웠을 때만 진입점이 사라진다");
    }

    @Test
    @DisplayName("모두 지우기는 저장본까지 비운다")
    void clearEmptiesPersistedStore(@TempDir Path dir) {
        Path file = dir.resolve("notifications.json");
        NotificationInboxStore store = new NotificationInboxStore(file);
        store.add(payload("bye"), null);

        store.clear();

        assertTrue(store.list().isEmpty());
        assertTrue(new NotificationInboxStore(file).list().isEmpty());
    }

    @Test
    @DisplayName("저장본이 손상돼도 빈 inbox로 시작하고 이후 저장은 정상 동작한다")
    void corruptStoreDegradesGracefully(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("notifications.json");
        Files.write(file, "{ this is not a json array".getBytes());

        NotificationInboxStore store = new NotificationInboxStore(file);
        assertTrue(store.list().isEmpty(), "손상된 저장본은 예외 대신 빈 상태로 흡수한다");

        store.add(payload("after recovery"), null);
        assertEquals(1, new NotificationInboxStore(file).list().size());
    }

    @Test
    @DisplayName("저장 경로가 없으면(비-OSGi 환경) 메모리로만 동작한다")
    void nullPathWorksInMemory() {
        NotificationInboxStore store = new NotificationInboxStore(null);

        store.add(payload("memory only"), null);

        assertEquals(1, store.list().size());
        assertEquals(1, store.unreadCount());
        store.markAllRead();
        assertEquals(0, store.unreadCount());
        assertFalse(store.list().isEmpty());
    }
}
