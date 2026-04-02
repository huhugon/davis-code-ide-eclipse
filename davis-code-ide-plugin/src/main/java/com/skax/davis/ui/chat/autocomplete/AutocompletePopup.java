package com.skax.davis.ui.chat.autocomplete;

import java.util.List;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * SWT Shell-based autocomplete popup for @ mentions and / commands.
 * Displays a filtered list of items with keyboard navigation.
 */
public class AutocompletePopup {

	private static final Logger logger = LoggerFactory.getLogger(AutocompletePopup.class);
	private static final int MAX_VISIBLE_ITEMS = 8;
	private static final int POPUP_WIDTH = 360;

	private Shell popup;
	private Table table;
	private final Text inputArea;
	private Consumer<AutocompleteItem> onSelect;
	private boolean isDark;

	public AutocompletePopup(Text inputArea) {
		this.inputArea = inputArea;
		this.isDark = DavisPreferenceUtil.isDarkTheme();
	}

	public void setOnSelect(Consumer<AutocompleteItem> onSelect) {
		this.onSelect = onSelect;
	}

	/**
	 * Show the popup with the given items, positioned above the input area.
	 */
	public void show(List<AutocompleteItem> items) {
		if (items == null || items.isEmpty()) {
			hide();
			return;
		}

		Display display = inputArea.getDisplay();

		if (popup == null || popup.isDisposed()) {
			createPopup(display);
		}

		// Populate table
		table.removeAll();
		for (AutocompleteItem item : items) {
			TableItem tableItem = new TableItem(table, SWT.NONE);
			String label = item.getIcon() + "  " + item.getDisplayName();
			if (item.getDescription() != null && !item.getDescription().isEmpty()) {
				label += "  —  " + item.getDescription();
			}
			tableItem.setText(label);
			tableItem.setData(item);
		}

		// Select first item
		if (table.getItemCount() > 0) {
			table.setSelection(0);
		}

		// Position popup above input area
		positionPopup(items.size());

		if (!popup.isVisible()) {
			popup.setVisible(true);
		}
	}

	/**
	 * Hide and dispose the popup.
	 */
	public void hide() {
		if (popup != null && !popup.isDisposed()) {
			popup.setVisible(false);
		}
	}

	public boolean isVisible() {
		return popup != null && !popup.isDisposed() && popup.isVisible();
	}

	/**
	 * Handle key events from the input area.
	 * Returns true if the key was consumed by the popup.
	 */
	public boolean handleKey(KeyEvent e) {
		if (!isVisible()) return false;

		switch (e.keyCode) {
			case SWT.ARROW_UP:
				moveSelection(-1);
				return true;
			case SWT.ARROW_DOWN:
				moveSelection(1);
				return true;
			case SWT.CR:
			case SWT.LF:
			case SWT.KEYPAD_CR:
				selectCurrent();
				return true;
			case SWT.TAB:
				selectCurrent();
				return true;
			case SWT.ESC:
				hide();
				return true;
			default:
				return false;
		}
	}

	private void createPopup(Display display) {
		popup = new Shell(inputArea.getShell(), SWT.NO_TRIM | SWT.ON_TOP | SWT.TOOL);
		popup.setLayout(new FillLayout());

		// Theme colors
		Color bg = isDark
			? new Color(display, 34, 39, 46)    // #22272e
			: new Color(display, 246, 248, 250); // #f6f8fa
		Color fg = isDark
			? new Color(display, 240, 240, 240)  // #f0f0f0
			: new Color(display, 36, 41, 47);    // #24292f

		popup.setBackground(bg);

		table = new Table(popup, SWT.SINGLE | SWT.FULL_SELECTION);
		table.setHeaderVisible(false);
		table.setLinesVisible(false);
		table.setBackground(bg);
		table.setForeground(fg);
		table.setFont(new Font(display, "Segoe UI", 11, SWT.NORMAL));

		// Double-click or Enter on table
		table.addListener(SWT.DefaultSelection, event -> selectCurrent());

		// Mouse click selection
		table.addListener(SWT.Selection, event -> {
			// Just highlight, don't select yet
		});

		// Handle mouse click to select
		table.addListener(SWT.MouseDoubleClick, event -> selectCurrent());

		// Forward key events from table back to input area handling
		table.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e) {
				if (e.keyCode == SWT.ESC) {
					hide();
					inputArea.setFocus();
				} else if (e.keyCode == SWT.CR || e.keyCode == SWT.LF || e.keyCode == SWT.TAB) {
					selectCurrent();
					inputArea.setFocus();
				}
			}
		});

		// Close popup when it loses focus
		popup.addListener(SWT.Deactivate, event -> {
			display.asyncExec(() -> {
				if (popup != null && !popup.isDisposed()) {
					// Only hide if focus didn't go to input area
					if (display.getFocusControl() != inputArea) {
						hide();
					}
				}
			});
		});
	}

	private void positionPopup(int itemCount) {
		int visibleItems = Math.min(itemCount, MAX_VISIBLE_ITEMS);
		int itemHeight = table.getItemHeight();
		int popupHeight = visibleItems * itemHeight + 4; // +4 for border

		// Get input area location in display coordinates
		Point inputLocation = inputArea.toDisplay(0, 0);
		Rectangle inputBounds = inputArea.getBounds();

		// Position above the input area
		int x = inputLocation.x;
		int y = inputLocation.y - popupHeight - 2;

		// Ensure popup doesn't go above screen
		if (y < 0) {
			y = inputLocation.y + inputBounds.height + 2; // Show below instead
		}

		popup.setBounds(x, y, POPUP_WIDTH, popupHeight);
	}

	private void moveSelection(int direction) {
		int current = table.getSelectionIndex();
		int count = table.getItemCount();
		if (count == 0) return;

		int next = current + direction;
		if (next < 0) next = count - 1;
		if (next >= count) next = 0;

		table.setSelection(next);
	}

	private void selectCurrent() {
		int index = table.getSelectionIndex();
		if (index < 0 || index >= table.getItemCount()) return;

		TableItem item = table.getItem(index);
		AutocompleteItem data = (AutocompleteItem) item.getData();

		hide();

		if (onSelect != null && data != null) {
			onSelect.accept(data);
		}
	}

	public void dispose() {
		if (popup != null && !popup.isDisposed()) {
			popup.dispose();
		}
	}
}
