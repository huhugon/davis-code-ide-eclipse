package com.skax.davis.ui.chat.view;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabFolder2Adapter;
import org.eclipse.swt.custom.CTabFolderEvent;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.jface.action.IStatusLineManager;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.part.ViewPart;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.StringEscapeUtil;

/**
 * ChatView is the main view container that manages multiple chat tabs.
 * Each tab contains a ChatContentView instance with independent chat functionality.
 *
 * This is the refactored version that supports tabbed interface.
 */
public class ChatView extends ViewPart {

	public static final String ID = "com.skax.davis.ui.chat.view.ChatView";

	private static final Logger logger = LoggerFactory.getLogger(ChatView.class);

	private CTabFolder tabFolder;
	private List<ChatContentView> contentViews = new ArrayList<>();
	private List<CTabItem> tabItems = new ArrayList<>();
	private int tabCounter = 1;

	// Global message input history shared across all tabs
	private static final int MAX_HISTORY_SIZE = 10;
	private List<String> recentRequestMessage = new ArrayList<>();

	// Resources for tab styling
	private Color darkBackground;
	private Color selectedBackground;
	private Color foreground;
	private Color selectedForeground;  // Bright yellow for selected tab
	private Font tabFont;
	private Font selectedTabFont;  // Bold font for selected tab

	// Migration flag for backward compatibility
	private IMemento savedMemento;

	private static final boolean USE_TAB_MULTI_BROWSER_UI = false;

	// StatusLine contribution for runtime status
	private StatusLineRuntimeContribution statusLineContribution;

	// DC-777: StatusLine contribution for active isolated worktree
	private com.skax.davis.ui.statusline.StatusLineWorktreeContribution worktreeStatusLineContribution;

	// DC-1043: 채팅 패널 타이틀 설정 변경 리스너 (설정 변경 시 setPartName 즉시 반영)
	private IPropertyChangeListener chatTitleListener;

	@Override
	public void init(IViewSite site, IMemento memento) throws PartInitException {
		super.init(site, memento);
		this.savedMemento = memento;

		// DC-1043: 사용자가 지정한 채팅 패널 타이틀 적용 (plugin.xml view name 보다 우선).
		setPartName(DavisPreferenceUtil.getChatTitle());
		registerChatTitleListener();

		// Restore message history from memento
		if (memento != null) {
			for (int i = 0; i < MAX_HISTORY_SIZE; i++) {
				String message = memento.getString("recentRequestMessage_" + i);
				if (message != null) {
					recentRequestMessage.add(message);
				} else {
					break; // No more history items
				}
			}
			logger.debug("Restored {} message history items", recentRequestMessage.size());
		}

		logger.debug("ChatView init with memento");
	}

	/**
	 * DC-1043: 채팅 패널 타이틀 설정(CHAT_TITLE) 변경을 감지해 즉시 setPartName 으로 반영한다.
	 * Preference 저장은 비-UI 스레드에서 올 수 있으므로 Display 스레드에서 갱신한다.
	 */
	private void registerChatTitleListener() {
		chatTitleListener = new IPropertyChangeListener() {
			@Override
			public void propertyChange(PropertyChangeEvent event) {
				if (DavisPreferenceConstants.CHAT_TITLE.equals(event.getProperty())) {
					Display.getDefault().asyncExec(() -> setPartName(DavisPreferenceUtil.getChatTitle()));
				}
			}
		};
		DavisCodeUI.getDefault().getPreferenceStore().addPropertyChangeListener(chatTitleListener);
	}

