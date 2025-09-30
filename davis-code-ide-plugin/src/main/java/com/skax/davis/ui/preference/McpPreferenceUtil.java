package com.skax.davis.ui.preference;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.jface.preference.IPreferenceStore;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.McpPreferencePage.McpServerInfo;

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
			ObjectMapper objectMapper = new ObjectMapper();
			JsonNode rootNode = objectMapper.readTree(jsonConfig);

			if (!rootNode.isObject()) {
				return mcpServers;
			}

			if (!rootNode.has("mcpServers")) {
				return mcpServers;
			}

			JsonNode mcpServersNode = rootNode.get("mcpServers");

			mcpServersNode.fields().forEachRemaining(entry -> {
				String serverName = entry.getKey();
				JsonNode serverConfigNode = entry.getValue();

				McpServerInfo serverInfo = new McpServerInfo();
				serverInfo.setName(serverName);
				serverInfo.setInfoBody(serverConfigNode);

				mcpServers.put(serverName, serverInfo);
			});

		} catch (JsonProcessingException e) {
			logger.warn("MCP JSON Processing Exception: " + e.getMessage());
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