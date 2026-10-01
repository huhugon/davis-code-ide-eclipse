package com.skax.davis.ui.chat.autocomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 슬래시 레지스트리 병합 — IDE 자체 항목과 런타임 자동완성 항목의 중복 제거.
 *
 * 런타임 `/api/autocomplete/slash` 가 loop·schedule 을 프로젝트 상한이 든 설명으로 내보낸다.
 * 같은 명령은 하나만 남기고 설명은 런타임 것, 노출 위치(topLevel)는 IDE 자체 항목 것을 쓴다.
 * 런타임이 예전 버전이라 그 항목이 없으면 IDE 자체 항목을 그대로 쓴다.
 */
class SlashRegistryMergeTest {

	private static Map<String, String> entry(String name, String description, String type, boolean topLevel) {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("name", name);
		m.put("description", description);
		m.put("type", type);
		if (topLevel) {
			m.put("topLevel", "true");
		}
		return m;
	}

	private static List<Map<String, String>> builtins() {
		List<Map<String, String>> out = new ArrayList<>();
		out.add(entry("loop", "IDE loop", "command", true));
		out.add(entry("schedule", "IDE schedule", "command", true));
		out.add(entry("rename", "IDE rename", "command", false));
		return out;
	}

	private static List<String> names(List<Map<String, String>> items) {
		return items.stream().map(m -> m.get("name")).collect(Collectors.toList());
	}

	private static Map<String, String> find(List<Map<String, String>> items, String name) {
		return items.stream().filter(m -> name.equals(m.get("name"))).findFirst().orElseThrow();
	}

	@Test
	@DisplayName("런타임에 같은 이름이 있으면 하나만 남기고 런타임 설명·IDE 노출 위치를 쓴다")
	void runtimeDescriptionWinsAndDuplicateDropped() {
		List<Map<String, String>> runtime = List.of(
			entry("compact", "런타임 compact", "command", false),
			entry("loop", "런타임 loop — 기본 상한 10회", "command", false),
			entry("schedule", "런타임 schedule — 최소 간격 1분", "command", false),
			entry("skill-review", "스킬", "skill", false));

		List<Map<String, String>> merged = SlashRegistryMerge.merge(builtins(), runtime);

		assertEquals(List.of("loop", "schedule", "rename", "compact", "skill-review"), names(merged));
		assertEquals(entry("loop", "런타임 loop — 기본 상한 10회", "command", true), find(merged, "loop"));
		assertEquals(entry("schedule", "런타임 schedule — 최소 간격 1분", "command", true), find(merged, "schedule"));
	}

	@Test
	@DisplayName("런타임에 그 항목이 없으면(예전 런타임) IDE 자체 항목을 그대로 쓴다")
	void oldRuntimeKeepsBuiltin() {
		List<Map<String, String>> runtime = List.of(entry("compact", "런타임 compact", "command", false));

		List<Map<String, String>> merged = SlashRegistryMerge.merge(builtins(), runtime);

		List<Map<String, String>> expected = new ArrayList<>(builtins());
		expected.add(runtime.get(0));
		assertEquals(expected, merged);
	}

	@Test
	@DisplayName("런타임 목록이 없거나 비어도 IDE 자체 항목은 남는다")
	void missingRuntimeKeepsBuiltins() {
		assertEquals(builtins(), SlashRegistryMerge.merge(builtins(), null));
		assertEquals(builtins(), SlashRegistryMerge.merge(builtins(), List.of()));
	}

	@Test
	@DisplayName("앞의 / 와 대소문자가 달라도 같은 명령으로 본다")
	void normalizesSlashAndCase() {
		List<Map<String, String>> runtime = List.of(entry("/LOOP", "런타임 loop", "COMMAND", false));

		List<Map<String, String>> merged = SlashRegistryMerge.merge(builtins(), runtime);

		assertEquals(3, merged.size());
		assertEquals("런타임 loop", find(merged, "loop").get("description"));
	}

	@Test
	@DisplayName("런타임 설명이 비어 있으면 IDE 자체 설명을 유지한다")
	void emptyRuntimeDescriptionKeepsBuiltin() {
		List<Map<String, String>> runtime = List.of(entry("loop", "", "command", false));

		List<Map<String, String>> merged = SlashRegistryMerge.merge(builtins(), runtime);

		assertEquals(3, merged.size());
		assertEquals("IDE loop", find(merged, "loop").get("description"));
	}

	@Test
	@DisplayName("타입이 다르면 이름이 같아도 별개 항목이다")
	void differentTypeIsSeparate() {
		List<Map<String, String>> runtime = List.of(entry("loop", "스킬", "skill", false));

		assertEquals(4, SlashRegistryMerge.merge(builtins(), runtime).size());
	}

	@Test
	@DisplayName("런타임 목록 안의 같은 명령도 처음 것 하나만 남긴다")
	void runtimeDuplicatesCollapsed() {
		List<Map<String, String>> runtime = List.of(
			entry("compact", "첫 번째", "command", false),
			entry("compact", "두 번째", "command", false));

		List<Map<String, String>> merged = SlashRegistryMerge.merge(builtins(), runtime);

		assertEquals(List.of("loop", "schedule", "rename", "compact"), names(merged));
		assertEquals("첫 번째", find(merged, "compact").get("description"));
	}

	@Test
	@DisplayName("입력 항목을 바꾸지 않는다")
	void doesNotMutateInputs() {
		List<Map<String, String>> b = builtins();
		List<Map<String, String>> runtime = List.of(entry("loop", "런타임 loop", "command", false));

		SlashRegistryMerge.merge(b, runtime);

		assertEquals(builtins(), b);
	}
}
