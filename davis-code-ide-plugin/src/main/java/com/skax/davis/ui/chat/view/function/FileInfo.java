package com.skax.davis.ui.chat.view.function;

import org.eclipse.core.resources.IFile;
import org.eclipse.ui.texteditor.ITextEditor;

/**
 * Data class holding file information for diff operations.
 */
public class FileInfo {
	public final IFile file;
	public final String content;
	public final ITextEditor editor;

	public FileInfo(IFile file, String content, ITextEditor editor) {
		this.file = file;
		this.content = content;
		this.editor = editor;
	}
}
