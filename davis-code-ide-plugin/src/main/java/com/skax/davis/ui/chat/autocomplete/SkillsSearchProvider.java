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
import com.skax.davis.ui.chat.workspace.WorkspaceMessageBuilder;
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
	 * DC-980: 캐시된 항목 스냅샷(미로딩 시 lazy 로드). 슬래시 레지스트리 push 용.
	 * <p>{@code getDisplayName()} 은 runtime 이 내려준 canonical(와이어)명이다.</p>
	 */
	public List<AutocompleteItem> snapshot() {
		if (!loaded) {
			loadSkills();
		}
		return new ArrayList<>(cachedSkills);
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

			Integer projectId = manager.getProjectId();
			// workspace_path 는 로컬 스킬의 범위를 정한다. workspace_sync 와 같은 출처를
			// 써야 런타임이 들고 있는 문자열과 매칭된다 (SlashAutocompleteQuery 주석 참고).
			String urlStr = runtimeUrl + "/api/autocomplete/slash"
				+ SlashAutocompleteQuery.build(projectId, WorkspaceMessageBuilder.getWorkspacePath());
			URL url = new URL(urlStr);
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
			JsonNode items = root.isArray() ? root : root.get("items");
			if (items != null && items.isArray()) {
				cachedSkills.clear();
				for (JsonNode item : items) {
					String name = item.has("name") ? item.get("name").asText() : "";
					String desc = item.has("description") ? item.get("description").asText() : "";
					String typeStr = item.has("type") ? item.get("type").asText() : "command";
					AutocompleteItem ai = new AutocompleteItem(
						name, desc, "/" + name, null,
						toItemType(typeStr)
					);
					// DC-980: mcp-tool 은 소속 서버(canonical `mcp-{server}`)를 보존해야 힌트/고정이 동작.
					if (item.has("server")) {
						ai.setServer(item.get("server").asText());
					}
					cachedSkills.add(ai);
				}
			}
		} catch (Exception e) {
			logger.error("Failed to parse skills JSON", e);
			loadDefaultSkills();
		}
	}

	private static AutocompleteItem.ItemType toItemType(String type) {
		switch (type) {
			case "skill": return AutocompleteItem.ItemType.SKILL;
			case "mcp": return AutocompleteItem.ItemType.MCP;
			case "mcp-tool": return AutocompleteItem.ItemType.MCP_TOOL;
			case "agent": return AutocompleteItem.ItemType.AGENT;
			default: return AutocompleteItem.ItemType.COMMAND;
		}
	}

	private void loadDefaultSkills() {
		// Runtime 미응답 시 빈 목록 유지 — 존재하지 않는 커맨드를 노출하지 않음
	}
}
