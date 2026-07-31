package com.skax.davis.ui.notification;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 알림 센터(inbox) 저장소 — 알림 영속 + 읽음/미읽음 관리.
 *
 * <p>Runtime은 알림을 영속하지 않으므로(at-most-once push), 사용자가 나중에 확인할 알림의
 * 보관 책임은 IDE 로컬이다. 저장 위치는 번들 state location의 {@code notifications.json}
 * (워크스페이스 단위 — Eclipse 상태 저장 관례).</p>
 *
 * <p>모든 접근은 {@code synchronized}다. 수신은 WebSocket 스레드, 읽음 처리·비우기는
 * UI 스레드에서 오므로 단일 락으로 직렬화한다.</p>
 *
 * <p>저장 경로 주입이 가능하고 로거도 slf4j를 직접 쓰므로 OSGi 런타임 없는 순수 유닛
 * 테스트에서 동작한다 — 플러그인 {@code LoggerFactory}는 {@code Platform.getLog}를 타서
 * 비-OSGi 환경에서 클래스 초기화가 깨진다 ({@code FileChatHistoryManager} 선례).</p>
 */
public class NotificationInboxStore {

    private static final Logger logger = LoggerFactory.getLogger(NotificationInboxStore.class);

    /** 보관 상한 — 초과 시 오래된 항목부터 드롭. */
    static final int MAX_ITEMS = 100;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** 같은 밀리초에 도착한 알림의 id 충돌 방지용 단조 증가 시퀀스. */
    private static final AtomicLong SEQUENCE = new AtomicLong();

    /** null이면 영속 없이 메모리로만 동작한다 (state location 획득 실패 / 테스트). */
    private final Path storePath;
    private List<NotificationInboxItem> items = new ArrayList<>();
    private boolean loaded = false;

    public NotificationInboxStore(Path storePath) {
        this.storePath = storePath;
    }

    private synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        if (storePath == null || !Files.isRegularFile(storePath)) {
            return;
        }
        try {
            byte[] raw = Files.readAllBytes(storePath);
            if (raw.length > 0) {
                items = MAPPER.readValue(raw, new TypeReference<List<NotificationInboxItem>>() { });
            }
        } catch (Exception e) {
            // 저장본 손상은 치명적이지 않다 — 빈 inbox로 시작하고 다음 저장에서 덮어쓴다.
            logger.warn("알림 저장본을 읽지 못해 빈 상태로 시작합니다: {}", e.getMessage());
            items = new ArrayList<>();
        }
        items.removeIf(i -> i == null || i.getPayload() == null);
        // 저장본이 손수정 등으로 어긋나 있어도 불변식(오래된 순, 동점은 파일 순 유지)을
        // 복원한다 — list()의 뒤집기가 이 불변식에 기댄다. 정상 저장본에는 no-op.
        items.sort(Comparator.comparingLong(NotificationInboxItem::getReceivedAt));
    }

    private synchronized void persist() {
        if (storePath == null) {
            return;
        }
        try {
            Path parent = storePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(storePath, MAPPER.writeValueAsBytes(items));
        } catch (Exception e) {
            // 저장 실패는 표시 동작을 막지 않는다 (메모리 상태는 유지).
            logger.warn("알림 저장 실패: {}", e.getMessage());
        }
    }

    /** 최신순 스냅샷. 반환 리스트 수정은 저장소에 영향을 주지 않는다. */
    public synchronized List<NotificationInboxItem> list() {
        ensureLoaded();
        // items는 "오래된 순 + 같은 밀리초는 도착 순" 불변식을 유지한다(add 참조).
        // reversed() 비교자로 재정렬하면 안 된다 — receivedAt이 밀리초라 같은 밀리초에
        // 도착한 알림들이 비교자에게 동점이고, 안정 정렬이 동점을 삽입 순서대로 남겨
        // 최신이 앞에 오지 않는다(CI에서 실측). 불변식 위에서 통째로 뒤집으면 동점도
        // 나중 도착이 앞에 온다.
        List<NotificationInboxItem> copy = new ArrayList<>(items);
        Collections.reverse(copy);
        return copy;
    }

    /** 보관 건수(읽음 포함). 배지 표시 여부 판정에 쓰인다. */
    public synchronized int size() {
        ensureLoaded();
        return items.size();
    }

    public synchronized int unreadCount() {
        ensureLoaded();
        int count = 0;
        for (NotificationInboxItem item : items) {
            if (!item.isRead()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 알림 1건 보관. 상한 초과 시 오래된 것부터 드롭한다.
     *
     * <p>proactive뿐 아니라 normal도 보관한다 — 토스트가 사라진 뒤 재확인할 수 있어야 한다.</p>
     */
    public synchronized NotificationInboxItem add(NotificationPayload payload, String chatId) {
        ensureLoaded();
        NotificationInboxItem item = new NotificationInboxItem(
                "ntf-" + System.currentTimeMillis() + "-" + SEQUENCE.incrementAndGet()
                        + "-" + UUID.randomUUID().toString().substring(0, 8),
                System.currentTimeMillis(),
                false,
                chatId,
                payload);
        items.add(item);
        items.sort(Comparator.comparingLong(NotificationInboxItem::getReceivedAt));
        while (items.size() > MAX_ITEMS) {
            items.remove(0);
        }
        persist();
        return item;
    }

    public synchronized void markRead(String id) {
        ensureLoaded();
        for (NotificationInboxItem item : items) {
            if (item.getId() != null && item.getId().equals(id) && !item.isRead()) {
                item.setRead(true);
                persist();
                return;
            }
        }
    }

    public synchronized void markAllRead() {
        ensureLoaded();
        boolean changed = false;
        for (NotificationInboxItem item : items) {
            if (!item.isRead()) {
                item.setRead(true);
                changed = true;
            }
        }
        if (changed) {
            persist();
        }
    }

    public synchronized void clear() {
        ensureLoaded();
        if (items.isEmpty()) {
            return;
        }
        items.clear();
        persist();
    }
}
