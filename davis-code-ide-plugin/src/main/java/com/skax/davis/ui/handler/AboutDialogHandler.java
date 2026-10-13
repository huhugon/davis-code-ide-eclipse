package com.skax.davis.ui.handler;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.status.RuntimeHealthSnapshot;
import com.skax.davis.runtime.status.RuntimeStatusEvaluator;
import com.skax.davis.runtime.update.VersionLabels;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.DevelopmentMode;

/**
 * DAVIS-C 플러그인 정보를 보여주는 핸들러
 */
public class AboutDialogHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        Shell shell = HandlerUtil.getActiveShell(event);

        // 플러그인 정보 수집
        Bundle bundle = FrameworkUtil.getBundle(DavisCodeUI.class);

        // 상세 버전 정보 추출
        org.osgi.framework.Version bundleVersion = bundle.getVersion();
        String version = String.format("%d.%d.%d",
            bundleVersion.getMajor(),
            bundleVersion.getMinor(),
            bundleVersion.getMicro());

        // qualifier가 있고 "qualifier"가 아닌 경우 추가
        String qualifier = bundleVersion.getQualifier();
        if (qualifier != null && !qualifier.isEmpty() && !"qualifier".equals(qualifier)) {
            version += "." + qualifier;
        } else if ("qualifier".equals(qualifier)) {
            // 개발 환경에서는 현재 타임스탬프 추가
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            java.time.format.DateTimeFormatter formatter = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmm");
            version += ".dev-" + now.format(formatter);
        }

        String bundleName = bundle.getSymbolicName();
        String vendor = bundle.getHeaders().get("Bundle-Vendor");
        String bundleDisplayName = bundle.getHeaders().get("Bundle-Name");

        // Runtime 정보 수집
        RuntimeManager runtimeManager = RuntimeManager.getInstance();
        RuntimeInfo runtimeInfo = collectRuntimeInfo(runtimeManager);

        // 다이얼로그 아이콘 로드
        Image dialogIcon = null;
        try {
            ImageDescriptor iconDescriptor = AbstractUIPlugin.imageDescriptorFromPlugin(
                DavisCodeUI.PLUGIN_ID, "icons/chat/icon_logo_daviscode.png");
            if (iconDescriptor != null) {
                dialogIcon = iconDescriptor.createImage();
            }
        } catch (Exception e) {
            // 아이콘 로드 실패 시 기본 아이콘 사용
        }

        // 커스텀 다이얼로그 생성
        AboutDialog dialog = new AboutDialog(shell, version, bundleName, bundleDisplayName, vendor, runtimeInfo, dialogIcon);
        dialog.open();

        // 이미지 리소스 정리
        if (dialogIcon != null && !dialogIcon.isDisposed()) {
            dialogIcon.dispose();
        }

        return null;
    }

    /**
     * Runtime 정보 수집.
     * Matrix: version/date/Connection/LLM only when RUNNING and health OK (or DEGRADED); otherwise status only.
     */
    private RuntimeInfo collectRuntimeInfo(RuntimeManager manager) {
        RuntimeInfo info = new RuntimeInfo();

        RuntimeHealthSnapshot snapshot = new RuntimeStatusEvaluator().determineStatus(manager);
        info.status = snapshot.getStatus();
        info.port = manager.getRuntimePort();

        RuntimeStatus healthStatus = snapshot.getStatus();
        info.healthCheckOk = healthStatus == RuntimeStatus.RUNNING
            || healthStatus == RuntimeStatus.DEGRADED
            || healthStatus == RuntimeStatus.INCOMPATIBLE;
        info.provider = snapshot.getLlmProvider();
        info.model = snapshot.getLlmModel();
        info.error = snapshot.getLlmError();
        info.version = snapshot.getRuntimeVersion();
        if (info.version == null || info.version.isEmpty()) {
            info.version = manager.getInstalledVersion();
        }

        if (info.version != null) {
            info.buildDate = parseBuildDate(info.version);
        }

        return info;
    }

    private String parseBuildDate(String version) {
        // 버전 형식: X.Y.Z.YYYYMMDDHHMM (예: 2.1.0.202601210942)
        try {
            Pattern p = Pattern.compile("\\.(\\d{12})$");
            Matcher m = p.matcher(version);
            if (m.find()) {
                String timestamp = m.group(1);
                String year = timestamp.substring(0, 4);
                String month = timestamp.substring(4, 6);
                String day = timestamp.substring(6, 8);
                String hour = timestamp.substring(8, 10);
                String minute = timestamp.substring(10, 12);
                return year + "-" + month + "-" + day + " " + hour + ":" + minute;
            }
        } catch (Exception e) {
            // 무시
        }
        return null;
    }

    /**
     * Runtime 정보 DTO
     */
    private static class RuntimeInfo {
        RuntimeStatus status;
        /** true only when RUNNING and /health returned 200 (show version/date/Connection/LLM). */
        boolean healthCheckOk;
        String version;
        String buildDate;
        int port;
        String provider;
        String model;
        String error;
    }

    /**
     * 정보를 보여주는 커스텀 다이얼로그
     */
    private class AboutDialog extends MessageDialog {
        private String pluginVersion;
        private String bundleName;
        private String bundleDisplayName;
        private String vendor;
        private RuntimeInfo runtimeInfo;
        private Font boldFont;

        public AboutDialog(Shell parentShell, String version, String bundleName, String bundleDisplayName,
                String vendor, RuntimeInfo runtimeInfo, Image dialogIcon) {
            super(parentShell, "AXGentic Code 정보", dialogIcon, "", MessageDialog.NONE,
                  new String[] { "확인" }, 0);
            this.pluginVersion = version;
            this.bundleName = bundleName;
            this.bundleDisplayName = bundleDisplayName;
            this.vendor = vendor;
            this.runtimeInfo = runtimeInfo;
        }

        @Override
        protected Control createCustomArea(Composite parent) {
            Composite composite = new Composite(parent, SWT.NONE);
            composite.setLayout(new GridLayout(1, false));
            composite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

            // Bold 폰트 생성
            FontData[] fontData = parent.getFont().getFontData();
            for (FontData fd : fontData) {
                fd.setStyle(SWT.BOLD);
            }
            boldFont = new Font(parent.getDisplay(), fontData);

            // 플러그인 정보 섹션
            createSectionHeader(composite, VersionLabels.PLUGIN_INFO_TITLE);
            Composite pluginSection = createSection(composite);
            createInfoRow(pluginSection, "이름", bundleDisplayName != null ? bundleDisplayName : "AXGentic Code Eclipse Plugin");
            createInfoRow(pluginSection, "버전", pluginVersion != null ? pluginVersion : "알 수 없음");
            if (DevelopmentMode.getInstance().isInDevelopmentMode()) {
                createInfoRow(pluginSection, "동작 환경", "Development Mode");
            }
            if (vendor != null && !vendor.isEmpty()) {
                createInfoRow(pluginSection, "제공자", vendor);
            }

            // Runtime 정보 섹션 — Matrix: version/date/Connection/LLM only when RUNNING and health OK (optionally DEGRADED)
            createSectionHeader(composite, VersionLabels.PRODUCT_INFO_TITLE);
            Composite runtimeSection = createSection(composite);
            boolean showFullInfo = runtimeInfo.healthCheckOk;
            String statusText = runtimeInfo.status != null ? runtimeInfo.status.getDisplayText() : "알 수 없음";
            if (DavisPreferenceUtil.isRuntimeExternal()) {
                statusText = statusText + "(외부)";
            }
            Color statusColor = getStatusColor(runtimeInfo.status);
            createStatusRow(runtimeSection, "상태", statusText, statusColor);
            if (showFullInfo && runtimeInfo.version != null) {
                createInfoRow(runtimeSection, "버전", runtimeInfo.version);
            }
            if (showFullInfo && runtimeInfo.buildDate != null) {
                createInfoRow(runtimeSection, "빌드 날짜", runtimeInfo.buildDate);
            }

            if (showFullInfo) {
                createSectionHeader(composite, "Connection 정보");
                Composite connectionSection = createSection(composite);
                String adminUrl = com.skax.davis.ui.preference.DavisPreferenceUtil.getAdminBackendUrl();
                createInfoRow(connectionSection, "Admin URL", (adminUrl != null && !adminUrl.isEmpty()) ? adminUrl : "(미설정)");
                String licenseKey = com.skax.davis.ui.preference.DavisPreferenceUtil.getLicenseKey();
                createInfoRow(connectionSection, "License Key", (licenseKey != null && !licenseKey.isEmpty()) ? licenseKey : "(미설정)");
                createInfoRow(connectionSection, "Runtime Port", String.valueOf(runtimeInfo.port));
            }

            if (showFullInfo && runtimeInfo.provider != null) {
                createSectionHeader(composite, "LLM 정보");
                Composite llmSection = createSection(composite);
                createInfoRow(llmSection, "Provider", runtimeInfo.provider);
                if (runtimeInfo.model != null) {
                    createInfoRow(llmSection, "Model", runtimeInfo.model);
                }
                if (runtimeInfo.error != null && !runtimeInfo.error.isEmpty()) {
                    createStatusRow(llmSection, "오류", runtimeInfo.error, Display.getDefault().getSystemColor(SWT.COLOR_RED));
                }
            }

            // 리소스 정리를 위한 dispose listener
            composite.addDisposeListener(e -> {
                if (boldFont != null && !boldFont.isDisposed()) {
                    boldFont.dispose();
                }
            });

            return composite;
        }

        private void createSectionHeader(Composite parent, String title) {
            Label header = new Label(parent, SWT.NONE);
            header.setText(title);
            header.setFont(boldFont);
            GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
            gd.verticalIndent = 10;
            header.setLayoutData(gd);

            // 구분선
            Label separator = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
            separator.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        }

        private Composite createSection(Composite parent) {
            Composite section = new Composite(parent, SWT.NONE);
            section.setLayout(new GridLayout(2, false));
            GridData gd = new GridData(SWT.FILL, SWT.FILL, true, false);
            gd.horizontalIndent = 10;
            section.setLayoutData(gd);
            return section;
        }

        private void createInfoRow(Composite parent, String label, String value) {
            Label labelWidget = new Label(parent, SWT.NONE);
            labelWidget.setText(label + ":");
            labelWidget.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

            Label valueWidget = new Label(parent, SWT.NONE);
            valueWidget.setText(value != null ? value : "-");
            GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
            gd.widthHint = 250;
            valueWidget.setLayoutData(gd);
        }

        private void createStatusRow(Composite parent, String label, String value, Color color) {
            Label labelWidget = new Label(parent, SWT.NONE);
            labelWidget.setText(label + ":");
            labelWidget.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

            Label valueWidget = new Label(parent, SWT.NONE);
            valueWidget.setText(value != null ? value : "-");
            if (color != null) {
                valueWidget.setForeground(color);
            }
            GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
            gd.widthHint = 250;
            valueWidget.setLayoutData(gd);
        }

        private Color getStatusColor(RuntimeStatus status) {
            if (status == null) return null;
            Display display = Display.getDefault();
            switch (status) {
                case RUNNING: return display.getSystemColor(SWT.COLOR_DARK_GREEN);
                case DEGRADED: return display.getSystemColor(SWT.COLOR_DARK_YELLOW);
                case INCOMPATIBLE: return display.getSystemColor(SWT.COLOR_DARK_MAGENTA);
                case STOPPED: return display.getSystemColor(SWT.COLOR_GRAY);
                case STARTING:
                case STOPPING:
                case RESTARTING: return display.getSystemColor(SWT.COLOR_DARK_CYAN);
                case ERROR:
                case AUTH_FAILED: return display.getSystemColor(SWT.COLOR_DARK_RED);
                default: return null;
            }
        }
    }
}