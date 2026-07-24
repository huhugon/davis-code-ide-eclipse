package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * workspace 프로젝트 델타(s2c) 응답은 프로토콜 내부 ack이지 대화 내용이 아니다.
 * 케이스 누락 시 default 분기가 "[action] message" 포맷 CHAT_MESSAGE로 변환해
 * 직전 답변 버블에 노출되므로, do-nothing(null) 처리를 고정한다.
 */
class MessageFactoryProjectDeltaAckTest {

    /** s2c 골든 픽스처(workspace.project_updated.s2c.json) shape 기반. */
    private static WebSocketMessage projectDelta(String action, String message) {
        Map<String, Object> data = new HashMap<>();
        data.put("message", message);
        data.put("state", "ready");
        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(action)
            .replyTo("req-0001")
            .data(data)
            .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            WorkspaceAction.PROJECT_ADD,
            WorkspaceAction.PROJECT_UPDATED,
            WorkspaceAction.PROJECT_REMOVED,
    })
    @DisplayName("project delta ack는 채팅 버블로 렌더링되지 않는다 (do-nothing)")
    void projectDeltaAck_isNotRenderedAsChatMessage(String action) {
        ChatResponse response = MessageFactory.toLegacyChatResponse(
                null, projectDelta(action, "프로젝트가 수정되었습니다"));

        assertNull(response, "workspace/" + action + " ack가 채팅 응답으로 변환됨");
    }

    @Test
    @DisplayName("workspace/error는 기존대로 채팅에 안내된다 (회귀 가드)")
    void workspaceError_stillRendered() {
        Map<String, Object> data = new HashMap<>();
        data.put("message", "워크스페이스 오류");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action("error")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.ERROR, response.getType());
    }
}
