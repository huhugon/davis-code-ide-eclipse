package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * WebSocketMessage.Builder — 프로토콜 메시지 구성 단위 테스트.
 * IDE ↔ Runtime 메시지 필드명 정확성 검증.
 */
class WebSocketMessageBuilderTest {

	@Test
	@DisplayName("Builder로 기본 메시지 생성")
	void builder_createsBasicMessage() {
		// Arrange
		String kind = MessageKind.CHAT;
		String action = ChatAction.CHAT_REQUEST;

		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(kind)
			.action(action)
			.build();

		// Assert
		assertNotNull(msg);
		assertEquals(kind, msg.getKind());
		assertEquals(action, msg.getAction());
		assertNotNull(msg.getTimestamp());
	}

	@Test
	@DisplayName("Builder에서 모든 필드 설정")
	void builder_setsAllFields() {
		// Arrange
		String kind = MessageKind.CHAT;
		String action = ChatAction.CHAT_REQUEST;
		String reqId = "req-123";
		String replyTo = "reply-456";
		String streamId = "stream-789";
		String timestamp = Instant.now().toString();

		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(kind)
			.action(action)
			.reqId(reqId)
			.replyTo(replyTo)
			.streamId(streamId)
			.timestamp(timestamp)
			.build();

		// Assert
		assertEquals(kind, msg.getKind());
		assertEquals(action, msg.getAction());
		assertEquals(reqId, msg.getReqId());
		assertEquals(replyTo, msg.getReplyTo());
		assertEquals(streamId, msg.getStreamId());
		assertEquals(timestamp, msg.getTimestamp());
	}

	@Test
	@DisplayName("Builder addData — 단일 필드 추가")
	void builder_addData_singleField() {
		// Arrange
		String key = "query";
		String value = "hello world";

		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.addData(key, value)
			.build();

		// Assert
		assertEquals(value, msg.getDataString(key));
	}

	@Test
	@DisplayName("Builder addData — 여러 필드 추가")
	void builder_addData_multipleFields() {
		// Arrange & Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.STREAM_CHUNK)
			.addData("messageType", "text")
			.addData("message", "test message")
			.addData("taskId", "task-123")
			.build();

		// Assert
		assertEquals("text", msg.getDataString("messageType"));
		assertEquals("test message", msg.getDataString("message"));
		assertEquals("task-123", msg.getDataString("taskId"));
	}

	@Test
	@DisplayName("Builder data — 맵 전체 설정 (덮어쓰기)")
	void builder_data_mapsNewData() {
		// Arrange
		Map<String, Object> newData = new HashMap<>();
		newData.put("key1", "value1");
		newData.put("key2", 42);

		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.WORKSPACE)
			.action(WorkspaceAction.WORKSPACE_SYNC)
			.data(newData)
			.build();

		// Assert
		assertEquals("value1", msg.getDataString("key1"));
		assertEquals(42, msg.getDataValue("key2"));
	}

	@Test
	@DisplayName("Builder chatId 설정")
	void builder_setChatId() {
		// Arrange
		String chatId = "chat-abc-123";

		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.chatId(chatId)
			.build();

		// Assert
		assertEquals(chatId, msg.getChatId());
	}

	@Test
	@DisplayName("Builder 타임스탬프 자동 생성 (null일 때)")
	void builder_autoGeneratesTimestamp_whenNull() {
		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.build();

		// Assert
		assertNotNull(msg.getTimestamp());
		assertTrue(msg.getTimestamp().length() > 0);
	}

	@Test
	@DisplayName("Builder 타임스탬프 명시적 지정 유지")
	void builder_preservesExplicitTimestamp() {
		// Arrange
		String customTimestamp = "2025-01-01T12:00:00Z";

		// Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.timestamp(customTimestamp)
			.build();

		// Assert
		assertEquals(customTimestamp, msg.getTimestamp());
	}

	@Test
	@DisplayName("WORKSPACE kind — workspace_sync 액션 (수동 구성)")
	void workspace_buildersWorkspaceSyncMessage() {
		// Arrange
		Map<String, Object> workspaceData = new HashMap<>();
		workspaceData.put("workspaceRoot", "/home/user/project");
		workspaceData.put("state", "ready");

		// Act (팩토리 메서드 대신 Builder 직접 사용)
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.WORKSPACE)
			.action(WorkspaceAction.WORKSPACE_SYNC)
			.reqId("req-workspace-1")
			.data(workspaceData)
			.build();

		// Assert
		assertEquals(MessageKind.WORKSPACE, msg.getKind());
		assertEquals(WorkspaceAction.WORKSPACE_SYNC, msg.getAction());
		assertEquals("req-workspace-1", msg.getReqId());
		assertEquals("/home/user/project", msg.getDataString("workspaceRoot"));
		assertEquals("ready", msg.getDataString("state"));
	}

	@Test
	@DisplayName("CHAT kind — chat_request 액션 (수동 구성)")
	void chat_buildersBasicChatRequest() {
		// Arrange
		String query = "explain this code";

		// Act (팩토리 메서드 대신 Builder 직접 사용 - PluginUniqueId 의존성 피함)
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.reqId("req-chat-1")
			.addData("query", query)
			.build();

		// Assert
		assertEquals(MessageKind.CHAT, msg.getKind());
		assertEquals(ChatAction.CHAT_REQUEST, msg.getAction());
		assertEquals("req-chat-1", msg.getReqId());
		assertEquals(query, msg.getDataString("query"));
	}

	@Test
	@DisplayName("Data 필드 명확한 필드명 — Runtime 호환성")
	void dataFields_runtimeCompatibleFieldNames() {
		// Arrange & Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.STREAM_CHUNK)
			.addData("messageType", "text")
			.addData("message", "hello")
			.addData("taskId", "call-1")
			.addData("streamRole", "main")
			.build();

		// Assert: Runtime이 기대하는 필드명 정확성
		assertEquals("text", msg.getDataString("messageType"));
		assertEquals("hello", msg.getDataString("message"));
		assertEquals("call-1", msg.getDataString("taskId"));
		assertEquals("main", msg.getDataString("streamRole"));
	}

	@Test
	@DisplayName("Builder 체이닝 유동성")
	void builder_chainability() {
		// Arrange & Act
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.reqId("req-001")
			.replyTo("reply-001")
			.streamId("stream-001")
			.addData("query", "test")
			.chatId("chat-001")
			.build();

		// Assert
		assertNotNull(msg);
		assertEquals(MessageKind.CHAT, msg.getKind());
		assertEquals("test", msg.getDataString("query"));
	}
}
