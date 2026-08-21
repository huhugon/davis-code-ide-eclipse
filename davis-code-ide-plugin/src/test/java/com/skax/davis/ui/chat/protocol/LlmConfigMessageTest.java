package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * LlmConfigMessage — LLM 설정 요청/응답 메시지 테스트.
 * JSON 직렬화, 필드명 매핑, 팩토리 메서드 검증.
 */
class LlmConfigMessageTest {

	@Test
	@DisplayName("forRequest — LLM 설정 요청 메시지 생성")
	void forRequest_createsRequestMessage() {
		// Act
		LlmConfigMessage msg = LlmConfigMessage.forRequest(
			true,
			"openai",
			"gpt-4",
			"https://api.openai.com/v1",
			"sk-test-123"
		);

		// Assert
		assertTrue(msg.enabled);
		assertEquals("openai", msg.providerType);
		assertEquals("gpt-4", msg.model);
		assertEquals("https://api.openai.com/v1", msg.baseUrl);
		assertEquals("sk-test-123", msg.apiKey);
	}

	@Test
	@DisplayName("forRequest — disabled 설정")
	void forRequest_disabled() {
		// Act
		LlmConfigMessage msg = LlmConfigMessage.forRequest(
			false,
			"anthropic",
			"claude-3",
			null,
			null
		);

		// Assert
		assertFalse(msg.enabled);
		assertEquals("anthropic", msg.providerType);
	}

	@Test
	@DisplayName("forStatusResponse — 상태 응답 메시지 생성")
	void forStatusResponse_createsStatusMessage() {
		// Act
		LlmConfigMessage msg = LlmConfigMessage.forStatusResponse(
			"personal",
			true,
			"openai",
			"gpt-4",
			"https://api.openai.com/v1",
			"Configuration OK",
			false,
			"openai,anthropic"
		);

		// Assert
		assertEquals("personal", msg.source);
		assertTrue(msg.enabled);
		assertEquals("openai", msg.providerType);
		assertEquals("gpt-4", msg.model);
		assertEquals("https://api.openai.com/v1", msg.baseUrl);
		assertEquals("Configuration OK", msg.message);
		assertFalse(msg.policyEnabled);
		assertEquals("openai,anthropic", msg.allowedProviders);
	}

	@Test
	@DisplayName("forStatusResponse — project 소스")
	void forStatusResponse_projectSource() {
		// Act
		LlmConfigMessage msg = LlmConfigMessage.forStatusResponse(
			"project",
			true,
			"anthropic",
			"claude-opus",
			"https://api.anthropic.com/v1",
			"OK",
			true,
			"anthropic"
		);

		// Assert
		assertEquals("project", msg.source);
		assertTrue(msg.policyEnabled);
	}

	@Test
	@DisplayName("JSON 직렬화 — @JsonProperty 필드명 검증")
	void jsonSerialization_correctFieldNames() throws Exception {
		// Arrange
		LlmConfigMessage msg = LlmConfigMessage.forRequest(
			true,
			"openai",
			"gpt-4",
			"https://api.openai.com/v1",
			"sk-test"
		);

		// Act
		ObjectMapper mapper = new ObjectMapper();
		String json = mapper.writeValueAsString(msg);

		// Assert: JSON에 snake_case 필드명 포함
		assertTrue(json.contains("\"enabled\":true"));
		assertTrue(json.contains("\"provider_type\":\"openai\""));
		assertTrue(json.contains("\"model\":\"gpt-4\""));
		assertTrue(json.contains("\"base_url\""));
		assertTrue(json.contains("\"api_key\""));
	}

	@Test
	@DisplayName("JSON 역직렬화 — 필드명 매핑")
	void jsonDeserialization_fieldMapping() throws Exception {
		// Arrange
		String json = "{\"enabled\":true,\"provider_type\":\"openai\",\"model\":\"gpt-4\",\"base_url\":\"https://api.openai.com/v1\",\"api_key\":\"sk-test\"}";

		// Act
		ObjectMapper mapper = new ObjectMapper();
		LlmConfigMessage msg = mapper.readValue(json, LlmConfigMessage.class);

		// Assert: snake_case JSON이 camelCase 필드로 매핑됨
		assertTrue(msg.enabled);
		assertEquals("openai", msg.providerType);
		assertEquals("gpt-4", msg.model);
		assertEquals("https://api.openai.com/v1", msg.baseUrl);
		assertEquals("sk-test", msg.apiKey);
	}

