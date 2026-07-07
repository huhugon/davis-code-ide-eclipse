package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * MessageFactory.parse/serialize — JSON 직렬화/역직렬화 라운드트립 테스트.
 * IDE ↔ Runtime 메시지 프로토콜 호환성 검증.
 */
class MessageFactorySerializationTest {

	@Test
	@DisplayName("serialize — WebSocketMessage → JSON 문자열")
	void serialize_convertsMessageToJson() {
		// Arrange
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.reqId("req-001")
			.addData("query", "hello")
			.build();

		// Act
		String json = MessageFactory.serialize(msg);

		// Assert
		assertNotNull(json);
		assertNotNull(json.length() > 0);
		// JSON에 필요한 필드가 포함되어야 함
		assert json.contains("\"kind\"");
		assert json.contains("\"action\"");
		assert json.contains("\"reqId\"");
		assert json.contains("\"query\"");
	}

	@Test
	@DisplayName("parse — JSON 문자열 → WebSocketMessage")
	void parse_convertsJsonToMessage() {
		// Arrange
		String json = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-001\",\"data\":{\"query\":\"test\"}}";

		// Act
		WebSocketMessage msg = MessageFactory.parse(json);

		// Assert
		assertNotNull(msg);
		assertEquals("chat", msg.getKind());
		assertEquals("chat_request", msg.getAction());
		assertEquals("req-001", msg.getReqId());
		assertEquals("test", msg.getDataString("query"));
	}

	@Test
	@DisplayName("라운드트립 — serialize → parse → serialize 일관성")
	void roundtrip_serializeParseSerialize() {
		// Arrange
		WebSocketMessage original = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.reqId("req-test")
			.replyTo("reply-test")
			.addData("query", "explain code")
			.addData("taskId", "task-123")
			.build();

		// Act: serialize → parse → serialize
		String json1 = MessageFactory.serialize(original);
		WebSocketMessage parsed = MessageFactory.parse(json1);
		String json2 = MessageFactory.serialize(parsed);

		// Assert: 핵심 필드 일관성
		assertEquals(original.getKind(), parsed.getKind());
		assertEquals(original.getAction(), parsed.getAction());
		assertEquals(original.getReqId(), parsed.getReqId());
		assertEquals(original.getReplyTo(), parsed.getReplyTo());
		assertEquals(original.getDataString("query"), parsed.getDataString("query"));
		assertEquals(original.getDataString("taskId"), parsed.getDataString("taskId"));

		// JSON 두 번 직렬화 결과도 동등
		WebSocketMessage parsed2 = MessageFactory.parse(json2);
		assertEquals(parsed.getKind(), parsed2.getKind());
		assertEquals(parsed.getDataString("query"), parsed2.getDataString("query"));
	}

	@Test
	@DisplayName("parse — null 입력 → MessageParseException")
	void parse_nullInput_throwsException() {
		// Act & Assert
		assertThrows(MessageFactory.MessageParseException.class, () -> {
			MessageFactory.parse(null);
		});
	}

	@Test
	@DisplayName("parse — 빈 문자열 → MessageParseException")
	void parse_emptyString_throwsException() {
		// Act & Assert
		assertThrows(MessageFactory.MessageParseException.class, () -> {
			MessageFactory.parse("");
		});
	}

	@Test
	@DisplayName("parse — 잘못된 JSON → MessageParseException")
	void parse_invalidJson_throwsException() {
		// Act & Assert
		assertThrows(MessageFactory.MessageParseException.class, () -> {
			MessageFactory.parse("{invalid json");
		});
	}

	@Test
	@DisplayName("serialize — 정상 메시지 직렬화 성공")
	void serialize_validMessage_succeeds() {
		// Arrange
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.addData("query", "test")
			.build();

		// Act
		String json = MessageFactory.serialize(msg);

		// Assert
		assertNotNull(json);
		assertTrue(json.length() > 0);
	}

	@Test
	@DisplayName("parse — 필드명 그대로 유지")
	void parse_preservesFieldNames() {
		// Arrange: Runtime이 보내는 메시지 구조
		String json = "{\"kind\":\"chat\",\"action\":\"stream_chunk\",\"data\":{\"messageType\":\"text\",\"message\":\"hello\",\"taskId\":\"call-1\",\"streamRole\":\"main\"}}";

		// Act
		WebSocketMessage msg = MessageFactory.parse(json);

		// Assert: Runtime 필드명 정확성
		assertEquals("text", msg.getDataString("messageType"));
		assertEquals("hello", msg.getDataString("message"));
		assertEquals("call-1", msg.getDataString("taskId"));
		assertEquals("main", msg.getDataString("streamRole"));
	}

	@Test
	@DisplayName("serialize — 복잡한 data 맵 포함")
	void serialize_complexDataMap() {
		// Arrange
		WebSocketMessage msg = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.STREAM_CHUNK)
			.addData("messageType", "tool_call")
			.addData("toolName", "read_file")
			.addData("toolArgs", java.util.Map.of("path", "/src/Main.java", "lines", "1-50"))
			.build();

		// Act
		String json = MessageFactory.serialize(msg);

		// Assert
		assertNotNull(json);
		assert json.contains("\"toolName\"");
		assert json.contains("\"toolArgs\"");
		// 복잡한 중첩 구조도 직렬화되어야 함
		WebSocketMessage reparsed = MessageFactory.parse(json);
		assertEquals("read_file", reparsed.getDataString("toolName"));
	}

	@Test
	@DisplayName("getObjectMapper — 공유 ObjectMapper 반환")
	void getObjectMapper_returnsSameInstance() {
		// Act
		ObjectMapper mapper1 = MessageFactory.getObjectMapper();
		ObjectMapper mapper2 = MessageFactory.getObjectMapper();

		// Assert: 동일 인스턴스 사용 (메모리 효율)
		assertEquals(mapper1, mapper2);
	}

	@Test
	@DisplayName("parse — WORKSPACE 메시지")
	void parse_workspaceMessage() {
		// Arrange
		String json = "{\"kind\":\"workspace\",\"action\":\"workspace_sync\",\"data\":{\"workspaceRoot\":\"/home/project\",\"state\":\"ready\"}}";

		// Act
		WebSocketMessage msg = MessageFactory.parse(json);

		// Assert
		assertEquals(MessageKind.WORKSPACE, msg.getKind());
		assertEquals(WorkspaceAction.WORKSPACE_SYNC, msg.getAction());
		assertEquals("/home/project", msg.getDataString("workspaceRoot"));
		assertEquals("ready", msg.getDataString("state"));
	}

	@Test
	@DisplayName("parse — AUTH 메시지")
	void parse_authMessage() {
		// Arrange
		String json = "{\"kind\":\"auth\",\"action\":\"auth_request\",\"data\":{\"message\":\"authorize please\"}}";

		// Act
		WebSocketMessage msg = MessageFactory.parse(json);

		// Assert
		assertEquals(MessageKind.AUTH, msg.getKind());
		assertEquals("auth_request", msg.getAction());
		assertEquals("authorize please", msg.getDataString("message"));
	}

	@Test
	@DisplayName("parse — SYSTEM 메시지 (ping/pong)")
	void parse_systemMessage() {
		// Arrange
		String json = "{\"kind\":\"system\",\"action\":\"ping\",\"streamId\":\"stream-123\"}";

		// Act
		WebSocketMessage msg = MessageFactory.parse(json);

		// Assert
		assertEquals(MessageKind.SYSTEM, msg.getKind());
		assertEquals("ping", msg.getAction());
		assertEquals("stream-123", msg.getStreamId());
	}
}
