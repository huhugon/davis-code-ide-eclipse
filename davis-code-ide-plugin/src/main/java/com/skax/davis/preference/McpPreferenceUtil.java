package com.skax.davis.preference;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.jface.preference.IPreferenceStore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.skax.davis.preference.McpPreferencePage.McpServerInfo;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class McpPreferenceUtil {

	private static final Logger logger = LoggerFactory.getLogger(McpPreferenceUtil.class);
	private static IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();

	/**
	 * Get MCP servers configuration JSON string
	 * @return MCP_SERVERS_CONFIG JSON string
	 */
	public static String getMcpServersConfigJson() {
		return store.getString(McpPreferenceConstants.MCP_SERVERS_CONFIG);
	}

	/**
	 * Get parsed MCP servers configuration
	 * @return Map of MCP server name to McpServerInfo
	 */
	public static Map<String, McpServerInfo> getMcpServersConfig() {
		Map<String, McpServerInfo> mcpServers = new HashMap<>();
		String jsonConfig = getMcpServersConfigJson();

		if (jsonConfig == null || jsonConfig.trim().isEmpty()) {
			return mcpServers;
		}

		try {
			JsonParser parser = new JsonParser();
			JsonElement element = parser.parse(jsonConfig);

			if (!element.isJsonObject()) {
				return mcpServers;
			}

			JsonObject jsonObject = element.getAsJsonObject();
			if (!jsonObject.has("mcpServers")) {
				return mcpServers;
			}

			JsonObject mcpServersObj = jsonObject.getAsJsonObject("mcpServers");

			for (Map.Entry<String, JsonElement> entry : mcpServersObj.entrySet()) {
				String serverName = entry.getKey();
				JsonObject serverConfig = entry.getValue().getAsJsonObject();

				McpServerInfo serverInfo = new McpServerInfo();
				serverInfo.setName(serverName);
				serverInfo.setInfoBody(serverConfig);

				mcpServers.put(serverName, serverInfo);
			}

		} catch (JsonSyntaxException e) {
			logger.warn("MCP JSON Syntax Exception: " + e.getMessage());
		} catch (Exception e) {
			logger.warn("MCP Exception: " + e.getMessage());
		}

		return mcpServers;
	}

	/**
	 * Get specific MCP server information
	 * @param serverName Server name
	 * @return MCP server info or null if not found
	 */
	public static McpServerInfo getMcpServerInfo(String serverName) {
		if (serverName == null || serverName.trim().isEmpty()) {
			return null;
		}

		Map<String, McpServerInfo> servers = getMcpServersConfig();
		return servers.get(serverName);
	}

	/**
	 * Check if MCP server is configured
	 * @param serverName Server name
	 * @return true if configured, false otherwise
	 */
	public static boolean isMcpServerConfigured(String serverName) {
		return getMcpServerInfo(serverName) != null;
	}

	/**
	 * Get all configured MCP server names
	 * @return Array of MCP server names
	 */
	public static String[] getMcpServerNames() {
		Map<String, McpServerInfo> servers = getMcpServersConfig();
		return servers.keySet().toArray(new String[0]);
	}

}