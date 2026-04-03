package com.skax.davis.ui.chat.autocomplete;

import java.util.List;
import java.util.function.BiConsumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Text;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Manages autocomplete triggers (@ for files, / for skills) on the SWT Text input.
 * Renders the popup inside the Browser (HTML) instead of a separate SWT Shell.
 */
public class AutocompleteManager {

	private static final Logger logger = LoggerFactory.getLogger(AutocompleteManager.class);
	private static final ObjectMapper mapper = new ObjectMapper();

	private final Text inputArea;
	private final Browser browser;
	private final FileSearchProvider fileSearchProvider;
	private final SkillsSearchProvider skillsSearchProvider;

	private BiConsumer<AutocompleteItem, Integer> onItemSelected;

	// Current trigger state
	private char activeTrigger = 0;
	private int triggerStartIndex = -1;
	private boolean popupVisible = false;

	// Debounce
	private Runnable pendingSearch;

	public AutocompleteManager(Text inputArea, Browser browser) {
		this.inputArea = inputArea;
		this.browser = browser;
		this.fileSearchProvider = new FileSearchProvider();
		this.skillsSearchProvider = new SkillsSearchProvider();
	}

	public void setOnItemSelected(BiConsumer<AutocompleteItem, Integer> callback) {
		this.onItemSelected = callback;
	}

	/**
	 * Handle key events. Returns true if consumed by autocomplete.
	 */
	public boolean handleKeyPressed(KeyEvent e) {
		if (!popupVisible) return false;

		switch (e.keyCode) {
			case SWT.ARROW_UP:
				executeBrowserJS("moveAutocompleteSelection(-1);");
				return true;
			case SWT.ARROW_DOWN:
				executeBrowserJS("moveAutocompleteSelection(1);");
				return true;
			case SWT.CR:
			case SWT.LF:
			case SWT.KEYPAD_CR:
			case SWT.TAB:
				executeBrowserJS("confirmAutocompleteSelection();");
				return true;
			case SWT.ESC:
				hidePopup();
				return true;
			default:
				return false;
		}
	}

	/**
	 * Called from HTML textarea via SyncInputTextFunction.
	 * Uses text directly (no SWT caret position needed).
	 */
	public void handleTextModifiedFromHtml(String text) {
		if (text == null) { hidePopup(); return; }
		// For HTML textarea, caret is always at end of text
		handleTextWithCaret(text, text.length());
	}

	/**
	 * Called from SWT ModifyListener (via asyncExec). Fallback path.
	 */
	public void handleTextModified() {
		if (inputArea.isDisposed()) return;
		String text = inputArea.getText();
		int caretPos = inputArea.getCaretPosition();
		if (caretPos <= 0 || caretPos > text.length()) caretPos = text.length();
		handleTextWithCaret(text, caretPos);
	}

	private void handleTextWithCaret(String text, int caretPos) {
		if (text == null || text.isEmpty()) {
			hidePopup();
			return;
		}

		if (caretPos <= 0 || caretPos > text.length()) {
			caretPos = text.length();
		}

		TriggerInfo trigger = detectTrigger(text, caretPos);

		if (trigger == null) {
			hidePopup();
			return;
		}

		activeTrigger = trigger.triggerChar;
		triggerStartIndex = trigger.startIndex;

		String query = text.substring(trigger.startIndex + 1, caretPos);
		scheduleSearch(query);
	}

	/**
	 * Called from JS via BrowserFunction when user selects an item.
	 */
	public void handleSelection(String itemJson) {
		try {
			AutocompleteItem item = mapper.readValue(itemJson, AutocompleteItem.class);
			if (item == null || triggerStartIndex < 0 || inputArea.isDisposed()) return;

			String text = inputArea.getText();
			int caretPos = inputArea.getCaretPosition();
			if (caretPos > text.length()) caretPos = text.length();

			String before = text.substring(0, triggerStartIndex);
			String after = (caretPos < text.length()) ? text.substring(caretPos) : "";
			String insertText = item.getInsertText() + " ";

			inputArea.setText(before + insertText + after);
			inputArea.setSelection(before.length() + insertText.length());
			inputArea.setFocus();

			if (onItemSelected != null) {
				onItemSelected.accept(item, triggerStartIndex);
			}

			popupVisible = false;
		} catch (Exception e) {
			logger.error("Error handling autocomplete selection", e);
		}
	}

