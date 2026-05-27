package com.skax.davis.ui.handler;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;

/**
 * SendToChatHandler 의 PlatformUI 비의존 로직 단위 검증.
 *
 * <p>execute() 본체는 PlatformUI/Display 의존이라 Eclipse runtime 없이 호출 불가능.
 * 본 테스트는 (1) composePrompt 헬퍼 직접 호출 + (2) error code 상수 안정성을
 * 검증한다. handler full-flow 검증은 plug-in test (별도 SP) 에서 진행한다.</p>
 */
class SendToChatHandlerTest {

	// === composePrompt — selection 임베딩 검증 (codex HIGH-6) ===

	@Test
	@DisplayName("selection 부재 시 prompt 그대로 반환")
	void composePrompt_noSelection_passThrough() {
		ExternalChatRequest req = new ExternalChatRequest("hello", null, null, null, null, null, null, null);
		assertEquals("hello", SendToChatHandler.composePrompt(req));
	}

	@Test
	@DisplayName("selection 존재 시 file:line 메타가 prompt 끝에 첨부")
	void composePrompt_withSelection_appendsMeta() {
		ExternalChatRequest.Selection sel = new ExternalChatRequest.Selection(
			"/proj/src/Foo.java", 10, 42, null);
		ExternalChatRequest req = new ExternalChatRequest("리팩토링해줘", null, sel, null, null, null, null, null);

		String composed = SendToChatHandler.composePrompt(req);

		assertAll("prompt + selection meta",
			() -> assertTrue(composed.startsWith("리팩토링해줘"), "원래 prompt 보존"),
			() -> assertTrue(composed.contains("selection: /proj/src/Foo.java:10-42"), "위치 메타"),
			() -> assertTrue(composed.contains("---"), "구분자")
		);
	}

	@Test
	@DisplayName("selection.text 가 있으면 fenced code block 으로 임베딩")
	void composePrompt_withSelectionText_embedsCodeBlock() {
		ExternalChatRequest.Selection sel = new ExternalChatRequest.Selection(
			"/proj/Foo.java", 5, 7, "public void foo() {}");
		ExternalChatRequest req = new ExternalChatRequest("분석", null, sel, null, null, null, null, null);

		String composed = SendToChatHandler.composePrompt(req);

		assertTrue(composed.contains("```"), "fenced code block");
		assertTrue(composed.contains("public void foo() {}"), "selection.text 본문");
	}

	@Test
	@DisplayName("prompt null + selection 만 있으면 selection 메타만 반환")
	void composePrompt_promptNull_selectionOnly() {
		ExternalChatRequest.Selection sel = new ExternalChatRequest.Selection(
			"/p/A.java", 1, 1, null);
		ExternalChatRequest req = new ExternalChatRequest(null, null, sel, null, null, null, null, null);

		String composed = SendToChatHandler.composePrompt(req);

		assertNotNull(composed);
		assertTrue(composed.contains("selection: /p/A.java:1-1"));
		assertTrue(composed.startsWith("---"), "prompt 부재 시 메타가 처음부터");
	}

	@Test
	@DisplayName("selection.file 이 빈 문자열이면 selection 메타 첨부 안 함")
	void composePrompt_emptyFile_skipsMeta() {
		ExternalChatRequest.Selection sel = new ExternalChatRequest.Selection("", 0, 0, null);
		ExternalChatRequest req = new ExternalChatRequest("hello", null, sel, null, null, null, null, null);

		assertEquals("hello", SendToChatHandler.composePrompt(req));
	}

	// === Error code 상수 안정성 (codex MEDIUM-3) ===

	@Test
	@DisplayName("spec §3.2.1 정의 키 'reviewMode_conflicts_with_autoApply' 는 spec 표기 그대로")
	void errorCode_specReviewModeConflict_unchanged() {
		assertEquals("reviewMode_conflicts_with_autoApply", SendToChatHandler.ERROR_REVIEW_MODE_CONFLICT);
	}

	@Test
	@DisplayName("신규 error code 는 snake_case + milestone 식별자(sp18/dc614 등) 미포함")
	void errorCode_newCodes_snakeCase_noMilestone() {
		String[] codes = {
			SendToChatHandler.ERROR_CHAT_VIEW_UNAVAILABLE,
			SendToChatHandler.ERROR_PROMPT_REQUIRED,
			SendToChatHandler.ERROR_AUTO_SUBMIT_FALSE_NOT_SUPPORTED,
			SendToChatHandler.ERROR_AUTO_APPLY_NOT_SUPPORTED,
			SendToChatHandler.ERROR_REVIEW_MODE_EXTERNAL_NOT_SUPPORTED,
			SendToChatHandler.ERROR_SEND_FAILED,
			SendToChatHandler.ERROR_CHAT_BUSY,
			SendToChatHandler.ERROR_PROMPT_INPUT_BUSY,
		};
		for (String code : codes) {
			assertNotNull(code);
			// snake_case: 소문자/숫자/underscore 만
			assertTrue(code.matches("[a-z0-9_]+"),
				() -> "error code 가 snake_case 가 아님: " + code);
			// milestone 식별자가 outdated 되면 외부 호환 깨지므로 금지
			assertTrue(!code.contains("sp18") && !code.contains("dc614") && !code.contains("dc-"),
				() -> "error code 에 milestone 식별자 포함됨: " + code);
		}
	}

	@Test
	@DisplayName("error code 들이 서로 unique")
	void errorCode_unique() {
		String[] codes = {
			SendToChatHandler.ERROR_REVIEW_MODE_CONFLICT,
			SendToChatHandler.ERROR_CHAT_VIEW_UNAVAILABLE,
			SendToChatHandler.ERROR_PROMPT_REQUIRED,
			SendToChatHandler.ERROR_AUTO_SUBMIT_FALSE_NOT_SUPPORTED,
			SendToChatHandler.ERROR_AUTO_APPLY_NOT_SUPPORTED,
			SendToChatHandler.ERROR_REVIEW_MODE_EXTERNAL_NOT_SUPPORTED,
			SendToChatHandler.ERROR_SEND_FAILED,
			SendToChatHandler.ERROR_CHAT_BUSY,
			SendToChatHandler.ERROR_PROMPT_INPUT_BUSY,
		};
		java.util.Set<String> set = new java.util.HashSet<>(java.util.Arrays.asList(codes));
		assertEquals(codes.length, set.size(), "error code 중복: " + java.util.Arrays.toString(codes));
	}

	@Test
	@DisplayName("spec §6.2 busy 가드 — 신규 코드 값은 spec 표기 그대로")
	void errorCode_busy_specValues() {
		// 외부 IDE 플러그인이 machine-readable 매칭에 사용. 값이 바뀌면 외부 호환 깨짐.
		assertEquals("chat_busy", SendToChatHandler.ERROR_CHAT_BUSY);
		assertEquals("prompt_input_busy", SendToChatHandler.ERROR_PROMPT_INPUT_BUSY);
	}

	// === Command/parameter 상수 ===

	@Test
	@DisplayName("command id 와 parameter name 은 plugin.xml 정의와 일치 (외부 호출 contract)")
	void commandConstants() {
		assertEquals("com.skax.davis.ui.commands.SendToChat", SendToChatHandler.COMMAND_ID);
		assertEquals("payload", SendToChatHandler.PARAM_PAYLOAD);
	}
}
