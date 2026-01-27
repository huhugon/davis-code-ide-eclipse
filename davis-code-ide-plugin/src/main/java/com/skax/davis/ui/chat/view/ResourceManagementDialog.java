package com.skax.davis.ui.chat.view;

import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository.ChatTargetResourceRepositoryListener;

/**
 * Dialog for managing chat target resources with enhanced table view
 */
public class ResourceManagementDialog extends Dialog implements ChatTargetResourceRepositoryListener {

    private static final Logger logger = LoggerFactory.getLogger(ResourceManagementDialog.class);

    private TableViewer tableViewer;
    private Button removeButton;
    private Button clearAllButton;
    private Button copyButton;
    private Label statusLabel;

    private final ChatTargetResourceRepository repository;

    public ResourceManagementDialog(Shell parentShell, ChatTargetResourceRepository repository) {
        super(parentShell);
        this.repository = repository;
        this.repository.addListener(this);
    }

    @Override
    protected void configureShell(Shell newShell) {
        super.configureShell(newShell);
        newShell.setText("DAVIS-C 리소스 관리");
    }

    @Override
    protected Point getInitialSize() {
        return new Point(800, 500);
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        // Only create OK button, no Cancel button
        createButton(parent, OK, "닫기", true);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite container = (Composite) super.createDialogArea(parent);
        GridLayout layout = new GridLayout(2, false);
        container.setLayout(layout);

        // Title label
        Label titleLabel = new Label(container, SWT.NONE);
        titleLabel.setText("채팅에 포함할 리소스 목록:");
        titleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        // Resource table
        createResourceTable(container);

        // Button panel
        createButtonPanel(container);

        // Status label
        statusLabel = new Label(container, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        // Load initial data
        refreshTable();

        return container;
    }

    private void createResourceTable(Composite parent) {
        tableViewer = new TableViewer(parent, SWT.BORDER | SWT.FULL_SELECTION | SWT.MULTI | SWT.CHECK);
        Table table = tableViewer.getTable();
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table.setHeaderVisible(true);
        table.setLinesVisible(true);

        // Create columns
        createTableColumns();

        tableViewer.setContentProvider(ArrayContentProvider.getInstance());

        tableViewer.addSelectionChangedListener(new ISelectionChangedListener() {
            @Override
            public void selectionChanged(SelectionChangedEvent event) {
                updateButtonStates();
                updateStatusLabel();
            }
        });
    }

    private void createTableColumns() {
        // Type column
        TableViewerColumn typeColumn = new TableViewerColumn(tableViewer, SWT.NONE);
        TableColumn typeTableColumn = typeColumn.getColumn();
        typeTableColumn.setText("타입");
        typeTableColumn.setWidth(60);
        typeColumn.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                if (element instanceof ChatTargetResourceItem) {
                    ChatTargetResourceItem item = (ChatTargetResourceItem) element;
                    return item.getType() == ChatTargetResourceItem.ResourceType.FILE ? "📄" : "📁";
                }
                return "";
            }
        });

        // Name column
        TableViewerColumn nameColumn = new TableViewerColumn(tableViewer, SWT.NONE);
        TableColumn nameTableColumn = nameColumn.getColumn();
        nameTableColumn.setText("이름");
        nameTableColumn.setWidth(200);
        nameColumn.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                if (element instanceof ChatTargetResourceItem) {
                    return ((ChatTargetResourceItem) element).getName();
                }
                return "";
            }
        });

        // Project column
        TableViewerColumn projectColumn = new TableViewerColumn(tableViewer, SWT.NONE);
        TableColumn projectTableColumn = projectColumn.getColumn();
        projectTableColumn.setText("프로젝트");
        projectTableColumn.setWidth(150);
        projectColumn.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                if (element instanceof ChatTargetResourceItem) {
                    ChatTargetResourceItem item = (ChatTargetResourceItem) element;
                    return item.getProject() != null ? item.getProject().getName() : "";
                }
                return "";
            }
        });

        // Relative Path column
        TableViewerColumn pathColumn = new TableViewerColumn(tableViewer, SWT.NONE);
        TableColumn pathTableColumn = pathColumn.getColumn();
        pathTableColumn.setText("상대 경로");
        pathTableColumn.setWidth(250);
        pathColumn.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                if (element instanceof ChatTargetResourceItem) {
                    return ((ChatTargetResourceItem) element).getRelativePath();
                }
                return "";
            }
        });

        // Absolute Path column
        TableViewerColumn absolutePathColumn = new TableViewerColumn(tableViewer, SWT.NONE);
        TableColumn absolutePathTableColumn = absolutePathColumn.getColumn();
        absolutePathTableColumn.setText("절대 경로");
        absolutePathTableColumn.setWidth(300);
        absolutePathColumn.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                if (element instanceof ChatTargetResourceItem) {
                    return ((ChatTargetResourceItem) element).getAbsolutePath();
                }
                return "";
            }
        });
    }

    private void createButtonPanel(Composite parent) {
        Composite buttonPanel = new Composite(parent, SWT.NONE);
        buttonPanel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, false, true));
        buttonPanel.setLayout(new GridLayout(1, false));

        // Copy to clipboard button
        copyButton = new Button(buttonPanel, SWT.PUSH);
        copyButton.setText("클립보드 복사");
        copyButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        copyButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                copySelectedToClipboard();
            }
        });

        // Separator
        new Label(buttonPanel, SWT.SEPARATOR | SWT.HORIZONTAL)
            .setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Remove selected button
        removeButton = new Button(buttonPanel, SWT.PUSH);
        removeButton.setText("선택 제거");
        removeButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        removeButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                removeSelectedResources();
            }
        });

        // Clear all button
        clearAllButton = new Button(buttonPanel, SWT.PUSH);
        clearAllButton.setText("전체 삭제");
        clearAllButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        clearAllButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                clearAllResources();
            }
        });

        updateButtonStates();
    }

    private void refreshTable() {
        List<ChatTargetResourceItem> resources = repository.getAllResources();
        tableViewer.setInput(resources);
        updateButtonStates();
        updateStatusLabel();
    }

    private void updateButtonStates() {
        IStructuredSelection selection = (IStructuredSelection) tableViewer.getSelection();
        boolean hasSelection = !selection.isEmpty();
        boolean hasResources = repository.getResourceCount() > 0;

        if (copyButton != null && !copyButton.isDisposed()) {
            copyButton.setEnabled(hasSelection);
        }
        if (removeButton != null && !removeButton.isDisposed()) {
            removeButton.setEnabled(hasSelection);
        }
        if (clearAllButton != null && !clearAllButton.isDisposed()) {
            clearAllButton.setEnabled(hasResources);
        }
    }

    private void updateStatusLabel() {
        if (statusLabel != null && !statusLabel.isDisposed()) {
            IStructuredSelection selection = (IStructuredSelection) tableViewer.getSelection();
            int totalCount = repository.getResourceCount();
            int selectedCount = selection.size();

            String statusText = String.format("전체: %d개, 선택: %d개", totalCount, selectedCount);
            statusLabel.setText(statusText);
        }
    }

    private void copySelectedToClipboard() {
        IStructuredSelection selection = (IStructuredSelection) tableViewer.getSelection();
        if (selection.isEmpty()) {
            return;
        }

        StringBuilder sb = new StringBuilder();
        for (Object obj : selection.toArray()) {
            if (obj instanceof ChatTargetResourceItem) {
                ChatTargetResourceItem item = (ChatTargetResourceItem) obj;
                sb.append(item.getAbsolutePath()).append(System.lineSeparator());
            }
        }

        if (sb.length() > 0) {
            // Remove last line separator
            sb.setLength(sb.length() - System.lineSeparator().length());

            Clipboard clipboard = new Clipboard(Display.getCurrent());
            TextTransfer textTransfer = TextTransfer.getInstance();
            clipboard.setContents(new Object[]{sb.toString()}, new org.eclipse.swt.dnd.Transfer[]{textTransfer});
            clipboard.dispose();

            logger.debug("Copied {} resource paths to clipboard", selection.size());

            // Show confirmation message
            MessageDialog.openInformation(getShell(), "클립보드 복사",
                String.format("%d개 리소스 경로가 클립보드에 복사되었습니다.", selection.size()));
        }
    }

    private void removeSelectedResources() {
        IStructuredSelection selection = (IStructuredSelection) tableViewer.getSelection();
        if (selection.isEmpty()) {
            return;
        }

        int count = selection.size();
        boolean confirm = MessageDialog.openConfirm(getShell(), "리소스 삭제",
            String.format("선택한 %d개 리소스를 삭제하시겠습니까?", count));

        if (confirm) {
            for (Object obj : selection.toArray()) {
                if (obj instanceof ChatTargetResourceItem) {
                    repository.removeResource((ChatTargetResourceItem) obj);
                }
            }
            logger.debug("Removed {} selected resources", count);
        }
    }

    private void clearAllResources() {
        int count = repository.getResourceCount();
        if (count == 0) {
            return;
        }

        boolean confirm = MessageDialog.openConfirm(getShell(), "전체 삭제",
            String.format("모든 리소스 %d개를 삭제하시겠습니까?", count));

        if (confirm) {
            repository.clearAllResources();
            logger.debug("Cleared all {} resources", count);
        }
    }

    @Override
    public boolean close() {
        repository.removeListener(this);
        return super.close();
    }

    // Repository listener methods
    @Override
    public void onResourceAdded(ChatTargetResourceItem resource) {
        getShell().getDisplay().asyncExec(() -> {
            if (!tableViewer.getControl().isDisposed()) {
                refreshTable();
            }
        });
    }

    @Override
    public void onResourceRemoved(ChatTargetResourceItem resource) {
        getShell().getDisplay().asyncExec(() -> {
            if (!tableViewer.getControl().isDisposed()) {
                refreshTable();
            }
        });
    }

    @Override
    public void onResourcesCleared() {
        getShell().getDisplay().asyncExec(() -> {
            if (!tableViewer.getControl().isDisposed()) {
                refreshTable();
            }
        });
    }

}