package com.skax.davis.ui.view.chat.component;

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

import com.skax.davis.ui.swt.CssConstant;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.ui.util.UiUtils;

public class TopBanner extends Composite {
	
	private Composite cmpActionArea = null;
	private Button btnNewConversation = null;
	private Image newChatIcon = null;
	private CLabel chatTitle = null;
	private Button openPreferenceButton = null;
	private Image openPreferenceIcon = null;
	

	public TopBanner(final Composite parent, int style) {
		super(parent, style);
		
		GridLayout gl = new GridLayout(2, false);
		gl.marginWidth = 0;
		gl.marginHeight = 4;
		gl.horizontalSpacing = 0;
		this.setLayout(gl);
		
		GridData layoutData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		layoutData.minimumHeight = 40;
		this.setLayoutData(layoutData);
		this.setData("org.eclipse.e4.ui.css.id", "chat-top-banner");
		
		this.chatTitle = new CLabel(this, SWT.NONE);
		this.chatTitle.setText("New Conversation");
		this.chatTitle.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		GridData labelGridData = new GridData(SWT.BEGINNING, SWT.CENTER , true, false);
		labelGridData.horizontalIndent = 10;
		this.chatTitle.setLayoutData(labelGridData);
		
		this.cmpActionArea = new Composite(this, SWT.NONE);
		GridLayout glGroupButton = new GridLayout(3, false);
		glGroupButton.marginWidth = 0;
		glGroupButton.marginHeight = 0;
		this.cmpActionArea.setLayout(glGroupButton);
		this.cmpActionArea.setLayoutData(new GridData(SWT.END, SWT.FILL, false, false));
		
		this.newChatIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_chat_panel.png");
		this.btnNewConversation = UiUtils.createIconButton(this.cmpActionArea, SWT.NO_FOCUS | SWT.FLAT);
		this.btnNewConversation.setImage(this.newChatIcon);
		this.btnNewConversation.setToolTipText("New Chat");
		
		this.btnNewConversation.addSelectionListener(new SelectionAdapter() {
			public void widgetSelected(SelectionEvent e) {
				
			}
		});
		
		this.openPreferenceIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_preferences.png");
		this.openPreferenceButton = UiUtils.createIconButton(this.cmpActionArea, SWT.NO_FOCUS | SWT.FLAT);
		this.openPreferenceButton.setImage(this.openPreferenceIcon);
		this.openPreferenceButton.setToolTipText("Edit Preferences");
		
		this.openPreferenceButton.addSelectionListener(new SelectionAdapter() {
			public void widgetSelected(SelectionEvent e) {
				
			}
		});
		
		this.addPaintListener(new PaintListener() {
			public void paintControl(PaintEvent event) {
				GC gc = event.gc;
				int borderWidth = 1;
				Color borderColor = CssConstant.getTopBannerBorderColor(TopBanner.this.getDisplay());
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
