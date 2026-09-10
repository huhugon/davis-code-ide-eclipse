package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * {@code tool_invoke} 봉투 계약 — VSCode {@code AiWebsocketInvokeTool.test.ts} 와 같은 형태를 고정한다.
 *
 * <p>세 IDE 가 같은 Runtime 핸들러({@code ToolInvokeService})를 쓰므로 봉투가 어긋나면
 * 조용히 무시된다: Runtime {@code ToolInvokeData} 는 pydantic 기본값이라 {@code data} 레벨의
 * 미지 필드를 오류 없이 버린다. 그래서 "필드가 있다" 가 아니라 "어느 자리에 있다" 를 고정한다.
 */
class MessageFactoryToolInvokeTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toolArgsOf(WebSocketMessage message) {
        return (Map<String, Object>) message.getData().get("tool_args");
    }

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
        assertEquals("chat-1", message.getData().get("chat_id"));
        assertNotNull(message.getReqId());

        Map<String, Object> sent = toolArgsOf(message);
        assertEquals("echo hello", sent.get("command"));
        assertEquals("sample", sent.get("project"));
    }

    /**
     * 플래그의 자리는 {@code data.tool_args} 안이다 — VSCode {@code VsCodeCommandExecutor.runAndFeed}
     * 와 같은 위치. {@code data} 레벨에 두면 Runtime 이 HIL 게이트를 구현하는 날 Eclipse 만
     * 신호가 닿지 않는데 아무 오류도 나지 않는다.
     */
    @Test
    void putsRuntimeApprovalFlagInsideToolArgs() {
        WebSocketMessage message = MessageFactory.createToolInvoke(
            "run_command", new HashMap<>(), "chat-1", true);

        assertEquals(Boolean.TRUE, toolArgsOf(message).get("requires_runtime_approval"));
        assertFalse(message.getData().containsKey("requires_runtime_approval"),
            "data 레벨에 두면 Runtime 이 조용히 버린다");
    }

    /** false 여도 키를 넣는다 — 부재와 false 를 Runtime 이 구분할 필요가 없게 한다(VSCode 동일). */
    @Test
    void alwaysSendsRuntimeApprovalFlagEvenWhenFalse() {
        WebSocketMessage message = MessageFactory.createToolInvoke(
            "run_command", new HashMap<>(), "chat-1", false);

        assertTrue(toolArgsOf(message).containsKey("requires_runtime_approval"));
        assertEquals(Boolean.FALSE, toolArgsOf(message).get("requires_runtime_approval"));
    }

    /** 호출자 맵에 플래그가 새어 나가면 같은 맵을 재사용하는 호출부가 오염된다. */
    @Test
    void doesNotMutateCallerArguments() {
        Map<String, Object> args = new HashMap<>();
        args.put("command", "npm test");

        WebSocketMessage message = MessageFactory.createToolInvoke("run_command", args, "chat-1", true);

        assertNotSame(args, toolArgsOf(message));
        assertEquals(1, args.size());
        assertFalse(args.containsKey("requires_runtime_approval"));
    }

    /** chatId 가 없으면 봉투에도 {@code data.chat_id} 에도 넣지 않는다 (VSCode 조건부 스프레드 동일). */
    @Test
    void omitsChatIdWhenBlank() {
        WebSocketMessage message = MessageFactory.createToolInvoke("run_command", new HashMap<>(), "  ");

        assertFalse(message.getData().containsKey("chat_id"));
        assertNotNull(message.getReqId());
    }

    /** {@code tool_args} 가 null 이어도 빈 객체로 나간다 — Runtime 스키마의 기본값과 맞춘다. */
    @Test
    void sendsEmptyToolArgsWhenNull() {
        WebSocketMessage message = MessageFactory.createToolInvoke("run_command", null, "chat-1", false);

        Map<String, Object> sent = toolArgsOf(message);
        assertNotNull(sent);
        assertEquals(1, sent.size());
        assertEquals(Boolean.FALSE, sent.get("requires_runtime_approval"));
    }
}
