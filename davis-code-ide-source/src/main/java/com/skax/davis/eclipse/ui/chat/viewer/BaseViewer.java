package com.skax.davis.eclipse.ui.chat.viewer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Listener;

import com.skax.davis.eclipse.ui.util.UiUtils;

public abstract class BaseViewer extends Composite {
	
	public static final int ALIGNED_WIDTH = 250;
	public static final int ALIGNED_TITLE_HEIGHT = 14;
	public static final int ALIGNED_LABEL_WIDTH = 370;
	public static final int ALIGNED_SPACE_BETWEEN_ICON_AND_LABEL = 10;
	public static final int ALIGNED_MARGIN_TOP = 12;
	public static final int SHOW_NARROW_VIEW_HEIGHT_THRESHOLD = 500;

	BaseViewer(Composite parent, int style) {
		super(parent, style);
		
		this.setLayout(new GridLayout(GridData.BEGINNING, true));
		this.setLayoutData(new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
	}

	protected void buildLabelWithIcon(Composite parent, Image labelIcon, String text) {
		Composite composite = new Composite(parent, SWT.None);
		GridLayout gl = new GridLayout(2, false);
		gl.horizontalSpacing = 10;
		composite.setLayout(gl);
		composite.setLayoutData(new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
		
		Label icon = new Label(composite, SWT.RIGHT);
		icon.setImage(labelIcon);
		Label label = new Label(composite, SWT.SEPARATOR);
		label.setLayoutData(new GridData(SWT.SEPARATOR, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
		label.setText(text);
		label.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
	}

	protected Composite buildCompositeWithMarginTop(Composite parent, int marginTop, int style) {
		Composite composite = new Composite(parent, style);
		GridLayout compositelayout = new GridLayout(1, true);
		compositelayout.marginTop = marginTop;
		composite.setLayout(compositelayout);
		composite.setLayoutData(new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, true, false));
		return composite;
	}

	protected void buildTextWithLinkAndListener(Composite parent, String text, GridData gridData, Listener listener) {
		Link link = new Link(parent, UiUtils.VERTICAL_ALIGN_BASELINE);
		link.setText(text);
		link.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		link.setLayoutData(gridData != null ? gridData : new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, true, false));
		link.addListener(SWT.Selection, listener);
	}
	
}
