package com.skax.davis.ui.chat.autocomplete;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 슬래시 레지스트리 병합 — IDE 자체 항목과 런타임 `/api/autocomplete/slash` 항목을 합친다.
 *
 * 같은 명령이 양쪽에 있으면 한 번만 내보내고 설명은 **런타임 것**을 쓴다. 런타임 설명에는
 * 프로젝트 설정이 반영된 상한(loop 횟수·schedule 최소 간격 등)이 들어 있다. 이름과 노출
 * 위치(topLevel)는 IDE 자체 항목 것을 유지한다. 런타임이 예전 버전이라 그 항목을 보내지
 * 않으면 IDE 자체 항목을 그대로 쓴다.
 *
 * `AutocompleteManager` 가 아니라 별도 클래스에 둔다 — 그쪽은 Eclipse 플랫폼에 의존하는
 * static 초기화(Logger)와 SWT 의존이 있어 순수 JVM 단위 테스트에서 클래스 로딩이 실패한다.
 */
public final class SlashRegistryMerge {

	private SlashRegistryMerge() {
	}

	/**
	 * @param builtins IDE 자체 항목(name·description·type, 선택 topLevel)
	 * @param runtimeItems 런타임 자동완성 항목. null 이면 빈 목록으로 본다
	 * @return 병합 목록 — IDE 자체 항목 순서 뒤에 런타임에만 있는 항목. 입력 맵은 바꾸지 않는다
	 */
	public static List<Map<String, String>> merge(
			List<Map<String, String>> builtins,
			List<Map<String, String>> runtimeItems) {
		List<Map<String, String>> runtime = runtimeItems == null ? List.of() : runtimeItems;
		Map<String, Map<String, String>> runtimeByKey = new HashMap<>();
		for (Map<String, String> r : runtime) {
			runtimeByKey.putIfAbsent(keyOf(r), r);
		}
		Set<String> seen = new HashSet<>();
		List<Map<String, String>> merged = new ArrayList<>();
		for (Map<String, String> b : builtins) {
			String key = keyOf(b);
			if (!seen.add(key)) continue;
			Map<String, String> r = runtimeByKey.get(key);
			String runtimeDesc = r == null ? null : r.get("description");
			if (runtimeDesc == null || runtimeDesc.isEmpty()) {
				merged.add(b);
				continue;
			}
			Map<String, String> copy = new LinkedHashMap<>(b);
			copy.put("description", runtimeDesc);
			merged.add(copy);
		}
		for (Map<String, String> r : runtime) {
			if (seen.add(keyOf(r))) {
				merged.add(r);
			}
		}
		return merged;
	}

	/** 같은 명령 판정 키 — 타입 + 이름(앞의 `/` 제거, 대소문자 무시). */
	private static String keyOf(Map<String, String> e) {
		String type = e.getOrDefault("type", "").toLowerCase(Locale.ROOT);
		String name = e.getOrDefault("name", "").replaceFirst("^/+", "").toLowerCase(Locale.ROOT);
		return type + " " + name;
	}
}
