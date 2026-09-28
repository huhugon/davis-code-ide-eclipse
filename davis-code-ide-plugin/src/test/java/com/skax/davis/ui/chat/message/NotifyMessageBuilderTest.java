package com.skax.davis.ui.chat.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * NotifyMessage.Builder — 시스템 알림 메시지 구성 테스트.
 * 알림 타입, 제목, 메시지, 액션 관리 검증.
 */
class NotifyMessageBuilderTest {

	@Test
	@DisplayName("Builder로 기본 NotifyMessage 생성")
	void builder_createsBasicNotifyMessage() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.message("Operation completed")
			.build();

		// Assert
		assertNotNull(msg);
		assertNotNull(msg.getId());
		assertEquals("Operation completed", msg.getMessage());
		assertEquals(NotifyMessage.Type.INFO, msg.getType());
		assertNotNull(msg.getTimestamp());
	}

	@Test
	@DisplayName("Builder setType — 알림 타입 설정 (SUCCESS)")
	void builder_setType_success() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.SUCCESS)
			.message("Success!")
			.build();

		// Assert
		assertEquals(NotifyMessage.Type.SUCCESS, msg.getType());
	}

	@Test
	@DisplayName("Builder setType — 알림 타입 설정 (WARNING)")
	void builder_setType_warning() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.WARNING)
			.message("Warning!")
			.build();

		// Assert
		assertEquals(NotifyMessage.Type.WARNING, msg.getType());
	}

	@Test
	@DisplayName("Builder setType — 알림 타입 설정 (ERROR)")
	void builder_setType_error() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.ERROR)
			.message("Error!")
			.build();

		// Assert
		assertEquals(NotifyMessage.Type.ERROR, msg.getType());
	}

	@Test
	@DisplayName("Builder title 설정")
	void builder_setTitle() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.title("Import Complete")
			.message("5 files imported")
			.build();

		// Assert
		assertEquals("Import Complete", msg.getTitle());
	}

	@Test
	@DisplayName("Builder errorCode 설정")
	void builder_setErrorCode() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.ERROR)
			.errorCode("ERR_FILE_NOT_FOUND")
			.message("File not found")
			.build();

		// Assert
		assertEquals("ERR_FILE_NOT_FOUND", msg.getErrorCode());
	}

	@Test
	@DisplayName("Builder rawMessage 설정")
	void builder_setRawMessage() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.message("User message")
			.rawMessage("Raw error from system")
			.build();

		// Assert
		assertEquals("Raw error from system", msg.getRawMessage());
	}

	@Test
	@DisplayName("Builder additionalErrorMessage 설정")
	void builder_setAdditionalErrorMessage() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.ERROR)
			.message("Error occurred")
			.additionalErrorMessage("Please check your configuration")
			.build();

		// Assert
		assertEquals("Please check your configuration", msg.getAdditionalErrorMessage());
	}

	@Test
	@DisplayName("Builder addAction — 액션 추가")
	void builder_addAction_single() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.message("Retry?")
			.addAction("Retry", "retry_action")
			.build();

		// Assert
		List<NotifyMessage.Action> actions = msg.getActions();
		assertEquals(1, actions.size());
		assertEquals("Retry", actions.get(0).getLabel());
		assertEquals("retry_action", actions.get(0).getAction());
	}

	@Test
	@DisplayName("Builder addAction — 여러 액션 추가")
	void builder_addAction_multiple() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.message("Confirm?")
			.addAction("Yes", "confirm_yes")
			.addAction("No", "confirm_no")
			.addAction("Cancel", "confirm_cancel")
			.build();

		// Assert
		List<NotifyMessage.Action> actions = msg.getActions();
		assertEquals(3, actions.size());
		assertEquals("Yes", actions.get(0).getLabel());
		assertEquals("No", actions.get(1).getLabel());
		assertEquals("Cancel", actions.get(2).getLabel());
	}

	@Test
	@DisplayName("Builder 커스텀 ID 설정")
	void builder_customId() {
		// Arrange
		String customId = "notify-custom-123";

		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.id(customId)
			.message("Custom message")
			.build();

		// Assert
		assertEquals(customId, msg.getId());
	}

	@Test
	@DisplayName("NotifyMessage.Type enum 값 검증")
	void notifyType_enumValues() {
		// Assert: 모든 알림 타입 값 확인
		assertEquals("info", NotifyMessage.Type.INFO.getValue());
		assertEquals("warning", NotifyMessage.Type.WARNING.getValue());
		assertEquals("error", NotifyMessage.Type.ERROR.getValue());
		assertEquals("success", NotifyMessage.Type.SUCCESS.getValue());
	}

	@Test
	@DisplayName("Builder 체이닝 유동성")
	void builder_chainability() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.ERROR)
			.title("Operation Failed")
			.message("Something went wrong")
			.errorCode("ERR_TIMEOUT")
			.addAction("Retry", "retry")
			.addAction("Dismiss", "dismiss")
			.build();

		// Assert
		assertEquals(NotifyMessage.Type.ERROR, msg.getType());
		assertEquals("Operation Failed", msg.getTitle());
		assertEquals("ERR_TIMEOUT", msg.getErrorCode());
		assertEquals(2, msg.getActions().size());
	}

	@Test
	@DisplayName("NotifyMessage.Action 필드 검증")
	void action_hasAllFields() {
		// Arrange
		NotifyMessage.Action action = new NotifyMessage.Action("Label", "action_id");

		// Assert
		assertEquals("Label", action.getLabel());
		assertEquals("action_id", action.getAction());
	}

	@Test
	@DisplayName("NotifyMessage.Action setter 검증")
	void action_setters() {
		// Arrange
		NotifyMessage.Action action = new NotifyMessage.Action("Old", "old_action");

		// Act
		action.setLabel("New");
		action.setAction("new_action");

		// Assert
		assertEquals("New", action.getLabel());
		assertEquals("new_action", action.getAction());
	}

	@Test
	@DisplayName("SUCCESS 타입 알림 — 완료 메시지")
	void successNotification_completionMessage() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.SUCCESS)
			.title("Task Complete")
			.message("All files processed successfully")
			.addAction("Close", "close")
			.build();

		// Assert
		assertEquals(NotifyMessage.Type.SUCCESS, msg.getType());
		assertTrue(msg.getMessage().contains("successfully"));
	}

	@Test
	@DisplayName("WARNING 타입 알림 — 주의 메시지")
	void warningNotification_cautionMessage() {
		// Act
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.WARNING)
			.title("Caution")
			.message("Large file will take time")
			.build();

		// Assert
		assertEquals(NotifyMessage.Type.WARNING, msg.getType());
		assertTrue(msg.getMessage().contains("time"));
	}

	@Test
	@DisplayName("오류 출처·재시도·미완료 표식이 JSON 에 실려 웹뷰가 카드 모양을 가를 수 있다")
	void errorSourceFields_areSerialized() {
		NotifyMessage msg = NotifyMessage.builder()
			.type(NotifyMessage.Type.ERROR)
			.title("AI 모델 서버 응답 시간 초과")
			.message("AI 모델 서버의 응답이 너무 오래 걸리고 있습니다.")
			.source("llm_server")
			.retryable(true)
			.partialResponse(true)
			.addAction("재시도", "retry_last_request")
			.build();

		String json = msg.toJson();
		assertTrue(json.contains("\"source\":\"llm_server\""), json);
		assertTrue(json.contains("\"retryable\":true"), json);
		assertTrue(json.contains("\"partialResponse\":true"), json);
		assertTrue(json.contains("retry_last_request"), json);
	}

	@Test
	@DisplayName("출처를 주지 않으면 재시도·미완료는 false 로 나가 기존 카드가 그대로 그려진다")
	void errorSourceFields_defaultToNotRetryable() {
		NotifyMessage msg = NotifyMessage.builder().type(NotifyMessage.Type.ERROR).title("t").message("m").build();
		String json = msg.toJson();
		assertTrue(json.contains("\"retryable\":false"), json);
		assertTrue(json.contains("\"partialResponse\":false"), json);
	}
}
