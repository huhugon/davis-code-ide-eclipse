package com.skax.davis.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Runtime {@code /info} 응답의 기능 협상 플래그 해석 (순수 로직 — static 로거 금지, AGENTS.md 함정 11).
 *
 * <p>조회 실패·키 없음·형식 오류는 모두 "기능 없음"이다. 구버전 Runtime 은 오늘 동작 그대로 유지한다.</p>
 */
public final class RuntimeFeatures {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private RuntimeFeatures() {
	}

	/** {@code features.midTurnInput} 이 명시적으로 true 일 때만 true. */
	public static boolean supportsMidTurnInput(String infoJson) {
		if (infoJson == null || infoJson.isEmpty()) {
			return false;
		}
		try {
			JsonNode flag = MAPPER.readTree(infoJson).path("features").path("midTurnInput");
			return flag.isBoolean() && flag.booleanValue();
		} catch (Exception e) {
			return false;
		}
	}
}
