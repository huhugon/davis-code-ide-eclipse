package com.skax.davis.mcp;

import java.util.List;

/**
 * Interface for MCP Server
 */
public interface IMcpServer {

	String getServerId();

	String getServerName();

	String getDescription();

	String getServerUrl();

	boolean isEnabled();

	boolean isConnected();

	List<ITool> getTools();

}