package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DC-836: stream_chunk payload taskId·streamRole 파싱.
 */
class MessageFactoryStreamChunkTaskIdTest {

	private static WebSocketMessage streamChunk(String messageType, String taskId, String streamRole) {
		WebSocketMessage.Builder builder = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.STREAM_CHUNK)
			.addData("messageType", messageType);
		if (taskId != null) {
			builder.addData("taskId", taskId);
		}
		if (streamRole != null) {
			builder.addData("streamRole", streamRole);
		}
		switch (messageType) {
			case "text":
				builder.addData("message", "hello");
				break;
			case "tool_call":
				builder.addData("message", "run")
					.addData("toolName", "read_file")
					.addData("toolArgs", java.util.Map.of("path", "a"));
				break;
			case "tool_result":
				builder.addData("message", "done")
					.addData("toolName", "read_file")
					.addData("success", true);
				break;
			case "code_diff":
				builder.addData("message", "diff")
					.addData("filePath", "src/Foo.java");
				break;
			default:
				break;
		}
		return builder.build();
	}

	@Test
	@DisplayName("text stream_chunk — taskId 가 ChatResponse 에 전달됨")
	void textChunk_setsTaskId() {
		ChatResponse response = MessageFactory.toLegacyChatResponse(null, streamChunk("text", "call-abc", null));
		assertNotNull(response);
		assertEquals(ChatResponse.Type.CHAT_MESSAGE, response.getType());
		assertEquals("call-abc", response.getTaskId());
	}

	@Test
	@DisplayName("text stream_chunk — taskId 없으면 null")
	void textChunk_withoutTaskId() {
		ChatResponse response = MessageFactory.toLegacyChatResponse(null, streamChunk("text", null, null));
		assertNotNull(response);
		assertNull(response.getTaskId());
	}

	@Test
	@DisplayName("tool_call / tool_result / code_diff — taskId 파싱")
	void toolAndDiffChunks_setTaskId() {
		ChatResponse toolStart = MessageFactory.toLegacyChatResponse(
			null, streamChunk("tool_call", "call-tool", null));
		assertEquals("call-tool", toolStart.getTaskId());

		ChatResponse toolEnd = MessageFactory.toLegacyChatResponse(
			null, streamChunk("tool_result", "call-tool", null));
		assertEquals("call-tool", toolEnd.getTaskId());

		ChatResponse diff = MessageFactory.toLegacyChatResponse(
			null, streamChunk("code_diff", "call-diff", null));
		assertEquals("call-diff", diff.getTaskId());
	}

	@Test
	@DisplayName("text stream_chunk — streamRole=sub")
	void textChunk_setsStreamRole() {
		ChatResponse response = MessageFactory.toLegacyChatResponse(
			null, streamChunk("text", "call-abc", "sub"));
		assertNotNull(response);
		assertEquals("call-abc", response.getTaskId());
		assertEquals("sub", response.getStreamRole());
	}

	@Test
	@DisplayName("text stream_chunk — streamRole=sub only (taskId 없음)")
	void textChunk_streamRoleSubOnly() {
		ChatResponse response = MessageFactory.toLegacyChatResponse(
			null, streamChunk("text", null, "sub"));
		assertNotNull(response);
		assertNull(response.getTaskId());
		assertEquals("sub", response.getStreamRole());
	}

}
