package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("QueuedChatMessage — 턴 도중 입력 대기열 상태")
class QueuedChatMessageTest {

    private static QueuedChatMessage item(int id) {
        return new QueuedChatMessage(id, "m" + id, Collections.emptyList());
    }

    @Test
    @DisplayName("즉시 전송 전에는 서버 전송 항목이 아니고, 전송 뒤에는 서버 큐 항목이다")
    void sentFlag() {
        QueuedChatMessage q = item(1);
        assertFalse(q.isSentMidTurn());
        assertTrue(q.withMidTurnReqId("req-1").isSentMidTurn());
    }

    @Test
    @DisplayName("종단 종료 초기화는 전체 항목의 reqId·delivered 를 지운다 (첫 항목만이 아니라)")
    void resetClearsAllItems() {
        List<QueuedChatMessage> queue = new ArrayList<>();
        queue.add(item(1).withMidTurnReqId("r1").asDelivered());
        queue.add(item(2).withMidTurnReqId("r2"));
        queue.add(item(3));

        QueuedChatMessage.resetMidTurnState(queue);

        for (QueuedChatMessage q : queue) {
            assertNull(q.midTurnReqId);
            assertFalse(q.delivered);
            assertFalse(q.isSentMidTurn());
        }
        assertEquals(3, queue.size());
        assertEquals("m2", queue.get(1).wire);
    }
}
