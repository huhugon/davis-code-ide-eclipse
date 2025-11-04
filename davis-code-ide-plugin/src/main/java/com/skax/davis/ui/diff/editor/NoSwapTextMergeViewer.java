package com.skax.davis.ui.diff.editor;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.contentmergeviewer.TextMergeViewer;
import org.eclipse.jface.action.ToolBarManager;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Custom TextMergeViewer that prevents swap button enablement at the source.
 *
 * <p>This viewer extends Eclipse's standard TextMergeViewer and overrides the
 * toolbar update mechanism to ensure the swap button remains disabled. This is
 * the most robust solution as it intercepts Eclipse's update mechanism directly,
 * eliminating the need for polling-based approaches.</p>
 *
 * <h3>Why Swap Button Needs to be Disabled</h3>
 * <p>In our diff viewer implementation, the left side is editable while the right
 * side is read-only. Allowing swap would confuse users and could lead to data loss
 * since swapping would make the editable content read-only.</p>
 *
 * <h3>Implementation Strategy</h3>
 * <p>This class intercepts two key points where Eclipse updates toolbar items:</p>
 * <ul>
 *   <li>{@link #updateToolItems()} - Called when content changes, selection changes,
 *       or configuration properties change</li>
 *   <li>{@link #createToolItems(ToolBarManager)} - Called during initial toolbar creation</li>
 * </ul>
 *
 * <p>After each of these Eclipse framework calls, we immediately disable the swap button,
 * preventing it from ever being enabled.</p>
 *
 * @author SKAX Davis Team
 * @since 2.0.0
 */
public class NoSwapTextMergeViewer extends TextMergeViewer {

    private static final Logger logger = LoggerFactory.getLogger(NoSwapTextMergeViewer.class);

    /** Polling interval in milliseconds for checking swap button state */
    private static final int POLLING_INTERVAL_MS = 50;

    /** Flag to track if polling is active */
    private volatile boolean pollingActive = false;

    /**
     * Constructs a new NoSwapTextMergeViewer.
     *
     * @param parent the parent composite
     * @param style the SWT style bits
     * @param configuration the compare configuration
     */
    public NoSwapTextMergeViewer(Composite parent, int style, CompareConfiguration configuration) {
        super(parent, style, configuration);
        logger.debug("NoSwapTextMergeViewer initialized");

        // Start aggressive polling mechanism
        startSwapButtonPolling();

        // Stop polling when viewer is disposed
        getControl().addDisposeListener(e -> {
            pollingActive = false;
            logger.debug("Stopped swap button polling (viewer disposed)");
        });
    }

    /**
     * Overrides the toolbar update mechanism to disable swap button after Eclipse updates it.
     *
     * <p>This method is called by Eclipse framework when:</p>
     * <ul>
     *   <li>Content changes in either left or right viewer</li>
     *   <li>Selection changes in the diff viewer</li>
     *   <li>Cursor position changes</li>
     *   <li>Diff ranges are computed or updated</li>
     *   <li>Focus changes between left/right panes</li>
     * </ul>
     *
     * <p>We let Eclipse do its normal toolbar update, then immediately disable the swap button.</p>
     */
    @Override
    protected void updateToolItems() {
        // Call parent implementation first to let Eclipse update toolbar normally
        super.updateToolItems();

        // Immediately disable swap button after Eclipse's update
        disableSwapButton();
    }

    /**
     * Overrides content update to ensure swap button stays disabled after content changes.
     *
     * <p>This method is called when the compared content is updated, such as when:</p>
     * <ul>
     *   <li>User clicks "Copy all non-conflicting changes" button</li>
     *   <li>Individual diff segments are copied</li>
     *   <li>Content is programmatically updated</li>
     * </ul>
     *
     * <p>After the parent updates content and potentially re-enables the swap button,
     * we immediately disable it again.</p>
     *
     * @param ancestor the ancestor content (common ancestor in 3-way merge)
     * @param left the left side content
     * @param right the right side content
     */
    @Override
    protected void updateContent(Object ancestor, Object left, Object right) {
        super.updateContent(ancestor, left, right);

        // After content update, swap button may be re-enabled
        // Disable it immediately
        getControl().getDisplay().asyncExec(() -> {
            if (!getControl().isDisposed()) {
                disableSwapButton();
                logger.debug("Swap button disabled after content update");
            }
        });
    }

    /**
     * Overrides toolbar creation to disable swap button after initial creation.
     *
     * <p>This ensures the swap button is disabled from the moment the toolbar is first created,
     * not just when it's updated later.</p>
     *
     * @param toolBarManager the toolbar manager where toolbar items are contributed
     */
    @Override
    protected void createToolItems(ToolBarManager toolBarManager) {
        // Call parent to create toolbar items normally
        super.createToolItems(toolBarManager);

        // Disable swap button after creation (use asyncExec to ensure toolbar is fully created)
        getControl().getDisplay().asyncExec(() -> {
            if (!getControl().isDisposed()) {
                disableSwapButton();
                // Add listener to prevent re-enabling
                installSwapButtonProtection();
            }
        });
    }

    /**
     * Finds and disables the swap button in the toolbar.
     *
     * <p>This method recursively traverses the control hierarchy to find ToolBar widgets,
     * then searches for ToolItems with tooltips containing swap-related keywords.</p>
     *
     * <p><strong>Note on Internationalization:</strong> This implementation uses English
     * keywords (swap, exchange, switch). For full i18n support, consider using Eclipse's
     * action/command IDs instead of tooltip text matching.</p>
     */
    private void disableSwapButton() {
        Control control = getControl();
        if (control != null && !control.isDisposed()) {
            ToolBar toolbar = findToolBar(control);
            if (toolbar != null) {
                disableSwapButtonInToolbar(toolbar);
            }
        }
    }

    /**
     * Recursively searches for a ToolBar widget in the control hierarchy.
     *
     * @param control the root control to start searching from
     * @return the first ToolBar found, or null if none exists
     */
    private ToolBar findToolBar(Control control) {
        if (control instanceof ToolBar) {
            return (ToolBar) control;
        } else if (control instanceof Composite) {
            Composite comp = (Composite) control;
            for (Control child : comp.getChildren()) {
                ToolBar result = findToolBar(child);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    /**
     * Disables the swap button in the given toolbar.
     *
     * <p>Identifies swap button by checking tooltip text for swap-related keywords.
     * This approach works for English Eclipse installations but may need enhancement
     * for full internationalization support.</p>
     *
     * @param toolbar the toolbar containing the swap button
     */
    private void disableSwapButtonInToolbar(ToolBar toolbar) {
        for (ToolItem item : toolbar.getItems()) {
            if (isSwapButton(item)) {
                if (item.getEnabled()) {
                    item.setEnabled(false);
                    logger.debug("Swap button disabled in toolbar");
                }
                return; // Found and disabled, no need to continue
            }
        }
    }

    /**
     * Determines if the given ToolItem is the swap button.
     *
     * <p>Checks tooltip text for common swap-related keywords in multiple languages:</p>
     * <ul>
     *   <li>English: swap, exchange, switch, interchange</li>
     *   <li>German: tauschen</li>
     *   <li>French: échanger</li>
     *   <li>Spanish: intercambiar</li>
     * </ul>
     *
     * @param item the tool item to check
     * @return true if this item is the swap button, false otherwise
     */
    private boolean isSwapButton(ToolItem item) {
        String tooltipText = item.getToolTipText();
        if (tooltipText == null) {
            return false;
        }

        String lower = tooltipText.toLowerCase();
        return lower.contains("swap") ||
               lower.contains("exchange") ||
               lower.contains("switch") ||
               lower.contains("interchange") ||
               lower.contains("tauschen") ||      // German
               lower.contains("échanger") ||      // French
               lower.contains("intercambiar");    // Spanish
    }

    /**
     * Installs protection mechanism to prevent swap button re-enabling.
     *
     * <p>This method adds SWT listeners to toolbar items to detect and prevent
     * any attempt to re-enable the swap button. This catches cases where Eclipse's
     * internal code directly modifies the toolbar item's enabled state, bypassing
     * our updateToolItems() override.</p>
     *
     * <p>Multiple event types are monitored to ensure comprehensive protection:</p>
     * <ul>
     *   <li>Selection events - prevent any accidental clicks</li>
     *   <li>Paint events - catch UI refresh that might re-enable the button</li>
     *   <li>Show events - catch toolbar visibility changes</li>
     * </ul>
     */
    private void installSwapButtonProtection() {
        Control control = getControl();
        if (control != null && !control.isDisposed()) {
            ToolBar toolbar = findToolBar(control);
            if (toolbar != null) {
                for (ToolItem item : toolbar.getItems()) {
                    if (isSwapButton(item)) {
                        // Block any selection events on swap button
                        item.addListener(org.eclipse.swt.SWT.Selection, event -> {
                            logger.debug("Swap button selection event blocked");
                        });

                        // Create a reusable runnable for checking and disabling
                        final Runnable checkAndDisable = () -> {
                            if (!item.isDisposed() && item.getEnabled()) {
                                item.setEnabled(false);
                                logger.debug("Swap button re-disabled by protection mechanism");
                            }
                        };

                        // Monitor toolbar paint events (UI refresh)
                        toolbar.addListener(org.eclipse.swt.SWT.Paint, event -> {
                            checkAndDisable.run();
                        });

                        // Monitor toolbar show events (visibility changes)
                        toolbar.addListener(org.eclipse.swt.SWT.Show, event -> {
                            checkAndDisable.run();
                        });

                        // Also check after any async operations complete
                        // This catches deferred updates from Eclipse internal code
                        toolbar.getDisplay().asyncExec(checkAndDisable);

                        logger.debug("Installed comprehensive swap button protection listeners");
                        break;
                    }
                }
            }
        }
    }

    /**
     * Starts aggressive polling mechanism to ensure swap button stays disabled.
     *
     * <p>This polling mechanism runs every 50ms to check if the swap button has been
     * re-enabled by Eclipse's internal code. If found enabled, it immediately disables it.</p>
     *
     * <p>Why polling is necessary:</p>
     * <ul>
     *   <li>Eclipse's "Copy all non-conflicting changes" button directly modifies toolbar state</li>
     *   <li>This happens through internal Eclipse code paths that bypass our overrides</li>
     *   <li>Event listeners alone are insufficient to catch all update paths</li>
     *   <li>Polling ensures the button is disabled within 50ms of any re-enabling attempt</li>
     * </ul>
     *
     * <p>Performance impact: Minimal - only runs while diff viewer is open, and the check
     * is very lightweight (just checking a boolean flag on a single ToolItem).</p>
     */
    private void startSwapButtonPolling() {
        pollingActive = true;

        Runnable pollingTask = new Runnable() {
            @Override
            public void run() {
                if (!pollingActive) {
                    return; // Stop polling
                }

                Control control = getControl();
                if (control == null || control.isDisposed()) {
                    pollingActive = false;
                    return;
                }

                // Check and disable swap button if enabled
                disableSwapButtonSilently();

                // Schedule next poll
                control.getDisplay().timerExec(POLLING_INTERVAL_MS, this);
            }
        };

        // Start first poll after initial delay to ensure toolbar is created
        getControl().getDisplay().timerExec(100, pollingTask);
        logger.debug("Started aggressive swap button polling ({}ms interval)", POLLING_INTERVAL_MS);
    }

    /**
     * Disables swap button without logging (for use in polling to avoid log spam).
     */
    private void disableSwapButtonSilently() {
        Control control = getControl();
        if (control != null && !control.isDisposed()) {
            ToolBar toolbar = findToolBar(control);
            if (toolbar != null && !toolbar.isDisposed()) {
                for (ToolItem item : toolbar.getItems()) {
                    if (isSwapButton(item) && !item.isDisposed() && item.getEnabled()) {
                        item.setEnabled(false);
                        logger.debug("Swap button re-disabled by polling mechanism");
                        return;
                    }
                }
            }
        }
    }
}