	@Test
	@DisplayName("응답 메시지 — API key 필드 null 유지")
	void responseMessage_apiKeyNull() throws Exception {
		// Arrange
		LlmConfigMessage msg = LlmConfigMessage.forStatusResponse(
			"personal",
			true,
			"openai",
			"gpt-4",
			"https://api.openai.com/v1",
			"OK",
			false,
			"openai"
		);

		// Act & Assert: forStatusResponse로 생성한 응답은 apiKey가 null
		assertNull(msg.apiKey);
		assertEquals("personal", msg.source);
	}

	@Test
	@DisplayName("요청 메시지 필드 — provider_type 검증")
	void requestMessage_providerTypes() {
		// Act & Assert: 각 provider 타입
		String[] providers = {"openai", "anthropic", "custom"};
		for (String provider : providers) {
			LlmConfigMessage msg = LlmConfigMessage.forRequest(
				true, provider, "model-x", "url", "key"
			);
			assertEquals(provider, msg.providerType);
		}
	}

	@Test
	@DisplayName("응답 메시지 필드 — source 검증")
	void responseMessage_sources() {
		// Act & Assert: 각 소스 타입
		String[] sources = {"personal", "project"};
		for (String source : sources) {
			LlmConfigMessage msg = LlmConfigMessage.forStatusResponse(
				source, true, "provider", "model", "url", "msg", false, "providers"
			);
			assertEquals(source, msg.source);
		}
	}

	@Test
	@DisplayName("기본 생성자 — 필드 null 초기화")
	void defaultConstructor_nullFields() {
		// Act
		LlmConfigMessage msg = new LlmConfigMessage();

		// Assert
		assertFalse(msg.enabled); // boolean 기본값 false
		assertNull(msg.providerType);
		assertNull(msg.model);
		assertNull(msg.baseUrl);
		assertNull(msg.apiKey);
		assertNull(msg.source);
		assertNull(msg.message);
		assertFalse(msg.policyEnabled);
		assertNull(msg.allowedProviders);
	}

	@Test
	@DisplayName("응답 메시지 — policyEnabled 필드")
	void responseMessage_policyEnabled() {
		// Act
		LlmConfigMessage enabledPolicy = LlmConfigMessage.forStatusResponse(
			"project", true, "provider", "model", "url", "msg", true, "providers"
		);
		LlmConfigMessage disabledPolicy = LlmConfigMessage.forStatusResponse(
			"personal", true, "provider", "model", "url", "msg", false, "providers"
		);

		// Assert
		assertTrue(enabledPolicy.policyEnabled);
		assertFalse(disabledPolicy.policyEnabled);
	}

	@Test
	@DisplayName("응답 메시지 — allowedProviders 쉼표 분리")
	void responseMessage_allowedProvidersList() {
		// Act
		LlmConfigMessage msg = LlmConfigMessage.forStatusResponse(
			"project", true, "openai", "gpt-4", "url", "msg", true,
			"openai,anthropic,custom"
		);

		// Assert
		assertEquals("openai,anthropic,custom", msg.allowedProviders);
	}

	@Test
	@DisplayName("요청 메시지 — baseUrl 및 apiKey 선택적")
	void requestMessage_optionalFields() {
		// Act
		LlmConfigMessage msg = LlmConfigMessage.forRequest(
			false,
			"default",
			"model",
			null,
			null
		);

		// Assert
		assertFalse(msg.enabled);
		assertEquals("default", msg.providerType);
		assertNull(msg.baseUrl);
		assertNull(msg.apiKey);
	}

	@Test
	@DisplayName("JSON 라운드트립 — 요청 메시지")
	void jsonRoundtrip_requestMessage() throws Exception {
		// Arrange
		LlmConfigMessage original = LlmConfigMessage.forRequest(
			true, "openai", "gpt-4", "https://api.openai.com/v1", "sk-test"
		);

		// Act
		ObjectMapper mapper = new ObjectMapper();
		String json = mapper.writeValueAsString(original);
		LlmConfigMessage restored = mapper.readValue(json, LlmConfigMessage.class);

		// Assert
		assertEquals(original.enabled, restored.enabled);
		assertEquals(original.providerType, restored.providerType);
		assertEquals(original.model, restored.model);
		assertEquals(original.baseUrl, restored.baseUrl);
		assertEquals(original.apiKey, restored.apiKey);
	}

	@Test
	@DisplayName("JSON 라운드트립 — 응답 메시지")
	void jsonRoundtrip_responseMessage() throws Exception {
		// Arrange
		LlmConfigMessage original = LlmConfigMessage.forStatusResponse(
			"project", true, "anthropic", "claude-3", "url", "OK", true, "anthropic"
		);

		// Act
		ObjectMapper mapper = new ObjectMapper();
		String json = mapper.writeValueAsString(original);
		LlmConfigMessage restored = mapper.readValue(json, LlmConfigMessage.class);

		// Assert
		assertEquals(original.source, restored.source);
		assertEquals(original.enabled, restored.enabled);
		assertEquals(original.providerType, restored.providerType);
		assertEquals(original.policyEnabled, restored.policyEnabled);
		assertEquals(original.allowedProviders, restored.allowedProviders);
	}

