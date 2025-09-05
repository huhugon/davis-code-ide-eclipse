package com.skax.davis.ui.view.chat.component;

import java.util.List;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.dialogs.FilteredItemsSelectionDialog;
import org.eclipse.ui.dialogs.FilteredResourcesSelectionDialog;

import com.skax.davis.ui.util.UiUtils;

public class AttachFileSelectionDialog extends FilteredResourcesSelectionDialog {

	private static final Set<String> EXCLUDED_REFERENCE_FILE_TYPE = Set.of("tif", "tiff", "ico", "raw", "indd", "ai", "eps",
			"pdf", "bin", "exe", "dat", "dll", "so", "class", "jar", "app", "dmg", "iso", "img", "docx", "pptx", "xlsx",
			"mp3", "wav", "flac", "mp4", "avi", "mov");

	private static final String OPENED_FILES = "${OPENED_FILES}";
	
	private List<IFile> openedFiles = UiUtils.getOpenedFiles();

	public AttachFileSelectionDialog(Shell shell, boolean multi, IContainer container) {
		super(shell, multi, container, IResource.FILE | IResource.FOLDER);
		
		this.setInitialPattern(OPENED_FILES, FilteredItemsSelectionDialog.NONE);
		this.refresh();
	}

	protected FilteredItemsSelectionDialog.ItemsFilter createFilter() {
		return new AttachFileItemsFilter();
	}

	class AttachFileItemsFilter extends FilteredResourcesSelectionDialog.ResourceFilter {
		
		public AttachFileItemsFilter() {
			super();
		}

		public boolean matchItem(Object item) {
			String pattern = this.patternMatcher.getPattern();
			if (!(item instanceof IFile file)) {
				return item instanceof IFolder ? super.matchItem(item) : false;
				
			} else {
				String extension = file.getFileExtension();
				boolean isExcludedType = extension != null
						&& EXCLUDED_REFERENCE_FILE_TYPE.contains(extension);
				
				if (isExcludedType) {
					return false;
				} else {
					return StringUtils.equals(pattern, OPENED_FILES)
							? AttachFileSelectionDialog.this.openedFiles.contains(item)
							: super.matchItem(item);
				}
			}
		}
	}
	
}