	@Override
	public void createPartControl(Composite parent) {
		logger.debug("ChatView createPartControl - creating tab container");

		// Configure native toolbar
		configureToolbar();

		// Create CTabFolder for managing multiple chat tabs (without BORDER and CLOSE)
		// Tabs are used internally for managing multiple connections but not visible to user
		tabFolder = new CTabFolder(parent, SWT.NONE);
		tabFolder.setSimple(true);
		tabFolder.setUnselectedCloseVisible(false);
		tabFolder.setMinimizeVisible(false);
		tabFolder.setMaximizeVisible(false);

		// Completely hide tab header area
		if(!USE_TAB_MULTI_BROWSER_UI) {
			tabFolder.setTabHeight(0);	// 탭영역 on/off
		}
		tabFolder.setBorderVisible(false);

		// Style tab folder to match browser theme
		Display display = Display.getDefault();

		// Set colors based on theme preference
		if (DavisPreferenceUtil.isDarkTheme()) {
			// Dark theme colors
			this.darkBackground = new Color(display, 30, 30, 30);  // #1e1e1e
			this.selectedBackground = new Color(display, 45, 51, 59);  // #2d333b (lighter for selected tab)
			this.foreground = new Color(display, 171, 178, 191);  // #adb2bf (light gray for inactive tabs)
			this.selectedForeground = new Color(display, 251, 191, 36);  // #fbbf24 (bright yellow for active tab)
		} else {
			// Light theme colors
			this.darkBackground = new Color(display, 246, 248, 250);  // #f6f8fa (light gray background)
			this.selectedBackground = new Color(display, 231, 234, 237);  // #e7eaed (slightly darker for selected tab)
			this.foreground = new Color(display, 87, 96, 106);  // #57606a (dark gray for inactive tabs)
			this.selectedForeground = new Color(display, 9, 105, 218);  // #0969da (GitHub blue for active tab)
		}

		tabFolder.setBackground(this.darkBackground);
		tabFolder.setForeground(this.foreground);
		tabFolder.setSelectionBackground(this.selectedBackground);
		// Don't set global selection foreground - use individual tab setForeground() instead
		// tabFolder.setSelectionForeground(this.selectedForeground);  // This conflicts with tabItem.setForeground()

		// Set larger font for tabs (normal weight for inactive tabs)
		FontData[] fontData = tabFolder.getFont().getFontData();
		for (FontData fd : fontData) {
			fd.setHeight(11);  // Increased from default (usually 9)
		}
		this.tabFont = new Font(display, fontData);
		tabFolder.setFont(this.tabFont);

		// Set bold font for selected tab
		FontData[] boldFontData = tabFolder.getFont().getFontData();
		for (FontData fd : boldFontData) {
			fd.setHeight(11);
			fd.setStyle(SWT.BOLD);  // Make it bold
		}
		this.selectedTabFont = new Font(display, boldFontData);

		// Note: CTabFolder doesn't have direct setSelectionFont method
		// We'll need to set font on individual tab items when they're created/selected

		// Remove context menu (no right-click menu)
		if(!USE_TAB_MULTI_BROWSER_UI) {
			tabFolder.setMenu(null);	// 탭영역 on/off
		}

		// Add tab selection listener
		tabFolder.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				onTabSelected();
			}
		});

		// Add tab close listener
		tabFolder.addCTabFolder2Listener(new CTabFolder2Adapter() {
			@Override
			public void close(CTabFolderEvent event) {
				onTabClose(event);
			}
		});

		// Context menu for tab management is disabled (tabs are hidden)
		if(USE_TAB_MULTI_BROWSER_UI) {
			createTabContextMenu();	// 탭영역 on/off
		}

		// Restore tabs from memento or create default tabs
		if (savedMemento != null) {
			restoreTabs(savedMemento);
		} else {
			// Create default tabs (hardcoded: 3 tabs)
			createNewTab("Chat 1", null);
			// Select first tab
			tabFolder.setSelection(0);
			tabCounter = 1;
		}
	}

	/**
	 * Create a new chat tab
	 * @param title the tab title
	 * @param memento optional memento to restore state from
	 * @return the created ChatContentView
	 */
	public ChatContentView createNewTab(String title, IMemento memento) {
		logger.debug("Creating new tab: {}", title);

		// Create tab item (without CLOSE button since tabs are hidden)
		CTabItem tabItem = new CTabItem(tabFolder, SWT.NONE);
		tabItem.setText(title);

		// Create composite for tab content
		Composite tabComposite = new Composite(tabFolder, SWT.NONE);
		tabComposite.setLayout(new FillLayout());

		// Create ChatContentView instance
		ChatContentView contentView = new ChatContentView(tabComposite, this);

		// Restore state if memento provided
		if (memento != null) {
			contentView.restoreState(memento);
		}

		// Create the UI controls
		contentView.createControl();

		// Set tab control
		tabItem.setControl(tabComposite);
		tabItem.setData(contentView);

		// Add to lists
		tabItems.add(tabItem);
		contentViews.add(contentView);

		// Select the new tab
		tabFolder.setSelection(tabItem);

		// Set bold font and yellow color for the newly selected tab
		tabItem.setFont(this.selectedTabFont);
		tabItem.setForeground(this.selectedForeground);

		// Update fonts and colors for all other tabs to normal
		for (int i = 0; i < tabItems.size() - 1; i++) {
			tabItems.get(i).setFont(this.tabFont);
			tabItems.get(i).setForeground(this.foreground);
		}

		// Force immediate layout on tab folder and composite
		tabFolder.layout(true, true);
		tabComposite.layout(true, true);

		// Schedule delayed layout refresh to ensure browser gets correct size
		// This is needed because the browser is a native component that needs time to initialize
		Display.getDefault().timerExec(100, () -> {
			if (!tabComposite.isDisposed()) {
				// Force layout on the entire tab structure
				tabFolder.layout(true, true);
				tabComposite.layout(true, true);
				contentView.refreshLayout();
			}
		});

		// Defer setFocus to next UI tick to avoid racing with the native
		// Browser layout initialization above (see onTabSelected for details).
		final ChatContentView viewToFocus = contentView;
		Display.getDefault().asyncExec(() -> {
			if (viewToFocus != null) {
				viewToFocus.setFocus();
			}
		});

		logger.debug("Tab created successfully: {}", title);
		return contentView;
	}

	/**
	 * Get the currently active ChatContentView
	 * @return the active content view, or null if no tab is selected
	 */
	public ChatContentView getActiveContentView() {
		int index = tabFolder.getSelectionIndex();
		if (index >= 0 && index < contentViews.size()) {
			return contentViews.get(index);
		}
		return null;
	}

	/**
	 * 모든 탭의 WebSocket 재연결 트리거 (Runtime 재시작 후 호출)
	 */
	public void retryConnectionAllTabs() {
		for (ChatContentView view : contentViews) {
			try {
				if (view.getChatViewFacade() != null) {
					view.getChatViewFacade().retryConnection();
				}
			} catch (Exception e) {
				logger.warn("retryConnection failed for tab: {}", e.getMessage());
			}
		}
	}

	/**
	 * 모든 탭의 WebSocket을 강제 재연결한다.
	 *
	 * <p>외부 Runtime 모드에서 포트 등 엔드포인트가 바뀐 경우 사용한다.
	 * {@link #retryConnectionAllTabs()}는 기존 소켓이 살아있으면 새 엔드포인트로
	 * 다시 연결하지 않으므로(connectManually가 isConnected에서 조기 종료),
	 * 이 메서드는 기존 소켓을 닫고 새로 연결한다.</p>
	 */
	public void reconnectAllTabsForced() {
		for (ChatContentView view : contentViews) {
			try {
				if (view.getChatViewFacade() != null) {
					view.getChatViewFacade().forceReconnect();
				}
			} catch (Exception e) {
				logger.warn("forceReconnect failed for tab: {}", e.getMessage());
			}
		}
	}

	/**
	 * 모든 탭의 Runtime 상태 폴러를 즉시 갱신한다.
	 *
	 * <p>RuntimeStatusPoller는 STOPPED 상태에서 SLOW(10초) 주기로 폴링하므로,
	 * Runtime이 외부 트리거(설치/재시작)로 RUNNING이 되어도 다음 폴까지 노란 상태가 유지된다.
	 * 이 메서드는 즉시 한 번 폴링하여 상태 표시를 갱신한다.</p>
	 */
	public void forceRuntimeStatusUpdateAllTabs() {
		for (ChatContentView view : contentViews) {
			try {
				view.forceRuntimeStatusUpdate();
			} catch (Exception e) {
				logger.warn("forceRuntimeStatusUpdate failed for tab: {}", e.getMessage());
			}
		}
	}

	/**
	 * Runtime 재설치/재기동 직후 ChatView를 새 Runtime 프로세스에 리바인딩한다.
	 *
	 * <p>WebSocket을 강제 재연결하고 상태 폴러를 즉시 깨운다.
	 * 챗뷰를 닫았다가 다시 여는 워크어라운드 없이 노란불→연두불 전이와
	 * 첫 메시지 전송이 정상화된다.</p>
	 *
	 * <p>호출자: {@code InstallFromFileHandler}.</p>
	 */
	public static void reconnectAfterRuntimeRefresh() {
		Display.getDefault().asyncExec(() -> {
			try {
				org.eclipse.ui.IWorkbench workbench = org.eclipse.ui.PlatformUI.getWorkbench();
				if (workbench == null) {
					return;
				}
				org.eclipse.ui.IWorkbenchWindow window = workbench.getActiveWorkbenchWindow();
				if (window == null) {
					return;
				}
				org.eclipse.ui.IWorkbenchPage page = window.getActivePage();
				if (page == null) {
					return;
				}
				ChatView chatView = (ChatView) page.findView(ID);
				if (chatView == null) {
					return;
				}
				chatView.reconnectAllTabsForced();
				chatView.forceRuntimeStatusUpdateAllTabs();
			} catch (Exception e) {
				logger.warn("Reconnect after runtime refresh failed: {}", e.getMessage());
			}
		});
	}

	/**
	 * Runtime 설정 변경을 반영해 WebSocket을 다시 연결한다.
	 *
	 * <ul>
	 *   <li>내부 Runtime 모드: Runtime 프로세스를 재시작한 뒤 모든 탭을 재연결한다.</li>
	 *   <li>외부 Runtime 모드: IDE는 외부 Runtime 프로세스를 소유하지 않으므로
	 *       재시작 없이 새 엔드포인트로 강제 재연결만 수행한다.</li>
	 * </ul>
	 *
	 * 호출자: {@code ReloadRuntimeHandler}, {@code DavisRuntimePreferencePage}.
	 */
	public static void restartRuntimeAndReconnect() {
		final boolean external = DavisPreferenceUtil.isRuntimeExternal();
		String jobName = external ? "Runtime 재연결" : "Runtime 재시작";
		new org.eclipse.core.runtime.jobs.Job(jobName) {
			@Override
			protected org.eclipse.core.runtime.IStatus run(org.eclipse.core.runtime.IProgressMonitor monitor) {
				try {
					if (external) {
						// 외부 Runtime: 프로세스 관리 없이 새 엔드포인트로 즉시 재연결
						Display.getDefault().asyncExec(() -> {
							try {
								ChatView chatView = (ChatView) org.eclipse.ui.PlatformUI.getWorkbench()
									.getActiveWorkbenchWindow().getActivePage()
									.findView(ID);
								if (chatView != null) {
									chatView.reconnectAllTabsForced();
								}
							} catch (Exception e) {
								logger.warn("External runtime reconnect failed: {}", e.getMessage());
							}
						});
					} else {
						com.skax.davis.runtime.RuntimeManager.getInstance().requestRestart();
						Thread.sleep(3000);
						Display.getDefault().asyncExec(() -> {
							try {
								ChatView chatView = (ChatView) org.eclipse.ui.PlatformUI.getWorkbench()
									.getActiveWorkbenchWindow().getActivePage()
									.findView(ID);
								if (chatView != null) {
									chatView.retryConnectionAllTabs();
								}
							} catch (Exception e) {
								logger.warn("Auto-reconnect after restart failed: {}", e.getMessage());
							}
						});
					}
				} catch (Exception e) {
					logger.error("Runtime restart/reconnect failed: {}", e.getMessage());
				}
				return org.eclipse.core.runtime.Status.OK_STATUS;
			}
		}.schedule();
	}

	/**
	 * Handle tab selection change
	 */
	private void onTabSelected() {
		int index = tabFolder.getSelectionIndex();
		if (index >= 0 && index < tabItems.size()) {
			// Update fonts and colors for all tabs (selected = bold + yellow, others = normal + gray)
			for (int i = 0; i < tabItems.size(); i++) {
				CTabItem item = tabItems.get(i);
				if (i == index) {
					// Selected tab: bold font + bright yellow color
					item.setFont(this.selectedTabFont);
					item.setForeground(this.selectedForeground);
				} else {
					// Inactive tabs: normal font + light gray color
					item.setFont(this.tabFont);
					item.setForeground(this.foreground);
				}
			}

			CTabItem selectedItem = tabItems.get(index);

			// Force layout on tab folder first to ensure tab gets proper size
			tabFolder.layout(true, true);

			// Then layout the tab composite
			if (selectedItem.getControl() instanceof Composite) {
				Composite tabComposite = (Composite) selectedItem.getControl();
				if (!tabComposite.isDisposed()) {
					tabComposite.layout(true, true);
					tabComposite.redraw();
					tabComposite.update();
				}
			}

			// Refresh the content view to trigger browser resize
			ChatContentView activeView = getActiveContentView();
			if (activeView != null) {
				activeView.refreshLayout();
				activeView.onTabActivated(); // Update active editor display
				// Defer setFocus to next UI tick. Running setFocus in the same
				// dispatch as refreshLayout (which calls browser.setBounds →
				// Cocoa layout) can trigger a Shell.becomeKeyWindow →
				// WebKit focus handler → NSWindow.makeFirstResponder busy
				// loop on macOS. Split the two ops across ticks.
				final ChatContentView viewToFocus = activeView;
				Display.getDefault().asyncExec(() -> {
					if (viewToFocus != null) {
						viewToFocus.setFocus();
					}
				});
				logger.debug("Tab selected, index: {}", index);
			}
		}
	}

	/**
	 * Handle tab close event from CTabFolder
	 * @param event the close event
	 */
	private void onTabClose(CTabFolderEvent event) {
		// Don't allow closing the last tab
		if (tabItems.size() <= 1) {
			event.doit = false;
			logger.debug("Cannot close the last tab");
			return;
		}

		CTabItem item = (CTabItem) event.item;
		closeTabByItem(item);
	}

	/**
	 * Close a specific tab by its CTabItem
	 * @param item the tab item to close
	 */
	private void closeTabByItem(CTabItem item) {
		if (item == null || item.isDisposed()) {
			return;
		}

		// Don't allow closing the last tab
		if (tabItems.size() <= 1) {
			logger.debug("Cannot close the last tab");
			return;
		}

		int index = tabItems.indexOf(item);
		if (index >= 0) {
			logger.debug("Closing tab at index: {}", index);

			// Get the content view and dispose it
			ChatContentView contentView = contentViews.get(index);
			contentView.dispose();

			// Remove from lists
			tabItems.remove(index);
			contentViews.remove(index);

			// Dispose the tab item
			item.dispose();

			logger.debug("Tab closed successfully");
		}
	}

	/**
	 * Create context menu for tab management
	 */
	private void createTabContextMenu() {
		Menu menu = new Menu(tabFolder);

		// New Tab menu item
		MenuItem newTabItem = new MenuItem(menu, SWT.PUSH);
		newTabItem.setText("New Tab");
		newTabItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				tabCounter++;
				createNewTab("Chat " + tabCounter, null);
			}
		});

		// Close Tab menu item
		MenuItem closeTabItem = new MenuItem(menu, SWT.PUSH);
		closeTabItem.setText("Close Tab");
		closeTabItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				if (tabItems.size() > 1) {
					int index = tabFolder.getSelectionIndex();
					if (index >= 0) {
						CTabItem item = tabItems.get(index);
						closeTabByItem(item);
					}
				}
			}
		});

		// Close Other Tabs menu item
		MenuItem closeOthersItem = new MenuItem(menu, SWT.PUSH);
		closeOthersItem.setText("Close Other Tabs");
		closeOthersItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				int activeIndex = tabFolder.getSelectionIndex();
				if (activeIndex >= 0) {
					// Close tabs from end to beginning, skipping active tab
					for (int i = tabItems.size() - 1; i >= 0; i--) {
						if (i != activeIndex) {
							ChatContentView contentView = contentViews.get(i);
							contentView.dispose();
							tabItems.get(i).dispose();
							tabItems.remove(i);
							contentViews.remove(i);

							// Adjust activeIndex if needed
							if (i < activeIndex) {
								activeIndex--;
							}
						}
					}
				}
			}
		});

		tabFolder.setMenu(menu);
	}

	/**
	 * Restore tabs from memento
	 * @param memento the memento to restore from
	 */
	private void restoreTabs(IMemento memento) {
		logger.debug("Restoring tabs from memento");

		// Check if this is new format (with tabCount)
		Integer tabCount = memento.getInteger("tabCount");

		if (tabCount != null && tabCount > 0) {
			// New format - multiple tabs
			logger.debug("Restoring {} tabs from new format", tabCount);
			Integer activeTabIndex = memento.getInteger("activeTabIndex");

			for (int i = 0; i < tabCount; i++) {
				IMemento tabMemento = memento.getChild("tab_" + i);
				String tabTitle = "Chat " + (i + 1);
				createNewTab(tabTitle, tabMemento);
			}

			// Restore active tab selection
			if (activeTabIndex != null && activeTabIndex >= 0 && activeTabIndex < tabItems.size()) {
				tabFolder.setSelection(activeTabIndex);
			}

			this.tabCounter = tabCount;

			// Update fonts and colors for all tabs based on selection
			int activeIndex = tabFolder.getSelectionIndex();
			for (int i = 0; i < tabItems.size(); i++) {
				CTabItem item = tabItems.get(i);
				if (i == activeIndex) {
					// Active tab: bold font + bright yellow color
					item.setFont(this.selectedTabFont);
					item.setForeground(this.selectedForeground);
				} else {
					// Inactive tabs: normal font + light gray color
					item.setFont(this.tabFont);
					item.setForeground(this.foreground);
				}
			}

			// Force immediate layout on tab folder
			tabFolder.layout(true, true);

			// Force layout refresh for active tab after restoration
			if (activeIndex >= 0 && activeIndex < tabItems.size()) {
				CTabItem activeItem = tabItems.get(activeIndex);

				// Force layout on the tab composite
				if (activeItem.getControl() instanceof Composite) {
					Composite tabComposite = (Composite) activeItem.getControl();
					if (!tabComposite.isDisposed()) {
						tabComposite.layout(true, true);
						tabComposite.redraw();
						tabComposite.update();
					}
				}

				// Refresh the active content view immediately
				ChatContentView activeView = getActiveContentView();
				if (activeView != null) {
					activeView.refreshLayout();
				}

				// Schedule delayed refresh for all tabs to ensure proper sizing
				// This is critical for inactive tabs that were created while not visible
				Display.getDefault().timerExec(200, () -> {
					// Refresh all tabs to trigger browser resize
					for (int i = 0; i < contentViews.size(); i++) {
						ChatContentView view = contentViews.get(i);
						if (view != null) {
							// Force layout on each tab's composite
							CTabItem item = tabItems.get(i);
							if (item.getControl() instanceof Composite) {
								Composite tabComp = (Composite) item.getControl();
								if (!tabComp.isDisposed()) {
									tabComp.layout(true, true);
								}
							}
							view.refreshLayout();
						}
					}
					logger.debug("All tabs layout refreshed after restoration");
				});
			}
		} else {
			// Old format - migrate to single tab
			logger.debug("Migrating old format to new tab structure");
			createNewTab("Chat 1", memento);
			this.tabCounter = 1;
		}
	}

	@Override
	public void saveState(IMemento memento) {
		super.saveState(memento);


		logger.debug("ChatView saveState - saving {} tabs", contentViews.size());

		// Save tab count and active tab index
		//memento.putInteger("tabCount", contentViews.size());
		//memento.putInteger("activeTabIndex", tabFolder.getSelectionIndex());
		memento.putInteger("tabCount", 1);				// 고정값 : 재실행 시 tab복원하지 않음.
		memento.putInteger("activeTabIndex", 0);		// 고정값 : 재실행 시 tab복원하지 않음.

		// Save global message history
		for (int i = 0; i < recentRequestMessage.size() && i < MAX_HISTORY_SIZE; i++) {
			memento.putString("recentRequestMessage_" + i, recentRequestMessage.get(i));
		}
		logger.debug("Saved {} message history items", recentRequestMessage.size());

		// Save each tab's state
		for (int i = 0; i < contentViews.size(); i++) {
			IMemento tabMemento = memento.createChild("tab_" + i);
			contentViews.get(i).saveState(tabMemento);
		}

		logger.debug("Tab states saved successfully");
	}

	/**
	 * Configure Status Line with Runtime status indicator
	 * (Settings button is in HTML header, Runtime menus are in Status Line dropdown)
	 */
	private void configureToolbar() {
		// Status Line: Runtime status indicator with dropdown menu
		IStatusLineManager statusLine = getViewSite().getActionBars().getStatusLineManager();

		// DC-777: 격리 worktree 상태 표시 (활성 시에만 노출) — Runtime 상태 표시의 왼쪽에 둔다
		worktreeStatusLineContribution = new com.skax.davis.ui.statusline.StatusLineWorktreeContribution();
		statusLine.add(worktreeStatusLineContribution);

		statusLineContribution = new StatusLineRuntimeContribution();
		statusLine.add(statusLineContribution);

		// Update action bars
		getViewSite().getActionBars().updateActionBars();

		logger.debug("Status line configured with Runtime status indicator");
	}

	@Override
	public void setFocus() {
		// Delegate focus to active tab
		ChatContentView activeView = getActiveContentView();
		if (activeView != null) {
			activeView.setFocus();
		}
	}

	@Override
	public void dispose() {
		logger.debug("ChatView dispose");

		// DC-1043: 채팅 타이틀 설정 리스너 해제
		if (chatTitleListener != null) {
			DavisCodeUI.getDefault().getPreferenceStore().removePropertyChangeListener(chatTitleListener);
			chatTitleListener = null;
		}

		// Dispose status line contribution
		if (statusLineContribution != null) {
			statusLineContribution.dispose();
			statusLineContribution = null;
		}

		// DC-777: Dispose worktree status line contribution
		if (worktreeStatusLineContribution != null) {
			worktreeStatusLineContribution.dispose();
			worktreeStatusLineContribution = null;
		}

		// Dispose all tabs
		for (ChatContentView contentView : contentViews) {
			contentView.dispose();
		}
		contentViews.clear();
		tabItems.clear();

		// Dispose styling resources
		if (this.darkBackground != null && !this.darkBackground.isDisposed()) {
			this.darkBackground.dispose();
		}
		if (this.selectedBackground != null && !this.selectedBackground.isDisposed()) {
			this.selectedBackground.dispose();
		}
		if (this.foreground != null && !this.foreground.isDisposed()) {
			this.foreground.dispose();
		}
		if (this.selectedForeground != null && !this.selectedForeground.isDisposed()) {
			this.selectedForeground.dispose();
		}
		if (this.tabFont != null && !this.tabFont.isDisposed()) {
			this.tabFont.dispose();
		}
		if (this.selectedTabFont != null && !this.selectedTabFont.isDisposed()) {
			this.selectedTabFont.dispose();
		}

		super.dispose();
	}

	// Delegate methods to active tab
	// These methods can be called by external handlers and will be routed to the active tab

	public void handleSendMessage(String message) {
		ChatContentView activeView = getActiveContentView();
		if (activeView != null) {
			activeView.handleSendMessage(message);
		}
	}

	// Message History Management Methods

	/**
	 * Add message to global history (shared across all tabs)
	 * @param message the message to add
	 */
	public void addToRecentRequestMessage(String message) {
		if (message == null || message.trim().isEmpty()) {
			return;
		}

		// Remove if already exists to avoid duplicates
		recentRequestMessage.remove(message);

		// Add to the beginning
		recentRequestMessage.add(0, message);

		// Keep only the most recent MAX_HISTORY_SIZE messages
		if (recentRequestMessage.size() > MAX_HISTORY_SIZE) {
			recentRequestMessage.remove(recentRequestMessage.size() - 1);
		}
	}

	/**
	 * Get the global message history
	 * @return the message history list
	 */
	public List<String> getRecentRequestMessage() {
		return recentRequestMessage;
	}

	/**
	 * Get message history as JSON array string
	 * @return JSON array string
	 */
	public String getRecentRequestMessageAsJson() {
		StringBuilder json = new StringBuilder("[");
		for (int i = 0; i < recentRequestMessage.size(); i++) {
			if (i > 0) {
				json.append(",");
			}
			String escaped = StringEscapeUtil.escapeJson(recentRequestMessage.get(i));
			json.append("\"").append(escaped).append("\"");
		}
		json.append("]");
		return json.toString();
	}
}
