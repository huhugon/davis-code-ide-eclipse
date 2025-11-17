package com.skax.davis.ui.preference;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferencePage.class);

	private StringFieldEditor apiKeyEditor;
	private StringFieldEditor licenseKeyEditor;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
	}

	@Override
	public void createFieldEditors() {
		// Runtime 서비스 URL
		addField(new StringFieldEditor(DavisPreferenceConstants.DAVIS_RUNTIME_URI, "런타임 URL:", getFieldEditorParent()));

		// LICENSE 키 필드
		licenseKeyEditor = new StringFieldEditor(DavisPreferenceConstants.DAVIS_LICENSE_KEY, "LICENSE Key:", -1,
				StringFieldEditor.VALIDATE_ON_KEY_STROKE, getFieldEditorParent()) {

			@Override
			protected void doFillIntoGrid(Composite parent, int numColumns) {
				super.doFillIntoGrid(parent, numColumns);
				// LICENSE 키를 별표로 마스킹
				getTextControl().setEchoChar('*');
			}
		};
		addField(licenseKeyEditor);
		
		/*
		// API 키 필드
		apiKeyEditor = new StringFieldEditor(DavisPreferenceConstants.DAVIS_API_KEY, "API Key:", -1,
				StringFieldEditor.VALIDATE_ON_KEY_STROKE, getFieldEditorParent()) {

			@Override
			protected void doFillIntoGrid(Composite parent, int numColumns) {
				super.doFillIntoGrid(parent, numColumns);
				// API 키를 별표로 마스킹
				getTextControl().setEchoChar('*');
			}
		};
		addField(apiKeyEditor);
		*/

		addSpacing(getFieldEditorParent());

		// Dark Theme 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DAVIS_DARK_THEME,
				"Dark Theme (DAVIS Code 뷰 재실행 필요)",
				getFieldEditorParent()));
		
		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DEBUG_LOG_ENABLED,
				"Debug로그 기록",
				getFieldEditorParent()));
		
		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED,
				"Runtime-I/F로그 기록 (Debug로그 기록이 활성화된 경우만 해당)",
				getFieldEditorParent()));
		/*
		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED,
				"Runtime-I/F로그 기록 (Sysout) - 미사용",
				getFieldEditorParent()));
		*/
		/*
		// Server session 사용 여부 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.TMP_USE_SERVER_SESSION,
				"[임시] 채팅 히스토리 목록/재연결 기능 (채팅 히스토리 관리 기능이 적용된 Runtime버전 필요)",
				getFieldEditorParent()));
		*/
		/*
		// Server session 사용 여부 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.TMP_USE_API_KEY,
				"[임시] API KEY 사용 (Auth 적용된 Runtime버전 필요)",
				getFieldEditorParent()));

		*/
		/*

		// 서버 URL 필드
		addField(new StringFieldEditor(DavisPreferenceConstants.DAVIS_SERVER_URL, "서버 URL:",
				getFieldEditorParent()));
		 */

		addSpacing(getFieldEditorParent());

		// MCP 서버 관리 섹션 추가
		createMcpServerSection(getFieldEditorParent());
	}

	@Override
	public void init(IWorkbench workbench) {
		// 초기화 로직이 필요한 경우 여기에 구현
	}

	/**
	 * Add vertical spacing to the preference page.
	 *
	 * @param parent the parent composite
	 */
	private void addSpacing(Composite parent) {
		Label spacer = new Label(parent, SWT.NONE);
		GridData gd = new GridData();
		gd.horizontalSpan = 2;
		gd.heightHint = 5; // 15 pixels of vertical space
		spacer.setLayoutData(gd);
	}

	/**
	 * Create MCP Server management section with group border.
	 *
	 * @param parent the parent composite
	 */
	private void createMcpServerSection(Composite parent) {
		// MCP 서버 그룹 생성
		Group mcpGroup = new Group(parent, SWT.NONE);
		mcpGroup.setText("MCP 서버");
		GridData groupData = new GridData(GridData.FILL_HORIZONTAL);
		groupData.horizontalSpan = 2;
		mcpGroup.setLayoutData(groupData);

		// 그룹 내부 레이아웃 설정
		GridLayout groupLayout = new GridLayout();
		groupLayout.numColumns = 1;
		groupLayout.marginWidth = 10;
		groupLayout.marginHeight = 10;
		mcpGroup.setLayout(groupLayout);

		// 설명 텍스트
		Label descriptionLabel = new Label(mcpGroup, SWT.NONE);
		descriptionLabel.setText("Model Context Protocol 서버를 관리합니다.");
		GridData descData = new GridData();
		descriptionLabel.setLayoutData(descData);

		// MCP 서버 관리 버튼
		Button mcpButton = new Button(mcpGroup, SWT.PUSH);
		mcpButton.setText("MCP 서버 관리");
		GridData buttonData = new GridData();
		buttonData.widthHint = 150;
		buttonData.verticalIndent = 5;
		mcpButton.setLayoutData(buttonData);

		// 버튼 클릭 이벤트
		mcpButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				openMcpConfigFile();
			}
		});
	}

	/**
	 * Open MCP configuration file in editor and close the preference dialog.
	 * Creates the configuration file and parent directories if they don't exist.
	 */
	private void openMcpConfigFile() {
		try {
			// Get user home directory
			String userHome = System.getProperty("user.home");
			Path mcpConfigPath = Paths.get(userHome, ".davis", "runtime", "mcp.json");
			File mcpConfigFile = mcpConfigPath.toFile();

			logger.debug("Attempting to open MCP config file: {}", mcpConfigPath);

			// Create parent directories if they don't exist
			File parentDir = mcpConfigFile.getParentFile();
			if (!parentDir.exists()) {
				boolean created = parentDir.mkdirs();
				if (created) {
					logger.debug("Created MCP config directory: {}", parentDir.getAbsolutePath());
				} else {
					logger.warn("Failed to create MCP config directory: {}", parentDir.getAbsolutePath());
				}
			}

			// Create file with default JSON content if it doesn't exist
			if (!mcpConfigFile.exists()) {
				try {
					boolean created = mcpConfigFile.createNewFile();
					if (created) {
						// Write default JSON content
						try (FileWriter writer = new FileWriter(mcpConfigFile)) {
							writer.write("{}");
						}
						logger.debug("Created MCP config file with default content: {}", mcpConfigPath);
					} else {
						logger.warn("Failed to create MCP config file: {}", mcpConfigPath);
					}
				} catch (IOException e) {
					logger.error("Error writing default content to MCP config file", e);
				}
			}

			// Open file in editor
			IFileStore fileStore = EFS.getLocalFileSystem().getStore(mcpConfigPath.toUri());
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			IDE.openEditorOnFileStore(page, fileStore);

			logger.debug("Successfully opened MCP config file in editor");

			// Close preference dialog
			getShell().close();

		} catch (PartInitException e) {
			logger.error("Failed to open MCP config file in editor", e);
		} catch (Exception e) {
			logger.error("Unexpected error while opening MCP config file", e);
		}
	}
}