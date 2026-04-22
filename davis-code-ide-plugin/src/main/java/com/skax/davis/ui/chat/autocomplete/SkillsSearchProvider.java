package com.skax.davis.ui.chat.autocomplete;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Fetches and caches available skills/agents from the runtime backend.
 * Skills are loaded on first request and cached until explicitly refreshed.
 */
public class SkillsSearchProvider {

	private static final Logger logger = LoggerFactory.getLogger(SkillsSearchProvider.class);
	private static final ObjectMapper mapper = new ObjectMapper();

	private final List<AutocompleteItem> cachedSkills = new CopyOnWriteArrayList<>();
	private volatile boolean loaded = false;

	/**
	 * Search skills matching the query. Loads from runtime on first call.
	 */
	public List<AutocompleteItem> search(String query) {
		if (!loaded) {
			loadSkills();
		}

		if (query == null || query.isEmpty()) {
			return new ArrayList<>(cachedSkills);
		}

		String lowerQuery = query.toLowerCase();
		List<AutocompleteItem> results = new ArrayList<>();
		for (AutocompleteItem skill : cachedSkills) {
			if (skill.getDisplayName().toLowerCase().contains(lowerQuery)
				|| (skill.getDescription() != null && skill.getDescription().toLowerCase().contains(lowerQuery))) {
				results.add(skill);
			}
		}
		return results;
	}

	/**
	 * Force reload skills from runtime.
	 */
	public void refresh() {
		loaded = false;
		cachedSkills.clear();
		loadSkills();
	}

	private void loadSkills() {
		try {
			RuntimeManager manager = RuntimeManager.getInstance();
			if (manager == null) {
				loadDefaultSkills();
				return;
			}

			String runtimeUrl = manager.getRuntimeUrl();
			if (runtimeUrl == null || runtimeUrl.isEmpty()) {
				loadDefaultSkills();
				return;
			}

			URL url = new URL(runtimeUrl + "/api/skills");
			HttpURLConnection conn = (HttpURLConnection) url.openConnection();
			conn.setRequestMethod("GET");
			conn.setConnectTimeout(3000);
			conn.setReadTimeout(3000);
			conn.setRequestProperty("Accept", "application/json");

			int responseCode = conn.getResponseCode();
			if (responseCode == 200) {
				BufferedReader reader = new BufferedReader(
					new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
				StringBuilder sb = new StringBuilder();
				String line;
				while ((line = reader.readLine()) != null) {
					sb.append(line);
				}
				reader.close();
				parseSkills(sb.toString());
			} else {
				logger.debug("Skills API returned {}, using defaults", responseCode);
				loadDefaultSkills();
			}
			conn.disconnect();
		} catch (Exception e) {
			logger.debug("Failed to load skills from runtime: {}", e.getMessage());
			loadDefaultSkills();
		}
		loaded = true;
	}

	private void parseSkills(String json) {
		try {
			JsonNode root = mapper.readTree(json);
			JsonNode skills = root.isArray() ? root : root.get("skills");
			if (skills != null && skills.isArray()) {
				cachedSkills.clear();
				for (JsonNode skill : skills) {
					String name = skill.has("name") ? skill.get("name").asText() : "";
					String desc = skill.has("description") ? skill.get("description").asText() : "";
					cachedSkills.add(new AutocompleteItem(
						name, desc, "/" + name, null,
						AutocompleteItem.ItemType.SKILL
					));
				}
			}
		} catch (Exception e) {
			logger.error("Failed to parse skills JSON", e);
			loadDefaultSkills();
		}
	}

	/**
	 * Fallback default skills when runtime is unavailable.
	 */
	private void loadDefaultSkills() {
		if (!cachedSkills.isEmpty()) return;

		cachedSkills.add(new AutocompleteItem("code-review", "코드 리뷰 수행", "/code-review", null, AutocompleteItem.ItemType.SKILL));
		cachedSkills.add(new AutocompleteItem("refactor", "코드 리팩토링", "/refactor", null, AutocompleteItem.ItemType.SKILL));
		cachedSkills.add(new AutocompleteItem("explain", "코드 설명", "/explain", null, AutocompleteItem.ItemType.SKILL));
		cachedSkills.add(new AutocompleteItem("test", "테스트 코드 생성", "/test", null, AutocompleteItem.ItemType.SKILL));
		cachedSkills.add(new AutocompleteItem("fix", "버그 수정", "/fix", null, AutocompleteItem.ItemType.SKILL));
		cachedSkills.add(new AutocompleteItem("optimize", "성능 최적화", "/optimize", null, AutocompleteItem.ItemType.SKILL));
		cachedSkills.add(new AutocompleteItem("document", "문서화", "/document", null, AutocompleteItem.ItemType.SKILL));
	}
}
