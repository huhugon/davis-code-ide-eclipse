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

    @Test
    @DisplayName("접수 ack 는 그 항목만 전달됨으로 표시하고 즉시 전송 상태(✕ 숨김)는 유지한다")
    void acceptedAckMarksDelivered() {
        List<QueuedChatMessage> queue = new ArrayList<>();
        queue.add(item(1).withMidTurnReqId("r1"));
        queue.add(item(2).withMidTurnReqId("r2"));

        assertTrue(QueuedChatMessage.applyMidTurnAck(queue, "r2", true));

        assertFalse(queue.get(0).delivered);
        assertTrue(queue.get(1).delivered);
        assertTrue(queue.get(1).isSentMidTurn());
    }

    @Test
    @DisplayName("거부 ack 는 그 항목의 즉시 전송 상태를 풀어 로컬 대기로 되돌린다 (✕ 로 다시 지울 수 있다)")
    void rejectedAckReleasesItem() {
        List<QueuedChatMessage> queue = new ArrayList<>();
        queue.add(item(1).withMidTurnReqId("r1"));
        queue.add(item(2).withMidTurnReqId("r2"));

        assertTrue(QueuedChatMessage.applyMidTurnAck(queue, "r1", false));

        assertNull(queue.get(0).midTurnReqId);
        assertFalse(queue.get(0).isSentMidTurn());
        assertFalse(queue.get(0).delivered);
        assertEquals("m1", queue.get(0).wire);
        assertTrue(queue.get(1).isSentMidTurn());
    }

    @Test
    @DisplayName("요청 id 가 맞는 항목이 없으면 대기열을 바꾸지 않는다")
    void unknownAckIsIgnored() {
        List<QueuedChatMessage> queue = new ArrayList<>();
        queue.add(item(1).withMidTurnReqId("r1"));
        queue.add(item(2));

        assertFalse(QueuedChatMessage.applyMidTurnAck(queue, "other", false));
        assertFalse(QueuedChatMessage.applyMidTurnAck(queue, null, true));

        assertTrue(queue.get(0).isSentMidTurn());
        assertFalse(queue.get(0).delivered);
        assertFalse(queue.get(1).isSentMidTurn());
    }

    @Test
    @DisplayName("DC-2383 자동 전송 직전에 다른 스레드가 마지막 항목을 지워 대기열이 비었으면 꺼낼 항목 없이 끝난다")
    void pollOnEmptyQueueReturnsNull() {
        // maybeFlushQueuedMessage 가 락 밖에서 비어 있지 않음을 확인한 뒤, 락을 잡기 전에
        // UI 스레드의 칩 ✕ 가 마지막 항목을 지운 상태다.
        List<QueuedChatMessage> queue = new ArrayList<>();

        assertNull(QueuedChatMessage.pollForFlush(queue));
    }

    @Test
    @DisplayName("DC-2383 자동 전송은 선두 항목을 꺼내고 남은 항목의 즉시 전송 상태를 초기화한다")
    void pollRemovesHeadAndResetsState() {
        List<QueuedChatMessage> queue = new ArrayList<>();
        queue.add(item(1).withMidTurnReqId("r1").asDelivered());
        queue.add(item(2).withMidTurnReqId("r2"));

        QueuedChatMessage head = QueuedChatMessage.pollForFlush(queue);

        assertEquals(1, head.id);
        assertFalse(head.isSentMidTurn());
        assertEquals(1, queue.size());
        assertFalse(queue.get(0).isSentMidTurn());
    }
}
