package com.skax.davis.ui.diff.editor;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.CompareEditorInput;
import org.eclipse.compare.CompareViewerPane;
import org.eclipse.compare.IEditableContent;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.contentmergeviewer.TextMergeViewer;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.compare.structuremergeviewer.IDiffContainer;
import org.eclipse.compare.structuremergeviewer.IDiffElement;
import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.graphics.Image;

import com.skax.davis.ui.diff.model.DiffItem;
import com.skax.davis.ui.diff.model.FileCompareItem;

/**
 * Multi-file compare editor input using Eclipse standard compare framework
 */
public class MultiFileCompareEditorInput extends CompareEditorInput {

    private List<DiffItem> diffItems;
    private List<FileCompareItem> fileCompareItems;
    private String title;
    private List<EditableContentAccessor> editableAccessors = new java.util.ArrayList<>();
    private TableViewer tableViewer; // Changed from CheckboxTableViewer
    private FileCompareItem currentSelectedItem; // Track currently selected item for unsaved check
    private org.eclipse.swt.widgets.Button customSaveButton; // Custom save button reference
    private org.eclipse.swt.widgets.Label customStatusLabel; // Custom status label reference

    public MultiFileCompareEditorInput(CompareConfiguration configuration, List<DiffItem> diffItems) {
        super(configuration);
        this.diffItems = diffItems;
        this.title = diffItems.size() + " file(s) to compare";
        setTitle(title);

        // Enable left side editing
        configuration.setLeftEditable(true);
        configuration.setRightEditable(false);

        // Create FileCompareItem wrappers
        this.fileCompareItems = new java.util.ArrayList<>();
        for (DiffItem item : diffItems) {
            fileCompareItems.add(new FileCompareItem(item));
        }


        System.out.println("[MultiFileCompareEditorInput] Constructor called with " + diffItems.size() + " items");
    }

    @Override
    protected Object prepareInput(IProgressMonitor monitor) throws InvocationTargetException, InterruptedException {
        System.out.println("[MultiFileCompareEditorInput] prepareInput called, diffItems count: " + diffItems.size());

        if (diffItems.isEmpty()) {
            System.out.println("[MultiFileCompareEditorInput] No diff items, returning null");
            return null;
        }

        // Single file - return single DiffNode
        if (diffItems.size() == 1) {
            System.out.println("[MultiFileCompareEditorInput] Single file mode");
            DiffItem item = diffItems.get(0);
            DiffNode node = createDiffNode(null, item);
            System.out.println("[MultiFileCompareEditorInput] Created single DiffNode for: " + item.getDisplayPath());
            return node;
        }

        // Multiple files - create container with children
        System.out.println("[MultiFileCompareEditorInput] Multi-file mode, creating container");
        DiffContainer root = new DiffContainer(null, Differencer.CHANGE);

        for (int i = 0; i < diffItems.size(); i++) {
            DiffItem item = diffItems.get(i);
            System.out.println("[MultiFileCompareEditorInput] Adding file " + (i+1) + ": " + item.getDisplayPath());
            createDiffNode(root, item);
        }

        System.out.println("[MultiFileCompareEditorInput] Container created with " + root.getChildren().length + " children");
        return root;
    }

    private DiffNode createDiffNode(IDiffContainer parent, DiffItem item) {
        // Find corresponding FileCompareItem
        FileCompareItem compareItem = null;
        for (FileCompareItem fci : fileCompareItems) {
            if (fci.getDiffItem() == item) {
                compareItem = fci;
                break;
            }
        }

        EditableContentAccessor left = new EditableContentAccessor(
            item.getFileName(),
            item.getOriginalContent(),
            item.getCharset(),
            item.getFile(),
            compareItem  // Pass FileCompareItem for modification tracking
        );

        // Track editable accessor for later saving
        editableAccessors.add(left);

        ReadOnlyContentAccessor right = new ReadOnlyContentAccessor(
            item.getFileName(),
            item.getModifiedContent(),
            item.getCharset()
        );

        DiffNode node = new DiffNode(parent, Differencer.CHANGE, null, left, right);
        return node;
    }

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public String getOKButtonLabel() {
        return "닫기";
    }

    @Override
    public boolean canRunAsJob() {
        // Return false to ensure buttons are created in dialog
        return false;
    }

    @Override
    public boolean isSaveNeeded() {
        // Return false since OK button is "Close" and doesn't save
        // But we still want the button to be enabled
        return false;
    }

    @Override
    public boolean isDirty() {
        // Override to always allow closing
        return false;
    }

