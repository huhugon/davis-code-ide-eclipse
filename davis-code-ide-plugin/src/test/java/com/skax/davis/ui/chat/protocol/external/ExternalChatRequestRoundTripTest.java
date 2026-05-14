package com.skax.davis.ui.chat.protocol.external;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * spec ChatRequest 의 신규 필드(autoApplyCodeDiff, callerTag, reviewMode 등)
 * silent drop 방지 검증. memory: feedback_ide_runtime_field_addition.md.
 */
class ExternalChatRequestRoundTripTest {

	private final ObjectMapper mapper = new ObjectMapper();

	@Test
	@DisplayName("모든 필드를 채워 직렬화/역직렬화하면 값이 보존된다")
	void roundTrip_allFields_preservesValues() throws Exception {
		ExternalChatRequest.Selection selection = new ExternalChatRequest.Selection(
			"/proj/Foo.java", 10, 42, "selected text");
		ExternalChatRequest source = new ExternalChatRequest(
			"이 메서드 분석",
			Arrays.asList("/proj/Foo.java", "/proj/Bar.java"),
			selection,
			Boolean.TRUE,
			"new",
			Boolean.TRUE,
			"inline",
			"ide:vscode:com.mycorp.davis-bridge");

		String json = mapper.writeValueAsString(source);
		ExternalChatRequest parsed = mapper.readValue(json, ExternalChatRequest.class);

		assertAll("모든 필드 보존",
			() -> assertEquals(source.getPrompt(), parsed.getPrompt()),
			() -> assertEquals(source.getResourcePaths(), parsed.getResourcePaths()),
			() -> assertEquals(source.getSelection(), parsed.getSelection()),
			() -> assertEquals(source.getAutoSubmit(), parsed.getAutoSubmit()),
			() -> assertEquals(source.getTargetTab(), parsed.getTargetTab()),
			() -> assertEquals(source.getAutoApplyCodeDiff(), parsed.getAutoApplyCodeDiff()),
			() -> assertEquals(source.getReviewMode(), parsed.getReviewMode()),
			() -> assertEquals(source.getCallerTag(), parsed.getCallerTag())
		);
	}

	@Test
	@DisplayName("최소 payload (prompt 만) 도 역직렬화되며 default 가 적용된다")
	void roundTrip_minimal_appliesDefaults() throws Exception {
		String json = "{\"prompt\":\"분석해줘\"}";
		ExternalChatRequest parsed = mapper.readValue(json, ExternalChatRequest.class);

		assertEquals("분석해줘", parsed.getPrompt());
		assertNull(parsed.getResourcePaths());
		assertNull(parsed.getSelection());
		assertNull(parsed.getAutoSubmit());
		assertTrue(parsed.isAutoSubmitOrDefault(), "spec default = true");
		assertEquals("active", parsed.getTargetTabOrDefault(), "spec default = active");
		assertFalse(parsed.isAutoApplyCodeDiffOrDefault(), "spec default = false");
		assertEquals("inline", parsed.getReviewModeOrDefault(), "spec default = inline");
	}

	@Test
	@DisplayName("미지의 필드는 silent ignore (forward compat)")
	void roundTrip_unknownField_ignored() throws Exception {
		String json = "{\"prompt\":\"x\",\"futureFieldNotYetDefined\":123}";
		ExternalChatRequest parsed = mapper.readValue(json, ExternalChatRequest.class);
		assertEquals("x", parsed.getPrompt());
	}

	@Test
	@DisplayName("Selection nested type 도 round-trip 되며 equals/hashCode 가 일치한다")
	void selection_roundTrip() throws Exception {
		ExternalChatRequest.Selection original = new ExternalChatRequest.Selection(
			"/abs/path/Foo.java", 1, 100, "text");
		String json = mapper.writeValueAsString(original);
		ExternalChatRequest.Selection parsed = mapper.readValue(json, ExternalChatRequest.Selection.class);

		assertEquals(original, parsed);
		assertEquals(original.hashCode(), parsed.hashCode());
	}

	@Test
	@DisplayName("resourcePaths null 과 빈 리스트는 구분된다")
	void roundTrip_resourcePaths_nullVsEmpty() throws Exception {
		ExternalChatRequest withNull = new ExternalChatRequest("p", null, null, null, null, null, null, null);
		ExternalChatRequest withEmpty = new ExternalChatRequest("p", List.of(), null, null, null, null, null, null);

		ExternalChatRequest parsedNull = mapper.readValue(mapper.writeValueAsString(withNull), ExternalChatRequest.class);
		ExternalChatRequest parsedEmpty = mapper.readValue(mapper.writeValueAsString(withEmpty), ExternalChatRequest.class);

		assertNull(parsedNull.getResourcePaths());
		assertEquals(0, parsedEmpty.getResourcePaths().size());
	}

	@Test
	@DisplayName("callerTag null 도 정상 처리")
	void callerTag_null_serializedWithoutLoss() throws Exception {
		ExternalChatRequest req = new ExternalChatRequest("p", null, null, null, null, null, null, null);
		String json = mapper.writeValueAsString(req);
		ExternalChatRequest parsed = mapper.readValue(json, ExternalChatRequest.class);
		assertNull(parsed.getCallerTag());
	}
}
