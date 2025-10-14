package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.skax.davis.ui.DavisCodeUI;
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
        String description = bundle.getHeaders().get("Bundle-Description");
        String bundleDisplayName = bundle.getHeaders().get("Bundle-Name");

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
        AboutDialog dialog = new AboutDialog(shell, version, bundleName, bundleDisplayName, vendor, description, qualifier, dialogIcon);
        dialog.open();

        // 이미지 리소스 정리
        if (dialogIcon != null && !dialogIcon.isDisposed()) {
            dialogIcon.dispose();
        }

        return null;
    }

    /**
     * 정보를 보여주는 커스텀 다이얼로그
     */
    private class AboutDialog extends MessageDialog {
        private String version;
        private String bundleName;
        private String bundleDisplayName;
        private String vendor;
        private String description;
        private String qualifier;

        public AboutDialog(Shell parentShell, String version, String bundleName, String bundleDisplayName, String vendor, String description, String qualifier, Image dialogIcon) {
            super(parentShell, "DAVIS-C 정보", dialogIcon, "", MessageDialog.NONE,
                  new String[] { "확인" }, 0);
            this.version = version;
            this.bundleName = bundleName;
            this.bundleDisplayName = bundleDisplayName;
            this.vendor = vendor;
            this.description = description;
            this.qualifier = qualifier;
        }

        @Override
        protected Control createCustomArea(Composite parent) {
            Composite composite = new Composite(parent, SWT.NONE);
            composite.setLayout(new GridLayout(2, false));
            composite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

            // 플러그인 이름
            Label nameLabel = new Label(composite, SWT.NONE);
            nameLabel.setText("플러그인:");
            nameLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

            Label nameValue = new Label(composite, SWT.NONE);
            nameValue.setText(bundleDisplayName != null ? bundleDisplayName : "DAVIS-C Eclipse Plugin");
            nameValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

            // 버전
            Label versionLabel = new Label(composite, SWT.NONE);
            versionLabel.setText("버전:");
            versionLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

            Label versionValue = new Label(composite, SWT.NONE);
            versionValue.setText(version != null ? version : "알 수 없음");
            versionValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

            // Bundle ID
            Label bundleLabel = new Label(composite, SWT.NONE);
            bundleLabel.setText("Bundle ID:");
            bundleLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

            Label bundleValue = new Label(composite, SWT.NONE);
            bundleValue.setText(bundleName != null ? bundleName : "알 수 없음");
            bundleValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

            // 빌드 정보 (개발 환경 표시)
            if(DevelopmentMode.getInstance().isInDevelopmentMode()) {
                Label buildLabel = new Label(composite, SWT.NONE);
                buildLabel.setText("동작 환경:");
                buildLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

                Label buildValue = new Label(composite, SWT.NONE);
                buildValue.setText("Debugging Mode");
                buildValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            }

            // 제공자
            if (vendor != null && !vendor.isEmpty()) {
                Label vendorLabel = new Label(composite, SWT.NONE);
                vendorLabel.setText("제공자:");
                vendorLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

                Label vendorValue = new Label(composite, SWT.NONE);
                vendorValue.setText(vendor);
                vendorValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            }

            // 설명
            if (description != null && !description.isEmpty()) {
                Label descLabel = new Label(composite, SWT.NONE);
                descLabel.setText("설명:");
                descLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

                Label descValue = new Label(composite, SWT.WRAP);
                descValue.setText(description);
                GridData descData = new GridData(SWT.FILL, SWT.TOP, true, false);
                descData.widthHint = 300;
                descValue.setLayoutData(descData);
            }

            return composite;
        }
    }
}