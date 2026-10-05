package com.skax.davis.ui.chat.service;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.jface.preference.IPreferenceStore;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 이미지 미지원 모델 학습 저장소 — {@link ImageSupportRegistry} 를 Eclipse 재시작 뒤에도 유지한다
 * (플러그인 preference 에 JSON 한 값으로 저장). 학습은 인증된 프로젝트(라이선스)별로 나뉜다.
 */
public final class ImageSupportMemory {

	private static final Logger logger = LoggerFactory.getLogger(ImageSupportMemory.class);
	private static final String PREF_KEY = "chat.image_unsupported_models";
	private static final ObjectMapper MAPPER = new ObjectMapper();
	private static final TypeReference<Map<String, Map<String, Long>>> LEARNED_TYPE = new TypeReference<>() {
	};

	private static ImageSupportMemory instance;

	private final Map<String, Map<String, Long>> learnedByScope = new HashMap<>();
	private final ImageSupportRegistry registry = new ImageSupportRegistry(learnedByScope, System::currentTimeMillis);

	public static synchronized ImageSupportMemory getInstance() {
		if (instance == null) {
			instance = new ImageSupportMemory();
			instance.load();
		}
		return instance;
	}

	public ImageSupportRegistry registry() {
		return registry;
	}

	public boolean isUnsupported(String scope, String key) {
		return registry.isUnsupported(scope, key);
	}

	public Map<String, Long> unsupportedModels(String scope, String provider, String baseUrl) {
		return registry.unsupportedModels(scope, provider, baseUrl);
	}

	public void markUnsupported(String scope, String key) {
		registry.markUnsupported(scope, key);
		save();
	}

	public void clear() {
		registry.clear();
		save();
	}

	private void load() {
		try {
			String json = DavisCodeUI.getDefault().getPreferenceStore().getString(PREF_KEY);
			if (json == null || json.isBlank()) {
				return;
			}
			Map<String, Map<String, Long>> loaded = MAPPER.readValue(json, LEARNED_TYPE);
			synchronized (registry) {
				learnedByScope.clear();
				if (loaded != null) {
					loaded.forEach((scope, learned) -> {
						if (scope != null && learned != null) {
							learnedByScope.put(scope, new HashMap<>(learned));
						}
					});
				}
			}
		} catch (Exception e) {
			logger.warn("Failed to load image support memory — starting empty: {}", e.getMessage());
		}
	}

	private void save() {
		try {
			String json;
			synchronized (registry) {
				json = MAPPER.writeValueAsString(learnedByScope);
			}
			IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
			store.setValue(PREF_KEY, json);
		} catch (Exception e) {
			logger.warn("Failed to save image support memory: {}", e.getMessage());
		}
	}
}
