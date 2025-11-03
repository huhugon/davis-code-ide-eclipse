package com.skax.davis.ui.diff.editor;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.CompareEditorInput;
import org.eclipse.compare.CompareUI;
import org.eclipse.compare.IEditableContent;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.diff.model.CompareItem;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Custom CompareEditorInput for comparing code content in Eclipse.
 *
 * This class provides a specialized comparison editor that can display differences
 * between two pieces of code, with support for editable and read-only content.
 *
 * @author Davis Code IDE
 */
public class CodeCompareEditorInput extends CompareEditorInput {
	private static final Logger logger = LoggerFactory.getLogger(CodeCompareEditorInput.class);

	private ITypedElement left;
	private ITypedElement right;
	private String title;
	private final String uniqueId = UUID.randomUUID().toString(); // Unique ID for each instance

	/**
	 * Creates a unique CompareConfiguration to avoid handler conflicts.
	 *
	 * @return a new CompareConfiguration instance
	 */
	private static CompareConfiguration createUniqueConfiguration() {
		CompareConfiguration config = new CompareConfiguration();
		// Set unique properties to avoid handler conflicts
		config.setProperty(CompareConfiguration.USE_OUTLINE_VIEW, Boolean.FALSE);
		return config;
	}

	/**
	 * Creates a new CodeCompareEditorInput with the specified title and content.
	 *
	 * @param title the title for the comparison editor
	 * @param left the left-side content to compare
	 * @param right the right-side content to compare
	 */
	public CodeCompareEditorInput(String title, ITypedElement left, ITypedElement right) {
		super(createUniqueConfiguration());
		this.title = title != null ? title : "Code Comparison";

		// Defensive code for Eclipse restart scenario
		try {
			String defaultCharset = StandardCharsets.UTF_8.name();
			this.left = left != null ? left : new CompareItem("Empty", "", false, defaultCharset);
			this.right = right != null ? right : new CompareItem("Empty", "", false, defaultCharset);

			// Configure the comparison
			CompareConfiguration config = getCompareConfiguration();
			config.setLeftLabel(this.left.getName());
			config.setRightLabel(this.right.getName());

			// Set editability based on the actual type
			config.setLeftEditable(this.left instanceof IEditableContent && ((IEditableContent) this.left).isEditable());
			config.setRightEditable(this.right instanceof IEditableContent && ((IEditableContent) this.right).isEditable());

			logger.debug("CodeCompareEditorInput created successfully: {}", this.title);
		} catch (Exception e) {
			logger.error("Error creating CodeCompareEditorInput, using fallback empty items", e);
			String defaultCharset = StandardCharsets.UTF_8.name();
			this.left = new CompareItem("Error", "Failed to load content on restart", false, defaultCharset);
			this.right = new CompareItem("Error", "Failed to load content on restart", false, defaultCharset);
		}
	}

	@Override
	protected Object prepareInput(IProgressMonitor monitor) throws InterruptedException {
		try {
			// Defensive check for null elements
			if (left == null || right == null) {
				logger.warn("Null elements detected in prepareInput, creating fallback content");
				String defaultCharset = StandardCharsets.UTF_8.name();
				ITypedElement safeLeft = left != null ? left : new CompareItem("Empty", "", false, defaultCharset);
				ITypedElement safeRight = right != null ? right : new CompareItem("Empty", "", false, defaultCharset);
				return new DiffNode(Differencer.CHANGE, null, safeLeft, safeRight);
			}

			return new DiffNode(Differencer.CHANGE, null, left, right);
		} catch (Exception e) {
			logger.error("Error in prepareInput, returning empty diff", e);
			// Return a safe fallback diff node
			String defaultCharset = StandardCharsets.UTF_8.name();
			ITypedElement fallbackLeft = new CompareItem("Error", "Content unavailable after restart", false, defaultCharset);
			ITypedElement fallbackRight = new CompareItem("Error", "Content unavailable after restart", false, defaultCharset);
			return new DiffNode(Differencer.CHANGE, null, fallbackLeft, fallbackRight);
		}
	}

	@Override
	public String getTitle() {
		return title;
	}

	@Override
	public String getOKButtonLabel() {
		return "저장";
	}