	private TriggerInfo detectTrigger(String text, int caretPos) {
		if (text == null || text.isEmpty() || caretPos <= 0) return null;
		int pos = Math.min(caretPos, text.length());
		String beforeCaret = text.substring(0, pos);

		// '/' at position 0
		if (beforeCaret.charAt(0) == '/' && !beforeCaret.contains(" ") && !beforeCaret.contains("\n")) {
			return new TriggerInfo('/', 0);
		}

		// Scan backwards for '@'
		for (int i = pos - 1; i >= 0; i--) {
			char c = beforeCaret.charAt(i);
			if (c == ' ' || c == '\n' || c == '\r' || c == '\t') break;
			if (c == '@') {
				if (i == 0 || Character.isWhitespace(beforeCaret.charAt(i - 1))) {
					return new TriggerInfo('@', i);
				}
				break;
			}
		}
		return null;
	}

	private void scheduleSearch(String query) {
		Display display = inputArea.getDisplay();
		if (pendingSearch != null) {
			display.timerExec(-1, pendingSearch);
		}

		pendingSearch = () -> {
			if (inputArea.isDisposed() || browser.isDisposed()) return;

			List<AutocompleteItem> results;
			if (activeTrigger == '@') {
				results = fileSearchProvider.search(query);
			} else if (activeTrigger == '/') {
				results = skillsSearchProvider.search(query);
			} else {
				return;
			}

			showPopup(results);
		};

		display.timerExec(activeTrigger == '@' ? 80 : 30, pendingSearch);
	}

	private void showPopup(List<AutocompleteItem> items) {
		if (browser.isDisposed()) return;

		try {
			// Convert items to JSON array
			StringBuilder json = new StringBuilder("[");
			for (int i = 0; i < items.size(); i++) {
				AutocompleteItem item = items.get(i);
				if (i > 0) json.append(",");
				json.append("{");
				json.append("\"name\":").append(escapeJsonValue(item.getDisplayName())).append(",");
				json.append("\"desc\":").append(escapeJsonValue(item.getDescription())).append(",");
				json.append("\"insertText\":").append(escapeJsonValue(item.getInsertText())).append(",");
				json.append("\"absolutePath\":").append(escapeJsonValue(item.getAbsolutePath())).append(",");
				json.append("\"type\":\"").append(item.getType().name()).append("\"");
				json.append("}");
			}
			json.append("]");

			String trigger = String.valueOf(activeTrigger);
			String escaped = json.toString().replace("\\", "\\\\").replace("'", "\\'");
			executeBrowserJS("showAutocompletePopup('" + trigger + "', '" + escaped + "');");
			popupVisible = true;
		} catch (Exception e) {
			logger.error("Error showing autocomplete popup", e);
		}
	}

	private void hidePopup() {
		activeTrigger = 0;
		triggerStartIndex = -1;
		popupVisible = false;
		executeBrowserJS("hideAutocompletePopup();");
	}

	private void executeBrowserJS(String js) {
		if (browser != null && !browser.isDisposed()) {
			browser.execute(js);
		}
	}

	private String escapeJsonValue(String value) {
		if (value == null) return "null";
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"";
	}

	public void refreshSkills() {
		skillsSearchProvider.refresh();
	}

	public void dispose() {
		// No SWT resources to dispose - popup is HTML-based
	}

	private static class TriggerInfo {
		final char triggerChar;
		final int startIndex;
		TriggerInfo(char triggerChar, int startIndex) {
			this.triggerChar = triggerChar;
			this.startIndex = startIndex;
		}
	}
}
