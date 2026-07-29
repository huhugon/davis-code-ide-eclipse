package com.skax.davis.ui.notification;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 알림 센터(inbox)에 보관되는 항목 — payload + 수신 메타.
 *
 * <p>Runtime은 알림을 영속하지 않는다(at-most-once push). 사용자가 나중에 확인할 알림의
 * 보관 책임은 IDE 로컬이며, 이 객체가 그 저장 단위다.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class NotificationInboxItem {

    private String id;
    /** 수신 시각 (epoch millis). 정렬 키이자 표시용. */
    private long receivedAt;
    private boolean read;
    private String chatId;
    private NotificationPayload payload;

    /** Jackson 역직렬화용. */
    public NotificationInboxItem() {
    }

    public NotificationInboxItem(String id, long receivedAt, boolean read,
            String chatId, NotificationPayload payload) {
        this.id = id;
        this.receivedAt = receivedAt;
        this.read = read;
        this.chatId = chatId;
        this.payload = payload;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public long getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(long receivedAt) {
        this.receivedAt = receivedAt;
    }

    public boolean isRead() {
        return read;
    }

    public void setRead(boolean read) {
        this.read = read;
    }

    public String getChatId() {
        return chatId;
    }

    public void setChatId(String chatId) {
        this.chatId = chatId;
    }

    public NotificationPayload getPayload() {
        return payload;
    }

    public void setPayload(NotificationPayload payload) {
        this.payload = payload;
    }
}