	@Override
	public Composite createContents(Composite parent) {
		try {
			// Add error handling for createContents to prevent handler conflicts
			logger.debug("Creating compare editor contents for: {}", title);
			Composite contents = (Composite) super.createContents(parent);

			// Disable swap button after contents are created
			disableSwapButton(contents);

			return contents;
		} catch (Exception e) {
			logger.error("Error creating compare editor contents", e);
			// Return a simple composite as fallback
			Composite fallback = new Composite(parent, SWT.NONE);
			fallback.setLayout(new GridLayout());
			org.eclipse.swt.widgets.Label errorLabel = new org.eclipse.swt.widgets.Label(fallback, SWT.NONE);
			errorLabel.setText("Error displaying comparison: " + e.getMessage());
			return fallback;
		}

		/***************************

		// Simple approach: only add toolbar in dialog mode
		boolean isEditorMode = isInEditorMode();

		if (isEditorMode) {
			// Editor mode: return default content to avoid layout issues
			return (Composite) super.createContents(parent);
		}

		// Dialog mode: check if resources exist and add table viewer if needed
		ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
		List<ChatTargetResourceItem> resources = repository.getAllResources();

		Composite mainComposite = new Composite(parent, SWT.NONE);
		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.verticalSpacing = 2;
		layout.horizontalSpacing = 0;
		mainComposite.setLayout(layout);

		// Only create table viewer if resources exist
		if (!resources.isEmpty()) {
			// Create table viewer container
			Composite tableContainer = new Composite(mainComposite, SWT.NONE);
			tableContainer.setLayout(new GridLayout(1, false));
			GridData tableContainerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
			tableContainerData.heightHint = 120; // Fixed height for table
			tableContainer.setLayoutData(tableContainerData);

			// Create table viewer
			TableViewer tableViewer = new TableViewer(tableContainer, SWT.BORDER | SWT.FULL_SELECTION);
			Table table = tableViewer.getTable();
			table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
			table.setHeaderVisible(true);
			table.setLinesVisible(true);

			// Create columns
			TableColumn nameColumn = new TableColumn(table, SWT.NONE);
			nameColumn.setText("이름");
			nameColumn.setWidth(150);

			TableColumn typeColumn = new TableColumn(table, SWT.NONE);
			typeColumn.setText("타입");
			typeColumn.setWidth(80);

			TableColumn pathColumn = new TableColumn(table, SWT.NONE);
			pathColumn.setText("경로");
			pathColumn.setWidth(250);

			// Set content and label providers
			tableViewer.setContentProvider(ArrayContentProvider.getInstance());
			tableViewer.setLabelProvider(new ITableLabelProvider() {
				@Override
				public Image getColumnImage(Object element, int columnIndex) {
					return null;
				}

				@Override
				public String getColumnText(Object element, int columnIndex) {
					if (element instanceof ChatTargetResourceItem) {
						ChatTargetResourceItem item = (ChatTargetResourceItem) element;
						switch (columnIndex) {
							case 0: return item.getName();
							case 1: return item.getType() == ChatTargetResourceItem.ResourceType.FILE ? "파일" : "폴더";
							case 2: return item.getRelativePath();
						}
					}
					return "";
				}

				@Override
				public void addListener(org.eclipse.jface.viewers.ILabelProviderListener listener) {}

				@Override
				public void dispose() {}

				@Override
				public boolean isLabelProperty(Object element, String property) {
					return false;
				}

				@Override
				public void removeListener(org.eclipse.jface.viewers.ILabelProviderListener listener) {}
			});

			// Set resource data
			tableViewer.setInput(resources.toArray());

			// Add selection listener for diff comparison
			tableViewer.addSelectionChangedListener(event -> {
				IStructuredSelection selection = (IStructuredSelection) event.getSelection();
				if (!selection.isEmpty()) {
					ChatTargetResourceItem selectedResource = (ChatTargetResourceItem) selection.getFirstElement();
					// Only handle file resources
					if (selectedResource.getType() == ChatTargetResourceItem.ResourceType.FILE) {
						updateComparisonWithResource(selectedResource);
					}
				}
			});
		}

		// Add default compare content
		Composite compareContent = (Composite) super.createContents(mainComposite);
		compareContent.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		return mainComposite;

		********************/
	}

	/**
	 * Updates the comparison with content from a selected resource.
	 *
	 * @param selectedResource the resource to compare with
	 */
	private void updateComparisonWithResource(ChatTargetResourceItem selectedResource) {
		try {
			// Read the selected resource content
			IFile file = selectedResource.getProject().getFile(selectedResource.getRelativePath());
			if (file.exists()) {
				String content = readFileContent(file);

				// Handle selection range if specified
				if (selectedResource.getSelectionStart() != null && selectedResource.getSelectionEnd() != null) {
					int start = selectedResource.getSelectionStart();
					int end = selectedResource.getSelectionEnd();
					if (start >= 0 && end <= content.length() && start < end) {
						content = content.substring(start, end);
					}
				}

				// Update the left side of comparison
				String fileName = selectedResource.getName();
				if (selectedResource.getSelectionStart() != null && selectedResource.getSelectionEnd() != null) {
					fileName += " (선택영역: " + selectedResource.getSelectionStart() + "-" + selectedResource.getSelectionEnd() + ")";
				}

				// Update the comparison using the new method
				updateLeftContent(fileName, content);
			}
		} catch (Exception e) {
			logger.error("Error updating comparison with resource: " + selectedResource.getName(), e);
		}
	}

	/**
	 * Reads the content of a file.
	 *
	 * @param file the file to read
	 * @return the file content as a string
	 * @throws Exception if reading fails
	 */
	private String readFileContent(IFile file) throws Exception {
		StringBuilder content = new StringBuilder();
		try (InputStream is = file.getContents();
			 BufferedReader reader = new BufferedReader(new InputStreamReader(is, file.getCharset()))) {
			String line;
			while ((line = reader.readLine()) != null) {
				content.append(line).append("\n");
			}
		}
		return content.toString();
	}

