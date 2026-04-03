package com.skax.davis.ui.chat.autocomplete;

import java.util.List;
import java.util.function.BiConsumer;

import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Manages autocomplete triggers (@ for files, / for skills) on the SWT Text input.
 * Detects trigger characters, performs search, and controls the popup.
 */
public class AutocompleteManager {

	private static final Logger logger = LoggerFactory.getLogger(AutocompleteManager.class);

	private final Text inputArea;
	private final AutocompletePopup popup;
	private final FileSearchProvider fileSearchProvider;
	private final SkillsSearchProvider skillsSearchProvider;

	// Callback when an item is selected: (item, triggerStartIndex)
	private BiConsumer<AutocompleteItem, Integer> onItemSelected;

	// Current trigger state
	private char activeTrigger = 0;   // '@' or '/'
	private int triggerStartIndex = -1;

	// Debounce timer for search
	private Runnable pendingSearch;

	public AutocompleteManager(Text inputArea) {
		this.inputArea = inputArea;
		this.popup = new AutocompletePopup(inputArea);
		this.fileSearchProvider = new FileSearchProvider();
		this.skillsSearchProvider = new SkillsSearchProvider();

		popup.setOnSelect(this::handleSelection);
	}

	public void setOnItemSelected(BiConsumer<AutocompleteItem, Integer> callback) {
		this.onItemSelected = callback;
	}

	/**
	 * Call this from the input area's KeyListener.keyPressed().
	 * Returns true if the key was consumed by autocomplete.
	 */
	public boolean handleKeyPressed(KeyEvent e) {
		return popup.handleKey(e);
	}

	/**
	 * Call this from the input area's ModifyListener.
	 * Analyzes current text to detect triggers and update popup.
	 */
	public void handleTextModified() {
		String text = inputArea.getText();
		int caretPos = inputArea.getCaretPosition();

		if (text.isEmpty() || caretPos == 0) {
			deactivate();
			return;
		}

		// Check for active trigger
		TriggerInfo trigger = detectTrigger(text, caretPos);

		if (trigger == null) {
			deactivate();
			return;
		}

		activeTrigger = trigger.triggerChar;
		triggerStartIndex = trigger.startIndex;

		// Extract query after trigger character
		String query = text.substring(trigger.startIndex + 1, caretPos);

		// Debounced search
		scheduleSearch(query);
	}

	/**
	 * Detect if there's an active trigger at the current caret position.
	 */
	private TriggerInfo detectTrigger(String text, int caretPos) {
		// Scan backwards from caret to find trigger character
		for (int i = caretPos - 1; i >= 0; i--) {
			char c = text.charAt(i);

			// Found a space or newline before finding a trigger → no trigger
			if (c == ' ' || c == '\n' || c == '\r') {
				// Exception: '/' must be at position 0 or after a newline
				break;
			}

			if (c == '@') {
				// '@' can appear anywhere (after space or at start)
				if (i == 0 || text.charAt(i - 1) == ' ' || text.charAt(i - 1) == '\n') {
					return new TriggerInfo('@', i);
				}
				break;
			}
		}

		// Check for '/' at the very beginning of the text
		if (text.charAt(0) == '/' && caretPos >= 1) {
			// '/' only triggers at the start of input
			// Make sure there's no space before caret that breaks the command
			String beforeCaret = text.substring(0, caretPos);
			if (!beforeCaret.contains(" ") && !beforeCaret.contains("\n")) {
				return new TriggerInfo('/', 0);
			}
		}

		return null;
	}

	private void scheduleSearch(String query) {
		Display display = inputArea.getDisplay();

		// Cancel previous pending search
		if (pendingSearch != null) {
			display.timerExec(-1, pendingSearch);
		}

		pendingSearch = () -> {
			if (inputArea.isDisposed()) return;

			List<AutocompleteItem> results;
			if (activeTrigger == '@') {
				results = fileSearchProvider.search(query);
			} else if (activeTrigger == '/') {
				results = skillsSearchProvider.search(query);
			} else {
				return;
			}

			if (!inputArea.isDisposed()) {
				popup.setTrigger(activeTrigger);
				popup.show(results);
			}
		};

		// 100ms debounce for file search, immediate for skills (cached)
		int delay = (activeTrigger == '@') ? 100 : 50;
		display.timerExec(delay, pendingSearch);
	}

	private void handleSelection(AutocompleteItem item) {
		if (triggerStartIndex < 0 || inputArea.isDisposed()) return;

		String text = inputArea.getText();
		int caretPos = inputArea.getCaretPosition();

		// Replace the trigger + query with the selected item's insert text
		String before = text.substring(0, triggerStartIndex);
		String after = (caretPos < text.length()) ? text.substring(caretPos) : "";
		String insertText = item.getInsertText() + " ";

		String newText = before + insertText + after;
		inputArea.setText(newText);
		inputArea.setSelection(before.length() + insertText.length());

		// Notify callback
		if (onItemSelected != null) {
			onItemSelected.accept(item, triggerStartIndex);
		}

		deactivate();
	}

	private void deactivate() {
		activeTrigger = 0;
		triggerStartIndex = -1;
		popup.hide();
	}

	public void refreshSkills() {
		skillsSearchProvider.refresh();
	}

	public void dispose() {
		popup.dispose();
	}

	/**
	 * Internal class to hold trigger detection results.
	 */
	private static class TriggerInfo {
		final char triggerChar;
		final int startIndex;

		TriggerInfo(char triggerChar, int startIndex) {
			this.triggerChar = triggerChar;
			this.startIndex = startIndex;
		}
	}
}
