package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** DC-1059: error-messages.json 로드 — ChatContentView 와 동일 규칙 단위 검증 */
class ErrorMessageResolverTest {

	@Test
	@DisplayName("OPENAI_BADREQUEST 는 기타 400 전용 문구")
	void openaiBadRequest_isGenericFallback() {
		assertEquals("AI 모델 요청 오류", ErrorMessageResolver.getTitle("OPENAI_BADREQUEST"));
		assertEquals("warning", ErrorMessageResolver.getSeverity("OPENAI_BADREQUEST"));
	}

	@Test
	@DisplayName("OPENAI_BADREQUEST_IMAGE_UNSUPPORTED 는 이미지 미지원 전용 문구")
	void imageUnsupported_hasDedicatedMessage() {
		assertEquals("이미지를 지원하지 않는 모델입니다", ErrorMessageResolver.getTitle("OPENAI_BADREQUEST_IMAGE_UNSUPPORTED"));
		assertTrue(ErrorMessageResolver.getMessage("OPENAI_BADREQUEST_IMAGE_UNSUPPORTED").contains("이미지"));
	}

	@Test
	@DisplayName("OPENAI_BADREQUEST_CONTEXT_EXCEEDED 는 context 초과 전용 문구")
	void contextExceeded_hasDedicatedMessage() {
		assertEquals("대화가 너무 길어졌습니다", ErrorMessageResolver.getTitle("OPENAI_BADREQUEST_CONTEXT_EXCEEDED"));
		assertTrue(ErrorMessageResolver.getMessage("OPENAI_BADREQUEST_CONTEXT_EXCEEDED").contains("한도"));
	}

	@Test
	@DisplayName("알 수 없는 코드는 기본 메시지로 폴백")
	void unknownCode_fallsBackToDefault() {
		String title = ErrorMessageResolver.getTitle("UNKNOWN_ERROR_CODE_XYZ");
		assertNotNull(title);
		assertFalse(title.isBlank());
		assertEquals("error", ErrorMessageResolver.getSeverity("UNKNOWN_ERROR_CODE_XYZ"));
	}

	@Test
	@DisplayName("null 코드도 기본 메시지로 폴백")
	void nullCode_fallsBackToDefault() {
		ErrorMessageResolver.ErrorInfo info = ErrorMessageResolver.resolve(null);
		assertNotNull(info.title);
		assertNotNull(info.message);
		assertNotNull(info.severity);
	}

	@Test
	@DisplayName("PERSONAL_LLM_REQUIRED 는 개인 LLM 설정 강제 전용 문구 (DC-1046)")
	void personalLlmRequired_hasDedicatedMessage() {
		assertEquals("개인 LLM 설정 필요", ErrorMessageResolver.getTitle("PERSONAL_LLM_REQUIRED"));
		assertEquals("error", ErrorMessageResolver.getSeverity("PERSONAL_LLM_REQUIRED"));
		assertTrue(ErrorMessageResolver.getMessage("PERSONAL_LLM_REQUIRED").contains("개인 LLM"));
	}

	@Test
	@DisplayName("PERSONAL_LLM_REQUIRED 매칭은 대소문자를 구분한다 (완전 일치, DC-1046)")
	void personalLlmRequired_isCaseSensitive() {
		String title = ErrorMessageResolver.getTitle("personal_llm_required");
		assertNotNull(title);
		assertFalse("개인 LLM 설정 필요".equals(title));
	}
}
