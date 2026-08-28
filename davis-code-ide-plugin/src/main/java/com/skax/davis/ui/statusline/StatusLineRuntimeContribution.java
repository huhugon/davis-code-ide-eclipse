package com.skax.davis.ui.statusline;

import org.eclipse.jface.action.ContributionItem;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.RuntimeStatusBroker;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * Status Line contribution that shows Runtime status at the bottom of the workbench.
 * Shows a colored dot with status text and provides a dropdown menu on click.
 *
 * <p>DC-607: 자체 polling 스레드를 제거하고 IDE 전역 {@link RuntimeStatusBroker}의 listener로
 * 동작한다. 다중 창 환경에서 status 표시기마다 별도로 {@code /health}를 두드리던 N배 부하를
 * 1배로 통합한다. broker는 첫 listener 등록 시 lazy start 되므로 수동 시작 호출은 불필요.</p>
 */
public class StatusLineRuntimeContribution extends ContributionItem {

	private static final Logger logger = LoggerFactory.getLogger(StatusLineRuntimeContribution.class);
	private static final String ID = "davis.runtime.statusline";

	private Composite container;
	private Label statusLabel;
	private Canvas statusDot;

	// 마지막 broker snapshot 결과 캐시 (UI 업데이트 + tooltip 생성에 사용)
	private RuntimeStatus currentStatus = RuntimeStatus.UNKNOWN;
	private String llmProvider = null;
	private String llmModel = null;
	private String llmError = null;
	private String llmStatusMessage = null;
	private String llmSetupGuide = null;
	private String compatibilityWarning = null;
	private String runtimeVersion = null;
	private String protocolWarning = null;

	private volatile boolean disposed = false;
	private RuntimeStatusBroker.Listener brokerListener;

	public StatusLineRuntimeContribution() {
		super(ID);
	}

	@Override
	public void fill(Composite parent) {
		container = new Composite(parent, SWT.NONE);
		GridLayout layout = new GridLayout(2, false);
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

		// Status text: "AXGentic: Running"
		statusLabel = new Label(container, SWT.NONE);
		statusLabel.setText("AXGentic: Checking...");
		statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));

		// Tooltip
		String tooltip = "AXGentic Runtime Status";
		container.setToolTipText(tooltip);
		statusDot.setToolTipText(tooltip);
		statusLabel.setToolTipText(tooltip);

		// Subscribe to broker (DC-607)
		brokerListener = this::onSnapshot;
		RuntimeStatusBroker.getInstance().addListener(brokerListener);

		logger.debug("StatusLine Runtime contribution created");
	}

	private void onSnapshot(RuntimeStatusBroker.Snapshot snapshot) {
		if (disposed) return;

		Display.getDefault().asyncExec(() -> {
			if (disposed || statusLabel == null || statusLabel.isDisposed()) return;

			currentStatus = snapshot.status;
			llmProvider = snapshot.llmProvider;
			llmModel = snapshot.llmModel;
			llmError = snapshot.llmError;
			llmStatusMessage = snapshot.llmStatusMessage;
			llmSetupGuide = snapshot.llmSetupGuide;
			compatibilityWarning = snapshot.compatibilityWarning;
			runtimeVersion = snapshot.runtimeVersion;
			protocolWarning = snapshot.protocolWarning;

			// DEGRADED 상태일 때 status_message 사용 (있으면)
			String displayText = currentStatus.getDisplayText();
			if (currentStatus == RuntimeStatus.DEGRADED && llmStatusMessage != null) {
				displayText = llmStatusMessage;
			}
			// External Runtime 모드 접미사
			if (DavisPreferenceUtil.isRuntimeExternal()) {
				displayText = displayText + "(외부)";
			}
			statusLabel.setText("AXGentic: " + displayText);
			statusDot.redraw();

			updateTooltip();
			container.layout(true);
		});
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
			case RESTARTING:
				return display.getSystemColor(SWT.COLOR_DARK_CYAN);
			case ERROR:
				return display.getSystemColor(SWT.COLOR_DARK_RED);
			default:
				return display.getSystemColor(SWT.COLOR_GRAY);
		}
	}

	private void updateTooltip() {
		StringBuilder tooltip = new StringBuilder();
		tooltip.append("AXGentic Runtime Status\n");
		tooltip.append("─────────────────\n");
		tooltip.append("Status: ").append(currentStatus.getDisplayText());
		if (DavisPreferenceUtil.isRuntimeExternal()) {
			tooltip.append("(외부)");
		}
		tooltip.append("\n");

		// 런타임 바이너리 버전 호환성 경고
		if (compatibilityWarning != null && currentStatus == RuntimeStatus.INCOMPATIBLE) {
			tooltip.append("⚠ ").append(compatibilityWarning.split("\n")[0]).append("\n");
		}

		// 통신 규약(프로토콜) 호환성 경고. 위 바이너리 경고와 별개로 함께 표시될 수 있다.
		if (protocolWarning != null) {
			tooltip.append("⚠ ").append(protocolWarning).append("\n");
		}

		if (llmProvider != null) {
			tooltip.append("LLM: ").append(llmProvider).append("\n");
		}
		if (llmModel != null) {
			tooltip.append("Model: ").append(llmModel).append("\n");
		}
		if (currentStatus == RuntimeStatus.DEGRADED) {
			if (llmError != null) {
				tooltip.append("Error: ").append(llmError).append("\n");
			}
			if (llmSetupGuide != null) {
				tooltip.append("\n").append(llmSetupGuide).append("\n");
			}
		}

		RuntimeManager manager = RuntimeManager.getInstance();
		tooltip.append("Port: ").append(manager.getRuntimePort()).append("\n");

		// Runtime 버전 표시 (호환성 체크에서 가져온 버전 우선)
		String version = runtimeVersion != null ? runtimeVersion : manager.getInstalledVersion();
		if (version != null) {
			tooltip.append("Version: ").append(version);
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

	@Override
	public void dispose() {
		disposed = true;

		if (brokerListener != null) {
			RuntimeStatusBroker.getInstance().removeListener(brokerListener);
			brokerListener = null;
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
		RUNNING("Connected"),
		DEGRADED("Degraded"),
		INCOMPATIBLE("Update Required"),  // 버전 호환성 문제
		// [이관국 임시] Graph 컴파일 중 /health 응답 불가 시 "오류" 대신 "설정 중..." 표시
		// Runtime에서 project_context_ready 값을 /health에 제공하면 제거 예정
		CONFIGURING("Configuring..."),
		STOPPED("Stopped"),
		STARTING("Starting..."),
		STOPPING("Stopping..."),
		RESTARTING("Reloading..."),  // 설정 리로드 중
		AUTH_FAILED("Auth Failed"),    // 인증 실패
		ERROR("Error"),
		NOT_INSTALLED("Not Installed"),  // Runtime 미설치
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
