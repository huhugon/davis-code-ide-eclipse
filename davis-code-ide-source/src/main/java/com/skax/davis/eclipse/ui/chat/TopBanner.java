package com.skax.davis.eclipse.ui.chat;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

import com.skax.davis.eclipse.ui.util.SwtUtils;
import com.skax.davis.eclipse.ui.util.UiUtils;

public class TopBanner extends Composite {
	
	private Composite cmpActionArea = null;
	private Button btnNewConversation = null;
	private Image newChatIcon = null;
	private CLabel chatTitle = null;
	private Button openPreferenceButton = null;
	private Image openPreferenceIcon = null;
	

	public TopBanner(final Composite parent, int style) {
		super(parent, style);
		
		GridLayout gl = new GridLayout(GridData.CENTER, false);
		gl.marginWidth = 0;
		gl.marginHeight = 4;
		gl.horizontalSpacing = 0;
		this.setLayout(gl);
		
		GridData layoutData = new GridData(GridData.FILL, GridData.CENTER, true, false);
		layoutData.minimumHeight = 40;
		this.setLayoutData(layoutData);
		
		this.chatTitle = new CLabel(this, SWT.None);
		this.chatTitle.setText("New Conversation");
		this.chatTitle.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		GridData labelGridData = new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE , true, false);
		labelGridData.horizontalIndent = 10;
		this.chatTitle.setLayoutData(labelGridData);
		
		this.cmpActionArea = new Composite(this, SWT.None);
		GridLayout glGroupButton = new GridLayout(3, false);
		glGroupButton.marginWidth = 0;
		glGroupButton.marginHeight = 0;
		this.cmpActionArea.setLayout(glGroupButton);
		this.cmpActionArea.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END, GridData.FILL, false, false));
		
		this.newChatIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_chat_panel.png");
		this.btnNewConversation = UiUtils.createIconButton(this.cmpActionArea, SWT.RADIO | SWT.RIGHT_TO_LEFT);
		this.btnNewConversation.setImage(this.newChatIcon);
		this.btnNewConversation.setToolTipText("New Chat");
		this.btnNewConversation.addSelectionListener(new SelectionAdapter() {
			public void widgetSelected(SelectionEvent e) {
				
			}
		});
		
		this.openPreferenceIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_preferences.png");
		this.openPreferenceButton = UiUtils.createIconButton(this.cmpActionArea, SWT.RADIO | SWT.RIGHT_TO_LEFT);
		this.openPreferenceButton.setImage(this.openPreferenceIcon);
		this.openPreferenceButton.setToolTipText("Edit Preferences");
		this.openPreferenceButton.addSelectionListener(new SelectionAdapter() {
			public void widgetSelected(SelectionEvent e) {
				
			}
		});
		
		this.addPaintListener(new PaintListener() {
			public void paintControl(PaintEvent e) {
				GC gc = e.gc;
				int borderWidth = 1;
				Color borderColor = TopBanner.this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND);
				gc.setForeground(borderColor);
				gc.setLineWidth(borderWidth);
				Rectangle bounds = parent.getClientArea();
				gc.drawLine(bounds.x, TopBanner.this.getBounds().height - 1, bounds.width,
						TopBanner.this.getBounds().height - 1);
			}
		});
		
		this.addDisposeListener((e) -> {
			if (this.newChatIcon != null && !this.newChatIcon.isDisposed()) {
				this.newChatIcon.dispose();
			}

			if (this.openPreferenceIcon != null && !this.openPreferenceIcon.isDisposed()) {
				this.openPreferenceIcon.dispose();
			}
		});
	}

	public void updateTitle(String title) {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.chatTitle != null && !this.chatTitle.isDisposed()) {
				if (StringUtils.isBlank(title)) {
					this.chatTitle.setText("New Conversation");
				} else {
					this.chatTitle.setText(title);
				}

				this.chatTitle.requestLayout();
			}
		}, this.chatTitle);
	}

}
