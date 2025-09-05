package com.skax.davis.ui.view.chat.component;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import com.skax.davis.ui.service.ChatServiceManager;

public class DavisTurnWidget extends BaseTurnWidget {
	
	public DavisTurnWidget(Composite parent, int style, ChatServiceManager serviceManager, String turnId) {
		super(parent, style, serviceManager, turnId, true);
	}

	protected String getRoleName() {
		return "DAVIS";
	}

	protected Label createAvatarLabel(Composite parent) {
		return new Label(parent, SWT.NONE);
	}

	protected void createTextBlock() {
		this.currentTextBlock = new ChatMarkupViewer(this, 66);
		StyledText styledText = this.currentTextBlock.getTextWidget();
		styledText.setLayoutData(new GridData(SWT.FILL, GridData.FILL, true, false));
		styledText.setEditable(false);
	}
	
}
