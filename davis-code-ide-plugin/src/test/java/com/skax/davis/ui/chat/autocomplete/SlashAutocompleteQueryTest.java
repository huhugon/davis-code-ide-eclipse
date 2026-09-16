package com.skax.davis.ui.chat.autocomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * DC-1858 — 슬래시 자동완성 요청의 workspace_path.
 *
 * 한 런타임에 여러 워크스페이스가 붙을 수 있다. 이 값이 없으면 런타임은 어느
 * 워크스페이스가 물었는지 알 수 없어 다른 워크스페이스의 로컬 스킬이 목록에 섞인다.
 * 그 스킬은 실행 경로(세션 기준)에서 찾지 못하므로 "목록에는 있는데 실행되지 않는"
 * 상태가 된다.
 *
 * 경로에 공백·한글·쿼리 구분자가 섞이므로 인코딩이 깨지면 런타임 매칭에 실패하고
 * 로컬 스킬이 통째로 빠진다.
 */
class SlashAutocompleteQueryTest {

	private static Map<String, String> params(String query) {
		Map<String, String> out = new HashMap<>();
		if (query == null || query.isEmpty()) {
			return out;
		}
		for (String pair : query.substring(1).split("&")) {
			int eq = pair.indexOf('=');
			out.put(
				URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
				URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return out;
	}

	@Test
	@DisplayName("둘 다 없으면 쿼리 없이 보낸다")
	void noParams() {
		assertEquals("", SlashAutocompleteQuery.build(null, null));
		assertEquals("", SlashAutocompleteQuery.build(null, ""));
	}

	@Test
	@DisplayName("project_id 만 있으면 그것만 싣는다 (기존 동작)")
	void projectIdOnly() {
		Map<String, String> p = params(SlashAutocompleteQuery.build(138, null));

		assertEquals("138", p.get("project_id"));
		assertFalse(p.containsKey("workspace_path"));
	}

	@Test
	@DisplayName("workspace_path 만 있어도 싣는다")
	void workspacePathOnly() {
		Map<String, String> p = params(SlashAutocompleteQuery.build(null, "D:\\workspace"));

		assertEquals("D:\\workspace", p.get("workspace_path"));
		assertFalse(p.containsKey("project_id"));
	}

	@Test
	@DisplayName("둘 다 싣는다")
	void bothParams() {
		Map<String, String> p = params(SlashAutocompleteQuery.build(138, "D:\\workspace"));

		assertEquals("138", p.get("project_id"));
		assertEquals("D:\\workspace", p.get("workspace_path"));
	}

	@Test
	@DisplayName("project_id 0 은 유효한 값이라 빠지면 안 된다")
	void projectIdZero() {
		assertEquals("0", params(SlashAutocompleteQuery.build(0, null)).get("project_id"));
	}

	@ParameterizedTest
	@DisplayName("경로가 인코딩 왕복 후에도 그대로다")
	@ValueSource(strings = {
		"D:\\workspace",
		"D:\\workspace\\스킬 레퍼런스 파일",
		"C:\\Users\\Administrator\\My Projects\\app",
		"/home/user/work space",
		"D:\\a&b\\c=d\\e?f",
	})
	void pathRoundTrip(String raw) {
		assertEquals(raw, params(SlashAutocompleteQuery.build(1, raw)).get("workspace_path"));
	}

	@Test
	@DisplayName("역슬래시·공백이 raw 로 새어 나가지 않는다")
	void encodesUnsafeCharacters() {
		String query = SlashAutocompleteQuery.build(1, "D:\\a b");

		assertFalse(query.contains("\\"));
		assertFalse(query.contains(" "));
		assertTrue(query.startsWith("?"));
	}
}
