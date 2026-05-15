package com.skax.davis.ui.chat.protocol.external;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class ExternalChatResultSerializationTest {

	private final ObjectMapper mapper = new ObjectMapper();

	@Test
	@DisplayName("ok 결과는 NON_NULL 정책으로 부재 필드 생략")
	void ok_minimal_omitsNullFields() throws Exception {
		ExternalChatResult result = ExternalChatResult.builder()
			.requestId("req-1")
			.status("ok")
			.content("응답 본문")
			.durationMs(123L)
			.build();

		String json = mapper.writeValueAsString(result);

		assertTrue(json.contains("\"requestId\":\"req-1\""));
		assertTrue(json.contains("\"status\":\"ok\""));
		assertTrue(json.contains("\"content\":\"응답 본문\""));
		assertTrue(json.contains("\"durationMs\":123"));
		assertFalse(json.contains("\"appliedDiffs\""));
		assertFalse(json.contains("\"proposedDiffs\""));
		assertFalse(json.contains("\"failedDiffs\""));
		assertFalse(json.contains("\"error\""));
	}

	@Test
	@DisplayName("appliedDiffs / failedDiffs 가 있으면 직렬화에 포함")
	void appliedAndFailedDiffs_serialized() throws Exception {
		ExternalChatResult result = ExternalChatResult.builder()
			.requestId("req-2")
			.status("ok")
			.content("c")
			.appliedDiffs(Arrays.asList(new ExternalChatResult.DiffSummary("/a", "modify", 3)))
			.failedDiffs(Arrays.asList(new ExternalChatResult.FailedDiff("/b", "permission_denied", "no write")))
			.partial(Boolean.TRUE)
			.build();

		String json = mapper.writeValueAsString(result);

		assertAll("핵심 필드 포함",
			() -> assertTrue(json.contains("\"appliedDiffs\""), "appliedDiffs"),
			() -> assertTrue(json.contains("\"changeKind\":\"modify\""), "changeKind"),
			() -> assertTrue(json.contains("\"hunks\":3"), "hunks"),
			() -> assertTrue(json.contains("\"failedDiffs\""), "failedDiffs"),
			() -> assertTrue(json.contains("\"reason\":\"permission_denied\""), "reason"),
			() -> assertTrue(json.contains("\"partial\":true"), "partial")
		);
	}

	@Test
	@DisplayName("error status 는 error 필드 + 부분 content 모두 포함")
	void errorStatus_includesError() throws Exception {
		ExternalChatResult result = ExternalChatResult.builder()
			.requestId("req-3")
			.status("error")
			.content("partial output")
			.error("LLM timeout")
			.durationMs(5000L)
			.build();

		String json = mapper.writeValueAsString(result);
		assertEquals("error", result.getStatus());
		assertTrue(json.contains("\"error\":\"LLM timeout\""));
		assertTrue(json.contains("\"content\":\"partial output\""));
	}

	@Test
	@DisplayName("requestId/status 누락 시 builder 가 NPE")
	void missingRequiredField_throws() {
		org.junit.jupiter.api.Assertions.assertThrows(NullPointerException.class,
			() -> ExternalChatResult.builder().status("ok").build());
		org.junit.jupiter.api.Assertions.assertThrows(NullPointerException.class,
			() -> ExternalChatResult.builder().requestId("r").build());
	}
}
