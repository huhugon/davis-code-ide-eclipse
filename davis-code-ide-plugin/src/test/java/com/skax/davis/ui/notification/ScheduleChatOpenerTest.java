package com.skax.davis.ui.notification;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 알림 [대화 열기] 판정.
 *
 * <p>예약 작업 결과는 예약마다 하나인 전용 대화에 쌓인다. 그 대화는 첫 실행 때 새로 생겨
 * 사용자가 미리 열어 둘 수 없으므로, 알림이 그 대화로 가는 길을 줘야 한다.</p>
 */
@DisplayName("예약 작업 대화 열기 판정")
class ScheduleChatOpenerTest {

    private static NotificationPayload payload(String source) {
        Map<String, Object> wire = new HashMap<>();
        wire.put("source", source);
        wire.put("status", "proactive");
        wire.put("message", "예약 작업이 실행됐습니다");
        return NotificationPayload.fromWire(wire);
    }

    @Test
    @DisplayName("예약 작업 알림 + chatId 가 있으면 열 수 있다")
    void scheduleWithChatId() {
        assertTrue(ScheduleChatOpener.canOpen(payload("schedule"), "chat-20260922T051059Z-7c2681"));
    }

    @Test
    @DisplayName("chatId 가 없거나 비면 열 곳이 없다")
    void noChatId() {
        assertFalse(ScheduleChatOpener.canOpen(payload("schedule"), null));
        assertFalse(ScheduleChatOpener.canOpen(payload("schedule"), "  "));
    }

    @Test
    @DisplayName("예약 작업이 아닌 알림은 [대화 열기] 대상이 아니다")
    void otherSources() {
        assertFalse(ScheduleChatOpener.canOpen(payload("agent"), "chat-1"));
        assertFalse(ScheduleChatOpener.canOpen(payload("loop"), "chat-1"));
        assertFalse(ScheduleChatOpener.canOpen(null, "chat-1"));
    }

    @Test
    @DisplayName("wire 의 detail(전문)을 보존한다 — 알림 센터 상세 창이 본문 아래에 보여 준다")
    void keepsDetail() {
        Map<String, Object> wire = new HashMap<>();
        wire.put("source", "schedule");
        wire.put("message", "예약 작업이 실행됐습니다: 매일 리뷰");
        wire.put("detail", "## 리뷰 결과");
        assertTrue("## 리뷰 결과".equals(NotificationPayload.fromWire(wire).getDetail()));

        wire.put("detail", "   ");
        assertTrue(NotificationPayload.fromWire(wire).getDetail() == null, "공백뿐인 전문은 없는 것으로");
    }
}
