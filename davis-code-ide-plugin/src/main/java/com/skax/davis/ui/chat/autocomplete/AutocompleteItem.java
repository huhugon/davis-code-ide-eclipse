package com.skax.davis.ui.chat.autocomplete;

/**
 * Represents a single item in the autocomplete popup.
 */
public class AutocompleteItem {

	public enum ItemType {
		FILE, DIRECTORY, SKILL
	}

	private final String displayName;
	private final String description;
	private final String insertText;
	private final String absolutePath;
	private final ItemType type;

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

	public String getIcon() {
		switch (type) {
			case DIRECTORY: return "\uD83D\uDCC1";
			case SKILL: return "\u2699";
			default: return "\uD83D\uDCC4";
		}
	}
}
