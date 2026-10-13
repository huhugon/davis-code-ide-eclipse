package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 이미지 미지원 모델 학습 — 모델 키·TTL·프로젝트 범위·라이선스 초기화·웹뷰용 모델 목록.
 */
@DisplayName("ImageSupportRegistry")
class ImageSupportRegistryTest {

	private static final String URL_A = "http://llm-a:8000/v1";
	private static final String URL_B = "http://llm-b:8000/v1";
	private static final String KEY_A = ImageSupportRegistry.modelKey("vllm", "qwen3-coder", URL_A);
	private static final String KEY_B = ImageSupportRegistry.modelKey("vllm", "qwen3-coder", URL_B);
	private static final String P1 = ImageSupportRegistry.scopeOf(1);
	private static final String P2 = ImageSupportRegistry.scopeOf(2);

	private long now;
	private Map<String, Map<String, Long>> store;
	private ImageSupportRegistry registry;

	@BeforeEach
	void setUp() {
		now = 1_000_000L;
		store = new HashMap<>();
		registry = new ImageSupportRegistry(store, () -> now);
	}

	@Test
	@DisplayName("모델 키는 provider 대소문자·base_url 끝 슬래시·공백을 무시하고, 엔드포인트가 다르면 다르다")
	void modelKey() {
		assertEquals(KEY_A, ImageSupportRegistry.modelKey(" VLLM ", "qwen3-coder", URL_A + "/"));
		assertNotEquals(KEY_A, KEY_B);
		assertNull(ImageSupportRegistry.modelKey("vllm", "  ", URL_A));
		assertNull(ImageSupportRegistry.modelKey("vllm", null, null));
	}

	@Test
	@DisplayName("학습한 모델만 미지원이고, 같은 이름이라도 엔드포인트가 다르면 막지 않는다")
	void markAndLookup() {
		registry.markUnsupported(P1, KEY_A);
		assertTrue(registry.isUnsupported(P1, KEY_A));
		assertFalse(registry.isUnsupported(P1, KEY_B));
		assertFalse(registry.isUnsupported(P1, null));
	}

	@Test
	@DisplayName("TTL 이 지나면 잊는다")
	void ttl() {
		registry.markUnsupported(P1, KEY_A);
		now += ImageSupportRegistry.TTL_MS - 1;
		assertTrue(registry.isUnsupported(P1, KEY_A));
		now += 1;
		assertFalse(registry.isUnsupported(P1, KEY_A));
		assertTrue(registry.unsupportedModels(P1, "vllm", URL_A).isEmpty());
	}

	@Test
	@DisplayName("학습은 프로젝트(라이선스)별이고, clear 는 모든 프로젝트의 학습을 잊는다")
	void scopeAndClear() {
		registry.markUnsupported(P1, KEY_A);
		assertFalse(registry.isUnsupported(P2, KEY_A));
		registry.markUnsupported(P2, KEY_B);
		registry.clear();
		assertFalse(registry.isUnsupported(P1, KEY_A));
		assertFalse(registry.isUnsupported(P2, KEY_B));
	}

	@Test
	@DisplayName("웹뷰용 목록은 지금 LLM(provider, base_url)의 모델명 → 만료 시각만 담는다")
	void unsupportedModelsForCurrentEndpoint() {
		registry.markUnsupported(P1, KEY_A);
		registry.markUnsupported(P1, ImageSupportRegistry.modelKey("vllm", "text-only", URL_B));

		Map<String, Long> forA = registry.unsupportedModels(P1, "VLLM", URL_A + "/");
		assertEquals(Map.of("qwen3-coder", now + ImageSupportRegistry.TTL_MS), forA);

		Map<String, Long> forB = registry.unsupportedModels(P1, "vllm", URL_B);
		assertEquals(Map.of("text-only", now + ImageSupportRegistry.TTL_MS), forB);

		assertTrue(registry.unsupportedModels(P1, "openai", URL_A).isEmpty());
		assertTrue(registry.unsupportedModels(P2, "vllm", URL_A).isEmpty());
	}

	@Test
	@DisplayName("stream_end 의 이미지 미지원 신호 — errorCode 실패와 OCR strip(image_unsupported)만 학습 대상")
	void imageUnsupportedStreamEnd() {
		assertTrue(ImageSupportRegistry.isImageUnsupportedStreamEnd("OPENAI_BADREQUEST_IMAGE_UNSUPPORTED", null));
		assertTrue(ImageSupportRegistry.isImageUnsupportedStreamEnd(null, Map.of("imageStripReason", "image_unsupported")));
		assertFalse(ImageSupportRegistry.isImageUnsupportedStreamEnd(null, Map.of("imageStripReason", "ocr_call")));
		assertFalse(ImageSupportRegistry.isImageUnsupportedStreamEnd("OPENAI_BADREQUEST", Map.of()));
		assertFalse(ImageSupportRegistry.isImageUnsupportedStreamEnd(null, null));
	}
}
