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

	@Test
	@DisplayName("OPENAI_* 는 표에서 AI 모델 서버(llm_server) 출처로 분류된다")
	void openaiCodes_areLlmServerSource() {
		for (String code : new String[] {"OPENAI_BADREQUEST", "OPENAI_TOO_MANY_REQUESTS",
				"OPENAI_HTTPCORE_READTIMEOUT", "OPENAI_APICONNECTIONERROR", "OPENAI_INTERNAL_SERVER_ERROR",
				"OPENAI_UNKNOWN_ERROR"}) {
			assertEquals(ErrorMessageResolver.SOURCE_LLM_SERVER, ErrorMessageResolver.getSource(code), code);
		}
	}

	@Test
	@DisplayName("표에 없는 OPENAI_* 코드도 접두로 llm_server 로 추정한다")
	void unknownOpenaiCode_isInferredAsLlmServer() {
		assertEquals(ErrorMessageResolver.SOURCE_LLM_SERVER, ErrorMessageResolver.getSource("OPENAI_SOMETHING_NEW"));
		assertFalse(ErrorMessageResolver.isRetryable("OPENAI_SOMETHING_NEW"));
	}

	@Test
	@DisplayName("런타임·인증 코드는 자기 출처를 유지하고 모르는 코드는 runtime 이다")
	void nonLlmCodes_keepTheirSource() {
		assertEquals("runtime", ErrorMessageResolver.getSource("INTERNAL_ERROR"));
		assertEquals("auth", ErrorMessageResolver.getSource("AUTH_INVALID_KEY"));
		assertEquals("runtime", ErrorMessageResolver.getSource("SOME_UNKNOWN_CODE"));
		assertEquals("runtime", ErrorMessageResolver.getSource(null));
	}

	@Test
	@DisplayName("일시 오류(한도·시간 초과·연결·500)만 재시도 가능이고 나머지는 아니다")
	void retryable_onlyForTransientLlmFailures() {
		assertTrue(ErrorMessageResolver.isRetryable("OPENAI_TOO_MANY_REQUESTS"));
		assertTrue(ErrorMessageResolver.isRetryable("OPENAI_HTTPCORE_CONNECTTIMEOUT"));
		assertTrue(ErrorMessageResolver.isRetryable("OPENAI_APICONNECTIONERROR"));
		assertTrue(ErrorMessageResolver.isRetryable("OPENAI_INTERNAL_SERVER_ERROR"));
		assertFalse(ErrorMessageResolver.isRetryable("OPENAI_BADREQUEST_CONTEXT_EXCEEDED"));
		assertFalse(ErrorMessageResolver.isRetryable("PERSONAL_LLM_REQUIRED"));
		assertFalse(ErrorMessageResolver.isRetryable(null));
	}

	@Test
	@DisplayName("resolve() 는 출처·재시도 여부를 함께 돌려준다")
	void resolve_carriesSourceAndRetryable() {
		ErrorMessageResolver.ErrorInfo info = ErrorMessageResolver.resolve("OPENAI_TOO_MANY_REQUESTS");
		assertEquals(ErrorMessageResolver.SOURCE_LLM_SERVER, info.source);
		assertTrue(info.retryable);
		ErrorMessageResolver.ErrorInfo runtime = ErrorMessageResolver.resolve("INTERNAL_ERROR");
		assertEquals("runtime", runtime.source);
		assertFalse(runtime.retryable);
	}
	@Test
	@DisplayName("INTERRUPT_NOT_PENDING 은 이미 끝난 확인 요청 전용 문구 — 잘못된 요청·알 수 없는 오류가 아니다")
	void interruptNotPending_hasDedicatedMessage() {
		ErrorMessageResolver.ErrorInfo info = ErrorMessageResolver.resolve("INTERRUPT_NOT_PENDING");
		assertEquals("이미 끝난 확인 요청", info.title);
		assertEquals("응답 시간이 지나 자동으로 취소되었거나 이미 처리된 요청입니다.", info.message);
		assertEquals("warning", info.severity);
		assertEquals("runtime", info.source);
		assertFalse(info.retryable);
	}
}
