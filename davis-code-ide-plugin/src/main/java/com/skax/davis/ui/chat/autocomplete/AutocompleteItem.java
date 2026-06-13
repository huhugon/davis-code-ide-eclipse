package com.skax.davis.ui.chat.autocomplete;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Represents a single item in the autocomplete popup.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AutocompleteItem {

	public enum ItemType {
		FILE, DIRECTORY, SKILL, COMMAND, MCP, AGENT
	}

	@JsonProperty("name")
	private String displayName;

	@JsonProperty("desc")
	private String description;

	private String insertText;
	private String absolutePath;
	private ItemType type;

	public AutocompleteItem() {}

	public AutocompleteItem(String displayName, String description, String insertText, String absolutePath, ItemType type) {
		this.displayName = displayName;
		this.description = description;
		this.insertText = insertText;
		this.absolutePath = absolutePath;
		this.type = type;
	}

	public String getDisplayName() { return displayName; }
	public String getDescription() { return description; }
	public String getInsertText() { return insertText; }
	public String getAbsolutePath() { return absolutePath; }
	public ItemType getType() { return type; }
}
