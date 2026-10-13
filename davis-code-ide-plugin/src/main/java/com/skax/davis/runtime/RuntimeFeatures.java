package com.skax.davis.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.runtime.protocol.ProtocolCompatibility;
import com.skax.davis.runtime.protocol.ProtocolCompatibility.CompatResult;

/**
 * Runtime {@code /info} 응답 해석 — 기능 협상 플래그와 통신 규약 버전 (순수 로직 — static 로거 금지, AGENTS.md 함정 11).
 *
 * <p>본문은 연결마다 한 번 받아 여기서 한 번에 해석한다. 조회 실패·키 없음·형식 오류는 "기능 없음"이고
 * 규약 판정은 {@link CompatResult#UNKNOWN} 이다. 구버전 Runtime 은 오늘 동작 그대로 유지한다.</p>
 */
public final class RuntimeFeatures {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	/** 조회 실패·형식 오류일 때의 값. */
	public static final RuntimeFeatures NONE = new RuntimeFeatures(false, null, null, null);

	/** {@code features.midTurnInput} 이 명시적으로 true 일 때만 true (턴 도중 입력, ADR-071). */
	public final boolean midTurnInput;
	/** {@code protocol_version} — 없으면 null. */
	public final String protocolVersion;
	/** {@code min_protocol_version} — 없으면 null. */
	public final String minProtocolVersion;
	/** {@code version} (Runtime 릴리스 버전) — 없으면 null. */
	public final String runtimeVersion;

	private RuntimeFeatures(boolean midTurnInput, String protocolVersion, String minProtocolVersion,
			String runtimeVersion) {
		this.midTurnInput = midTurnInput;
		this.protocolVersion = protocolVersion;
		this.minProtocolVersion = minProtocolVersion;
		this.runtimeVersion = runtimeVersion;
	}

	/** /info 본문을 해석한다. null·빈 값·형식 오류는 {@link #NONE}. 예외를 던지지 않는다. */
	public static RuntimeFeatures parse(String infoJson) {
		if (infoJson == null || infoJson.isEmpty()) {
			return NONE;
		}
		try {
			JsonNode root = MAPPER.readTree(infoJson);
			if (root == null || !root.isObject()) {
				return NONE;
			}
			JsonNode flag = root.path("features").path("midTurnInput");
			return new RuntimeFeatures(
				flag.isBoolean() && flag.booleanValue(),
				text(root, "protocol_version"),
				text(root, "min_protocol_version"),
				text(root, "version"));
		} catch (Exception e) {
			return NONE;
		}
	}

	/** 이 IDE 의 규약 버전과 Runtime 규약 값의 호환성 판정. */
	public CompatResult protocolCompatibility() {
		return ProtocolCompatibility.checkCompatibility(
			ProtocolCompatibility.IDE_PROTOCOL_VERSION, protocolVersion, minProtocolVersion);
	}

	private static String text(JsonNode root, String key) {
		JsonNode node = root.get(key);
		return node != null && node.isTextual() ? node.asText() : null;
	}
}
