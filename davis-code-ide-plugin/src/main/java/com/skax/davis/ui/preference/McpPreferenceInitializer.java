package com.skax.davis.ui.preference;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;

/**
 * Class used to initialize default preference values.
 */
public class McpPreferenceInitializer extends AbstractPreferenceInitializer {

	public void initializeDefaultPreferences() {
		IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();

		// Default MCP Servers Configuration
		String defaultMcpConfig = "{\n"
				+ "  \"mcpServers\": {\n"
				+ "    \"DAVIS-C\": {\n"
				+ "      \"url\": \"http://localhost:8080\",\n"
				+ "      \"enabled\": true,\n"
				+ "      \"description\": \"Default DAVIS-C MCP Server\"\n"
				+ "    }\n"
				+ "  }\n"
				+ "}";

		store.setDefault(McpPreferenceConstants.MCP_SERVERS_CONFIG, defaultMcpConfig);

		// Alternative STDIO MCP configuration example (commented out)
		// Users can configure MCP_FS_PATH environment variable for filesystem MCP server
		// Example: MCP_FS_PATH=C:\Users\myuser\project\node_modules\@modelcontextprotocol\server-filesystem\dist\index.js
		/*
		String defaultStdioMcpConfig = "{\n"
				+ "  \"mcpServers\": {\n"
				+ "    \"filesystem\": {\n"
				+ "      \"command\": \"node\",\n"
				+ "      \"args\": [\n"
				+ "        \"%MCP_FS_PATH%\",\n"
				+ "        \"%USERPROFILE%\\\\testmcp\"\n"
				+ "      ],\n"
				+ "      \"restrictions\": {\n"
				+ "        \"maxFileSizeMB\": 10,\n"
				+ "        \"allowedExtensions\": [ \".txt\", \".md\", \".csv\" ]\n"
				+ "      }\n"
				+ "    }\n"
				+ "  }\n"
				+ "}";
		*/
	}

}