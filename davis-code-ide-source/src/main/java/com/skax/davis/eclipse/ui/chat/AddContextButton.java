package com.skax.davis.eclipse.ui.chat;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jdt.annotation.NonNull;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.eclipse.ui.util.UiUtils;

public class AddContextButton extends Composite {
	
	private Label lblAttachIcon = null;
	private Label lblButtonText = null;

	public AddContextButton(Composite parent) {
		super(parent, 2048);
		
		GridLayout layout = new GridLayout(2, false);
		layout.marginWidth = 4;
		layout.marginHeight = 2;
		this.setLayout(layout);
		
		this.lblAttachIcon = new Label(this, SWT.None);
		this.lblAttachIcon.setLayoutData(new GridData(GridData.FILL, 16777216, false, false));
		Image attachImage = UiUtils.buildImageFromPngPath("/icons/chat/icon_attach_file.png");
		this.lblAttachIcon.setImage(attachImage);
		this.lblAttachIcon.addDisposeListener((e) -> {
			if (attachImage != null && !attachImage.isDisposed()) {
				attachImage.dispose();
			}

		});
		UiUtils.useParentBackground(this.lblAttachIcon);
		
		this.lblButtonText = new Label(this, SWT.None);
		this.lblButtonText.setLayoutData(new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
		this.lblButtonText.setText("Add Context...");
		UiUtils.useParentBackground(this.lblButtonText);
		
		MouseAdapter clickListener = new MouseAdapter() {
			public void mouseDown(MouseEvent e) {
				List<IResource> files = AddContextButton.this.selectFiles();
			}
		};
		
		this.addMouseListener(clickListener);
		this.lblAttachIcon.addMouseListener(clickListener);
		this.lblButtonText.addMouseListener(clickListener);
		this.setCursor(this.getDisplay().getSystemCursor(SWT.CURSOR_HAND));
		
		UiUtils.useParentBackground(this);
	}

	private @NonNull List<IResource> selectFiles() {
		Shell shell = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
		IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
		IContainer container = root.getContainerForLocation(root.getLocation());
		
		AttachFileSelectionDialog dialog = new AttachFileSelectionDialog(shell, true, container);
		dialog.setTitle("Search attachments");
		dialog.setMessage("Choose files from the list, or search for files:");
		
		List<IResource> result = new ArrayList<IResource>();
		
		if (dialog.open() == 0) {
			Object[] selectedFiles = dialog.getResult();
			Set<String> selectedFileUris = new HashSet<String>();
			int len = selectedFiles.length;

			for (int i = 0; i < len; i++) {
				Object selectedFile = selectedFiles[i];
				if (selectedFile instanceof IFile) {
					IFile file = (IFile) selectedFile;
					URI fileUri = file.getLocationURI();
					if (fileUri != null && selectedFileUris.add(fileUri.toASCIIString())) {
						result.add(file);
					}
				} else if (selectedFile instanceof IFolder) {
					IFolder folder = (IFolder) selectedFile;
					URI folderUri = folder.getLocationURI();
					if (folderUri != null && selectedFileUris.add(folderUri.toASCIIString())) {
						result.add(folder);
					}
				}
			}
		}

		return result;
	}
	
}
