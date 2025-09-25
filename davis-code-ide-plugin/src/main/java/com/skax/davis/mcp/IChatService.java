package com.skax.davis.mcp;

import java.util.List;

/**
 * Interface for Chat Service with MCP support
 */
public interface IChatService {

	List<IMcpServer> getMcpServers();

	void registerMcpServersByJsonText(String jsonText);

	boolean unregisterMcpServer(String serverId);

}