package com.skax.davis.ui.diff.model;

import com.skax.davis.ui.diff.editor.CodeCompareEditorInput;

/**
 * Task holder for managing compare editor operations in a queue.
 * This class encapsulates information needed to open a compare editor.
 */
public class CompareEditorTask {
	public final CodeCompareEditorInput compareInput;
	public final String fileName;
	public final String editType;

	public CompareEditorTask(CodeCompareEditorInput compareInput, String fileName, String editType) {
		this.compareInput = compareInput;
		this.fileName = fileName;
		this.editType = editType;
	}
}