	/**
	 * Updates the left side content of the comparison.
	 *
	 * @param fileName the name of the file
	 * @param content the content to display
	 */
	public void updateLeftContent(String fileName, String content) {
		// Update the left side content
		String defaultCharset = StandardCharsets.UTF_8.name();
		left = new CompareItem(fileName, content, true, defaultCharset);

		// Update compare configuration labels
		CompareConfiguration config = getCompareConfiguration();
		config.setLeftLabel(left.getName());

		// Open new comparison dialog with updated content
		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
			try {
				// Defensive checks before creating comparison
				if (left == null || right == null) {
					logger.warn("Cannot create comparison - null elements detected");
					return;
				}

				// Create new comparison input with error handling
				CodeCompareEditorInput newInput = new CodeCompareEditorInput(getTitle(), left, right);

				// Try to open the comparison dialog
				CompareUI.openCompareDialog(newInput);
				logger.debug("Opened new comparison dialog with: {}", fileName);
			} catch (Exception ex) {
				logger.error("Error opening new comparison dialog", ex);

				// Show error message to user
				PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
					try {
						MessageDialog.openError(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							"Comparison Error",
							"Failed to open comparison dialog. The content may not be available after Eclipse restart."
						);
					} catch (Exception msgEx) {
						logger.error("Failed to show error dialog", msgEx);
					}
				});
			}
		});

		logger.debug("Updated comparison left side to: {}", fileName);
	}

	/**
	 * Checks if the comparison is running in editor mode.
	 *
	 * @return true if in editor mode, false otherwise
	 */
	private boolean isInEditorMode() {
		try {
			return getContainer() != null &&
				   getContainer().getClass().getSimpleName().toLowerCase().contains("editor");
		} catch (Exception e) {
			return false;
		}
	}

	/**
	 * Disables the "swap left and right view" button in the compare viewer toolbar.
	 * This prevents users from swapping sides when left is editable and right is readonly.
	 *
	 * @param composite the root composite to search for toolbar buttons
	 */
	private void disableSwapButton(Composite composite) {
		try {
			// Use async exec to ensure UI is fully created
			composite.getDisplay().asyncExec(() -> {
				try {
					findAndDisableSwapButton(composite);
					logger.debug("Swap button disabled for: {}", title);

					// Add listener to keep swap button disabled even after UI updates
					addSwapButtonDisableListener(composite);
				} catch (Exception e) {
					logger.warn("Could not disable swap button: {}", e.getMessage());
				}
			});
		} catch (Exception e) {
			logger.warn("Error scheduling swap button disable: {}", e.getMessage());
		}
	}

	/**
	 * Adds a listener to continuously monitor and disable swap button.
	 * This handles cases where Eclipse re-enables the button after toolbar updates.
	 *
	 * @param composite the root composite
	 */
	private void addSwapButtonDisableListener(Composite composite) {
		// Add a timer to periodically check and disable swap button
		final Runnable disableTask = new Runnable() {
			@Override
			public void run() {
				if (!composite.isDisposed()) {
					findAndDisableSwapButton(composite);
					// Schedule next check in 100ms
					composite.getDisplay().timerExec(100, this);
				}
			}
		};

		// Start the periodic check
		composite.getDisplay().timerExec(100, disableTask);
	}

	/**
	 * Recursively finds and disables swap buttons in the control tree.
	 *
	 * @param control the control to search
	 */
	private void findAndDisableSwapButton(org.eclipse.swt.widgets.Control control) {
		if (control instanceof org.eclipse.swt.widgets.ToolBar) {
			org.eclipse.swt.widgets.ToolBar toolbar = (org.eclipse.swt.widgets.ToolBar) control;
			for (org.eclipse.swt.widgets.ToolItem item : toolbar.getItems()) {
				// Check tooltip text or image to identify swap button
				String tooltipText = item.getToolTipText();
				if (tooltipText != null &&
					(tooltipText.toLowerCase().contains("swap") ||
					 tooltipText.toLowerCase().contains("exchange") ||
					 tooltipText.toLowerCase().contains("switch"))) {
					item.setEnabled(false);
					logger.debug("Disabled swap button with tooltip: {}", tooltipText);
				}
			}
		} else if (control instanceof Composite) {
			Composite comp = (Composite) control;
			for (org.eclipse.swt.widgets.Control child : comp.getChildren()) {
				findAndDisableSwapButton(child);
			}
		}
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) return true;
		if (obj == null || getClass() != obj.getClass()) return false;
		CodeCompareEditorInput that = (CodeCompareEditorInput) obj;
		return uniqueId.equals(that.uniqueId);
	}

	@Override
	public int hashCode() {
		return uniqueId.hashCode();
	}

	@Override
	public String getName() {
		// Return unique name for each instance to prevent caching issues
		return title + " [" + uniqueId.substring(0, 8) + "]";
	}
}
