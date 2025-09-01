package com.skax.davis.eclipse.ui.swt;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Layout;

import com.skax.davis.eclipse.ui.util.UiUtils;

public class WrapLabel {
	
	private Label label = null;
	
	private GridData gridData = null;

	public WrapLabel(Composite parent, int style) {
		this.label = new Label(parent, style | SWT.WRAP);
		this.gridData = new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true);
		this.label.setLayoutData(this.gridData);
		
		parent.addControlListener(new ControlAdapter() {
			public void controlResized(ControlEvent e) {
				WrapLabel.this.updateWidth();
			}
		});
	}

	public void setText(String text) {
		this.label.setText(text);
	}

	public void setForeground(Color color) {
		this.label.setForeground(color);
	}

	public void setFont(Font font) {
		this.label.setFont(font);
	}

	public Point getLocation() {
		return this.label.getLocation();
	}

	public void setHorizontalIndent(int horizontalIndent) {
		this.gridData.horizontalIndent = horizontalIndent;
	}

	public void setLayoutData(GridData layoutData) {
		this.label.setLayoutData(layoutData);
	}

	public void setLayoutData(RowData layoutData) {
		this.label.setLayoutData(layoutData);
	}

	public GridData getLayoutData() {
		return this.gridData;
	}

	public void addDisposeListener(DisposeListener listener) {
		this.label.addDisposeListener(listener);
	}

	public boolean isDisposed() {
		return this.label.isDisposed();
	}

	public boolean getVisible() {
		return this.label.getVisible();
	}

	public void setVisible(boolean visible) {
		this.label.setVisible(visible);
	}

	public void requestLayout() {
		this.label.requestLayout();
	}

	private void updateWidth() {
		Composite parent = this.label.getParent();
		int parentWidth = parent.getClientArea().width;
		Layout var4;
		if ((var4 = parent.getLayout()) instanceof GridLayout) {
			GridLayout parentLayout = (GridLayout) var4;
			parentWidth -= parentLayout.marginWidth * 2;
		}

		this.gridData.widthHint = parentWidth - 10;
		parent.layout(true);
	}
	
}