	// ── DC-1322: 채팅 요청별 모델 오버라이드 — allowed_models 필드 ──────────

	@Test
	@DisplayName("DC-1322 — 기본 생성자에서 allowedModels는 null")
	void allowedModels_defaultNull() {
		// Act
		LlmConfigMessage msg = new LlmConfigMessage();

		// Assert
		assertNull(msg.allowedModels);
	}

	@Test
	@DisplayName("DC-1322 — allowed_models JSON 필드가 allowedModels로 역직렬화된다")
	void allowedModels_deserializesFromSnakeCaseField() throws Exception {
		// Arrange: Runtime이 실제로 내려주는 llm_config_status data 형태(§3-3 문서 참조)
		String json = "{\"source\":\"project\",\"enabled\":false,\"provider_type\":\"\",\"model\":\"\","
			+ "\"base_url\":\"\",\"message\":\"Using project default LLM\",\"policy_enabled\":true,"
			+ "\"allowed_providers\":\"openai,azure\",\"allowed_models\":\"qwen3.5-122b-fp8,gpt-4-turbo\"}";

		// Act
		ObjectMapper mapper = new ObjectMapper();
		LlmConfigMessage msg = mapper.readValue(json, LlmConfigMessage.class);

		// Assert
		assertEquals("project", msg.source);
		assertEquals("qwen3.5-122b-fp8,gpt-4-turbo", msg.allowedModels);
	}

	@Test
	@DisplayName("DC-1322 — allowed_models 필드가 없어도(구버전 Runtime) 파싱이 깨지지 않는다")
	void allowedModels_missingFieldDoesNotBreakParsing() throws Exception {
		// Arrange: 필드 자체가 없는 구버전 응답 (오늘 Eclipse 프로토콜 픽스처와 동일한 형태)
		String json = "{\"source\":\"project\",\"enabled\":false,\"provider_type\":\"\",\"model\":\"\","
			+ "\"base_url\":\"\",\"message\":\"Using project default LLM\",\"policy_enabled\":true,"
			+ "\"allowed_providers\":\"openai,azure\"}";

		// Act
		ObjectMapper mapper = new ObjectMapper();
		LlmConfigMessage msg = mapper.readValue(json, LlmConfigMessage.class);

		// Assert: fail-closed 취급의 전제 — 필드 누락은 null(빈 허용 목록과 동일하게 처리)
		assertEquals("project", msg.source);
		assertNull(msg.allowedModels);
	}

	@Test
	@DisplayName("DC-1322 — JSON 라운드트립에 allowedModels가 보존된다")
	void allowedModels_jsonRoundtrip() throws Exception {
		// Arrange
		LlmConfigMessage original = LlmConfigMessage.forStatusResponse(
			"project", false, "", "", "", "Using project default LLM", true, "openai,azure"
		);
		original.allowedModels = "qwen3.5-122b-fp8";

		// Act
		ObjectMapper mapper = new ObjectMapper();
		String json = mapper.writeValueAsString(original);
		LlmConfigMessage restored = mapper.readValue(json, LlmConfigMessage.class);

		// Assert
		assertTrue(json.contains("\"allowed_models\":\"qwen3.5-122b-fp8\""));
		assertEquals("qwen3.5-122b-fp8", restored.allowedModels);
	}

	@Test
	@DisplayName("DC-1322 — 개인 LLM 모드(source=personal)이면 allowedModels는 항상 빈 문자열로 온다")
	void allowedModels_emptyWhenPersonalSource() throws Exception {
		// Arrange: 개인 LLM 모드는 제한이 없으므로 Runtime이 allowed_models를 빈 문자열로 내려준다
		String json = "{\"source\":\"personal\",\"enabled\":true,\"provider_type\":\"openai\","
			+ "\"model\":\"gpt-4\",\"base_url\":\"https://api.openai.com/v1\",\"message\":\"\","
			+ "\"policy_enabled\":true,\"allowed_providers\":\"\",\"allowed_models\":\"\"}";

		// Act
		ObjectMapper mapper = new ObjectMapper();
		LlmConfigMessage msg = mapper.readValue(json, LlmConfigMessage.class);

		// Assert
		assertEquals("personal", msg.source);
		assertEquals("", msg.allowedModels);
	}
}
