package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class MessageFactoryToolInvokeTest {
    @Test
    void createsRuntimeToolInvokeEnvelope() {
        Map<String, Object> args = new HashMap<>();
        args.put("command", "echo hello");
        args.put("project", "sample");

        WebSocketMessage message = MessageFactory.createToolInvoke("run_command", args, "chat-1");

        assertEquals(MessageKind.TOOL, message.getKind());
        assertEquals(ChatAction.TOOL_INVOKE, message.getAction());
        assertEquals("chat-1", message.getChatId());
        assertEquals("run_command", message.getData().get("tool_name"));
        assertSame(args, message.getData().get("tool_args"));
        assertEquals("chat-1", message.getData().get("chat_id"));
        assertNotNull(message.getReqId());
    }
}
