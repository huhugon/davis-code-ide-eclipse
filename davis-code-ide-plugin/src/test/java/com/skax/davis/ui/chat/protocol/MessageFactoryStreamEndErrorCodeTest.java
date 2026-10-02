package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** stream_end.errorCode — 실패로 끝난 턴의 분류 코드를 ChatResponse.errorCode 로 읽는다. */
@DisplayName("MessageFactory — stream_end errorCode")
class MessageFactoryStreamEndErrorCodeTest {

    private static ChatResponse streamEnd(Object errorCode) {
        WebSocketMessage.Builder b = WebSocketMessage.builder()
            .kind(MessageKind.CHAT).action(ChatAction.STREAM_END)
            .addData("message", "stream end").addData("terminal", true)
            .addData("failed", errorCode != null);
        b.addData("errorCode", errorCode);
        return MessageFactory.toLegacyChatResponse(null, b.build());
    }

    @Test
    @DisplayName("이미지 미지원 실패 코드를 읽는다")
    void imageUnsupported() {
        ChatResponse r = streamEnd("OPENAI_BADREQUEST_IMAGE_UNSUPPORTED");

        assertNotNull(r);
        assertEquals(ChatResponse.Type.STREAM_END, r.getType());
        assertEquals("OPENAI_BADREQUEST_IMAGE_UNSUPPORTED", r.getErrorCode());
        // data 도 종전대로 보존 (terminal 판정 등)
        assertEquals(Boolean.TRUE, r.getData().get("terminal"));
    }

    @Test
    @DisplayName("정상 종료(errorCode null)는 errorCode 가 없다")
    void normalEnd() {
        assertNull(streamEnd(null).getErrorCode());
    }

    @Test
    @DisplayName("골든 픽스처(정상 종료)도 errorCode 가 없다")
    void goldenFixture() throws Exception {
        String json = new String(Files.readAllBytes(
            Paths.get("src/test/resources/protocol_fixtures/chat.stream_end.s2c.json")), StandardCharsets.UTF_8);
        ChatResponse r = MessageFactory.toLegacyChatResponse(null, MessageFactory.parse(json));
        assertNotNull(r);
        assertNull(r.getErrorCode());
    }
}
