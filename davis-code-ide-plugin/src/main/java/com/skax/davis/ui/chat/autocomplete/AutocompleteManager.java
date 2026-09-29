package com.skax.davis.ui.chat.autocomplete;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

		// DC-980: '/' 슬래시 2단계 판정·팝업은 JS(DavisSlash) 로 일원화. Java 는 개입하지 않는다.
		// (여기서 hidePopup 을 부르면 JS 가 렌더한 슬래시 팝업을 닫아버리므로 그냥 반환.)
		if (text.startsWith("/")) {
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

		// DC-980: '/' 슬래시는 JS(DavisSlash) 가 2단계로 처리 — Java detectTrigger 는 '@' 만 담당.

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

			// DC-980: '/' 는 JS(DavisSlash) 로컬 처리로 이관 — Java 는 '@' 파일검색만 담당.
			if (activeTrigger != '@') {
				return;
			}
			List<AutocompleteItem> results = fileSearchProvider.search(query);

			showPopup(results);
		};

		display.timerExec(80, pendingSearch);
	}

	/**
	 * DC-980/DC-1043: 클라이언트가 직접 처리하는 빌트인 커맨드(런타임 미전송). 슬래시 레지스트리에 병합된다.
	 * canonical 이름은 접두사 없는 command 이므로 display == name.
	 */
	private List<AutocompleteItem> builtinRegistryCommands() {
		List<AutocompleteItem> builtins = new ArrayList<>();
		builtins.add(new AutocompleteItem("rename", "현재 채팅 제목 변경 — /rename 새 제목", "/rename", null, AutocompleteItem.ItemType.COMMAND));
		builtins.add(new AutocompleteItem("clear", "새 채팅 시작 — /clear", "/clear", null, AutocompleteItem.ItemType.COMMAND));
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
		// DC-980: 재로딩 시 캐시 무효화 + 병합 레지스트리 재push(§6).
		refreshAndPushRegistry();
	}

	// ── DC-980: 슬래시 2단계 레지스트리 push (builtin + runtime 캐시 병합) ──────────

	/**
	 * 캐시가 없으면 lazy 로드 후 병합 레지스트리를 webview 로 push.
	 * (webview 준비 시 / '/' 2단계 진입 시 cache miss lazy fetch 경로)
	 */
	public void pushRegistry() {
		loadAndPush(false);
	}

	/**
	 * 캐시를 강제 무효화·재로딩한 뒤 병합 레지스트리를 push. (RUNNING 전환·재로딩 시)
	 */
	public void refreshAndPushRegistry() {
		loadAndPush(true);
	}

	private void loadAndPush(boolean force) {
		// HTTP 로드가 UI 스레드를 막지 않도록 백그라운드에서 로드 후 UI 스레드에서 push.
		Thread t = new Thread(() -> {
			try {
				if (force) {
					skillsSearchProvider.refresh();
				}
			} catch (Exception e) {
				// refresh 실패해도 스냅샷(기존 캐시 or defaults)으로 push. 다만 조용히 삼키면
				// "레지스트리가 안 갱신되는데 이유가 없다"는 진단 불가로 이어지므로 로그는 남긴다.
				logger.warn("Slash registry refresh failed; pushing existing snapshot", e);
			}
			List<AutocompleteItem> skills;
			try {
				skills = skillsSearchProvider.snapshot();
			} catch (Exception e) {
				logger.warn("Slash registry snapshot failed; pushing builtins only", e);
				skills = new ArrayList<>();
			}
			pushRegistryNow(skills);
		}, "davis-slash-registry");
		t.setDaemon(true);
		t.start();
	}

	private void pushRegistryNow(List<AutocompleteItem> skills) {
		try {
			List<Map<String, String>> reg = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			// builtin: /loop — 1단계(카테고리 레벨) topLevel 커맨드. 채팅 컨텍스트 조작이
			// 아닌 독립 기능이라 /command 하위가 아니라 카테고리와 나란히 노출한다.
			// 인터셉트 없음 — 일반 chat 텍스트로 전송되고 Runtime 슬래시 커맨드가 파싱한다.
			Map<String, String> loopCmd = new LinkedHashMap<>();
			loopCmd.put("name", "loop");
			loopCmd.put("description", "세션 루프 시작 — /loop [간격(예: 5m)] [횟수(예: 5회)] 반복할 지시");
			loopCmd.put("type", "command");
			loopCmd.put("topLevel", "true");
			reg.add(loopCmd);
			seen.add("command loop");
			// builtin: /schedule — 같은 topLevel 커맨드. /loop 과 성격이 갈린다:
			// 루프는 이 세션 안에서 반복하고, 예약은 세션·런타임을 넘어 살아남아
			// 사용자가 없는 시각에 스스로 실행된다. 파싱은 Runtime 단일 정본.
			Map<String, String> scheduleCmd = new LinkedHashMap<>();
			scheduleCmd.put("name", "schedule");
			scheduleCmd.put("description", "예약 실행 — /schedule <cron(예: 0 9 * * 1-5)|지연(예: 10m)> 지시 · list 목록 · delete <ID> 삭제");
			scheduleCmd.put("type", "command");
			scheduleCmd.put("topLevel", "true");
			reg.add(scheduleCmd);
			seen.add("command schedule");
			for (AutocompleteItem b : builtinRegistryCommands()) {
				addRegistryItem(reg, seen, b);
			}
			if (skills != null) {
				for (AutocompleteItem s : skills) {
					addRegistryItem(reg, seen, s);
				}
			}
			String json = mapper.writeValueAsString(reg);
			if (browser == null || browser.isDisposed()) return;
			Display.getDefault().asyncExec(() -> {
				if (browser == null || browser.isDisposed()) return;
				String safe = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(json);
				browser.execute("if(typeof window.davisSlashRegistry==='function')window.davisSlashRegistry('" + safe + "');");
			});
		} catch (Exception e) {
			logger.error("Failed to push slash registry", e);
		}
	}

	private void addRegistryItem(List<Map<String, String>> reg, Set<String> seen, AutocompleteItem it) {
		String cat = typeToCategory(it.getType());
		if (cat == null) return; // FILE/DIRECTORY 제외
		String name = it.getDisplayName(); // canonical(와이어)명
		if (name == null || name.isEmpty()) return;
		String key = cat + " " + name;
		if (!seen.add(key)) return; // builtin/runtime 중복 제거
		Map<String, String> m = new LinkedHashMap<>();
		m.put("name", name);
		m.put("description", it.getDescription() == null ? "" : it.getDescription());
		m.put("type", cat);
		// DC-980: mcp-tool 은 소속 서버(canonical)를 JS 로 전달해야 힌트/고정이 동작.
		if (it.getServer() != null && !it.getServer().isEmpty()) {
			m.put("server", it.getServer());
		}
		reg.add(m);
	}

	private static String typeToCategory(AutocompleteItem.ItemType t) {
		if (t == null) return null;
		switch (t) {
			case SKILL: return "skill";
			case MCP: return "mcp";
			case MCP_TOOL: return "mcp-tool";
			case AGENT: return "agent";
			case COMMAND: return "command";
			default: return null;
		}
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
