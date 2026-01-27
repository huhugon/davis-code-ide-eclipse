package com.skax.davis.mcp;

import java.util.List;
import java.util.Map;

/**
 * Interface for MCP Tool
 */
public interface ITool {

	String getName();

	String getDescription();

	String getVersion();

	String getCategory();

	boolean isEnabled();

	boolean isSafe();

	List<String> getPermissions();

	Map<String, Object> getInputSchema();

	Map<String, Object> getMetadata();

}