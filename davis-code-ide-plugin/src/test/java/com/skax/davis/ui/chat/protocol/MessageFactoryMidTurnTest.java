package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 턴 도중 입력(ADR-071) s2c 골든 픽스처가 ChatResponse 로 변환되는지 검증. */
@DisplayName("MessageFactory — 턴 도중 입력 s2c 변환")
class MessageFactoryMidTurnTest {

    private static final String FIXTURE_DIR = "src/test/resources/protocol_fixtures/";

    private static ChatResponse convert(String fixture) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(FIXTURE_DIR + fixture)), StandardCharsets.UTF_8);
        return MessageFactory.toLegacyChatResponse(null, MessageFactory.parse(json));
    }

    @Test
    @DisplayName("ack(queued:true) 는 MIDTURN_QUEUE_ACK, replyTo 는 입력을 보낸 요청 id")
    void queuedAck() throws Exception {
        ChatResponse r = convert("chat.midturn_queued_ack.s2c.json");

        assertNotNull(r);
        assertEquals(ChatResponse.Type.MIDTURN_QUEUE_ACK, r.getType());
        assertEquals("fixture-req-midturn-0001", r.getReplyTo());
        assertEquals(Boolean.TRUE, r.getData().get("queued"));
        assertEquals("req-fixture-0001", r.getData().get("activeReqId"));
    }

    @Test
    @DisplayName("ack(queued:false) 는 reason 을 data 로 전달")
    void rejectedAck() throws Exception {
        ChatResponse r = convert("chat.midturn_queue_rejected_ack.s2c.json");

        assertNotNull(r);
        assertEquals(ChatResponse.Type.MIDTURN_QUEUE_ACK, r.getType());
        assertEquals(Boolean.FALSE, r.getData().get("queued"));
        assertEquals("command_during_turn", r.getData().get("reason"));
    }

    @Test
    @DisplayName("queued 키가 없는 chat ack 는 종전대로 무시")
    void plainChatAckIgnored() {
        WebSocketMessage ack = WebSocketMessage.builder()
            .kind(MessageKind.CHAT).action(ChatAction.ACK).addData("message", "ok").build();

        assertNull(MessageFactory.toLegacyChatResponse(null, ack));
    }

    @Test
    @DisplayName("user_message_injected 는 USER_MESSAGE_INJECTED — 본문과 요청 id 보존")
    void injected() throws Exception {
        ChatResponse r = convert("chat.user_message_injected.s2c.json");

        assertNotNull(r);
        assertEquals(ChatResponse.Type.USER_MESSAGE_INJECTED, r.getType());
        assertEquals("그 파일 말고 utils.py 도 같이 고쳐줘", r.getMessage());
        assertEquals("fixture-req-midturn-0001", r.getData().get("requestId"));
        assertEquals("req-fixture-0001", r.getReplyTo());
    }
}
