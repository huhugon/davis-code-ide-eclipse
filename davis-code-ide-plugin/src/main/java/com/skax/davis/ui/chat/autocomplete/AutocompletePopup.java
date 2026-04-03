package com.skax.davis.ui.chat.autocomplete;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * Custom-painted autocomplete popup inspired by Cursor/Claude Code.
 * Features:
 * - Positioned ABOVE the input area (like Cursor's @ menu)
 * - Custom rendered items with icon, name, and path on separate lines
 * - Highlighted selection with accent color
 * - Rounded corners via Shell region
 * - Header label showing context ("파일 검색" or "Skills")
 */
public class AutocompletePopup {

	private static final Logger logger = LoggerFactory.getLogger(AutocompletePopup.class);
	private static final int MAX_VISIBLE_ITEMS = 8;
	private static final int ITEM_HEIGHT = 36;
	private static final int POPUP_WIDTH = 400;
	private static final int HEADER_HEIGHT = 28;
	private static final int PADDING = 6;

	private Shell popup;
	private Canvas canvas;
	private Label headerLabel;
	private final Text inputArea;
	private Consumer<AutocompleteItem> onSelect;
	private final boolean isDark;

	private List<AutocompleteItem> currentItems = new ArrayList<>();
	private int selectedIndex = 0;
	private char currentTrigger = 0;

	// Theme colors
	private Color bgColor;
	private Color fgColor;
	private Color fgSecondaryColor;
	private Color selectedBgColor;
	private Color selectedFgColor;
	private Color borderColor;
	private Color headerBgColor;
	private Color accentColor;
	private Font nameFont;
	private Font descFont;
	private Font headerFont;
	private Font iconFont;

	public AutocompletePopup(Text inputArea) {
		this.inputArea = inputArea;
		this.isDark = DavisPreferenceUtil.isDarkTheme();
	}

	public void setOnSelect(Consumer<AutocompleteItem> onSelect) {
		this.onSelect = onSelect;
	}

	public void setTrigger(char trigger) {
		this.currentTrigger = trigger;
	}

	/**
	 * Show the popup with the given items, positioned above the input area.
	 */
	public void show(List<AutocompleteItem> items) {
		if (items == null || items.isEmpty()) {
			hide();
			return;
		}

		logger.debug("AutocompletePopup.show() called with {} items, trigger='{}'", items.size(), currentTrigger);

		Display display = inputArea.getDisplay();

		try {
			if (popup == null || popup.isDisposed()) {
				createPopup(display);
			}
		} catch (Exception e) {
			logger.error("Error creating popup", e);
			return;
		}

		this.currentItems = new ArrayList<>(items);
		this.selectedIndex = 0;

		// Update header
		if (headerLabel != null && !headerLabel.isDisposed()) {
			if (currentTrigger == '@') {
				headerLabel.setText("  \uD83D\uDD0D  파일 검색");
			} else if (currentTrigger == '/') {
				headerLabel.setText("  \u26A1  Skills / Commands");
			} else {
				headerLabel.setText("  자동완성");
			}
		}

		// Position and size
		positionPopup(items.size());

		// Redraw canvas
		if (canvas != null && !canvas.isDisposed()) {
			canvas.redraw();
		}

		if (!popup.isVisible()) {
			popup.setVisible(true);
		}

		// Keep focus on input
		inputArea.setFocus();
	}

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

		// Initialize colors
		initColors(display);

		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.verticalSpacing = 0;
		popup.setLayout(layout);
		popup.setBackground(bgColor);

		// Header
		Composite headerComp = new Composite(popup, SWT.NONE);
		headerComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		GridLayout headerLayout = new GridLayout(1, false);
		headerLayout.marginWidth = 0;
		headerLayout.marginHeight = 0;
		headerComp.setLayout(headerLayout);
		headerComp.setBackground(headerBgColor);

		headerLabel = new Label(headerComp, SWT.NONE);
		headerLabel.setText("  \uD83D\uDD0D  파일 검색");
		headerLabel.setFont(headerFont);
		headerLabel.setForeground(fgSecondaryColor);
		headerLabel.setBackground(headerBgColor);
		GridData headerLabelGd = new GridData(SWT.FILL, SWT.CENTER, true, false);
		headerLabelGd.heightHint = HEADER_HEIGHT;
		headerLabel.setLayoutData(headerLabelGd);

		// Separator line
		Label sep = new Label(popup, SWT.SEPARATOR | SWT.HORIZONTAL);
		sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		// Custom canvas for items
		canvas = new Canvas(popup, SWT.DOUBLE_BUFFERED | SWT.V_SCROLL);
		canvas.setBackground(bgColor);
		canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		canvas.addPaintListener(this::paintItems);

		// Mouse click on canvas
		canvas.addListener(SWT.MouseDown, event -> {
			int clickedIndex = event.y / ITEM_HEIGHT;
			if (clickedIndex >= 0 && clickedIndex < currentItems.size()) {
				selectedIndex = clickedIndex;
				canvas.redraw();
			}
		});

		canvas.addListener(SWT.MouseDoubleClick, event -> {
			int clickedIndex = event.y / ITEM_HEIGHT;
			if (clickedIndex >= 0 && clickedIndex < currentItems.size()) {
				selectedIndex = clickedIndex;
				selectCurrent();
			}
		});

		// Mouse hover highlight
		canvas.addListener(SWT.MouseMove, event -> {
			int hoverIndex = event.y / ITEM_HEIGHT;
			if (hoverIndex >= 0 && hoverIndex < currentItems.size() && hoverIndex != selectedIndex) {
				selectedIndex = hoverIndex;
				canvas.redraw();
			}
		});

		// Close popup when clicking outside
		popup.addListener(SWT.Deactivate, event -> {
			display.asyncExec(() -> {
				if (popup != null && !popup.isDisposed()) {
					if (display.getFocusControl() != inputArea) {
						hide();
					}
				}
			});
		});
	}

	private void initColors(Display display) {
		if (isDark) {
			bgColor = new Color(display, 30, 30, 30);         // #1e1e1e
			headerBgColor = new Color(display, 34, 39, 46);    // #22272e
			fgColor = new Color(display, 230, 237, 243);       // #e6edf3
			fgSecondaryColor = new Color(display, 139, 148, 158); // #8b949e
			selectedBgColor = new Color(display, 48, 54, 61);  // #30363d
			selectedFgColor = new Color(display, 88, 166, 255);// #58a6ff
			borderColor = new Color(display, 68, 76, 86);      // #444c56
			accentColor = new Color(display, 88, 166, 255);    // #58a6ff
		} else {
			bgColor = new Color(display, 255, 255, 255);
			headerBgColor = new Color(display, 246, 248, 250);
			fgColor = new Color(display, 36, 41, 47);
			fgSecondaryColor = new Color(display, 87, 96, 106);
			selectedBgColor = new Color(display, 218, 230, 248);
			selectedFgColor = new Color(display, 9, 105, 218);
			borderColor = new Color(display, 208, 215, 222);
			accentColor = new Color(display, 9, 105, 218);
		}

		nameFont = new Font(display, "Segoe UI", 11, SWT.NORMAL);
		descFont = new Font(display, "Segoe UI", 9, SWT.NORMAL);
		headerFont = new Font(display, "Segoe UI", 9, SWT.BOLD);
		iconFont = new Font(display, "Segoe UI", 12, SWT.NORMAL);
	}

	private void paintItems(PaintEvent e) {
		GC gc = e.gc;
		gc.setAntialias(SWT.ON);
		gc.setTextAntialias(SWT.ON);

		Rectangle clientArea = canvas.getClientArea();

		// Draw background
		gc.setBackground(bgColor);
		gc.fillRectangle(clientArea);

		for (int i = 0; i < currentItems.size() && i < MAX_VISIBLE_ITEMS; i++) {
			AutocompleteItem item = currentItems.get(i);
			int y = i * ITEM_HEIGHT;
			boolean isSelected = (i == selectedIndex);

			// Selected background
			if (isSelected) {
				gc.setBackground(selectedBgColor);
				gc.fillRectangle(0, y, clientArea.width, ITEM_HEIGHT);

				// Left accent bar (like Cursor)
				gc.setBackground(accentColor);
				gc.fillRectangle(0, y + 4, 3, ITEM_HEIGHT - 8);
			}

			// Icon
			int iconX = 12;
			int iconY = y + (ITEM_HEIGHT - 16) / 2;
			gc.setFont(iconFont);
			gc.setForeground(isSelected ? selectedFgColor : fgSecondaryColor);

			String icon;
			switch (item.getType()) {
				case DIRECTORY: icon = "\uD83D\uDCC1"; break; // 📁
				case SKILL:     icon = "\u26A1"; break;       // ⚡
				default:        icon = "\uD83D\uDCC4"; break; // 📄
			}
			gc.drawString(icon, iconX, iconY, true);

			// Name (primary text)
			int textX = 36;
			gc.setFont(nameFont);
			gc.setForeground(isSelected ? selectedFgColor : fgColor);

			String name = item.getDisplayName();
			int nameY = y + 4;
			gc.drawString(name, textX, nameY, true);

			// Description / path (secondary text)
			if (item.getDescription() != null && !item.getDescription().isEmpty()) {
				gc.setFont(descFont);
				gc.setForeground(fgSecondaryColor);

				String desc = item.getDescription();
				// Truncate if too long
				int maxDescWidth = clientArea.width - textX - 10;
				Point descExtent = gc.textExtent(desc);
				if (descExtent.x > maxDescWidth) {
					while (desc.length() > 3 && gc.textExtent(desc + "...").x > maxDescWidth) {
						desc = desc.substring(0, desc.length() - 1);
					}
					desc += "...";
				}
				gc.drawString(desc, textX, nameY + 16, true);
			}

			// Separator line (except last item)
			if (i < currentItems.size() - 1 && i < MAX_VISIBLE_ITEMS - 1) {
				gc.setForeground(isDark ? new Color(gc.getDevice(), 45, 51, 59) : new Color(gc.getDevice(), 234, 238, 242));
				gc.drawLine(12, y + ITEM_HEIGHT - 1, clientArea.width - 12, y + ITEM_HEIGHT - 1);
			}
		}
	}

	private void positionPopup(int itemCount) {
		int visibleItems = Math.min(itemCount, MAX_VISIBLE_ITEMS);
		int canvasHeight = visibleItems * ITEM_HEIGHT;
		int totalHeight = HEADER_HEIGHT + 2 + canvasHeight + PADDING; // header + sep + items + padding

		// Get the SashForm (parent of input area's container) position
		Composite inputParent = inputArea.getParent();
		Point parentLocation = inputParent.toDisplay(0, 0);

		// Position ABOVE the input area's parent container
		int x = parentLocation.x + 4;
		int y = parentLocation.y - totalHeight - 2;

		// If popup would go off-screen top, show it at the top of the input
		Rectangle screenBounds = inputArea.getDisplay().getPrimaryMonitor().getBounds();
		if (y < screenBounds.y) {
			y = screenBounds.y + 10;
		}

		// Ensure width doesn't exceed input area width
		int width = Math.min(POPUP_WIDTH, inputParent.getBounds().width - 8);
		if (width < 200) width = POPUP_WIDTH;

		popup.setBounds(x, y, width, totalHeight);

		// Update canvas size
		if (canvas != null && !canvas.isDisposed()) {
			GridData gd = (GridData) canvas.getLayoutData();
			gd.heightHint = canvasHeight;
			popup.layout(true, true);
		}
	}

	private void moveSelection(int direction) {
		if (currentItems.isEmpty()) return;

		selectedIndex += direction;
		if (selectedIndex < 0) selectedIndex = currentItems.size() - 1;
		if (selectedIndex >= currentItems.size()) selectedIndex = 0;
		if (selectedIndex >= MAX_VISIBLE_ITEMS) selectedIndex = MAX_VISIBLE_ITEMS - 1;

		if (canvas != null && !canvas.isDisposed()) {
			canvas.redraw();
		}
	}

	private void selectCurrent() {
		if (selectedIndex < 0 || selectedIndex >= currentItems.size()) return;

		AutocompleteItem item = currentItems.get(selectedIndex);
		hide();

		if (onSelect != null && item != null) {
			onSelect.accept(item);
		}
	}

	public void dispose() {
		if (popup != null && !popup.isDisposed()) {
			popup.dispose();
		}
	}
}
