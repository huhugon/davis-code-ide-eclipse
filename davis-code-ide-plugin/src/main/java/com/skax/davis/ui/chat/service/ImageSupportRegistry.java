package com.skax.davis.ui.chat.service;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * 이미지 미지원 모델 학습 — 판정 로직 (플랫폼 의존 없음, 영속은 {@link ImageSupportMemory}).
 *
 * <p>이미지 전송이 stream_end(errorCode = OPENAI_BADREQUEST_IMAGE_UNSUPPORTED)로 실패하면 그 모델을
 * "이미지 미지원"으로 기억해, 그 모델이 선택된 동안 이미지 첨부를 막는다. Runtime 은 모델의 이미지
 * 지원 여부를 알려 주지 않으므로 IDE 가 실패에서 스스로 배운다.</p>
 *
 * <ul>
 *   <li>모델 키는 (provider, model, base_url) — 모델명은 별칭이라 엔드포인트가 다르면 다른 모델이다.</li>
 *   <li>학습은 인증된 프로젝트별로 나눈다. 라이선스(프로젝트)가 바뀌면 그 프로젝트의 학습만 쓴다.</li>
 *   <li>TTL 이 지나면 잊는다 — 같은 엔드포인트의 모델 교체는 구분할 수 없으므로 다시 시도한다.</li>
 *   <li>라이선스 키가 바뀌면 전부 잊는다.</li>
 * </ul>
 */
public final class ImageSupportRegistry {

	/** Runtime 이 이미지 미지원 모델로 분류한 실패 코드 (DC-1059). */
	public static final String IMAGE_UNSUPPORTED_ERROR_CODE = "OPENAI_BADREQUEST_IMAGE_UNSUPPORTED";
	/** 콘텐츠 필터 OCR 이 '이미지 입력 미지원'으로 이미지를 뺐을 때의 stream_end.imageStripReason. */
	public static final String IMAGE_STRIP_REASON_UNSUPPORTED = "image_unsupported";
	/** 학습 유지 시간 — 같은 엔드포인트의 모델 교체에 대비해 하루 뒤에는 다시 시도한다. */
	public static final long TTL_MS = 24L * 60 * 60 * 1000;
	/** 프로젝트 ID 를 모를 때(인증 정보에 없음) 쓰는 범위. */
	static final String DEFAULT_SCOPE = "default";

	private static final String SEP = "\n";

	/** 프로젝트 범위 → (모델 키 → 학습 시각 epoch ms). */
	private final Map<String, Map<String, Long>> learnedByScope;
	private final LongSupplier clock;

	public ImageSupportRegistry(Map<String, Map<String, Long>> learnedByScope, LongSupplier clock) {
		this.learnedByScope = learnedByScope;
		this.clock = clock;
	}

	/** 모델 식별 키. 모델명을 모르면 판정하지 않는다(null). */
	public static String modelKey(String provider, String model, String baseUrl) {
		String m = model == null ? "" : model.trim();
		if (m.isEmpty()) {
			return null;
		}
		return normalizeProvider(provider) + SEP + m + SEP + normalizeBaseUrl(baseUrl);
	}

	/**
	 * stream_end 가 "이 모델은 이미지를 못 받는다"를 뜻하는지.
	 * <ul>
	 *   <li>errorCode: 채팅 모델이 이미지를 거부해 턴이 실패</li>
	 *   <li>imageStripReason: 콘텐츠 필터 OCR(= 채팅 모델)이 거부해 이미지만 빼고 답변 — 턴은 정상 종료</li>
	 * </ul>
	 * 그 밖의 strip 사유(ocr_call 등 네트워크·일시 오류)는 학습하지 않는다.
	 */
	public static boolean isImageUnsupportedStreamEnd(String errorCode, Map<String, Object> data) {
		if (IMAGE_UNSUPPORTED_ERROR_CODE.equals(errorCode)) {
			return true;
		}
		return data != null && IMAGE_STRIP_REASON_UNSUPPORTED.equals(data.get("imageStripReason"));
	}

	public static String scopeOf(Integer projectId) {
		return projectId == null ? DEFAULT_SCOPE : String.valueOf(projectId);
	}

	private static String normalizeProvider(String provider) {
		return provider == null ? "" : provider.trim().toLowerCase(Locale.ROOT);
	}

	private static String normalizeBaseUrl(String baseUrl) {
		return baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
	}

	public synchronized boolean isUnsupported(String scope, String key) {
		if (key == null) {
			return false;
		}
		Map<String, Long> learned = learnedByScope.get(scope);
		Long learnedAt = learned != null ? learned.get(key) : null;
		return learnedAt != null && learnedAt + TTL_MS > clock.getAsLong();
	}

	/** 이미지 미지원으로 기억한다. 만료된 항목은 이때 함께 정리한다. */
	public synchronized void markUnsupported(String scope, String key) {
		if (key == null) {
			return;
		}
		long now = clock.getAsLong();
		for (Iterator<Map<String, Long>> it = learnedByScope.values().iterator(); it.hasNext();) {
			Map<String, Long> learned = it.next();
			learned.values().removeIf(learnedAt -> learnedAt == null || learnedAt + TTL_MS <= now);
			if (learned.isEmpty()) {
				it.remove();
			}
		}
		learnedByScope.computeIfAbsent(scope, s -> new HashMap<>()).put(key, now);
	}

	/** 학습을 전부 잊는다 (라이선스 키 변경). */
	public synchronized void clear() {
		learnedByScope.clear();
	}

	/**
	 * 지금 LLM(provider, base_url)에서 이미지 미지원으로 학습된 모델명 → 만료 시각(epoch ms).
	 * 모델 선택은 웹뷰가 하므로, 웹뷰는 이 목록에 선택 모델이 있는지만 본다.
	 */
	public synchronized Map<String, Long> unsupportedModels(String scope, String provider, String baseUrl) {
		Map<String, Long> result = new HashMap<>();
		Map<String, Long> learned = learnedByScope.get(scope);
		if (learned == null) {
			return result;
		}
		String prefix = normalizeProvider(provider) + SEP;
		String suffix = SEP + normalizeBaseUrl(baseUrl);
		long now = clock.getAsLong();
		for (Map.Entry<String, Long> e : learned.entrySet()) {
			String key = e.getKey();
			Long learnedAt = e.getValue();
			if (key == null || learnedAt == null || learnedAt + TTL_MS <= now) {
				continue;
			}
			if (key.startsWith(prefix) && key.endsWith(suffix) && key.length() > prefix.length() + suffix.length()) {
				result.put(key.substring(prefix.length(), key.length() - suffix.length()), learnedAt + TTL_MS);
			}
		}
		return result;
	}
}
