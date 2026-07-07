package com.skax.davis.ui.chat.autocomplete;

import java.util.ArrayList;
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
	 * DC-952: 자동완성/슬래시 팝업이 현재 떠 있는지 여부.
	 * <p>browser KeyListener 의 ESC 분기가 팝업 닫기에 양보할지 판단하는 데 사용한다.</p>
	 */
	public boolean isPopupVisible() {
		return popupVisible;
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
		logger.debug("[AC] handleTextModifiedFromHtml: text='{}', len={}", text, text.length());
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
		logger.debug("[AC] detectTrigger result: trigger={}, text='{}', caretPos={}",
			trigger != null ? trigger.triggerChar : "null", text, caretPos);

		if (trigger == null) {
			hidePopup();
			return;
		}

		activeTrigger = trigger.triggerChar;
		triggerStartIndex = trigger.startIndex;

		String query = text.substring(trigger.startIndex + 1, caretPos);
		logger.debug("[AC] scheduling search: trigger='{}', query='{}'", activeTrigger, query);
		scheduleSearch(query);
	}

	/**
	 * Called from JS via BrowserFunction when user selects an item.
	 */
	public void handleSelection(String itemJson) {
		try {
			AutocompleteItem item = mapper.readValue(itemJson, AutocompleteItem.class);
			if (item == null || triggerStartIndex < 0) return;

			String insertText = item.getInsertText() + " ";
			int triggerIdx = triggerStartIndex;

			// Update HTML textarea via Browser JS (source of truth)
			if (browser != null && !browser.isDisposed()) {
				String safeInsert = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(insertText);
				String js = "(function(){" +
					"var el=document.getElementById('chat-input');" +
					"if(!el)return;" +
					"var text=el.value;" +
					"var before=text.substring(0," + triggerIdx + ");" +
					"var after=text.substring(el.selectionEnd||text.length);" +
					"var insert='" + safeInsert + "';" +
					"el.value=before+insert+after;" +
					"var pos=before.length+insert.length;" +
					"el.setSelectionRange(pos,pos);" +
					"el.focus();" +
					"el.dispatchEvent(new Event('input'));" +
					"})();";
				browser.execute(js);
			}

			// Sync to SWT inputArea if enabled
			if (!inputArea.isDisposed() && inputArea.isEnabled()) {
				try {
					String text = inputArea.getText();
					int caretPos = inputArea.getCaretPosition();
					if (caretPos > text.length()) caretPos = text.length();
					String before = text.substring(0, Math.min(triggerIdx, text.length()));
					String after = (caretPos < text.length()) ? text.substring(caretPos) : "";
					inputArea.setText(before + insertText + after);
					inputArea.setSelection(before.length() + insertText.length());
				} catch (Exception e) {
					logger.debug("SWT inputArea sync skipped: {}", e.getMessage());
				}
			}

			if (onItemSelected != null) {
				onItemSelected.accept(item, triggerIdx);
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
				// DC-1043: 클라이언트가 직접 처리하는 빌트인 슬래시 커맨드를 런타임 스킬 앞에 노출.
				results = new ArrayList<>();
				results.addAll(builtinSlashCommands(query));
				results.addAll(skillsSearchProvider.search(query));
			} else {
				return;
			}

			showPopup(results);
		};

		display.timerExec(activeTrigger == '@' ? 80 : 30, pendingSearch);
	}

	/**
	 * DC-1043: 클라이언트가 직접 처리하는 빌트인 슬래시 커맨드(런타임 미전송) 목록.
	 * 선택 시 handleSelection 이 후행 공백을 붙여 인자를 이어 입력하게 한다.
	 */
	private List<AutocompleteItem> builtinSlashCommands(String query) {
		List<AutocompleteItem> builtins = new ArrayList<>();
		String name = "rename";
		String desc = "현재 채팅 제목 변경 — /rename 새 제목";
		String lower = query == null ? "" : query.toLowerCase();
		if (lower.isEmpty() || name.contains(lower) || desc.toLowerCase().contains(lower)) {
			builtins.add(new AutocompleteItem(name, desc, "/" + name, null, AutocompleteItem.ItemType.COMMAND));
		}
		return builtins;
	}

	private void showPopup(List<AutocompleteItem> items) {
		if (browser == null || browser.isDisposed()) return;

		logger.debug("[AC] showPopup: items={}", items.size());
		try {
			// Use Jackson ObjectMapper for safe JSON serialization (no manual escaping)
			String jsonArray = mapper.writeValueAsString(items.stream().map(item -> {
				java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
				map.put("name", item.getDisplayName());
				map.put("desc", item.getDescription());
				map.put("insertText", item.getInsertText());
				map.put("absolutePath", item.getAbsolutePath());
				map.put("type", item.getType().name());
				return map;
			}).collect(java.util.stream.Collectors.toList()));

			// Safe JS injection: use Jackson-escaped JSON inside single-quoted string
			String safeJson = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(jsonArray);
			String safeTrigger = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(String.valueOf(activeTrigger));
			executeBrowserJS("showAutocompletePopup('" + safeTrigger + "', '" + safeJson + "');");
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

	// JSON escaping is now handled safely by Jackson ObjectMapper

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
