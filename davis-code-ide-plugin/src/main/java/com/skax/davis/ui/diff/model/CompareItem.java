package com.skax.davis.ui.diff.model;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.eclipse.compare.IEditableContent;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.swt.graphics.Image;

/**
 * Helper class for Eclipse Compare API that represents a comparable content item.
 * This class implements the necessary interfaces to integrate with Eclipse's comparison framework.
 *
 * @author Davis Code IDE
 */
public class CompareItem implements IStreamContentAccessor, ITypedElement, IEditableContent {
	private String content;
	private String name;
	private boolean editable;
	private String charset;

	/**
	 * Creates a new CompareItem with the specified properties.
	 *
	 * @param name the display name of this item
	 * @param content the text content to compare
	 * @param editable whether this item can be edited
	 * @param charset the character encoding for the content
	 */
	public CompareItem(String name, String content, boolean editable, String charset) {
		this.name = name != null ? name : "Unknown";
		this.content = content != null ? content : "";
		this.editable = editable;
		this.charset = charset != null ? charset : StandardCharsets.UTF_8.name();
	}

	@Override
	public java.io.InputStream getContents() throws CoreException {
		try {
			// Defensive code for null or missing content
			String safeContent = content != null ? content : "";
			return new ByteArrayInputStream(safeContent.getBytes(Charset.forName(charset)));
		} catch (Exception e) {
			// Fallback to empty content if anything goes wrong
			return new ByteArrayInputStream("Content unavailable".getBytes(Charset.forName(charset)));
		}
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
		return editable;
	}

	@Override
	public void setContent(byte[] newContent) {
		this.content = new String(newContent);
	}

	@Override
	public ITypedElement replace(ITypedElement dest, ITypedElement src) {
		return null;
	}
}