    /**
     * Check if there are any unsaved changes
     */
    private boolean hasUnsavedChanges() {
        for (FileCompareItem item : fileCompareItems) {
            if (item.hasUnsavedChanges()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Get list of files with unsaved changes
     */
    private java.util.List<FileCompareItem> getUnsavedFiles() {
        java.util.List<FileCompareItem> unsavedFiles = new java.util.ArrayList<>();
        for (FileCompareItem item : fileCompareItems) {
            if (item.hasUnsavedChanges()) {
                unsavedFiles.add(item);
            }
        }
        return unsavedFiles;
    }

    @Override
    public void saveChanges(IProgressMonitor pm) throws CoreException {
        System.out.println("[MultiFileCompareEditorInput] saveChanges called - OK button (Close) pressed");

        // OK button is now "Close" - don't save anything
        // Just close the dialog

        System.out.println("[MultiFileCompareEditorInput] Closing dialog without save");
        super.saveChanges(pm);
    }

    /**
     * Save currently selected file (called by custom Save button)
     */
    private void saveCurrentFile() {
        if (currentSelectedItem == null) {
            System.out.println("[MultiFileCompareEditorInput] No file selected");
            return;
        }

        if (!currentSelectedItem.canSave()) {
            System.out.println("[MultiFileCompareEditorInput] Current file cannot be saved (state: " + currentSelectedItem.getState() + ")");
            return;
        }

        // Find corresponding accessor
        int index = fileCompareItems.indexOf(currentSelectedItem);
        if (index >= 0 && index < editableAccessors.size()) {
            EditableContentAccessor accessor = editableAccessors.get(index);
            saveFileItem(accessor, currentSelectedItem);
        }
    }

    /**
     * Save a single file item
     * @param accessor EditableContentAccessor for the file
     * @param compareItem FileCompareItem to track state
     */
    private void saveFileItem(EditableContentAccessor accessor, FileCompareItem compareItem) {
        try {
            System.out.println("[MultiFileCompareEditorInput] Saving file: " + compareItem.getFileName());

            compareItem.startSaving();
            updateTableUI(compareItem);

            accessor.save();

            compareItem.markAsSaved(accessor.getContent());
            System.out.println("[MultiFileCompareEditorInput] Saved successfully: " + compareItem.getFileName());

        } catch (Exception e) {
            compareItem.markAsFailed(e.getMessage());
            System.err.println("[MultiFileCompareEditorInput] Save failed for: " + compareItem.getFileName() + " - " + e.getMessage());

            // Show error dialog to user
            org.eclipse.swt.widgets.Display.getDefault().asyncExec(() -> {
                org.eclipse.jface.dialogs.MessageDialog.openError(
                    org.eclipse.swt.widgets.Display.getDefault().getActiveShell(),
                    "파일 저장 실패",
                    "파일 저장에 실패했습니다: " + compareItem.getDisplayPath() + "\n\n" +
                    "오류: " + e.getMessage()
                );
            });
        }

        updateTableUI(compareItem);
    }

    /**
     * Update table viewer UI on UI thread
     */
    private void updateTableUI(FileCompareItem compareItem) {
        if (tableViewer != null) {
            org.eclipse.swt.widgets.Display.getDefault().asyncExec(() -> {
                if (!tableViewer.getTable().isDisposed()) {
                    tableViewer.update(compareItem, null);
                }
                updateCustomButtonState();
            });
        }
    }

    /**
     * Update custom save button and status label
     */
    private void updateCustomButtonState() {
        System.out.println("[MultiFileCompareEditorInput] updateCustomButtonState called");

        if (customSaveButton == null || customSaveButton.isDisposed()) {
            System.out.println("[MultiFileCompareEditorInput] Custom button is null or disposed");
            return;
        }

        org.eclipse.swt.widgets.Display.getDefault().asyncExec(() -> {
            if (currentSelectedItem != null) {
                boolean canSave = currentSelectedItem.canSave();
                System.out.println("[MultiFileCompareEditorInput] Current item: " + currentSelectedItem.getFileName() +
                                   ", canSave: " + canSave +
                                   ", state: " + currentSelectedItem.getState());

                customSaveButton.setEnabled(canSave);

                if (currentSelectedItem.hasUnsavedChanges()) {
                    customStatusLabel.setText("수정됨 - 저장되지 않음");
                } else if (currentSelectedItem.getState() == FileCompareItem.FileState.SAVED) {
                    customStatusLabel.setText("저장됨");
                } else {
                    customStatusLabel.setText("");
                }
            } else {
                System.out.println("[MultiFileCompareEditorInput] No current item selected");
                customSaveButton.setEnabled(false);
                customStatusLabel.setText("");
            }
        });
    }

    @Override
    public org.eclipse.swt.widgets.Control createContents(Composite parent) {
        System.out.println("[MultiFileCompareEditorInput] createContents called, diffItems: " + diffItems.size());

        // For single file, use default behavior
        if (diffItems.size() == 1) {
            System.out.println("[MultiFileCompareEditorInput] Single file - using default createContents");
            org.eclipse.swt.widgets.Control contents = super.createContents(parent);
            // Disable swap button for single file mode too
            disableSwapButton(parent);
            return contents;
        }

        // For multiple files, create custom layout with table viewer
        System.out.println("[MultiFileCompareEditorInput] Multi-file - creating custom layout with table");

        SashForm sashForm = new SashForm(parent, SWT.VERTICAL);

        // Top: Table viewer with file status
        CompareViewerPane tablePane = new CompareViewerPane(sashForm, SWT.BORDER | SWT.FLAT);
        tablePane.setText("Files");

        // Use regular TableViewer instead of CheckboxTableViewer
        tableViewer = new TableViewer(tablePane, SWT.BORDER | SWT.FULL_SELECTION);
        tableViewer.getTable().setHeaderVisible(true);
        tableViewer.getTable().setLinesVisible(true);

        // File name column
        TableViewerColumn fileCol = new TableViewerColumn(tableViewer, SWT.NONE);
        fileCol.getColumn().setText("파일명");
        fileCol.getColumn().setWidth(200);
        fileCol.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                return ((FileCompareItem) element).getFileName();
            }
        });

        // Path column
        TableViewerColumn pathCol = new TableViewerColumn(tableViewer, SWT.NONE);
        pathCol.getColumn().setText("경로");
        pathCol.getColumn().setWidth(300);
        pathCol.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                return ((FileCompareItem) element).getDisplayPath();
            }
        });

        // File exists status column
        TableViewerColumn existsCol = new TableViewerColumn(tableViewer, SWT.NONE);
        existsCol.getColumn().setText("파일상태");
        existsCol.getColumn().setWidth(80);
        existsCol.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                FileCompareItem item = (FileCompareItem) element;
                return item.isFileExists() ? "존재" : "신규";
            }
        });

        // Save state column
        TableViewerColumn stateCol = new TableViewerColumn(tableViewer, SWT.NONE);
        stateCol.getColumn().setText("저장상태");
        stateCol.getColumn().setWidth(100);
        stateCol.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                return ((FileCompareItem) element).getStatusLabel();
            }
        });

        tableViewer.setContentProvider(ArrayContentProvider.getInstance());
        tableViewer.setInput(fileCompareItems);

        tablePane.setContent(tableViewer.getTable());

        // Middle: Content viewer (diff)
        CompareViewerPane contentPane = new CompareViewerPane(sashForm, SWT.BORDER | SWT.FLAT);
        contentPane.setText("Content");

        // Get configuration and ensure left is editable
        CompareConfiguration config = getCompareConfiguration();
        config.setLeftEditable(true);
        config.setRightEditable(false);

        TextMergeViewer contentViewer = new TextMergeViewer(contentPane, SWT.NONE, config);
        contentPane.setContent(contentViewer.getControl());

        // Set input for content viewer
        try {
            Object input = prepareInput(null);
            System.out.println("[MultiFileCompareEditorInput] Prepared input: " + input);

            // Add selection listener (Eclipse handles dirty state automatically)
            tableViewer.addSelectionChangedListener(new ISelectionChangedListener() {
                @Override
                public void selectionChanged(SelectionChangedEvent event) {
                    IStructuredSelection selection = (IStructuredSelection) event.getSelection();
                    if (selection.isEmpty()) {
                        return;
                    }

                    FileCompareItem newSelection = (FileCompareItem) selection.getFirstElement();

                    // Update current selection
                    currentSelectedItem = newSelection;
                    System.out.println("[MultiFileCompareEditorInput] File selected: " + newSelection.getFileName());

                    // Find corresponding DiffNode and update content viewer
                    int index = fileCompareItems.indexOf(newSelection);
                    if (input instanceof IDiffContainer) {
                        IDiffContainer container = (IDiffContainer) input;
                        if (index >= 0 && index < container.getChildren().length) {
                            DiffNode node = (DiffNode) container.getChildren()[index];
                            contentViewer.setInput(node);
                            contentPane.setText("Comparing: " + newSelection.getDisplayPath());
                        }
                    }
                }
            });

            // Select first item by default
            if (!fileCompareItems.isEmpty()) {
                currentSelectedItem = fileCompareItems.get(0);
                tableViewer.setSelection(new org.eclipse.jface.viewers.StructuredSelection(fileCompareItems.get(0)));

                // Force initial button state update
                org.eclipse.swt.widgets.Display.getDefault().asyncExec(() -> {
                    updateCustomButtonState();
                });
            }

        } catch (Exception e) {
            System.err.println("[MultiFileCompareEditorInput] Error setting input: " + e.getMessage());
            e.printStackTrace();
        }

        // Bottom: Custom button area
        Composite buttonArea = new Composite(sashForm, SWT.NONE);
        buttonArea.setLayout(new org.eclipse.swt.layout.GridLayout(2, false));

        // Save current file button
        customSaveButton = new org.eclipse.swt.widgets.Button(buttonArea, SWT.PUSH);
        customSaveButton.setText("현재 파일 저장");
        org.eclipse.swt.layout.GridData saveButtonData = new org.eclipse.swt.layout.GridData(SWT.BEGINNING, SWT.CENTER, false, false);
        saveButtonData.widthHint = 150;
        customSaveButton.setLayoutData(saveButtonData);

        customSaveButton.addListener(SWT.Selection, event -> {
            saveCurrentFile();
        });

        // Status label
        customStatusLabel = new org.eclipse.swt.widgets.Label(buttonArea, SWT.NONE);
        customStatusLabel.setText("");
        customStatusLabel.setLayoutData(new org.eclipse.swt.layout.GridData(SWT.FILL, SWT.CENTER, true, false));

        // Update button enabled state based on current selection
        tableViewer.addSelectionChangedListener(new ISelectionChangedListener() {
            @Override
            public void selectionChanged(SelectionChangedEvent event) {
                updateCustomButtonState();
            }
        });

        // Set initial button state
        customSaveButton.setEnabled(false);

        sashForm.setWeights(new int[] {20, 70, 10});

        // Disable swap button after contents are created
        disableSwapButton(sashForm);

        return sashForm;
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
                    System.out.println("[MultiFileCompareEditorInput] Swap button disabled");

                    // Add listener to keep swap button disabled even after UI updates
                    addSwapButtonDisableListener(composite);
                } catch (Exception e) {
                    System.out.println("[MultiFileCompareEditorInput] Could not disable swap button: " + e.getMessage());
                }
            });
        } catch (Exception e) {
            System.out.println("[MultiFileCompareEditorInput] Error scheduling swap button disable: " + e.getMessage());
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
                    System.out.println("[MultiFileCompareEditorInput] Disabled swap button with tooltip: " + tooltipText);
                }
            }
        } else if (control instanceof Composite) {
            Composite comp = (Composite) control;
            for (org.eclipse.swt.widgets.Control child : comp.getChildren()) {
                findAndDisableSwapButton(child);
            }
        }
    }

    /**
     * Container for multiple diff nodes
     */
    private static class DiffContainer implements IDiffContainer, ITypedElement {
        private IDiffContainer parent;
        private int kind;
        private java.util.List<IDiffElement> children = new java.util.ArrayList<>();

        public DiffContainer(IDiffContainer parent, int kind) {
            this.parent = parent;
            this.kind = kind;
        }

        @Override
        public void add(IDiffElement diff) {
            children.add(diff);
        }

        @Override
        public void removeToRoot(IDiffElement child) {
            children.remove(child);
        }

        @Override
        public IDiffElement[] getChildren() {
            return children.toArray(new IDiffElement[0]);
        }

        @Override
        public boolean hasChildren() {
            return !children.isEmpty();
        }

        @Override
        public String getName() {
            return "root";
        }

        @Override
        public Image getImage() {
            return null;
        }

        @Override
        public String getType() {
            return ITypedElement.FOLDER_TYPE;
        }

        @Override
        public int getKind() {
            return kind;
        }

        @Override
        public IDiffContainer getParent() {
            return parent;
        }

        @Override
        public void setParent(IDiffContainer parent) {
            this.parent = parent;
        }
    }

    /**
     * Editable content accessor for left side (current file)
     */
    private class EditableContentAccessor implements ITypedElement, IStreamContentAccessor, IEditableContent {
        private String name;
        private String content;
        private String originalContent;
        private String charset;
        private IFile file;
        private FileCompareItem compareItem;

        public EditableContentAccessor(String name, String content, String charset, IFile file, FileCompareItem compareItem) {
            this.name = name;
            this.content = content;
            this.originalContent = content;
            this.charset = charset != null ? charset : StandardCharsets.UTF_8.name();
            this.file = file;
            this.compareItem = compareItem;
        }

        @Override
        public String getName() {
            return "Current: " + name;
        }

        @Override
        public Image getImage() {
            return null;
        }

        @Override
        public String getType() {
            return ITypedElement.TEXT_TYPE;
        }

        @Override
        public InputStream getContents() throws CoreException {
            return new ByteArrayInputStream(content.getBytes(Charset.forName(charset)));
        }

        @Override
        public boolean isEditable() {
            // Always editable for testing, even without real file
            return true;
        }

        @Override
        public ITypedElement replace(ITypedElement dest, ITypedElement src) {
            return null;
        }

        @Override
        public void setContent(byte[] newContent) {
            this.content = new String(newContent, Charset.forName(charset));
            System.out.println("[EditableContentAccessor] Content changed for: " + name + ", length: " + newContent.length + " (not saved yet)");

            // Mark as modified using FileCompareItem state management
            if (compareItem != null) {
                // Check if content differs from saved original
                boolean isModified = !this.content.equals(compareItem.getOriginalContent());

                if (isModified) {
                    compareItem.markAsModified();
                } else {
                    // Content reverted to original - mark as unchanged
                    compareItem.revertChanges();
                }

                // Update table viewer on UI thread
                updateTableUI(compareItem);
                System.out.println("[EditableContentAccessor] Updated state - modified: " + isModified + ", state: " + compareItem.getState());

            }
        }

        public String getContent() {
            return content;
        }

        /**
         * Revert content to original
         */
        public void revertToOriginal() {
            if (compareItem != null) {
                this.content = compareItem.getOriginalContent();
                System.out.println("[EditableContentAccessor] Reverted to original content: " + name);
            }
        }

        public void save() {
            System.out.println("[EditableContentAccessor] Saving: " + name);

            if (file != null) {
                try {
                    ByteArrayInputStream stream = new ByteArrayInputStream(content.getBytes(Charset.forName(charset)));

                    if (!file.exists()) {
                        // Create parent folders if needed
                        IResource parent = file.getParent();
                        if (parent instanceof IFolder && !parent.exists()) {
                            createParentFolders((IFolder) parent);
                        }

                        // Create new file
                        file.create(stream, true, null);
                        System.out.println("[EditableContentAccessor] Created new file: " + file.getFullPath());

                        // Set charset
                        try {
                            file.setCharset(charset, null);
                        } catch (CoreException e) {
                            System.out.println("[EditableContentAccessor] Could not set charset: " + e.getMessage());
                        }
                    } else {
                        // Update existing file
                        file.setContents(stream, true, true, null);
                        System.out.println("[EditableContentAccessor] Updated existing file: " + file.getFullPath());
                    }
                } catch (CoreException e) {
                    System.err.println("[EditableContentAccessor] Failed to save file: " + e.getMessage());
                    e.printStackTrace();
                }
            } else {
                System.out.println("[EditableContentAccessor] No file to save (virtual file)");
            }
        }

        private void createParentFolders(IFolder folder) throws CoreException {
            if (!folder.exists()) {
                IResource parent = folder.getParent();
                if (parent instanceof IFolder) {
                    createParentFolders((IFolder) parent);
                }
                folder.create(true, true, null);
                System.out.println("[EditableContentAccessor] Created folder: " + folder.getFullPath());
            }
        }
    }

    /**
     * Read-only content accessor for right side (AI generated)
     */
    private static class ReadOnlyContentAccessor implements ITypedElement, IStreamContentAccessor {
        private String name;
        private String content;
        private String charset;

        public ReadOnlyContentAccessor(String name, String content, String charset) {
            this.name = name;
            this.content = content;
            this.charset = charset != null ? charset : StandardCharsets.UTF_8.name();
        }

        @Override
        public String getName() {
            return "AI Generated: " + name;
        }

        @Override
        public Image getImage() {
            return null;
        }

        @Override
        public String getType() {
            return ITypedElement.TEXT_TYPE;
        }

        @Override
        public InputStream getContents() throws CoreException {
            return new ByteArrayInputStream(content.getBytes(Charset.forName(charset)));
        }
    }
}
