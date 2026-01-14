package com.skax.davis.ui.statusline;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.eclipse.jface.action.ContributionItem;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Status Line contribution that shows Runtime status at the bottom of the workbench.
 * Shows a colored dot with status text and provides a dropdown menu on click.
 */
public class StatusLineRuntimeContribution extends ContributionItem {

	private static final Logger logger = LoggerFactory.getLogger(StatusLineRuntimeContribution.class);
	private static final int UPDATE_INTERVAL_MS = 5000;
	private static final String ID = "davis.runtime.statusline";

	private Composite container;
	private Label statusLabel;
	private Canvas statusDot;
	private RuntimeStatus currentStatus = RuntimeStatus.UNKNOWN;
	private String llmProvider = null;
	private String llmModel = null;
	private String llmError = null;
	private String compatibilityWarning = null;  // 버전 호환성 경고 메시지
	private String runtimeVersion = null;  // 현재 Runtime 버전
	private volatile boolean disposed = false;
	private Runnable statusUpdateRunnable;
	private Font smallFont;
	private Cursor handCursor;

	public StatusLineRuntimeContribution() {
		super(ID);
	}

	@Override
	public void fill(Composite parent) {
		container = new Composite(parent, SWT.NONE);
		GridLayout layout = new GridLayout(3, false);
		layout.marginHeight = 0;
		layout.marginWidth = 4;
		layout.horizontalSpacing = 4;
		container.setLayout(layout);

		// Status dot (●)
		statusDot = new Canvas(container, SWT.DOUBLE_BUFFERED);
		GridData dotData = new GridData(SWT.CENTER, SWT.CENTER, false, false);
		dotData.widthHint = 10;
		dotData.heightHint = 10;
		statusDot.setLayoutData(dotData);
		statusDot.addPaintListener(this::paintStatusDot);

		// Status text: "DAVIS: Running"
		statusLabel = new Label(container, SWT.NONE);
		statusLabel.setText("DAVIS: Checking...");
		statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));

		// Dropdown arrow
		Label arrowLabel = new Label(container, SWT.NONE);
		arrowLabel.setText("▼");
		arrowLabel.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false));

		// Make arrow font smaller (dispose old font if exists)
		if (smallFont != null && !smallFont.isDisposed()) {
			smallFont.dispose();
		}
		FontData[] fontData = arrowLabel.getFont().getFontData();
		for (FontData fd : fontData) {
			fd.setHeight(fd.getHeight() - 2);
		}
		smallFont = new Font(Display.getDefault(), fontData);
		arrowLabel.setFont(smallFont);

		// Click listener for dropdown menu
		MouseAdapter clickListener = new MouseAdapter() {
			@Override
			public void mouseDown(MouseEvent e) {
				showStatusMenu();
			}
		};
		container.addMouseListener(clickListener);
		statusDot.addMouseListener(clickListener);
		statusLabel.addMouseListener(clickListener);
		arrowLabel.addMouseListener(clickListener);

		// Hand cursor on hover (dispose old cursor if exists)
		if (handCursor != null && !handCursor.isDisposed()) {
			handCursor.dispose();
		}
		handCursor = new Cursor(Display.getDefault(), SWT.CURSOR_HAND);
		container.setCursor(handCursor);
		statusDot.setCursor(handCursor);
		statusLabel.setCursor(handCursor);
		arrowLabel.setCursor(handCursor);

		// Tooltip
		String tooltip = "DAVIS Runtime Status - Click for details";
		container.setToolTipText(tooltip);
		statusDot.setToolTipText(tooltip);
		statusLabel.setToolTipText(tooltip);
		arrowLabel.setToolTipText(tooltip);

		// Start status polling
		startStatusPolling();

		logger.debug("StatusLine Runtime contribution created");
	}

	private void paintStatusDot(PaintEvent e) {
		GC gc = e.gc;
		gc.setAntialias(SWT.ON);

		Color color = getStatusColor(currentStatus);
		gc.setBackground(color);
		gc.fillOval(1, 1, 8, 8);
	}

	private Color getStatusColor(RuntimeStatus status) {
		Display display = Display.getDefault();
		switch (status) {
			case RUNNING:
				return display.getSystemColor(SWT.COLOR_DARK_GREEN);
			case DEGRADED:
				return display.getSystemColor(SWT.COLOR_DARK_YELLOW);
			case INCOMPATIBLE:
				return display.getSystemColor(SWT.COLOR_DARK_MAGENTA);  // 보라색 - 업데이트 필요
			case STOPPED:
				return display.getSystemColor(SWT.COLOR_GRAY);
			case STARTING:
			case STOPPING:
				return display.getSystemColor(SWT.COLOR_DARK_CYAN);
			case ERROR:
				return display.getSystemColor(SWT.COLOR_DARK_RED);
			default:
				return display.getSystemColor(SWT.COLOR_GRAY);
		}
	}

	private void updateStatus() {
		if (disposed) return;

		RuntimeManager manager = RuntimeManager.getInstance();
		RuntimeStatus newStatus = determineStatus(manager);

		Display.getDefault().asyncExec(() -> {
			if (disposed || statusLabel == null || statusLabel.isDisposed()) return;

			currentStatus = newStatus;
			statusLabel.setText("DAVIS: " + newStatus.getDisplayText());
			statusDot.redraw();

			// Update tooltip with details
			updateTooltip();

			// Relayout
			container.layout(true);
		});
	}

	private void updateTooltip() {
		StringBuilder tooltip = new StringBuilder();
		tooltip.append("DAVIS Runtime Status\n");
		tooltip.append("─────────────────\n");
		tooltip.append("Status: ").append(currentStatus.getDisplayText()).append("\n");

		// 버전 호환성 경고
		if (compatibilityWarning != null && currentStatus == RuntimeStatus.INCOMPATIBLE) {
			tooltip.append("⚠ ").append(compatibilityWarning.split("\n")[0]).append("\n");
		}

		if (llmProvider != null) {
			tooltip.append("LLM: ").append(llmProvider).append("\n");
		}
		if (llmModel != null) {
			tooltip.append("Model: ").append(llmModel).append("\n");
		}
		if (llmError != null && currentStatus == RuntimeStatus.DEGRADED) {
			tooltip.append("Error: ").append(llmError).append("\n");
		}

		RuntimeManager manager = RuntimeManager.getInstance();
		tooltip.append("Port: ").append(manager.getRuntimePort()).append("\n");

		// Runtime 버전 표시 (호환성 체크에서 가져온 버전 우선)
		String version = runtimeVersion != null ? runtimeVersion : manager.getInstalledVersion();
		if (version != null) {
			tooltip.append("Version: ").append(version);
			// 최소 요구 버전 표시
			if (currentStatus == RuntimeStatus.INCOMPATIBLE) {
				tooltip.append(" (min: ")
				       .append(com.skax.davis.DavisPluginConstants.MIN_RUNTIME_VERSION)
				       .append(")");
			}
		}

		String tooltipText = tooltip.toString();
		container.setToolTipText(tooltipText);
		statusDot.setToolTipText(tooltipText);
		statusLabel.setToolTipText(tooltipText);
	}

	private RuntimeStatus determineStatus(RuntimeManager manager) {
		RuntimeManager.RuntimeStatus internalStatus = manager.getStatus();

		switch (internalStatus) {
			case STARTING:
				return RuntimeStatus.STARTING;
			case STOPPING:
				return RuntimeStatus.STOPPING;
			case STOPPED:
				return RuntimeStatus.STOPPED;
			case RUNNING:
				return checkHealthStatus(manager);
			default:
				return RuntimeStatus.UNKNOWN;
		}
	}

	private RuntimeStatus checkHealthStatus(RuntimeManager manager) {
		HttpURLConnection conn = null;
		try {
			URL url = new URL(manager.getRuntimeUrl() + "/health");
			conn = (HttpURLConnection) url.openConnection();
			conn.setConnectTimeout(2000);
			conn.setReadTimeout(2000);
			conn.setRequestMethod("GET");

			int responseCode = conn.getResponseCode();
			if (responseCode == 200) {
				String response = readResponse(conn);
				parseLlmInfo(response);

				// 버전 호환성 체크
				RuntimeManager.CompatibilityResult compat = manager.checkCompatibility();
				runtimeVersion = compat.runtimeVersion;
				if (!compat.compatible) {
					compatibilityWarning = compat.message;
					return RuntimeStatus.INCOMPATIBLE;
				}
				compatibilityWarning = null;

				if (response.contains("\"status\":\"degraded\"") ||
				    response.contains("\"status\": \"degraded\"")) {
					return RuntimeStatus.DEGRADED;
				}
				return RuntimeStatus.RUNNING;
			}
		} catch (Exception e) {
			logger.debug("Health check failed: {}", e.getMessage());
		} finally {
			if (conn != null) {
				conn.disconnect();
			}
		}
		return RuntimeStatus.ERROR;
	}

	private String readResponse(HttpURLConnection conn) {
		try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
			StringBuilder response = new StringBuilder();
			String line;
			while ((line = reader.readLine()) != null) {
				response.append(line);
			}
			return response.toString();
		} catch (Exception e) {
			return "";
		}
	}

	private void parseLlmInfo(String json) {
		llmProvider = extractJsonValue(json, "provider");
		llmModel = extractJsonValue(json, "model");
		llmError = extractJsonValue(json, "error");
	}

	private String extractJsonValue(String json, String key) {
		try {
			String pattern = "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"";
			java.util.regex.Pattern p = java.util.regex.Pattern.compile(pattern);
			java.util.regex.Matcher m = p.matcher(json);
			if (m.find()) {
				return m.group(1);
			}
		} catch (Exception e) {
			// Ignore
		}
		return null;
	}

	private void showStatusMenu() {
		if (container == null || container.isDisposed()) return;

		Menu menu = StatusLineMenuCreator.createMenu(
			container.getShell(),
			currentStatus,
			llmProvider,
			llmModel,
			llmError
		);

		// Show menu above the status line
		Point location = container.toDisplay(0, 0);
		location.y -= menu.getItemCount() * 22; // Approximate menu height
		menu.setLocation(location);
		menu.setVisible(true);
	}

	private void startStatusPolling() {
		// Initial update
		new Thread(() -> updateStatus(), "StatusLine-Init").start();

		// Periodic updates
		statusUpdateRunnable = new Runnable() {
			@Override
			public void run() {
				if (disposed) return;

				new Thread(() -> updateStatus(), "StatusLine-Poll").start();

				if (!disposed && statusLabel != null && !statusLabel.isDisposed()) {
					Display.getDefault().timerExec(UPDATE_INTERVAL_MS, this);
				}
			}
		};

		Display.getDefault().timerExec(UPDATE_INTERVAL_MS, statusUpdateRunnable);
	}

	@Override
	public void dispose() {
		disposed = true;

		if (statusUpdateRunnable != null) {
			Display.getDefault().timerExec(-1, statusUpdateRunnable);
		}

		if (smallFont != null && !smallFont.isDisposed()) {
			smallFont.dispose();
		}

		if (handCursor != null && !handCursor.isDisposed()) {
			handCursor.dispose();
		}

		super.dispose();
		logger.debug("StatusLine Runtime contribution disposed");
	}

	/**
	 * Check if this contribution is still active
	 */
	public boolean isDisposed() {
		return disposed;
	}

	/**
	 * Runtime status enum
	 */
	public enum RuntimeStatus {
		RUNNING("Running"),
		DEGRADED("Degraded"),
		INCOMPATIBLE("Update Required"),  // 버전 호환성 문제
		STOPPED("Stopped"),
		STARTING("Starting..."),
		STOPPING("Stopping..."),
		ERROR("Error"),
		UNKNOWN("Checking...");

		private final String displayText;

		RuntimeStatus(String displayText) {
			this.displayText = displayText;
		}

		public String getDisplayText() {
			return displayText;
		}
	}
}
