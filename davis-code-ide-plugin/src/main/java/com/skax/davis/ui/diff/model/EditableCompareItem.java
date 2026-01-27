package com.skax.davis.ui.diff.model;

import java.io.ByteArrayInputStream;

import org.eclipse.compare.IEditableContent;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Helper class for Eclipse Compare API that represents an editable compare item
 * backed by a text editor.
 *
 * This class allows content to be compared and edited, with changes automatically
 * saved back to the associated text editor.
 *
 * @author Davis Code IDE
 */
public class EditableCompareItem implements IStreamContentAccessor, ITypedElement, IEditableContent {
	private static final Logger logger = LoggerFactory.getLogger(EditableCompareItem.class);

	private String content;
	private String name;
	private ITextEditor textEditor;

	/**
	 * Creates a new EditableCompareItem with the specified properties.
	 *
	 * @param name the display name of this item
	 * @param content the text content to compare
	 * @param textEditor the text editor associated with this content
	 */
	public EditableCompareItem(String name, String content, ITextEditor textEditor) {
		this.name = name;
		this.content = content;
		this.textEditor = textEditor;
	}

	@Override
	public java.io.InputStream getContents() throws CoreException {
		return new ByteArrayInputStream(content.getBytes());
	}

	@Override
	public String getName() {
		return name;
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
	public boolean isEditable() {
		return true;
	}

	@Override
	public void setContent(byte[] newContent) {
		this.content = new String(newContent);

		// Save changes back to the actual editor
		if (textEditor != null) {
			Display.getDefault().asyncExec(() -> {
				try {
					org.eclipse.jface.text.IDocument document = textEditor.getDocumentProvider()
					.getDocument(textEditor.getEditorInput());
					if (document != null) {
						document.replace(0, document.getLength(), this.content);
						textEditor.doSave(null);
					}
				} catch (BadLocationException e) {
					// Log error but don't fail
					logger.warn("Failed to update editor content: " + e.getMessage());
				}
			});
		}
	}

	@Override
	public ITypedElement replace(ITypedElement dest, ITypedElement src) {
		return null;
	}
}
